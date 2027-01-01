package com.jmcomic3.legacy.core

import android.content.Context
import android.content.SharedPreferences
import com.jmcomic3.legacy.model.ReadProgress
import com.jmcomic3.legacy.model.int
import com.jmcomic3.legacy.model.num
import com.jmcomic3.legacy.model.str
import org.json.JSONArray
import org.json.JSONObject

/**
 * Single SharedPreferences facade for the whole app. Every value has a plain
 * default so a fresh install never needs a migration step.
 */
object Prefs {
    private const val FILE = "jmcomic_legacy"
    private const val KEY_HOST = "host"
    private const val KEY_SERVERS = "servers"
    private const val KEY_SETTING = "setting"
    private const val KEY_SHUNT = "shunt"
    private const val KEY_JWT = "jwt"
    private const val KEY_USER = "user"
    private const val KEY_SEARCH_HISTORY = "search_history"
    private const val KEY_READER_HORIZONTAL = "reader_horizontal"
    private const val KEY_VOLUME_PAGE = "volume_page"
    private const val KEY_PROGRESS_INDEX = "progress_index"
    private const val KEY_READ_CHAPTERS_PREFIX = "read_ch_"
    private const val KEY_LIKED = "liked_ids"
    private const val KEY_PROGRESS_PREFIX = "progress_"
    private const val KEY_ANNOUNCEMENT = "announcement_json"
    private const val KEY_ANNOUNCEMENT_FETCHED = "announcement_fetched_at"
    private const val KEY_ANNOUNCEMENT_READ = "announcement_read"
    private const val KEY_LANGUAGE = "language"
    private const val MAX_RECENT = 40

    private lateinit var sp: SharedPreferences

    fun init(context: Context) {
        if (!::sp.isInitialized) {
            val app = context.applicationContext ?: context
            sp = app.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        }
    }

    var host: String
        get() = sp.getString(KEY_HOST, "") ?: ""
        set(value) = sp.edit().putString(KEY_HOST, value).apply()

    var serversJson: String
        get() = sp.getString(KEY_SERVERS, "") ?: ""
        set(value) = sp.edit().putString(KEY_SERVERS, value).apply()

    var settingJson: String
        get() = sp.getString(KEY_SETTING, "") ?: ""
        set(value) = sp.edit().putString(KEY_SETTING, value).apply()

    var shuntKey: String
        get() = sp.getString(KEY_SHUNT, "1") ?: "1"
        set(value) = sp.edit().putString(KEY_SHUNT, value).apply()

    var jwt: String
        get() = sp.getString(KEY_JWT, "") ?: ""
        set(value) = sp.edit().putString(KEY_JWT, value).apply()

    var userJson: String
        get() = sp.getString(KEY_USER, "") ?: ""
        set(value) = sp.edit().putString(KEY_USER, value).apply()

    var readerHorizontal: Boolean
        get() = sp.getBoolean(KEY_READER_HORIZONTAL, false)
        set(value) = sp.edit().putBoolean(KEY_READER_HORIZONTAL, value).apply()

    var volumeKeyPage: Boolean
        get() = sp.getBoolean(KEY_VOLUME_PAGE, true)
        set(value) = sp.edit().putBoolean(KEY_VOLUME_PAGE, value).apply()

    /** 空字符串表示跟随系统语言；手动选择后固定为 zh-CN 或 zh-TW。 */
    var language: String
        get() = sp.getString(KEY_LANGUAGE, "") ?: ""
        set(value) = sp.edit().putString(KEY_LANGUAGE, value).apply()

    var searchHistory: List<String>
        get() {
            val raw = sp.getString(KEY_SEARCH_HISTORY, "") ?: ""
            if (raw.isEmpty()) return emptyList()
            return try {
                val arr = JSONArray(raw)
                val out = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) out.add(arr.optString(i))
                out
            } catch (e: Exception) {
                emptyList()
            }
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { arr.put(it) }
            sp.edit().putString(KEY_SEARCH_HISTORY, arr.toString()).apply()
        }

    fun addSearchHistory(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val list = searchHistory.toMutableList()
        list.remove(trimmed)
        list.add(0, trimmed)
        while (list.size > 20) list.removeAt(list.size - 1)
        searchHistory = list
    }

    fun removeSearchHistory(query: String) {
        searchHistory = searchHistory.filter { it != query }
    }

    fun clearSearchHistory() {
        sp.edit().remove(KEY_SEARCH_HISTORY).apply()
    }

    fun likedIds(): Set<String> {
        val raw = sp.getString(KEY_LIKED, "") ?: ""
        if (raw.isEmpty()) return emptySet()
        return try {
            val arr = JSONArray(raw)
            val out = HashSet<String>()
            for (i in 0 until arr.length()) out.add(arr.optString(i))
            out
        } catch (e: Exception) {
            emptySet()
        }
    }

    fun addLikedId(id: String) {
        val set = likedIds().toMutableSet()
        set.add(id)
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        sp.edit().putString(KEY_LIKED, arr.toString()).apply()
    }

    var announcementJson: String
        get() = sp.getString(KEY_ANNOUNCEMENT, "") ?: ""
        set(value) = sp.edit().putString(KEY_ANNOUNCEMENT, value).apply()

    var announcementFetchedAt: Long
        get() = sp.getLong(KEY_ANNOUNCEMENT_FETCHED, 0L)
        set(value) = sp.edit().putLong(KEY_ANNOUNCEMENT_FETCHED, value).apply()

    fun readAnnouncementIds(): Set<String> {
        val raw = sp.getString(KEY_ANNOUNCEMENT_READ, "") ?: ""
        if (raw.isEmpty()) return emptySet()
        return try {
            val arr = JSONArray(raw)
            val out = HashSet<String>()
            for (i in 0 until arr.length()) out.add(arr.optString(i))
            out
        } catch (e: Exception) {
            emptySet()
        }
    }

    fun markAnnouncementRead(id: String) {
        if (id.isEmpty()) return
        val set = readAnnouncementIds().toMutableSet()
        if (!set.add(id)) return
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        sp.edit().putString(KEY_ANNOUNCEMENT_READ, arr.toString()).apply()
    }

    fun readChapters(albumId: String): Set<String> {
        val raw = sp.getString(KEY_READ_CHAPTERS_PREFIX + albumId, "") ?: ""
        if (raw.isEmpty()) return emptySet()
        return try {
            val arr = JSONArray(raw)
            val out = HashSet<String>()
            for (i in 0 until arr.length()) out.add(arr.optString(i))
            out
        } catch (e: Exception) {
            emptySet()
        }
    }

    fun addReadChapter(albumId: String, chapterId: String) {
        val set = readChapters(albumId).toMutableSet()
        if (!set.add(chapterId)) return
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        sp.edit().putString(KEY_READ_CHAPTERS_PREFIX + albumId, arr.toString()).apply()
    }

    fun saveReadProgress(progress: ReadProgress) {
        val index = progressIndex().toMutableList()
        index.remove(progress.albumId)
        index.add(0, progress.albumId)
        while (index.size > MAX_RECENT) {
            val dropped = index.removeAt(index.size - 1)
            sp.edit().remove(KEY_PROGRESS_PREFIX + dropped).apply()
        }
        val idxArr = JSONArray()
        index.forEach { idxArr.put(it) }
        sp.edit()
            .putString(KEY_PROGRESS_PREFIX + progress.albumId, progress.toJson().toString())
            .putString(KEY_PROGRESS_INDEX, idxArr.toString())
            .apply()
    }

    fun readProgress(albumId: String): ReadProgress? {
        val raw = sp.getString(KEY_PROGRESS_PREFIX + albumId, "") ?: ""
        if (raw.isEmpty()) return null
        return try {
            ReadProgress.fromJson(JSONObject(raw))
        } catch (e: Exception) {
            null
        }
    }

    fun recentReads(): List<ReadProgress> {
        val out = ArrayList<ReadProgress>()
        for (id in progressIndex()) {
            val item = readProgress(id)
            if (item != null) out.add(item)
        }
        return out.sortedByDescending { it.updatedAt }
    }

    fun clearRecentReads() {
        val editor = sp.edit()
        for (id in progressIndex()) editor.remove(KEY_PROGRESS_PREFIX + id)
        editor.remove(KEY_PROGRESS_INDEX).apply()
    }

    private fun progressIndex(): List<String> {
        val raw = sp.getString(KEY_PROGRESS_INDEX, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) out.add(arr.optString(i))
            out
        } catch (e: Exception) {
            emptyList()
        }
    }
}
