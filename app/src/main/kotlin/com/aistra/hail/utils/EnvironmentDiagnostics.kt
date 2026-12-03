package com.aistra.hail.utils

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import com.aistra.hail.HailApp.Companion.app
import com.aistra.hail.R
import com.aistra.hail.app.HailData
import com.rosan.dhizuku.api.Dhizuku
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

data class DiagnosticItem(
    val labelRes: Int,
    val detailRes: Int,
    val ready: Boolean
)

data class DiagnosticReport(
    val items: List<DiagnosticItem>,
    val recommendedMode: String
)

object EnvironmentDiagnostics {
    fun pickRecommendedMode(
        ownerReady: Boolean,
        dhizukuReady: Boolean,
        rootReady: Boolean,
        shizukuRootReady: Boolean,
        shizukuAdbReady: Boolean
    ): String = when {
        ownerReady -> HailData.MODE_OWNER_HIDE
        dhizukuReady -> HailData.MODE_DHIZUKU_HIDE
        rootReady -> HailData.MODE_SU_DISABLE
        shizukuRootReady -> HailData.MODE_SHIZUKU_DISABLE
        shizukuAdbReady -> HailData.MODE_SHIZUKU_DISABLE
        else -> HailData.MODE_DEFAULT
    }

    suspend fun run(context: Context): DiagnosticReport = withContext(Dispatchers.IO) {
        val rootReady = runCatching { HShell.checkSU }.getOrDefault(false)

        var shizukuRootReady = false
        var shizukuAdbReady = false
        val shizukuDetailRes: Int
        val shizukuReady: Boolean
        val shizukuResult = runCatching {
            if (!Shizuku.pingBinder()) {
                Triple(false, R.string.env_shizuku_missing, false)
            } else if (Shizuku.isPreV11() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Triple(false, R.string.env_shizuku_unauth, false)
            } else if (HShizuku.isRoot) {
                shizukuRootReady = true
                Triple(true, R.string.env_shizuku_root, true)
            } else {
                shizukuAdbReady = true
                Triple(true, R.string.env_shizuku_adb, false)
            }
        }.getOrDefault(Triple(false, R.string.env_shizuku_missing, false))
        shizukuReady = shizukuResult.first
        shizukuDetailRes = shizukuResult.second

        val dhizukuReady = runCatching {
            Dhizuku.init(app)
            Dhizuku.isPermissionGranted()
        }.getOrDefault(false)

        val ownerReady = runCatching { HPolicy.isDeviceOwnerActive }.getOrDefault(false)
        val usageReady = runCatching { HSystem.checkOpUsageStats(context) }.getOrDefault(false)
        val notifReady = runCatching {
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        }.getOrDefault(false)

        val items = listOf(
            DiagnosticItem(
                labelRes = R.string.env_root_label,
                detailRes = if (rootReady) R.string.env_root_ok else R.string.env_root_fail,
                ready = rootReady
            ),
            DiagnosticItem(
                labelRes = R.string.env_shizuku_label,
                detailRes = shizukuDetailRes,
                ready = shizukuReady
            ),
            DiagnosticItem(
                labelRes = R.string.env_dhizuku_label,
                detailRes = if (dhizukuReady) R.string.env_dhizuku_ok else R.string.env_dhizuku_fail,
                ready = dhizukuReady
            ),
            DiagnosticItem(
                labelRes = R.string.env_owner_label,
                detailRes = if (ownerReady) R.string.env_owner_ok else R.string.env_owner_fail,
                ready = ownerReady
            ),
            DiagnosticItem(
                labelRes = R.string.env_usage_label,
                detailRes = if (usageReady) R.string.env_usage_ok else R.string.env_usage_fail,
                ready = usageReady
            ),
            DiagnosticItem(
                labelRes = R.string.env_notif_label,
                detailRes = if (notifReady) R.string.env_notif_ok else R.string.env_notif_fail,
                ready = notifReady
            )
        )

        DiagnosticReport(
            items = items,
            recommendedMode = pickRecommendedMode(
                ownerReady = ownerReady,
                dhizukuReady = dhizukuReady,
                rootReady = rootReady,
                shizukuRootReady = shizukuRootReady,
                shizukuAdbReady = shizukuAdbReady
            )
        )
    }
}
