package com.aistra.hail.work

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.app.AppInfo
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.HailData
import com.aistra.hail.app.OperationLogStore
import com.aistra.hail.services.AutoFreezeService
import com.aistra.hail.utils.HSystem
import com.aistra.hail.widget.FreezeWidgetProvider

class AutoFreezeWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        if ((inputData.getBoolean(HailData.ACTION_LOCK, true)
                    && HSystem.isInteractive(applicationContext))
            || isSkipWhileCharging(applicationContext)
        ) return Result.success()
        val activeNotifications = if (HailData.skipNotifyingApp) {
            AutoFreezeService.getActiveNotificationsSafe()
        } else {
            emptyArray()
        }
        val checkedList = HailData.checkedList.filter { !isSkipApp(applicationContext, it, activeNotifications) }
        val result = AppManager.setListFrozen(true, *checkedList.toTypedArray())
        return if (result == null) {
            OperationLogStore.record(
                action = OperationLogStore.ACTION_FREEZE,
                source = OperationLogStore.SOURCE_AUTO_LOCK,
                summary = "${checkedList.size}",
                success = false
            )
            Result.failure()
        } else {
            if (checkedList.isNotEmpty()) {
                OperationLogStore.record(
                    action = OperationLogStore.ACTION_FREEZE,
                    source = OperationLogStore.SOURCE_AUTO_LOCK,
                    summary = result,
                    success = true
                )
            }
            app.setAutoFreezeService()
            FreezeWidgetProvider.requestUpdateAll(app)
            Result.success()
        }
    }

    private fun isSkipWhileCharging(context: Context): Boolean =
        HailData.skipWhileCharging && HSystem.isCharging(context)

    private fun isSkipApp(
        context: Context,
        appInfo: AppInfo,
        activeNotifications: Array<android.service.notification.StatusBarNotification>
    ): Boolean =
        appInfo.applicationInfo == null ||
            AppManager.isAppFrozen(appInfo.packageName) ||
            (HailData.skipForegroundApp && HSystem.isForegroundApp(context, appInfo.packageName)) ||
            (HailData.skipNotifyingApp && activeNotifications.any { it.packageName == appInfo.packageName }) ||
            appInfo.whitelisted
}
