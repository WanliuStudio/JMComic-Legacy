package com.jmcomic3.legacy.model

import com.jmcomic3.legacy.App
import com.jmcomic3.legacy.R
import org.json.JSONArray
import org.json.JSONObject

data class ServerEntry(val host: String, val label: String? = null)

data class Shunt(val title: String, val key: String)

data class SettingData(
    val imgHost: String,
    val mainWebHost: String,
    val isCn: Boolean,
    val version: String,
    val shunts: List<Shunt>,
    val rawJson: String
) {
    companion object {
        fun parse(obj: JSONObject, rawJson: String): SettingData {
            val shunts = ArrayList<Shunt>()
            val arr = obj.optJSONArray("app_shunts")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val title = item.str("title")
                    val key = item.str("key")
                    if (key.isNotEmpty()) {
                        shunts.add(
                            Shunt(
                                title.ifEmpty {
                                    App.instance.getString(R.string.settings_shunt_default, key.toIntOrNull() ?: 0)
                                },
                                key
                            )
                        )
                    }
                }
            }
            if (shunts.isEmpty()) {
                for (i in 1..4) {
                    shunts.add(Shunt(App.instance.getString(R.string.settings_shunt_default, i), i.toString()))
                }
            }
            return SettingData(
                imgHost = obj.str("img_host").trimEnd('/'),
                mainWebHost = obj.str("main_web_host"),
                isCn = obj.int("is_cn") == 1,
                version = obj.str("jm3_version").ifEmpty { obj.str("version") },
                shunts = shunts,
                rawJson = rawJson
            )
        }
    }
}

data class Comic(
    val id: String,
    val name: String,
    val author: String,
    val description: String? = null,
    val image: String = "",
    val category: String? = null,
    val categorySub: String? = null,
    val liked: Boolean = false,
    val favorite: Boolean = false,
    val updateAt: Long = 0L
) {
    companion object {
        fun from(o: JSONObject): Comic {
            val categoryObj = o.objOrNull("category")
            val subObj = o.objOrNull("category_sub")
            return Comic(
                id = o.str("id"),
                name = o.str("name"),
                author = o.strList("author").joinToString(" / "),
                description = o.strOrNull("description"),
                image = o.str("image"),
                category = categoryObj?.strOrNull("title"),
                categorySub = subObj?.strOrNull("title"),
                liked = o.flag("liked"),
                favorite = o.flag("is_favorite") || o.flag("favorite"),
                updateAt = o.num("update_at")
            )
        }
    }
}

data class SeriesItem(val id: String, val name: String, val sort: Int) {
    companion object {
        fun from(o: JSONObject): SeriesItem =
            SeriesItem(id = o.str("id"), name = o.str("name"), sort = o.int("sort"))
    }
}

data class AlbumDetail(
    val id: String,
    val name: String,
    val author: List<String>,
    val description: String,
    val tags: List<String>,
    val actors: List<String>,
    val works: List<String>,
    val series: List<SeriesItem>,
    val seriesId: String,
    val related: List<Comic>,
    val likes: Long,
    val commentTotal: Int,
    val totalViews: Long,
    val addTime: Long,
    val liked: Boolean,
    val favorite: Boolean,
    val purchased: Boolean,
    val price: String,
    val totalPhotos: Int
) {
    companion object {
        fun from(o: JSONObject): AlbumDetail {
            val seriesArr = o.optJSONArray("series")
            val series = ArrayList<SeriesItem>()
            if (seriesArr != null) {
                for (i in 0 until seriesArr.length()) {
                    val item = seriesArr.optJSONObject(i) ?: continue
                    series.add(SeriesItem.from(item))
                }
            }
            series.sortBy { it.sort }
            val related = ArrayList<Comic>()
            val relatedArr = o.optJSONArray("related_list")
            if (relatedArr != null) {
                for (i in 0 until relatedArr.length()) {
                    val item = relatedArr.optJSONObject(i) ?: continue
                    related.add(Comic.from(item))
                }
            }
            return AlbumDetail(
                id = o.str("id"),
                name = o.str("name"),
                author = o.strList("author"),
                description = o.str("description"),
                tags = o.strList("tags"),
                actors = o.strList("actors"),
                works = o.strList("works"),
                series = series,
                seriesId = o.str("series_id"),
                related = related,
                likes = o.num("likes"),
                commentTotal = o.int("comment_total"),
                totalViews = o.num("total_views"),
                addTime = o.num("addtime"),
                liked = o.flag("liked"),
                favorite = o.flag("is_favorite"),
                purchased = o.flag("purchased"),
                price = o.str("price"),
                totalPhotos = o.int("total_photos")
            )
        }
    }
}

data class ChapterImage(val page: Int, val url: String)

data class ChapterData(
    val id: String,
    val name: String,
    val scrambleId: Int,
    val totalPage: Int,
    val images: List<ChapterImage>,
    val seriesId: String,
    val liked: Boolean,
    val favorite: Boolean
) {
    companion object {
        fun from(o: JSONObject): ChapterData {
            val images = ArrayList<ChapterImage>()
            val arr = o.optJSONArray("images")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val url = item.str("image")
                    if (url.isNotEmpty()) {
                        images.add(ChapterImage(item.int("page"), url))
                    }
                }
            }
            return ChapterData(
                id = o.str("id"),
                name = o.str("name"),
                scrambleId = o.int("scramble_id"),
                totalPage = o.int("total_page").let { if (it > 0) it else images.size },
                images = images,
                seriesId = o.str("series_id"),
                liked = o.flag("liked"),
                favorite = o.flag("is_favorite")
            )
        }
    }
}

data class PromoteGroup(
    val id: String,
    val title: String,
    val type: String,
    val filterVal: String,
    val content: List<Comic>
) {
    companion object {
        fun from(o: JSONObject): PromoteGroup {
            val content = ArrayList<Comic>()
            val arr = o.optJSONArray("content")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    content.add(Comic.from(item))
                }
            }
            return PromoteGroup(
                id = o.str("id"),
                title = o.str("title"),
                type = o.str("type"),
                filterVal = o.str("filter_val"),
                content = content
            )
        }
    }
}

data class WeekIssue(val id: String, val time: String)

data class WeekType(val id: String, val title: String)

data class WeekData(val issues: List<WeekIssue>, val types: List<WeekType>) {
    companion object {
        fun from(o: JSONObject): WeekData {
            val issues = ArrayList<WeekIssue>()
            val catArr = o.optJSONArray("categories")
            if (catArr != null) {
                for (i in 0 until catArr.length()) {
                    val item = catArr.optJSONObject(i) ?: continue
                    issues.add(WeekIssue(item.str("id"), item.str("time")))
                }
            }
            val types = ArrayList<WeekType>()
            val typeArr = o.optJSONArray("type")
            if (typeArr != null) {
                for (i in 0 until typeArr.length()) {
                    val item = typeArr.optJSONObject(i) ?: continue
                    types.add(WeekType(item.str("id"), item.str("title")))
                }
            }
            return WeekData(issues, types)
        }
    }
}

data class SubCategory(val cid: String, val name: String, val slug: String)

data class Category(val id: String, val name: String, val slug: String, val subs: List<SubCategory>) {
    companion object {
        fun from(o: JSONObject): Category {
            val subs = ArrayList<SubCategory>()
            val arr = o.optJSONArray("sub_categories")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    subs.add(SubCategory(item.str("CID"), item.str("name"), item.str("slug")))
                }
            }
            return Category(o.str("id"), o.str("name"), o.str("slug"), subs)
        }
    }
}

data class TagBlock(val title: String, val tags: List<String>)

data class CategoryData(val categories: List<Category>, val blocks: List<TagBlock>) {
    companion object {
        fun from(o: JSONObject): CategoryData {
            val categories = ArrayList<Category>()
            val arr = o.optJSONArray("categories")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    categories.add(Category.from(item))
                }
            }
            val blocks = ArrayList<TagBlock>()
            val blockArr = o.optJSONArray("blocks")
            if (blockArr != null) {
                for (i in 0 until blockArr.length()) {
                    val item = blockArr.optJSONObject(i) ?: continue
                    blocks.add(TagBlock(item.str("title"), item.strList("content")))
                }
            }
            return CategoryData(categories, blocks)
        }
    }
}

data class PageResult<T>(val list: List<T>, val total: Int)

data class SearchResult(
    val query: String,
    val total: Int,
    val content: List<Comic>,
    val redirectAid: String?
)

data class CommentItem(
    val cid: String,
    val uid: String,
    val username: String,
    val nickname: String,
    val contentHtml: String,
    val addTime: String,
    val likes: Int,
    val photo: String,
    val levelName: String,
    val aid: String
) {
    companion object {
        fun from(o: JSONObject): CommentItem {
            val exp = o.objOrNull("expinfo")
            return CommentItem(
                cid = o.str("CID"),
                uid = o.str("UID"),
                username = o.str("username"),
                nickname = o.str("nickname"),
                contentHtml = o.str("content"),
                addTime = o.str("addtime"),
                likes = o.int("likes"),
                photo = o.str("photo"),
                levelName = exp?.str("level_name") ?: "",
                aid = o.str("AID")
            )
        }
    }
}

data class User(
    val uid: String,
    val username: String,
    val email: String,
    val photo: String,
    val levelName: String,
    val level: Int,
    val exp: Long,
    val expPercent: Int,
    val coin: Long,
    val favorites: Int,
    val favoritesMax: Int,
    val charge: String,
    val avatarToken: String,
    val jwtToken: String,
    val rawJson: String
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("uid", uid)
        o.put("username", username)
        o.put("email", email)
        o.put("photo", photo)
        o.put("level_name", levelName)
        o.put("level", level)
        o.put("exp", exp)
        o.put("expPercent", expPercent)
        o.put("coin", coin)
        o.put("album_favorites", favorites)
        o.put("album_favorites_max", favoritesMax)
        o.put("charge", charge)
        o.put("s", avatarToken)
        o.put("jwttoken", jwtToken)
        return o
    }

    companion object {
        fun from(o: JSONObject, rawJson: String = o.toString()): User = User(
            uid = o.str("uid"),
            username = o.str("username"),
            email = o.str("email"),
            photo = o.str("photo"),
            levelName = o.str("level_name"),
            level = o.int("level"),
            exp = o.num("exp"),
            expPercent = o.int("expPercent"),
            coin = o.num("coin"),
            favorites = o.int("album_favorites"),
            favoritesMax = o.int("album_favorites_max"),
            charge = o.str("charge"),
            avatarToken = o.str("s"),
            jwtToken = o.str("jwttoken"),
            rawJson = rawJson
        )
    }
}

data class FavoriteFolder(val fid: String, val name: String)

data class FavoritePage(
    val list: List<Comic>,
    val folders: List<FavoriteFolder>,
    val total: Int,
    val count: Int
)

data class DownloadInfo(
    val status: String,
    val msg: String,
    val title: String,
    val fileSize: String,
    val imgUrl: String,
    val downloadUrl: String
)

data class LikeResult(val code: Int, val msg: String, val status: String)

data class FavoriteToggle(val status: String, val type: String, val msg: String)

data class ActionResult(val msg: String, val status: String)

data class ReadProgress(
    val albumId: String,
    val albumName: String,
    val coverUrl: String,
    val chapterId: String,
    val chapterName: String,
    val page: Int,
    val total: Int,
    val updatedAt: Long
) {
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("albumId", albumId)
        o.put("albumName", albumName)
        o.put("coverUrl", coverUrl)
        o.put("chapterId", chapterId)
        o.put("chapterName", chapterName)
        o.put("page", page)
        o.put("total", total)
        o.put("updatedAt", updatedAt)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): ReadProgress? {
            val albumId = o.str("albumId")
            if (albumId.isEmpty()) return null
            return ReadProgress(
                albumId = albumId,
                albumName = o.str("albumName"),
                coverUrl = o.str("coverUrl"),
                chapterId = o.str("chapterId").ifEmpty { albumId },
                chapterName = o.str("chapterName"),
                page = o.int("page").coerceAtLeast(1),
                total = o.int("total").coerceAtLeast(1),
                updatedAt = o.num("updatedAt")
            )
        }
    }
}

data class AgeGateLink(
    val text: String,
    val link: String,
    val color: String
)

data class AgeGateData(
    val topImageUrl: String,
    val links: List<AgeGateLink>
)

fun parseComicList(array: JSONArray?): List<Comic> {
    if (array == null) return emptyList()
    val out = ArrayList<Comic>(array.length())
    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i) ?: continue
        out.add(Comic.from(item))
    }
    return out
}
