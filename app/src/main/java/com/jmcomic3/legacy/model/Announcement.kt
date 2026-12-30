package com.jmcomic3.legacy.model

import org.json.JSONObject

/**
 * A project notice published in the repository's announcement.json file.
 *
 * <p>Version bounds let a notice target specific builds; maxVersionCode <= 0
 * means "no upper limit". Every notice is identified by [id] so the client
 * only shows it once.</p>
 */
data class Announcement(
    val id: String,
    val title: String,
    val content: String,
    val url: String,
    val urlLabel: String,
    val minVersionCode: Int,
    val maxVersionCode: Int,
    val mandatory: Boolean,
    val publishedAt: String
) {
    fun appliesTo(versionCode: Int): Boolean {
        return versionCode >= minVersionCode && (maxVersionCode <= 0 || versionCode <= maxVersionCode)
    }

    companion object {
        fun from(o: JSONObject?): Announcement? {
            if (o == null) return null
            val id = o.optString("id")
            val title = o.optString("title")
            val content = o.optString("content")
            if (id.isEmpty() || (title.isEmpty() && content.isEmpty())) return null
            return Announcement(
                id = id,
                title = title,
                content = content,
                url = o.optString("url"),
                urlLabel = o.optString("urlLabel"),
                minVersionCode = o.optInt("minVersionCode", 0),
                maxVersionCode = o.optInt("maxVersionCode", 0),
                mandatory = o.optBoolean("mandatory", false),
                publishedAt = o.optString("publishedAt")
            )
        }
    }
}
