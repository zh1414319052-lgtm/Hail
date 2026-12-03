package com.aistra.hail.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigBackupManagerTest {

    @Test
    fun roundTripPreservesAppsTagsAndSafePreferencesWhileExcludingPrivilegedKeys() {
        val tags = listOf("默认" to 0, "办公" to 101)
        val apps = listOf(
            AppInfo("com.example.one", pinned = true, whitelisted = false, tagIdList = mutableListOf(0, 101)),
            AppInfo("com.example.two", pinned = false, whitelisted = true, tagIdList = mutableListOf(101))
        )
        val prefs = mapOf(
            HailData.WORKING_MODE to HailData.MODE_SU_DISABLE,
            HailData.BIOMETRIC_LOGIN to true,
            HailData.AUTO_FREEZE_AFTER_LOCK to true,
            HailData.APP_THEME to HailData.THEME_DARK,
            HailData.GRAYSCALE_ICON to false,
            HailData.HOME_FONT_SIZE to 15f,
            HailData.AUTO_FREEZE_DELAY to 10f
        )

        val json = ConfigBackupManager.exportToJson(tags, apps, prefs, exportedAt = 1796285000000L)
        val parsed = ConfigBackupManager.parseFromJson(json, defaultTagName = "Default")

        assertEquals(1, parsed.schemaVersion)
        assertEquals(2, parsed.tags.size)
        assertEquals(2, parsed.apps.size)
        assertTrue(parsed.apps[0].pinned)
        assertEquals(listOf(0, 101), parsed.apps[0].tagIdList)
        assertTrue(parsed.apps[1].whitelisted)

        assertEquals(HailData.THEME_DARK, parsed.preferences[HailData.APP_THEME])
        assertEquals(false, parsed.preferences[HailData.GRAYSCALE_ICON])
        assertEquals(15f, parsed.preferences[HailData.HOME_FONT_SIZE])
        assertFalse(HailData.WORKING_MODE in parsed.preferences)
        assertFalse(HailData.BIOMETRIC_LOGIN in parsed.preferences)
        assertFalse(HailData.AUTO_FREEZE_AFTER_LOCK in parsed.preferences)
    }

    @Test
    fun restoreSanitizesMissingDefaultTagDuplicatePackagesAndOutOfRangeValues() {
        val raw = """
            {
              "schemaVersion": 1,
              "tags": [{"id": 77, "tag": "Work"}],
              "apps": [
                {"package": "com.example.a", "tags": [999]},
                {"package": "com.example.a", "tags": [77]},
                {"package": "   ", "tags": [77]}
              ],
              "preferences": {
                "home_font_size_f": 99.0,
                "auto_freeze_delay_f": -5.0
              }
            }
        """.trimIndent()

        val parsed = ConfigBackupManager.parseFromJson(raw, defaultTagName = "Default")
        assertEquals(0, parsed.tags.first().id)
        assertEquals("Default", parsed.tags.first().name)
        assertEquals(1, parsed.apps.size)
        assertEquals(listOf(0), parsed.apps.first().tagIdList)
        assertEquals(16f, parsed.preferences[HailData.HOME_FONT_SIZE])
        assertEquals(0f, parsed.preferences[HailData.AUTO_FREEZE_DELAY])
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectUnsupportedSchemaVersion() {
        ConfigBackupManager.parseFromJson("""{"schemaVersion": 99, "apps": []}""", "Default")
    }
}
