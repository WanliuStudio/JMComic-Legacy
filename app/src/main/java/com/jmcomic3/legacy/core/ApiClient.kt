package com.jmcomic3.legacy.core

import androidx.annotation.StringRes
import com.jmcomic3.legacy.App
import com.jmcomic3.legacy.R
import com.jmcomic3.legacy.compat.CryptoBox
import com.jmcomic3.legacy.compat.HttpTransport
import com.jmcomic3.legacy.model.ActionResult
import com.jmcomic3.legacy.model.AgeGateData
import com.jmcomic3.legacy.model.AgeGateLink
import com.jmcomic3.legacy.model.AlbumDetail
import com.jmcomic3.legacy.model.CategoryData
import com.jmcomic3.legacy.model.ChapterData
import com.jmcomic3.legacy.model.Comic
import com.jmcomic3.legacy.model.CommentItem
import com.jmcomic3.legacy.model.DownloadInfo
import com.jmcomic3.legacy.model.FavoriteFolder
import com.jmcomic3.legacy.model.FavoritePage
import com.jmcomic3.legacy.model.FavoriteToggle
import com.jmcomic3.legacy.model.LikeResult
import com.jmcomic3.legacy.model.PageResult
import com.jmcomic3.legacy.model.PromoteGroup
import com.jmcomic3.legacy.model.SearchResult
import com.jmcomic3.legacy.model.SettingData
import com.jmcomic3.legacy.model.User
import com.jmcomic3.legacy.model.WeekData
import com.jmcomic3.legacy.model.flag
import com.jmcomic3.legacy.model.int
import com.jmcomic3.legacy.model.num
import com.jmcomic3.legacy.model.objects
import com.jmcomic3.legacy.model.parseComicList
import com.jmcomic3.legacy.model.parseJsonValue
import com.jmcomic3.legacy.model.str
import com.jmcomic3.legacy.model.strList
import com.jmcomic3.legacy.model.strings
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Protocol client for the mobile JSON endpoints.
 *
 * <p>Every request is signed with {@code token = md5(timestamp + secret)} and
 * {@code tokenparam = timestamp,version}; response bodies are AES-256/ECB
 * encrypted with a key derived from the same timestamp. When a line fails the
 * client transparently retries the next known line and remembers the working
 * one.</p>
 */
object ApiClient {
    private const val APP_SECRET = "185Hcomic3PAPP7R"
    private const val ALT_SECRET = "18comicAPPContent"
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 9; V1938CT Build/PQ3A.190705.11211812; wv) " +
            "AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 " +
            "Chrome/91.0.4472.114 Safari/537.36"

    private val transport = HttpTransport()

    private fun text(@StringRes resId: Int, vararg args: Any): String =
        App.instance.getString(resId, *args)

    @Volatile
    var appVersion: String = "2.1.15"

    fun transport(): HttpTransport = transport

    fun buildHeaders(timestamp: Long): Map<String, String> {
        val headers = HashMap<String, String>()
        headers["User-Agent"] = USER_AGENT
        headers["Token"] = CryptoBox.md5Hex(timestamp.toString() + APP_SECRET)
        headers["Tokenparam"] = "$timestamp,$appVersion"
        val token = Session.jwt
        if (!token.isNullOrEmpty()) {
            headers["Authorization"] = "Bearer $token"
        }
        val avs = Session.user?.avatarToken
        headers["Cookie"] = "AVS=" + (if (!avs.isNullOrEmpty()) avs else "1")
        return headers
    }

    /**
     * Executes a request against the current line with automatic failover.
     */
    private fun request(
        path: String,
        query: Map<String, String>? = null,
        form: Map<String, String>? = null,
        isPost: Boolean = false
    ): ApiResult {
        val hosts = Session.candidates()
        if (hosts.isEmpty()) {
            throw ApiException(-1, text(R.string.api_no_host))
        }
        var lastError: Exception? = null
        for (base in hosts) {
            try {
                val timestamp = System.currentTimeMillis() / 1000L
                val headers = buildHeaders(timestamp)
                val url = "$base/$path"
                val result = if (isPost) {
                    transport.postForm(url, headers, form ?: emptyMap())
                } else {
                    transport.getWithQuery(url, query ?: emptyMap(), headers)
                }
                if (result.status == 401) {
                    throw ApiException(401, text(R.string.api_need_login), true)
                }
                if (result.status >= 400) {
                    throw IOException("HTTP ${result.status}")
                }
                val json = JSONObject(result.body)
                val code = json.optInt("code", -1)
                val errorMsg = json.optString("errorMsg", "").let {
                    if (it.isEmpty() || it == "null") null else it
                }
                if (code == 401) {
                    throw ApiException(401, errorMsg ?: text(R.string.api_need_login), true)
                }
                if (code != 200) {
                    throw ApiException(code, errorMsg ?: text(R.string.api_request_failed, code))
                }
                val data = decryptPayload(json.opt("data"), path, timestamp)
                if (base != Session.host) {
                    Session.updateHost(base)
                }
                return ApiResult(code, data, errorMsg)
            } catch (e: ApiException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw ApiException(-1, text(R.string.api_connect_failed))
    }

    private fun decryptPayload(raw: Any?, path: String, timestamp: Long): Any? {
        if (raw == null || raw == JSONObject.NULL) return null
        if (raw !is String) return raw
        if (raw.isEmpty()) return null
        val isAd = path.contains("ad_content_all") || path.contains("advertise_all")
        val keys = if (isAd) {
            listOf(CryptoBox.md5Hex(APP_SECRET))
        } else {
            listOf(
                CryptoBox.md5Hex(timestamp.toString() + APP_SECRET),
                CryptoBox.md5Hex(timestamp.toString() + ALT_SECRET)
            )
        }
        for (key in keys) {
            try {
                val text = CryptoBox.aesEcbDecrypt(raw, key)
                val parsed = parseJsonValue(text)
                if (parsed != null) return parsed
            } catch (e: Exception) {
                // try next key
            }
        }
        return null
    }

    // ---------------------------------------------------------------------
    // Site setting / home
    // ---------------------------------------------------------------------

    fun fetchSetting(shuntKey: String, express: String = ""): SettingData {
        val now = (System.currentTimeMillis() / 1000L).toString()
        val res = request(
            "setting",
            query = mapOf("app_img_shunt" to shuntKey, "t" to now, "express" to express),
            isPost = false
        )
        val obj = res.data as? JSONObject ?: throw ApiException(-1, text(R.string.api_setting_format))
        val data = SettingData.parse(obj, obj.toString())
        if (data.version.isNotEmpty()) appVersion = data.version
        return data
    }

    /**
     * Fetches the age confirmation cover artwork and the 3x3 exchange link
     * grid. No advertisement slots are parsed or displayed.
     */
    fun fetchAgeGate(): AgeGateData? {
        var ip = "CN"
        var lang = "CN"
        var version = ""
        try {
            val raw = Session.setting?.rawJson
            if (!raw.isNullOrEmpty()) {
                val o = JSONObject(raw)
                val country = o.optString("ipcountry")
                if (country.isNotEmpty()) ip = country
                if (o.optInt("is_cn", 1) == 0) lang = "TW"
                version = o.optString("ad_cache_version")
            }
        } catch (e: Exception) {
            // Fall back to the defaults above.
        }
        val res = request(
            "advertise_all",
            query = mapOf("lang" to lang, "ipcountry" to ip, "v" to version)
        )
        val data = res.data as? JSONObject ?: return null
        val img = data.optJSONObject("img") ?: return null

        fun resolve(url: String): String {
            if (url.isEmpty()) return ""
            if (url.startsWith("http://") || url.startsWith("https://")) return url
            val host = Session.imgHost.ifEmpty { Session.host }.trimEnd('/')
            if (host.isEmpty()) return url
            return if (url.startsWith("/")) host + url else "$host/$url"
        }

        val topAdv = img.optJSONObject("splash_top")
            ?.optJSONArray("advs")?.optJSONObject(0)
        val topImageUrl = resolve(topAdv?.str("img").orEmpty())

        val links = ArrayList<AgeGateLink>()
        val exchange = data.optJSONObject("link")?.optJSONObject("exchange_link")
        val showMax = exchange?.optInt("show_max", 9)?.takeIf { it > 0 } ?: 9
        val first = exchange?.optJSONArray("first_links")
        if (first != null) {
            for (i in 0 until first.length()) {
                val item = first.optJSONObject(i) ?: continue
                val text = item.str("text").ifEmpty { item.str("name") }
                if (text.isEmpty()) continue
                links.add(AgeGateLink(text, item.str("link"), item.str("color")))
            }
        }
        val second = exchange?.optJSONArray("second_links")
        if (second != null && links.size < showMax) {
            val pool = ArrayList<AgeGateLink>()
            for (i in 0 until second.length()) {
                val item = second.optJSONObject(i) ?: continue
                val text = item.str("text").ifEmpty { item.str("name") }
                if (text.isEmpty()) continue
                pool.add(AgeGateLink(text, item.str("link"), item.str("color")))
            }
            pool.shuffle()
            for (item in pool) {
                if (links.size >= showMax) break
                links.add(item)
            }
        }
        if (links.size > showMax) {
            while (links.size > showMax) links.removeAt(links.size - 1)
        }

        return AgeGateData(topImageUrl = topImageUrl, links = links)
    }

    fun promote(): List<PromoteGroup> {
        val res = request("promote")
        val arr = res.data as? JSONArray ?: return emptyList()
        return arr.objects().map { PromoteGroup.from(it) }
    }

    fun latest(page: Int): List<Comic> {
        val res = request("latest", query = mapOf("page" to page.toString()))
        val arr = res.data as? JSONArray ?: return emptyList()
        return parseComicList(arr)
    }

    fun promoteList(id: String, page: Int): PageResult<Comic> {
        val res = request("promote_list", query = mapOf("id" to id, "page" to page.toString()))
        return parseComicPage(res.data)
    }

    fun serialization(type: String, date: Int, page: Int): PageResult<Comic> {
        val res = request(
            "serialization",
            query = mapOf("type" to type, "date" to date.toString(), "page" to page.toString())
        )
        return parseComicPage(res.data)
    }

    fun week(): WeekData {
        val res = request("week")
        val obj = res.data as? JSONObject ?: return WeekData(emptyList(), emptyList())
        return WeekData.from(obj)
    }

    fun weekFilter(id: String, type: String): List<Comic> {
        val res = request("week/filter", query = mapOf("id" to id, "type" to type))
        return parseComicPage(res.data).list
    }

    // ---------------------------------------------------------------------
    // Search / categories
    // ---------------------------------------------------------------------

    fun search(
        query: String,
        page: Int,
        order: String,
        searchType: String = "site",
        year: String = "",
        month: String = ""
    ): SearchResult {
        val params = HashMap<String, String>()
        params["search_query"] = query
        params["page"] = page.toString()
        params["o"] = order
        params["search_type"] = searchType
        if (year.isNotEmpty()) params["y"] = year
        if (month.isNotEmpty()) params["m"] = month
        val res = request("search", query = params)
        val obj = res.data as? JSONObject ?: return SearchResult(query, 0, emptyList(), null)
        val redirect = obj.str("redirect_aid").takeIf { it.isNotEmpty() }
        return SearchResult(
            query = obj.str("search_query").ifEmpty { query },
            total = obj.int("total"),
            content = parseComicList(obj.optJSONArray("content")),
            redirectAid = redirect
        )
    }

    fun hotTags(): List<String> {
        val res = request("hot_tags")
        val arr = res.data as? JSONArray ?: return emptyList()
        return arr.strings()
    }

    fun randomRecommend(): List<Comic> {
        val res = request("random_recommend")
        val arr = res.data as? JSONArray ?: return emptyList()
        return parseComicList(arr)
    }

    fun categories(): CategoryData {
        val res = request("categories")
        val obj = res.data as? JSONObject ?: return CategoryData(emptyList(), emptyList())
        return CategoryData.from(obj)
    }

    fun categoryFilter(page: Int, order: String, category: String): PageResult<Comic> {
        val res = request(
            "categories/filter",
            query = mapOf("page" to page.toString(), "order" to "", "c" to category, "o" to order)
        )
        return parseComicPage(res.data)
    }

    // ---------------------------------------------------------------------
    // Album / reading
    // ---------------------------------------------------------------------

    fun album(id: String): AlbumDetail {
        val res = request("album", query = mapOf("id" to id))
        val obj = res.data as? JSONObject ?: throw ApiException(-1, text(R.string.api_comic_format))
        return AlbumDetail.from(obj)
    }

    fun chapterRead(id: String, shuntKey: String = ""): ChapterData {
        val query = HashMap<String, String>()
        query["id"] = id
        if (shuntKey.isNotEmpty() && shuntKey != "0") {
            query["app_img_shunt"] = shuntKey
        }
        val res = request("comic_read", query = query)
        val obj = res.data as? JSONObject ?: throw ApiException(-1, text(R.string.api_series_format))
        return ChapterData.from(obj)
    }

    fun forum(aid: String, page: Int, mode: String = "manhua"): PageResult<CommentItem> {
        val res = request(
            "forum",
            query = mapOf("mode" to mode, "aid" to aid, "page" to page.toString())
        )
        val obj = res.data as? JSONObject ?: return PageResult(emptyList(), 0)
        val list = ArrayList<CommentItem>()
        val arr = obj.optJSONArray("list")
        if (arr != null) {
            for (item in arr.objects()) list.add(CommentItem.from(item))
        }
        return PageResult(list, obj.int("total"))
    }

    fun sendComment(aid: String, comment: String, commentId: String? = null): ActionResult {
        val form = HashMap<String, String>()
        form["comment"] = comment
        form["aid"] = aid
        if (!commentId.isNullOrEmpty()) form["comment_id"] = commentId
        val res = request("comment", form = form, isPost = true)
        val obj = res.data as? JSONObject ?: return ActionResult(text(R.string.api_send_ok), "ok")
        return ActionResult(obj.str("msg").ifEmpty { text(R.string.api_send_ok) }, obj.str("status").ifEmpty { "ok" })
    }

    fun like(id: String): LikeResult {
        val res = request("like", form = mapOf("id" to id), isPost = true)
        val obj = res.data as? JSONObject ?: return LikeResult(200, text(R.string.api_like_ok), "success")
        return LikeResult(obj.int("code"), obj.str("msg"), obj.str("status"))
    }

    fun addFavorite(aid: String): FavoriteToggle {
        val res = request("favorite", form = mapOf("aid" to aid), isPost = true)
        val obj = res.data as? JSONObject ?: return FavoriteToggle("fail", "", text(R.string.api_favorite_fail))
        return FavoriteToggle(
            status = obj.str("status"),
            type = obj.str("type"),
            msg = obj.str("msg")
        )
    }

    fun editFavoriteFolder(type: String, folderId: String, folderName: String, aid: String): ActionResult {
        val form = HashMap<String, String>()
        form["type"] = type
        form["folder_id"] = folderId
        form["folder_name"] = folderName
        form["aid"] = aid
        val res = request("favorite_folder", form = form, isPost = true)
        val obj = res.data as? JSONObject ?: return ActionResult(res.errorMsg ?: "", "ok")
        return ActionResult(obj.str("msg"), obj.str("status"))
    }

    fun tagsFavoriteUpdate(type: String, tags: String): ActionResult {
        val form = HashMap<String, String>()
        form["type"] = type
        form["tags"] = tags
        val res = request("tags_favorite_update", form = form, isPost = true)
        val obj = res.data as? JSONObject ?: return ActionResult(res.errorMsg ?: "", "ok")
        return ActionResult(obj.str("msg"), obj.str("status"))
    }

    fun favorites(page: Int, folderId: String, order: String): FavoritePage {
        val res = request(
            "favorite",
            query = mapOf("page" to page.toString(), "folder_id" to folderId, "o" to order)
        )
        val obj = res.data as? JSONObject ?: return FavoritePage(emptyList(), emptyList(), 0, 0)
        val folders = ArrayList<FavoriteFolder>()
        val folderArr = obj.optJSONArray("folder_list")
        if (folderArr != null) {
            for (item in folderArr.objects()) {
                folders.add(FavoriteFolder(item.str("FID"), item.str("name")))
            }
        }
        return FavoritePage(
            list = parseComicList(obj.optJSONArray("list")),
            folders = folders,
            total = obj.int("total"),
            count = obj.int("count")
        )
    }

    fun watchList(page: Int): PageResult<Comic> {
        val res = request("watch_list", query = mapOf("page" to page.toString()))
        return parseComicPage(res.data)
    }

    fun deleteWatch(id: String): ActionResult {
        val res = request("watch_list", form = mapOf("id" to id), isPost = true)
        val obj = res.data as? JSONObject ?: return ActionResult(text(R.string.api_deleted), "ok")
        return ActionResult(obj.str("msg"), obj.str("status"))
    }

    fun downloadInfo(id: String): DownloadInfo {
        val res = request("album_download_2/$id")
        val obj = res.data as? JSONObject ?: return DownloadInfo("0", text(R.string.api_download_need_login), "", "", "", "")
        return DownloadInfo(
            status = obj.str("status"),
            msg = obj.str("msg"),
            title = obj.str("title"),
            fileSize = obj.str("fileSize"),
            imgUrl = obj.str("img_url"),
            downloadUrl = obj.str("download_url")
        )
    }

    fun unreadCount(): Int {
        return try {
            val res = request("notifications/unreadCount")
            val obj = res.data as? JSONObject ?: return 0
            obj.int("comic_follow") + obj.int("site_notice")
        } catch (e: Exception) {
            0
        }
    }

    // ---------------------------------------------------------------------
    // Account
    // ---------------------------------------------------------------------

    fun login(username: String, password: String): User {
        val res = request(
            "login",
            form = mapOf("username" to username, "password" to password),
            isPost = true
        )
        val obj = res.data as? JSONObject ?: throw ApiException(-1, text(R.string.api_login_format))
        if (obj.str("s").isEmpty()) {
            throw ApiException(-1, obj.str("msg").ifEmpty { text(R.string.api_login_fail) })
        }
        return User.from(obj, obj.toString())
    }

    fun register(
        username: String,
        password: String,
        passwordConfirm: String,
        email: String,
        gender: String
    ): ActionResult {
        val form = mapOf(
            "username" to username,
            "password" to password,
            "password_confirm" to passwordConfirm,
            "email" to email,
            "gender" to gender
        )
        val res = request("register", form = form, isPost = true)
        val obj = res.data as? JSONObject
        if (obj != null) {
            return ActionResult(obj.str("msg").ifEmpty { text(R.string.api_register_ok) }, obj.str("status").ifEmpty { "ok" })
        }
        return ActionResult(res.errorMsg ?: text(R.string.api_register_ok), "ok")
    }

    fun logout() {
        try {
            request("logout", form = emptyMap(), isPost = true)
        } catch (e: Exception) {
            // Local session is cleared regardless of the server answer.
        }
    }

    private fun parseComicPage(data: Any?): PageResult<Comic> {
        val obj = data as? JSONObject ?: return PageResult(emptyList(), 0)
        val arr = obj.optJSONArray("list") ?: obj.optJSONArray("content")
        return PageResult(parseComicList(arr), obj.int("total"))
    }
}
