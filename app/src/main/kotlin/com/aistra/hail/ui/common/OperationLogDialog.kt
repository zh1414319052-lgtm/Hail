package com.aistra.hail.ui.common

import android.app.Activity
import com.aistra.hail.R
import com.aistra.hail.app.OperationLogEntry
import com.aistra.hail.app.OperationLogStore
import com.aistra.hail.utils.AppLocaleHelper
import com.aistra.hail.utils.HUI
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.SimpleDateFormat
import java.util.Date

object OperationLogDialog {
    fun show(activity: Activity) {
        val entries = OperationLogStore.readAll()
        if (entries.isEmpty()) {
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.title_operation_log)
                .setMessage(R.string.msg_operation_log_empty)
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        val locale = AppLocaleHelper.getSystemPrimaryLocale()
        val sdf = SimpleDateFormat("MM-dd HH:mm:ss", locale)
        val lines = entries.map { formatEntry(activity, it, sdf) }.toTypedArray()
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.title_operation_log)
            .setItems(lines, null)
            .setNeutralButton(R.string.action_clear_log) { _, _ ->
                OperationLogStore.clear()
                HUI.showToast(R.string.msg_log_cleared)
            }
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun formatEntry(activity: Activity, entry: OperationLogEntry, sdf: SimpleDateFormat): String {
        val time = sdf.format(Date(entry.timestampMs))
        val actionLabel = activity.getString(
            when (entry.action) {
                OperationLogStore.ACTION_UNFREEZE -> R.string.log_action_unfreeze
                OperationLogStore.ACTION_TEMP_UNFREEZE -> R.string.log_action_temp_unfreeze
                OperationLogStore.ACTION_WHITELIST_ADD -> R.string.log_action_whitelist_add
                OperationLogStore.ACTION_WHITELIST_REMOVE -> R.string.log_action_whitelist_remove
                else -> R.string.log_action_freeze
            }
        )
        val sourceLabel = activity.getString(
            when (entry.source) {
                OperationLogStore.SOURCE_AUTO_LOCK -> R.string.log_source_auto
                OperationLogStore.SOURCE_DEFERRED -> R.string.log_source_deferred
                OperationLogStore.SOURCE_API -> R.string.log_source_api
                OperationLogStore.SOURCE_WIDGET -> R.string.log_source_widget
                OperationLogStore.SOURCE_MODE_SWITCH -> R.string.log_source_mode_switch
                else -> R.string.log_source_manual
            }
        )
        val statusLabel = activity.getString(
            if (entry.success) R.string.log_status_ok else R.string.log_status_failed
        )
        return "$time [$sourceLabel] $actionLabel · ${entry.summary} ($statusLabel)"
    }
}
