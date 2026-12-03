package com.aistra.hail.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.aistra.hail.BuildConfig
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.R
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.HailData
import com.aistra.hail.app.OperationLogStore
import com.aistra.hail.app.WorkingModePolicy
import com.aistra.hail.ui.main.MainActivity
import com.aistra.hail.utils.AppLocaleHelper
import com.aistra.hail.utils.HLog
import com.aistra.hail.utils.HUI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Standard 1x1 / 2x1 home-screen App Widget (upstream #266 / #275) that freezes
 * non-whitelisted apps with a single tap and shows the live frozen count.
 */
class FreezeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val localized = AppLocaleHelper.wrapContext(context)
        appWidgetIds.forEach { widgetId ->
            updateSingleWidget(localized, appWidgetManager, widgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_WIDGET_FREEZE) {
            handleFreezeClick(context)
        }
    }

    private fun handleFreezeClick(context: Context) {
        if (HailData.workingMode == HailData.MODE_DEFAULT) {
            HUI.showToast(R.string.msg_guide, true)
            runCatching {
                context.startActivity(
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure { HLog.e(it) }
            requestUpdateAll(context)
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val actionable = WorkingModePolicy.filterActionableApps(
                    list = HailData.checkedList,
                    frozen = true,
                    skipWhitelisted = true,
                    selfPackageName = BuildConfig.APPLICATION_ID,
                    isInstalled = { it.applicationInfo != null },
                    isFrozen = { AppManager.isAppFrozen(it) }
                )
                val result = AppManager.setListFrozen(true, *actionable.toTypedArray())
                if (result == null) {
                    OperationLogStore.record(
                        action = OperationLogStore.ACTION_FREEZE,
                        source = OperationLogStore.SOURCE_WIDGET,
                        summary = "${actionable.size}",
                        success = false
                    )
                    HUI.showToast(R.string.permission_denied, true)
                } else {
                    OperationLogStore.record(
                        action = OperationLogStore.ACTION_FREEZE,
                        source = OperationLogStore.SOURCE_WIDGET,
                        summary = result,
                        success = true
                    )
                    HUI.showToast(R.string.msg_freeze, result)
                    app.setAutoFreezeService()
                }
            } catch (t: Throwable) {
                HLog.e(t)
                HUI.showToast(R.string.operation_failed, "${t.javaClass.simpleName}: ${t.localizedMessage.orEmpty()}", true)
            } finally {
                requestUpdateAll(context)
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val ACTION_WIDGET_FREEZE = "${BuildConfig.APPLICATION_ID}.widget.ACTION_FREEZE_NON_WHITELISTED"

        fun requestUpdateAll(context: Context) {
            runCatching {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(ComponentName(context, FreezeWidgetProvider::class.java))
                if (ids.isEmpty()) return
                val localized = AppLocaleHelper.wrapContext(context)
                ids.forEach { id -> updateSingleWidget(localized, manager, id) }
            }.onFailure { HLog.e(it) }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_freeze)
            views.setTextViewText(R.id.widget_title, context.getString(R.string.app_name))

            val installed = HailData.checkedList.filter { it.applicationInfo != null }
            val statusText = when {
                HailData.workingMode == HailData.MODE_DEFAULT -> context.getString(R.string.widget_status_idle)
                installed.isEmpty() -> context.getString(R.string.widget_status_empty)
                else -> {
                    val frozenCount = installed.count { AppManager.isAppFrozen(it.packageName) }
                    context.getString(R.string.widget_status_count, frozenCount, installed.size)
                }
            }
            views.setTextViewText(R.id.widget_status, statusText)

            val clickIntent = Intent(context, FreezeWidgetProvider::class.java).apply {
                action = ACTION_WIDGET_FREEZE
            }
            val pendingIntent = PendingIntent.getBroadcast(
                context,
                appWidgetId,
                clickIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
