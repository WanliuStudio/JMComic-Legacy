package com.jmcomic3.legacy.model

import org.json.JSONArray
import org.json.JSONObject

internal fun JSONObject.str(key: String): String {
    if (!has(key) || isNull(key)) return ""
    val value = opt(key)
    return when (value) {
        null, JSONObject.NULL -> ""
        is String -> value
        else -> value.toString()
    }
}

internal fun JSONObject.strOrNull(key: String): String? = str(key).takeIf { it.isNotEmpty() }

internal fun JSONObject.num(key: String): Long {
    if (!has(key) || isNull(key)) return 0L
    val value = opt(key)
    return when (value) {
        is Number -> value.toLong()
        is String -> value.trim().toLongOrNull() ?: value.trim().toDoubleOrNull()?.toLong() ?: 0L
        else -> 0L
    }
}

internal fun JSONObject.int(key: String): Int = num(key).toInt()

internal fun JSONObject.flag(key: String): Boolean {
    if (!has(key) || isNull(key)) return false
    val value = opt(key)
    return when (value) {
        is Boolean -> value
        is Number -> value.toInt() != 0
        is String -> value == "1" || value.equals("true", ignoreCase = true)
        else -> false
    }
}

internal fun JSONObject.strList(key: String): List<String> {
    if (!has(key) || isNull(key)) return emptyList()
    val value = opt(key)
    return when (value) {
        is JSONArray -> {
            val out = ArrayList<String>(value.length())
            for (i in 0 until value.length()) {
                val item = value.opt(i)
                if (item != null && item != JSONObject.NULL) {
                    val text = item.toString().trim()
                    if (text.isNotEmpty()) out.add(text)
                }
            }
            out
        }
        is String -> if (value.isBlank()) emptyList() else value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        else -> emptyList()
    }
}

internal fun JSONObject.objOrNull(key: String): JSONObject? {
    if (!has(key) || isNull(key)) return null
    return optJSONObject(key)
}

internal fun JSONArray.objects(): List<JSONObject> {
    val out = ArrayList<JSONObject>(length())
    for (i in 0 until length()) {
        val item = optJSONObject(i)
        if (item != null) out.add(item)
    }
    return out
}

internal fun JSONArray.strings(): List<String> {
    val out = ArrayList<String>(length())
    for (i in 0 until length()) {
        val item = opt(i)
        if (item != null && item != JSONObject.NULL) out.add(item.toString())
    }
    return out
}

/** Parses a decrypted JSON payload that may be an object, an array or null. */
internal fun parseJsonValue(text: String): Any? {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return null
    return try {
        org.json.JSONTokener(trimmed).nextValue()
    } catch (e: Exception) {
        null
    }
}
