package com.aistra.hail.app

import org.json.JSONArray
import org.json.JSONObject

data class BackupAppEntry(
    val packageName: String,
    val pinned: Boolean,
    val whitelisted: Boolean,
    val tagIdList: List<Int>
)

data class BackupTagEntry(
    val name: String,
    val id: Int
)

data class BackupSnapshot(
    val schemaVersion: Int,
    val exportedAt: Long,
    val tags: List<BackupTagEntry>,
    val apps: List<BackupAppEntry>,
    val preferences: Map<String, Any>
)

/**
 * Pure local JSON serializer/deserializer for Hail configuration backup & restore (upstream #361).
 * Intentionally excludes privileged mode/biometric/auto-freeze toggles so restoring on a different
 * device never activates unavailable permissions or locks out the user.
 */
object ConfigBackupManager {
    const val CURRENT_SCHEMA_VERSION = 1

    private val SAFE_STRING_PREF_KEYS = setOf(
        "sort_by",
        HailData.APP_THEME,
        HailData.TILE_ACTION,
        HailData.DYNAMIC_SHORTCUT_ACTION
    )

    private val SAFE_BOOLEAN_PREF_KEYS = setOf(
        HailData.FILTER_USER_APPS,
        HailData.FILTER_SYSTEM_APPS,
        HailData.FILTER_FROZEN_APPS,
        HailData.FILTER_UNFROZEN_APPS,
        HailData.FILTER_UNCHECKED_ONLY,
        HailData.FORCE_STOP_BEFORE_SUSPEND,
        HailData.GRAYSCALE_ICON,
        HailData.COMPACT_ICON,
        HailData.SYNTHESIZE_ADAPTIVE_ICONS,
        HailData.FUZZY_SEARCH,
        HailData.NINE_KEY_SEARCH,
        HailData.SKIP_WHILE_CHARGING
    )

    private val SAFE_FLOAT_PREF_KEYS = setOf(
        HailData.HOME_FONT_SIZE,
        HailData.AUTO_FREEZE_DELAY
    )

    fun exportToJson(
        tags: List<Pair<String, Int>>,
        apps: List<AppInfo>,
        allPreferences: Map<String, *>,
        exportedAt: Long = System.currentTimeMillis()
    ): String {
        val root = JSONObject()
        root.put("schemaVersion", CURRENT_SCHEMA_VERSION)
        root.put("app", "Hail")
        root.put("exportedAt", exportedAt)

        val tagsArray = JSONArray()
        tags.forEach { (name, id) ->
            tagsArray.put(JSONObject().put("tag", name).put("id", id))
        }
        root.put("tags", tagsArray)

        val appsArray = JSONArray()
        apps.forEach { info ->
            appsArray.put(
                JSONObject()
                    .put("package", info.packageName)
                    .put("pinned", info.pinned)
                    .put("whitelisted", info.whitelisted)
                    .put("tags", JSONArray(info.tagIdList))
            )
        }
        root.put("apps", appsArray)

        val prefsObj = JSONObject()
        allPreferences.forEach { (key, value) ->
            when {
                key in SAFE_STRING_PREF_KEYS && value is String -> prefsObj.put(key, value)
                key in SAFE_BOOLEAN_PREF_KEYS && value is Boolean -> prefsObj.put(key, value)
                key in SAFE_FLOAT_PREF_KEYS && value is Number -> prefsObj.put(key, value.toDouble())
            }
        }
        root.put("preferences", prefsObj)
        return root.toString(2)
    }

    fun parseFromJson(jsonText: String, defaultTagName: String): BackupSnapshot {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Empty JSON")

        val root = JSONObject(trimmed)
        val schemaVersion = root.optInt("schemaVersion", 1)
        if (schemaVersion < 1 || schemaVersion > CURRENT_SCHEMA_VERSION) {
            throw IllegalArgumentException("Unsupported schemaVersion: $schemaVersion")
        }

        val appsJson = root.optJSONArray("apps")
            ?: throw IllegalArgumentException("Missing 'apps' array")
        val tagsJson = root.optJSONArray("tags") ?: JSONArray()

        val tagList = mutableListOf<BackupTagEntry>()
        val seenTagIds = mutableSetOf<Int>()
        for (i in 0 until tagsJson.length()) {
            val obj = tagsJson.optJSONObject(i) ?: continue
            val name = obj.optString("tag").trim()
            val id = obj.optInt("id", if (i == 0) 0 else name.hashCode())
            if (name.isNotEmpty() && seenTagIds.add(id)) {
                tagList.add(BackupTagEntry(name = name, id = id))
            }
        }
        if (0 !in seenTagIds) {
            tagList.add(0, BackupTagEntry(name = defaultTagName, id = 0))
            seenTagIds.add(0)
        }

        val appList = mutableListOf<BackupAppEntry>()
        val seenPackages = mutableSetOf<String>()
        for (i in 0 until appsJson.length()) {
            val obj = appsJson.optJSONObject(i) ?: continue
            val pkg = obj.optString("package").trim()
            if (pkg.isEmpty() || !seenPackages.add(pkg)) continue
            val rawTags = mutableListOf<Int>()
            val tagsArr = obj.optJSONArray("tags")
            if (tagsArr != null) {
                for (j in 0 until tagsArr.length()) {
                    val tagId = tagsArr.optInt(j, 0)
                    if (tagId in seenTagIds && tagId !in rawTags) {
                        rawTags.add(tagId)
                    }
                }
            }
            if (rawTags.isEmpty()) rawTags.add(0)
            appList.add(
                BackupAppEntry(
                    packageName = pkg,
                    pinned = obj.optBoolean("pinned", false),
                    whitelisted = obj.optBoolean("whitelisted", false),
                    tagIdList = rawTags
                )
            )
        }

        val prefsMap = mutableMapOf<String, Any>()
        val prefsObj = root.optJSONObject("preferences")
        if (prefsObj != null) {
            val keys = prefsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                when {
                    key in SAFE_STRING_PREF_KEYS -> {
                        val v = prefsObj.opt(key)
                        if (v is String) prefsMap[key] = v
                    }

                    key in SAFE_BOOLEAN_PREF_KEYS -> {
                        val v = prefsObj.opt(key)
                        if (v is Boolean) prefsMap[key] = v
                    }

                    key in SAFE_FLOAT_PREF_KEYS -> {
                        val v = prefsObj.opt(key)
                        if (v is Number) {
                            val clamped = when (key) {
                                HailData.HOME_FONT_SIZE -> v.toFloat().coerceIn(11f, 16f)
                                HailData.AUTO_FREEZE_DELAY -> v.toFloat().coerceIn(0f, 30f)
                                else -> v.toFloat()
                            }
                            prefsMap[key] = clamped
                        }
                    }
                }
            }
        }

        return BackupSnapshot(
            schemaVersion = schemaVersion,
            exportedAt = root.optLong("exportedAt", 0L),
            tags = tagList,
            apps = appList,
            preferences = prefsMap
        )
    }
}
