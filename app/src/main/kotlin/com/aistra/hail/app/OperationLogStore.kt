package com.aistra.hail.app

import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.utils.HFiles
import org.json.JSONArray
import org.json.JSONObject

data class OperationLogEntry(
    val timestampMs: Long,
    val action: String,
    val source: String,
    val summary: String,
    val success: Boolean
)

/**
 * Pure local rolling log of the most recent 50 freeze/unfreeze/whitelist operations.
 */
object OperationLogStore {
    const val MAX_ENTRIES = 50

    const val ACTION_FREEZE = "freeze"
    const val ACTION_UNFREEZE = "unfreeze"
    const val ACTION_TEMP_UNFREEZE = "temp_unfreeze"
    const val ACTION_WHITELIST_ADD = "whitelist_add"
    const val ACTION_WHITELIST_REMOVE = "whitelist_remove"

    const val SOURCE_MANUAL = "manual"
    const val SOURCE_AUTO_LOCK = "auto_lock"
    const val SOURCE_DEFERRED = "deferred"
    const val SOURCE_API = "api"
    const val SOURCE_WIDGET = "widget"
    const val SOURCE_MODE_SWITCH = "mode_switch"

    private val lock = Any()
    private val dir get() = "${app.filesDir.path}/v1"
    private val logPath get() = "$dir/operation_logs.json"

    fun serialize(entries: List<OperationLogEntry>): String = JSONArray().apply {
        entries.take(MAX_ENTRIES).forEach { e ->
            put(
                JSONObject()
                    .put("ts", e.timestampMs)
                    .put("action", e.action)
                    .put("source", e.source)
                    .put("summary", e.summary)
                    .put("success", e.success)
            )
        }
    }.toString()

    fun deserialize(jsonText: String?): List<OperationLogEntry> {
        if (jsonText.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(jsonText)
            val result = mutableListOf<OperationLogEntry>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                result.add(
                    OperationLogEntry(
                        timestampMs = obj.optLong("ts", 0L),
                        action = obj.optString("action", ACTION_FREEZE),
                        source = obj.optString("source", SOURCE_MANUAL),
                        summary = obj.optString("summary", ""),
                        success = obj.optBoolean("success", true)
                    )
                )
            }
            result.take(MAX_ENTRIES)
        }.getOrDefault(emptyList())
    }

    fun appendToList(
        existing: List<OperationLogEntry>,
        entry: OperationLogEntry,
        maxEntries: Int = MAX_ENTRIES
    ): List<OperationLogEntry> = buildList {
        add(entry)
        addAll(existing)
    }.take(maxEntries)

    fun readAll(): List<OperationLogEntry> = synchronized(lock) {
        deserialize(HFiles.read(logPath))
    }

    fun record(
        action: String,
        source: String,
        summary: String,
        success: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ) = synchronized(lock) {
        runCatching {
            val current = deserialize(HFiles.read(logPath))
            val updated = appendToList(
                current,
                OperationLogEntry(
                    timestampMs = timestampMs,
                    action = action,
                    source = source,
                    summary = summary,
                    success = success
                )
            )
            if (!HFiles.exists(dir)) HFiles.createDirectories(dir)
            HFiles.write(logPath, serialize(updated))
        }
    }

    fun clear() = synchronized(lock) {
        runCatching {
            if (!HFiles.exists(dir)) HFiles.createDirectories(dir)
            HFiles.write(logPath, "[]")
        }
    }
}
