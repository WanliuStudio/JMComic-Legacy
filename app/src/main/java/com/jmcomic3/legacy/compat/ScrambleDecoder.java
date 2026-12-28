package com.jmcomic3.legacy.compat;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

/**
 * Reassembles the sliced page images returned by the reading endpoint.
 *
 * <p>The server cuts a page into {@code num} horizontal strips and rotates
 * them: the bottom strip (which carries the height remainder) is moved to the
 * top. The block count is derived from the last hex character of
 * {@code md5(aid + pageName)} with a couple of id ranges folding the value.</p>
 */
public final class ScrambleDecoder {

    private static final long RANGE_A_START = 268850L;
    private static final long RANGE_A_END = 421925L;
    private static final long RANGE_B_START = 421926L;

    private ScrambleDecoder() {
    }

    public static boolean needsUnscramble(String aid, int scrambleId, String imageUrl) {
        if (imageUrl == null || scrambleId <= 0) {
            return false;
        }
        String lower = imageUrl.toLowerCase();
        if (lower.contains(".gif")) {
            return false;
        }
        return parseLong(aid) >= scrambleId;
    }

    public static int blockCount(String aid, String pageName) {
        String hash = CryptoBox.md5Hex(aid + pageName);
        int key = hash.charAt(hash.length() - 1);
        long numericAid = parseLong(aid);
        if (numericAid >= RANGE_A_START && numericAid <= RANGE_A_END) {
            key = key % 10;
        } else if (numericAid >= RANGE_B_START) {
            key = key % 8;
        }
        switch (key) {
            case 0:
                return 2;
            case 1:
                return 4;
            case 2:
                return 6;
            case 3:
                return 8;
            case 4:
                return 10;
            case 5:
                return 12;
            case 6:
                return 14;
            case 7:
                return 16;
            case 8:
                return 18;
            case 9:
                return 20;
            default:
                return 10;
        }
    }

    /**
     * @return a newly allocated unscrambled bitmap, or {@code src} itself when
     * no work is needed.
     */
    public static Bitmap unscramble(Bitmap src, int num) {
        if (src == null || num <= 1) {
            return src;
        }
        int width = src.getWidth();
        int height = src.getHeight();
        if (width <= 0 || height <= 0 || height < num) {
            return src;
        }
        Bitmap.Config config = src.getConfig() == null ? Bitmap.Config.ARGB_8888 : src.getConfig();
        Bitmap out = Bitmap.createBitmap(width, height, config);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        int remainder = height % num;
        int strip = height / num;
        for (int i = 0; i < num; i++) {
            int copyHeight = strip;
            int dstTop = strip * i;
            int srcTop = height - strip * (i + 1) - remainder;
            if (i == 0) {
                copyHeight += remainder;
            } else {
                dstTop += remainder;
            }
            Rect srcRect = new Rect(0, srcTop, width, srcTop + copyHeight);
            Rect dstRect = new Rect(0, dstTop, width, dstTop + copyHeight);
            canvas.drawBitmap(src, srcRect, dstRect, paint);
        }
        return out;
    }

    public static String pageNameFromUrl(String url) {
        if (url == null) {
            return "";
        }
        String clean = url;
        int query = clean.indexOf('?');
        if (query >= 0) {
            clean = clean.substring(0, query);
        }
        int hash = clean.indexOf('#');
        if (hash >= 0) {
            clean = clean.substring(0, hash);
        }
        int slash = clean.lastIndexOf('/');
        String file = slash >= 0 ? clean.substring(slash + 1) : clean;
        int dot = file.lastIndexOf('.');
        if (dot > 0) {
            file = file.substring(0, dot);
        }
        return file;
    }

    private static long parseLong(String value) {
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
