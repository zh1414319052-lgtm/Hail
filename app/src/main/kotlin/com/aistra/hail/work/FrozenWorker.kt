package com.aistra.hail.work

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.HailData
import com.aistra.hail.app.OperationLogStore
import com.aistra.hail.utils.HPackages
import com.aistra.hail.widget.FreezeWidgetProvider

class FrozenWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        inputData.getString(HailData.KEY_PACKAGE)?.let { pkg ->
            val frozen = inputData.getBoolean(HailData.KEY_FROZEN, true)
            val ok = AppManager.setAppFrozen(pkg, frozen)
            val label = HPackages.getApplicationInfoOrNull(pkg)?.loadLabel(app.packageManager)?.toString() ?: pkg
            OperationLogStore.record(
                action = if (frozen) OperationLogStore.ACTION_FREEZE else OperationLogStore.ACTION_UNFREEZE,
                source = OperationLogStore.SOURCE_DEFERRED,
                summary = label,
                success = ok
            )
            app.setAutoFreezeService()
            FreezeWidgetProvider.requestUpdateAll(app)
            return if (ok) Result.success() else Result.failure()
        }
        return Result.failure()
    }
}
