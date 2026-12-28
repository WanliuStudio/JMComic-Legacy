package com.jmcomic3.legacy.core

import android.content.Context
import com.jmcomic3.legacy.compat.ImageLoader
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.model.ReadProgress
import com.jmcomic3.legacy.model.ServerEntry
import com.jmcomic3.legacy.model.SettingData
import com.jmcomic3.legacy.model.User
import com.jmcomic3.legacy.model.str
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * In-memory view of everything that has to survive across activities: the
 * selected API line, the decrypted site setting and the logged in member.
 */
object Session {
    @Volatile
    var host: String = ""
        private set

    val servers = CopyOnWriteArrayList<ServerEntry>()

    @Volatile
    var setting: SettingData? = null
        private set

    @Volatile
    var user: User? = null
        private set

    @Volatile
    var jwt: String? = null
        private set

    private var appContext: Context? = null

    val isLoggedIn: Boolean
        get() = !jwt.isNullOrBlank()

    val imgHost: String
        get() = setting?.imgHost ?: ""

    val mainWebHost: String
        get() = setting?.mainWebHost ?: ""

    val shuntKey: String
        get() = Prefs.shuntKey

    fun init(context: Context) {
        appContext = context.applicationContext
        host = Prefs.host
        loadServers(Prefs.serversJson)
        jwt = Prefs.jwt.takeIf { it.isNotEmpty() }
        user = parseUser(Prefs.userJson)
        setting = parseSetting(Prefs.settingJson)
        syncImageLoader()
    }

    fun updateHost(newHost: String) {
        val normalized = normalizeHost(newHost)
        if (normalized == host) {
            syncImageLoader()
            return
        }
        host = normalized
        Prefs.host = normalized
        syncImageLoader()
    }

    fun updateServers(list: List<ServerEntry>) {
        val dedup = LinkedHashMap<String, ServerEntry>()
        for (entry in list) {
            val key = normalizeHost(entry.host)
            if (key.isNotEmpty() && !dedup.containsKey(key)) {
                dedup[key] = ServerEntry(key, entry.label)
            }
        }
        servers.clear()
        servers.addAll(dedup.values)
        val arr = JSONArray()
        for (entry in servers) {
            val o = JSONObject()
            o.put("host", entry.host)
            if (!entry.label.isNullOrEmpty()) o.put("label", entry.label)
            arr.put(o)
        }
        Prefs.serversJson = arr.toString()
    }

    fun updateSetting(data: SettingData) {
        setting = data
        Prefs.settingJson = data.rawJson
        syncImageLoader()
    }

    fun setAuth(token: String?, member: User?) {
        jwt = token?.takeIf { it.isNotEmpty() }
        user = member
        Prefs.jwt = jwt ?: ""
        Prefs.userJson = member?.toJson()?.toString() ?: ""
    }

    fun clearAuth() {
        jwt = null
        user = null
        Prefs.jwt = ""
        Prefs.userJson = ""
    }

    fun candidates(): List<String> {
        val out = ArrayList<String>()
        if (host.isNotEmpty()) out.add(host)
        for (entry in servers) {
            val url = normalizeHost(entry.host)
            if (url.isNotEmpty() && !out.contains(url)) out.add(url)
        }
        return out
    }

    fun coverUrl(comic: Comic): String = coverUrl(comic.id, comic.image, comic.updateAt)

    fun coverUrl(id: String, image: String, updateAt: Long): String {
        val base = imgHost.trimEnd('/')
        return when {
            image.startsWith("http://") || image.startsWith("https://") -> image
            image.startsWith("/") -> base + image
            image.isNotEmpty() -> "$base/$image"
            base.isNotEmpty() -> "$base/media/albums/${id}_3x4.jpg?v=$updateAt"
            else -> ""
        }
    }

    fun avatarUrl(photo: String?): String {
        if (photo.isNullOrEmpty()) return ""
        if (photo.startsWith("http://") || photo.startsWith("https://")) return photo
        val base = imgHost.trimEnd('/')
        if (base.isEmpty()) return ""
        return if (photo.startsWith("/")) base + photo else "$base/media/users/$photo"
    }

    fun shareUrl(albumId: String): String {
        val web = mainWebHost.ifEmpty { "18comic.vip" }
        return "https://$web/album/$albumId"
    }

    fun saveProgress(progress: ReadProgress) {
        Prefs.saveReadProgress(progress)
        Prefs.addReadChapter(progress.albumId, progress.chapterId)
    }

    fun normalizeHost(raw: String): String {
        var value = raw.trim()
        if (value.isEmpty()) return ""
        if (!value.startsWith("http://") && !value.startsWith("https://")) {
            value = "https://$value"
        }
        while (value.endsWith("/")) value = value.dropLast(1)
        return value
    }

    private fun syncImageLoader() {
        val loader = ImageLoader.peek() ?: appContext?.let { ImageLoader.get(it) }
        loader?.setEndpoints(host, imgHost)
    }

    private fun loadServers(raw: String) {
        servers.clear()
        if (raw.isEmpty()) return
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val h = o.str("host")
                if (h.isNotEmpty()) servers.add(ServerEntry(h, o.str("label").ifEmpty { null }))
            }
        } catch (e: Exception) {
            servers.clear()
        }
    }

    private fun parseSetting(raw: String): SettingData? {
        if (raw.isEmpty()) return null
        return try {
            val obj = JSONObject(raw)
            SettingData.parse(obj, raw)
        } catch (e: Exception) {
            null
        }
    }

    private fun parseUser(raw: String): User? {
        if (raw.isEmpty()) return null
        return try {
            val obj = JSONObject(raw)
            if (obj.str("username").isEmpty()) null else User.from(obj, raw)
        } catch (e: Exception) {
            null
        }
    }
}
