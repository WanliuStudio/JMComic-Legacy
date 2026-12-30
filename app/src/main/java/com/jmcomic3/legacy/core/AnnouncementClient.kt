package com.jmcomic3.legacy.core

import com.jmcomic3.legacy.compat.HttpTransport
import com.jmcomic3.legacy.model.Announcement
import org.json.JSONArray
import org.json.JSONObject

/**
 * Fetches project announcements straight from the GitHub repository, with no
 * project-owned backend, no API token and no rate-limited REST endpoint.
 *
 * <p>Reads the dedicated orphan branch {@code announcement} so notice commits
 * never enter the source tree's history. Uses GitHub Raw first, then public
 * jsDelivr CDN mirrors of the same repository branch for networks where GitHub
 * HTTPS is blocked. Results are cached locally so the app stays quiet when
 * offline and does not hit the network on every launch.</p>
 */
object AnnouncementClient {

    private const val MAX_NOTICES = 20
    private const val CACHE_TTL_MS = 6L * 60 * 60 * 1000
    private const val RETRY_AFTER_FAILURE_MS = 30L * 60 * 1000

    private val SOURCES = listOf(
        "https://raw.githubusercontent.com/WanliuStudio/JMComic-Legacy/announcement/announcements.json",
        "https://github.com/WanliuStudio/JMComic-Legacy/raw/announcement/announcements.json",
        "https://cdn.jsdelivr.net/gh/WanliuStudio/JMComic-Legacy@announcement/announcements.json",
        "https://fastly.jsdelivr.net/gh/WanliuStudio/JMComic-Legacy@announcement/announcements.json"
    )

    private val transport = HttpTransport(4, 8)

    /** Returns cached notices immediately; call [fetchIfNeeded] to refresh. */
    fun cached(): List<Announcement> = parse(Prefs.announcementJson)

    fun fetchIfNeeded(force: Boolean = false): List<Announcement> {
        val now = System.currentTimeMillis()
        if (!force && Prefs.announcementJson.isNotEmpty() && now - Prefs.announcementFetchedAt < CACHE_TTL_MS) {
            return cached()
        }
        for (url in SOURCES) {
            try {
                val res = transport.get(url, emptyMap())
                if (res.status != 200) continue
                val parsed = parse(res.body)
                Prefs.announcementJson = res.body
                Prefs.announcementFetchedAt = now
                return parsed
            } catch (e: Exception) {
                android.util.Log.w("AnnouncementClient", "Failed to fetch $url", e)
            }
        }
        Prefs.announcementFetchedAt = now - CACHE_TTL_MS + RETRY_AFTER_FAILURE_MS
        return cached()
    }

    private fun parse(raw: String): List<Announcement> {
        if (raw.isBlank()) return emptyList()
        return try {
            val obj = JSONObject(raw)
            val arr: JSONArray? = obj.optJSONArray("announcements")
            if (arr == null) {
                listOfNotNull(Announcement.from(obj))
            } else {
                val out = ArrayList<Announcement>()
                for (i in 0 until arr.length()) {
                    Announcement.from(arr.optJSONObject(i))?.let { out.add(it) }
                    if (out.size >= MAX_NOTICES) break
                }
                out
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
