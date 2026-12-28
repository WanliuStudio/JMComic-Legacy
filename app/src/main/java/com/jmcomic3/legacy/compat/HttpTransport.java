package com.jmcomic3.legacy.compat;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Thin synchronous HTTP layer built on OkHttp 3.12 (the last OkHttp line that
 * still runs on Android 4.4 / API 19). All higher level networking lives in
 * Kotlin; this class only knows how to move bytes around.
 */
public final class HttpTransport {

    public static final class Result {
        public final int status;
        public final String body;
        public final String url;

        public Result(int status, String body, String url) {
            this.status = status;
            this.body = body;
            this.url = url;
        }
    }

    private final OkHttpClient client;

    public HttpTransport() {
        this(8, 18);
    }

    public HttpTransport(int connectSeconds, int readSeconds) {
        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .connectTimeout(connectSeconds, TimeUnit.SECONDS)
                .readTimeout(readSeconds, TimeUnit.SECONDS)
                .writeTimeout(readSeconds, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .followRedirects(true)
                .followSslRedirects(true);
        this.client = builder.build();
    }

    public Result get(String url, Map<String, String> headers) throws IOException {
        Request request = buildRequest(url, headers, null, false);
        return execute(request);
    }

    public Result getWithQuery(String baseUrl, Map<String, String> query, Map<String, String> headers)
            throws IOException {
        HttpUrl parsed = HttpUrl.parse(baseUrl);
        if (parsed == null) {
            throw new IOException("Bad url: " + baseUrl);
        }
        HttpUrl.Builder builder = parsed.newBuilder();
        if (query != null) {
            for (Map.Entry<String, String> entry : query.entrySet()) {
                if (entry.getKey() != null) {
                    builder.addQueryParameter(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
                }
            }
        }
        Request request = buildRequest(builder.build().toString(), headers, null, false);
        return execute(request);
    }

    public Result postForm(String url, Map<String, String> headers, Map<String, String> form)
            throws IOException {
        FormBody.Builder body = new FormBody.Builder();
        if (form != null) {
            for (Map.Entry<String, String> entry : form.entrySet()) {
                if (entry.getKey() != null) {
                    body.add(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
                }
            }
        }
        Request request = buildRequest(url, headers, body.build(), true);
        return execute(request);
    }

    public byte[] getBytes(String url, Map<String, String> headers) throws IOException {
        Request request = buildRequest(url, headers, null, false);
        try (Response response = client.newCall(request).execute()) {
            ResponseBody responseBody = response.body();
            if (!response.isSuccessful() || responseBody == null) {
                throw new IOException("HTTP " + response.code() + " for " + url);
            }
            return responseBody.bytes();
        }
    }

    private Request buildRequest(String url, Map<String, String> headers, FormBody body, boolean post) {
        Request.Builder builder = new Request.Builder().url(url);
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    builder.header(entry.getKey(), entry.getValue());
                }
            }
        }
        if (post) {
            builder.post(body);
        } else {
            builder.get();
        }
        return builder.build();
    }

    private Result execute(Request request) throws IOException {
        try (Response response = client.newCall(request).execute()) {
            ResponseBody body = response.body();
            String text = body == null ? "" : body.string();
            return new Result(response.code(), text, response.request().url().toString());
        }
    }
}
