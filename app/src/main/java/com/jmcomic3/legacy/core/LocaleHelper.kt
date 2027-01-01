package com.jmcomic3.legacy.core

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

/**
 * 语言状态：默认跟随系统语言（繁中→繁体，简中→简体，其他语种→简体），
 * 用户在设置里手动选择后以手动选择为准。全应用统一通过资源本地化切换，无需重启。
 */
object LocaleHelper {
    const val SIMPLIFIED = "zh-CN"
    const val TRADITIONAL = "zh-TW"

    /** 仅在用户未手动选择时使用；非简/繁中一律回退简中。 */
    fun detectFromSystem(context: Context): String {
        val locale = configurationLocale(context.resources.configuration)
        if (locale.language.equals("zh", ignoreCase = true)) {
            val country = locale.country.uppercase(Locale.US)
            val script = if (Build.VERSION.SDK_INT >= 21) locale.script else ""
            if (country == "TW" || country == "HK" || country == "MO" ||
                script.equals("Hant", ignoreCase = true) ||
                locale.toString().contains("Hant", ignoreCase = true)
            ) {
                return TRADITIONAL
            }
            return SIMPLIFIED
        }
        return SIMPLIFIED
    }

    fun current(context: Context): String {
        Prefs.init(context)
        val saved = Prefs.language
        return if (saved == SIMPLIFIED || saved == TRADITIONAL) saved else detectFromSystem(context)
    }

    fun isTraditional(context: Context): Boolean = current(context) == TRADITIONAL

    fun targetLocale(context: Context): Locale =
        if (isTraditional(context)) Locale("zh", "TW") else Locale("zh", "CN")

    fun wrap(context: Context): Context {
        val locale = targetLocale(context)
        val config = context.resources.configuration
        val actual = configurationLocale(config)
        if (actual.language == locale.language && actual.country == locale.country) return context
        val updated = Configuration(config)
        updated.setLocale(locale)
        return context.createConfigurationContext(updated)
    }

    /** 回退栈中的 Activity 恢复时若语言已变化，重建以刷新整页文案。 */
    fun needsRecreate(context: Context): Boolean {
        val expected = targetLocale(context)
        val actual = configurationLocale(context.resources.configuration)
        return actual.language != expected.language || actual.country != expected.country
    }

    private fun configurationLocale(config: Configuration): Locale =
        if (Build.VERSION.SDK_INT >= 24) config.locales[0] else config.locale
}
