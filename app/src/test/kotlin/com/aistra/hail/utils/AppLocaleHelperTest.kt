package com.aistra.hail.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class AppLocaleHelperTest {

    @Test
    fun primaryChineseVariantsAllMapToSimplifiedChinese() {
        val chineseTags = listOf(
            "zh",
            "zh-CN",
            "zh_CN",
            "zh-SG",
            "zh-Hans",
            "zh-Hans-CN",
            "zh-Hant",
            "zh-Hant-TW",
            "zh-Hant-HK",
            "zh-TW",
            "zh-HK",
            "zh-MO",
            "ZH-TW"
        )
        chineseTags.forEach { tag ->
            assertEquals(
                "Expected zh-CN for $tag",
                AppLocaleHelper.TAG_ZH_CN,
                AppLocaleHelper.resolveTargetLanguageTag(tag)
            )
        }
    }

    @Test
    fun primaryEnglishAndNonChineseLanguagesMapToEnglish() {
        val englishFallbackTags = listOf(
            "en",
            "en-US",
            "en-GB",
            "en_AU",
            "ja",
            "ja-JP",
            "ko-KR",
            "fr-FR",
            "de-DE",
            "es-ES",
            "yue-Hant-HK",
            "",
            "   ",
            null
        )
        englishFallbackTags.forEach { tag ->
            assertEquals(
                "Expected en for $tag",
                AppLocaleHelper.TAG_EN,
                AppLocaleHelper.resolveTargetLanguageTag(tag)
            )
        }
    }

    @Test
    fun secondaryChineseInPreferredListNeverOverridesNonChinesePrimary() {
        assertEquals(
            Locale.ENGLISH,
            AppLocaleHelper.resolveTargetLocaleFromTags(listOf("en-US", "zh-CN"))
        )
        assertEquals(
            Locale.ENGLISH,
            AppLocaleHelper.resolveTargetLocaleFromTags(listOf("ja-JP", "zh-TW", "zh-CN"))
        )
        assertEquals(
            Locale.ENGLISH,
            AppLocaleHelper.resolveTargetLocaleFromList(listOf(Locale.US, Locale.SIMPLIFIED_CHINESE))
        )
        assertEquals(
            Locale.ENGLISH,
            AppLocaleHelper.resolveTargetLocaleFromList(listOf(Locale.JAPAN, Locale.TRADITIONAL_CHINESE))
        )
    }

    @Test
    fun primaryChineseWithSecondaryEnglishMapsToSimplifiedChinese() {
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            AppLocaleHelper.resolveTargetLocaleFromTags(listOf("zh-TW", "en-US"))
        )
        assertEquals(
            Locale.SIMPLIFIED_CHINESE,
            AppLocaleHelper.resolveTargetLocaleFromList(listOf(Locale.TRADITIONAL_CHINESE, Locale.US))
        )
    }

    @Test
    fun emptyLocaleListFallsBackToEnglish() {
        assertEquals(Locale.ENGLISH, AppLocaleHelper.resolveTargetLocaleFromTags(emptyList()))
        assertEquals(Locale.ENGLISH, AppLocaleHelper.resolveTargetLocaleFromList(emptyList()))
    }
}
