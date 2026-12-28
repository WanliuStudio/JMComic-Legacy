package com.jmcomic3.legacy.compat;

import android.os.Build;
import android.text.Html;
import android.text.Spanned;
import android.text.TextUtils;

/** HTML helpers that keep the API 19 code path explicit. */
public final class HtmlCompat {

    private HtmlCompat() {
    }

    public static CharSequence fromHtml(String html) {
        if (TextUtils.isEmpty(html)) {
            return "";
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            return Html.fromHtml(html, Html.FROM_HTML_MODE_LEGACY);
        }
        //noinspection deprecation
        return Html.fromHtml(html);
    }

    public static String stripTags(String html) {
        return fromHtml(html).toString();
    }
}
