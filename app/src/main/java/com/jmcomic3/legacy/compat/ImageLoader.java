package com.jmcomic3.legacy.compat;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.util.LruCache;
import android.widget.ImageView;

import com.jmcomic3.legacy.R;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Small self contained image pipeline for legacy devices (API 19+).
 *
 * <p>It intentionally avoids modern image libraries so the APK stays small and
 * every bitmap is decoded with an explicit {@code inSampleSize} and a memory
 * budget suitable for a 1 GB device. Cover images and reading pages use two
 * separate LRU caches so a long reading session never evicts the covers the
 * user is about to come back to.</p>
 *
 * <p>The public image CDNs rotate frequently and some of them are unreachable
 * from certain networks, so every download falls back to a list of sibling
 * hosts by swapping only the scheme/host/port of the original URL. The page
 * path stays identical across the CDN pool.</p>
 */
public final class ImageLoader {

    private static final String TAG = "JMImage";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Linux; Android 9; V1938CT Build/PQ3A.190705.11211812; wv) "
                    + "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 "
                    + "Chrome/91.0.4472.114 Safari/537.36";

    private static final long DISK_LIMIT_BYTES = 80L * 1024L * 1024L;
    private static final long DISK_TRIM_TARGET_BYTES = 55L * 1024L * 1024L;
    private static final long BAD_HOST_TTL_MS = 10L * 60L * 1000L;

    private static final String[] DEFAULT_IMAGE_HOSTS = new String[]{
            "https://cdn-msp2.jmapiproxy3.cc",
            "https://cdn-msp2.jmapiproxy2.cc",
            "https://cdn-msp2.jmapiproxy1.cc",
            "https://cdn-msp.jmapiproxy1.cc",
            "https://cdn-msp.jmapiproxy2.cc",
            "https://cdn-msp.jmapiproxy3.cc",
            "https://cdn-msp2.jmdanjonproxy.vip",
            "https://cdn-msp.jmdanjonproxy.vip",
            "https://tencent.jmdanjonproxy.xyz"
    };

    private static volatile ImageLoader sInstance;

    private final Context appContext;
    private final File diskDir;
    private final OkHttpClient client;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private final LruCache<String, Bitmap> coverCache;
    private final LruCache<String, Bitmap> pageCache;

    private final ExecutorService coverPool = Executors.newFixedThreadPool(3);
    private final ExecutorService pagePool = Executors.newFixedThreadPool(2);

    private final AtomicInteger downloadCounter = new AtomicInteger();

    private final List<String> fallbackHosts = new CopyOnWriteArrayList<>();
    private final ConcurrentHashMap<String, Long> badHosts = new ConcurrentHashMap<>();
    private volatile String refererHost;
    private volatile String lastGoodHost;

    private ImageLoader(Context context) {
        this.appContext = context.getApplicationContext();
        this.diskDir = new File(appContext.getCacheDir(), "imagecache");
        if (!diskDir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            diskDir.mkdirs();
        }
        this.client = new OkHttpClient.Builder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(18, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build();

        long maxMemory = Runtime.getRuntime().maxMemory();
        int coverBudget = (int) Math.min(maxMemory / 10L, 8L * 1024L * 1024L);
        int pageBudget = (int) Math.min(maxMemory / 6L, 16L * 1024L * 1024L);
        this.coverCache = new LruCache<String, Bitmap>(Math.max(coverBudget, 4 * 1024 * 1024)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount();
            }
        };
        this.pageCache = new LruCache<String, Bitmap>(Math.max(pageBudget, 8 * 1024 * 1024)) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getByteCount();
            }
        };
        coverPool.execute(this::trimDiskCacheIfNeeded);
    }

    public static ImageLoader get(Context context) {
        ImageLoader instance = sInstance;
        if (instance == null) {
            synchronized (ImageLoader.class) {
                instance = sInstance;
                if (instance == null) {
                    instance = new ImageLoader(context);
                    sInstance = instance;
                }
            }
        }
        return instance;
    }

    public static ImageLoader peek() {
        return sInstance;
    }

    /**
     * @param refererHost value used for the Referer header, usually the current
     *                    API base url
     * @param imageHost   preferred image CDN base reported by the setting API
     */
    public void setEndpoints(String refererHost, String imageHost) {
        this.refererHost = refererHost;
        // Mirror hosts go first: the primary imageHost rotates often and some
        // legacy networks reset TLS on the jmdanjonproxy.* domains, so trying
        // the known mirrors before it avoids a multi-second dead timeout.
        List<String> hosts = new ArrayList<>();
        for (String host : DEFAULT_IMAGE_HOSTS) {
            if (!hosts.contains(host)) {
                hosts.add(host);
            }
        }
        if (!TextUtils.isEmpty(imageHost)) {
            String primary = trimSlash(imageHost);
            if (!hosts.contains(primary)) {
                hosts.add(primary);
            }
        }
        fallbackHosts.clear();
        fallbackHosts.addAll(hosts);
    }

    public void loadCover(ImageView view, String url, int reqWidthPx, int reqHeightPx) {
        if (view == null) {
            return;
        }
        if (TextUtils.isEmpty(url)) {
            view.setTag(R.id.image_request_tag, null);
            view.setImageDrawable(null);
            return;
        }
        final String key = "c|" + reqWidthPx + "x" + reqHeightPx + "|" + url;
        view.setTag(R.id.image_request_tag, key);
        Bitmap cached = coverCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageDrawable(null);
        coverPool.execute(() -> {
            try {
                Bitmap bitmap = loadDownsampled(url, reqWidthPx, reqHeightPx, Bitmap.Config.ARGB_8888);
                if (bitmap == null) {
                    return;
                }
                coverCache.put(key, bitmap);
                final Bitmap result = bitmap;
                mainHandler.post(() -> {
                    if (key.equals(view.getTag(R.id.image_request_tag))) {
                        view.setImageBitmap(result);
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "cover failed: " + url + " -> " + e);
            }
        });
    }

    /**
     * Loads a reading page. When {@code scrambleId > 0} the page is reassembled
     * according to the server side strip rotation before being displayed.
     */
    public void loadPage(ImageView view, String url, String aid, int scrambleId, boolean unscramble) {
        loadPage(view, url, aid, scrambleId, unscramble, null);
    }

    public void loadPage(ImageView view, String url, String aid, int scrambleId, boolean unscramble,
                         final Runnable onFailed) {
        if (view == null) {
            return;
        }
        if (TextUtils.isEmpty(url)) {
            view.setTag(R.id.image_request_tag, null);
            view.setImageDrawable(null);
            return;
        }
        final String pageName = ScrambleDecoder.pageNameFromUrl(url);
        final String key = "p|" + aid + "|" + scrambleId + "|" + url;
        view.setTag(R.id.image_request_tag, key);
        Bitmap cached = pageCache.get(key);
        if (cached != null && !cached.isRecycled()) {
            view.setImageBitmap(cached);
            return;
        }
        view.setImageDrawable(null);
        final boolean needFix = unscramble && ScrambleDecoder.needsUnscramble(aid, scrambleId, url);
        pagePool.execute(() -> {
            try {
                byte[] bytes = fetchBytes(url);
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inPreferredConfig = Bitmap.Config.RGB_565;
                Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                if (decoded == null) {
                    throw new IOException("decode failed");
                }
                Bitmap result = decoded;
                if (needFix) {
                    int blocks = ScrambleDecoder.blockCount(aid, pageName);
                    Bitmap fixed = ScrambleDecoder.unscramble(decoded, blocks);
                    if (fixed != decoded) {
                        decoded.recycle();
                        result = fixed;
                    }
                }
                pageCache.put(key, result);
                final Bitmap out = result;
                mainHandler.post(() -> {
                    if (key.equals(view.getTag(R.id.image_request_tag))) {
                        view.setImageBitmap(out);
                    }
                });
            } catch (Exception e) {
                Log.w(TAG, "page failed: " + url + " -> " + e);
                if (onFailed != null) {
                    mainHandler.post(() -> {
                        if (key.equals(view.getTag(R.id.image_request_tag))) {
                            onFailed.run();
                        }
                    });
                }
            }
        });
    }

    public void cancel(ImageView view) {
        if (view != null) {
            view.setTag(R.id.image_request_tag, null);
        }
    }

    public void clearMemory() {
        coverCache.evictAll();
        pageCache.evictAll();
    }

    public long diskCacheSize() {
        File[] files = diskDir.listFiles();
        if (files == null) {
            return 0L;
        }
        long total = 0L;
        for (File file : files) {
            total += file.length();
        }
        return total;
    }

    public void clearDiskCache() {
        clearMemory();
        File[] files = diskDir.listFiles();
        if (files != null) {
            for (File file : files) {
                //noinspection ResultOfMethodCallIgnored
                file.delete();
            }
        }
    }

    private Bitmap loadDownsampled(String url, int reqWidth, int reqHeight, Bitmap.Config config)
            throws IOException {
        byte[] bytes = fetchBytes(url);
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        int sample = 1;
        if (reqWidth > 0 && reqHeight > 0 && bounds.outWidth > 0 && bounds.outHeight > 0) {
            while ((bounds.outWidth / (sample * 2)) >= reqWidth
                    && (bounds.outHeight / (sample * 2)) >= reqHeight) {
                sample *= 2;
            }
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = config;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
    }

    private byte[] fetchBytes(String url) throws IOException {
        File cached = new File(diskDir, CryptoBox.md5Hex(url));
        if (cached.exists() && cached.length() > 0) {
            byte[] data = readAll(cached);
            if (data != null && data.length > 0) {
                // Touch so the LRU trim keeps recently used files.
                //noinspection ResultOfMethodCallIgnored
                cached.setLastModified(System.currentTimeMillis());
                return data;
            }
        }

        String originalHost = hostOf(url);
        IOException lastError = null;
        if (originalHost == null || !isBadHost(originalHost)) {
            try {
                return download(url, cached);
            } catch (IOException e) {
                lastError = e;
                if (shouldMarkHostBad(e) && originalHost != null) {
                    markBadHost(originalHost);
                }
            }
        }

        for (String candidateBase : candidateHosts(originalHost)) {
            String candidate = swapHost(url, candidateBase);
            if (candidate == null || candidate.equals(url)) {
                continue;
            }
            try {
                byte[] data = download(candidate, cached);
                lastGoodHost = hostOf(candidate);
                return data;
            } catch (IOException e) {
                lastError = e;
            }
        }
        if (lastError != null) {
            throw lastError;
        }
        throw new IOException("image download failed: " + url);
    }

    private List<String> candidateHosts(String originalHost) {
        List<String> ordered = new ArrayList<>();
        String good = lastGoodHost;
        if (!TextUtils.isEmpty(good) && !good.equalsIgnoreCase(originalHost)) {
            ordered.add("https://" + good);
        }
        for (String base : fallbackHosts) {
            String host = hostOf(base);
            if (host != null && !host.equalsIgnoreCase(originalHost) && !ordered.contains(base)) {
                ordered.add(base);
            }
        }
        return ordered;
    }

    private byte[] download(String url, File saveTo) throws IOException {
        Request.Builder builder = new Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                .header("X-Requested-With", "com.JMComic3.app");
        String referer = refererHost;
        if (!TextUtils.isEmpty(referer)) {
            builder.header("Referer", referer);
        }
        try (Response response = client.newCall(builder.build()).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("Empty body");
            }
            byte[] bytes = body.bytes();
            if (bytes.length == 0) {
                throw new IOException("Empty body");
            }
            writeAtomically(saveTo, bytes);
            if ((downloadCounter.incrementAndGet() % 40) == 0) {
                coverPool.execute(this::trimDiskCacheIfNeeded);
            }
            return bytes;
        }
    }

    private static boolean shouldMarkHostBad(IOException e) {
        String message = e.getMessage();
        if (message != null && message.startsWith("HTTP 4")) {
            return false;
        }
        return true;
    }

    private boolean isBadHost(String host) {
        Long stamp = badHosts.get(host);
        if (stamp == null) {
            return false;
        }
        if (System.currentTimeMillis() - stamp > BAD_HOST_TTL_MS) {
            badHosts.remove(host);
            return false;
        }
        return true;
    }

    private void markBadHost(String host) {
        badHosts.put(host, System.currentTimeMillis());
    }

    private static String hostOf(String url) {
        HttpUrl parsed = HttpUrl.parse(url);
        return parsed == null ? null : parsed.host();
    }

    private static String trimSlash(String value) {
        String out = value.trim();
        while (out.endsWith("/")) {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }

    private static String swapHost(String url, String base) {
        HttpUrl original = HttpUrl.parse(url);
        HttpUrl altBase = HttpUrl.parse(base);
        if (original == null || altBase == null) {
            return null;
        }
        if (original.host().equalsIgnoreCase(altBase.host())) {
            return null;
        }
        return original.newBuilder()
                .scheme(altBase.scheme())
                .host(altBase.host())
                .port(altBase.port())
                .build()
                .toString();
    }

    private void writeAtomically(File target, byte[] bytes) {
        File tmp = new File(target.getParentFile(), target.getName() + ".tmp");
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(tmp);
            out.write(bytes);
            out.flush();
            out.close();
            out = null;
            if (target.exists()) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
            if (!tmp.renameTo(target)) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        } catch (IOException ignored) {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignoredAgain) {
                }
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static byte[] readAll(File file) {
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            ByteArrayOutputStream buffer = new ByteArrayOutputStream((int) Math.max(file.length(), 16));
            byte[] chunk = new byte[16 * 1024];
            int read;
            while ((read = in.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
            return buffer.toByteArray();
        } catch (IOException e) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
    }

    private void trimDiskCacheIfNeeded() {
        try {
            File[] files = diskDir.listFiles();
            if (files == null || files.length == 0) {
                return;
            }
            long total = 0L;
            for (File file : files) {
                total += file.length();
            }
            if (total <= DISK_LIMIT_BYTES) {
                return;
            }
            Arrays.sort(files, new Comparator<File>() {
                @Override
                public int compare(File a, File b) {
                    return Long.compare(a.lastModified(), b.lastModified());
                }
            });
            for (File file : files) {
                if (total <= DISK_TRIM_TARGET_BYTES) {
                    break;
                }
                long length = file.length();
                if (file.delete()) {
                    total -= length;
                }
            }
        } catch (Exception ignored) {
        }
    }

    /** Reads the raw bytes of a cached page; used by tests and diagnostics. */
    public InputStream openCachedStream(String url) throws IOException {
        File cached = new File(diskDir, CryptoBox.md5Hex(url));
        return new FileInputStream(cached);
    }

    public Context getAppContext() {
        return appContext;
    }
}
