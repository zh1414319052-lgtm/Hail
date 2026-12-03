package com.aistra.hail.utils

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Resolves app display language strictly from the FIRST entry of the system preferred
 * language list:
 * - Primary language subtag `zh` (including zh-CN, zh-SG, zh-Hans, zh-Hant, zh-TW, zh-HK, zh-MO) -> Simplified Chinese (`zh-CN`)
 * - `en`, any other non-`zh` language, or unavailable primary locale -> English (`en`)
 *
 * Secondary fallback entries in the system locale list are intentionally ignored so
 * `[en-US, zh-CN]` and `[ja-JP, zh-TW]` always render in English.
 */
object AppLocaleHelper {
    const val TAG_ZH_CN = "zh-CN"
    const val TAG_EN = "en"

    fun resolveTargetLanguageTag(primaryLocaleTag: String?): String {
        val normalized = primaryLocaleTag?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT).orEmpty()
        if (normalized.isEmpty()) return TAG_EN
        val primarySubtag = normalized.substringBefore('-')
        return if (primarySubtag == "zh") TAG_ZH_CN else TAG_EN
    }

    fun resolveTargetLocaleFromTags(localeTags: List<String>): Locale {
        val tag = resolveTargetLanguageTag(localeTags.firstOrNull())
        return if (tag == TAG_ZH_CN) Locale.SIMPLIFIED_CHINESE else Locale.ENGLISH
    }

    fun resolveTargetLocaleFromList(locales: List<Locale>): Locale {
        val primary = locales.firstOrNull() ?: return Locale.ENGLISH
        val tag = primary.toLanguageTag().takeIf { it.isNotBlank() && it != "und" } ?: primary.language
        return if (resolveTargetLanguageTag(tag) == TAG_ZH_CN) {
            Locale.SIMPLIFIED_CHINESE
        } else {
            Locale.ENGLISH
        }
    }

    fun getSystemPrimaryLocale(): Locale {
        val sysConfig = runCatching { Resources.getSystem().configuration }.getOrNull()
        val primary: Locale? = if (sysConfig != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val list = sysConfig.locales
                if (!list.isEmpty) list[0] else null
            } else {
                @Suppress("DEPRECATION")
                sysConfig.locale
            }
        } else {
            null
        }
        return resolveTargetLocaleFromList(listOfNotNull(primary))
    }

    fun getTargetLanguageTag(): String =
        if (getSystemPrimaryLocale().language.equals("zh", ignoreCase = true)) TAG_ZH_CN else TAG_EN

    fun wrapContext(base: Context): Context {
        val target = getSystemPrimaryLocale()
        Locale.setDefault(target)
        val config = Configuration(base.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(target))
        }
        config.setLocale(target)
        return base.createConfigurationContext(config)
    }

    fun applyToContextResources(context: Context): Locale {
        val target = getSystemPrimaryLocale()
        Locale.setDefault(target)
        val config = Configuration(context.resources.configuration)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            config.setLocales(LocaleList(target))
        }
        config.setLocale(target)
        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
        return target
    }
}
