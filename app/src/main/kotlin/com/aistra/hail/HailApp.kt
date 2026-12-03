package com.aistra.hail

import android.app.Application
import android.app.UiModeManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import com.aistra.hail.app.AppManager
import com.aistra.hail.app.HailData
import com.aistra.hail.app.WorkingModePolicy
import com.aistra.hail.services.AutoFreezeService
import com.aistra.hail.utils.AppLocaleHelper
import com.aistra.hail.utils.HDhizuku
import com.aistra.hail.utils.HLog
import com.aistra.hail.utils.HTarget
import com.aistra.hail.widget.FreezeWidgetProvider

class HailApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLocaleHelper.wrapContext(base))
    }

    override fun onCreate() {
        super.onCreate()
        app = this
        AppLocaleHelper.applyToContextResources(this)
        // DirtyDataUpdater.update(app)
        if (!HTarget.S) setAppTheme(HailData.appTheme)
        if (HailData.workingMode.startsWith(HailData.DHIZUKU)) HDhizuku.init()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLocaleHelper.applyToContextResources(this)
        FreezeWidgetProvider.requestUpdateAll(this)
    }

    fun localizedContext(): Context = AppLocaleHelper.wrapContext(this)

    fun setAutoFreezeService(autoFreezeAfterLock: Boolean = HailData.autoFreezeAfterLock, context: Context = app): Boolean {
        val start = WorkingModePolicy.shouldRunAutoFreezeService(
            autoFreezeAfterLock = autoFreezeAfterLock,
            workingMode = HailData.workingMode,
            checkedList = HailData.checkedList,
            selfPackageName = packageName,
            isInstalled = { it.applicationInfo != null },
            isFrozen = { AppManager.isAppFrozen(it) }
        )
        val intent = Intent(app, AutoFreezeService::class.java)
        return if (start) {
            setAutoFreezeServiceEnabled(true)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrElse { e ->
                HLog.e(e)
                false
            }
        } else {
            runCatching { stopService(intent) }.onFailure { HLog.e(it) }
            setAutoFreezeServiceEnabled(false)
            true
        }
    }

    fun setAutoFreezeServiceEnabled(enabled: Boolean) {
        runCatching {
            packageManager.setComponentEnabledSetting(
                ComponentName(app, AutoFreezeService::class.java),
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }.onFailure { HLog.e(it) }
    }

    fun setAppTheme(theme: String) {
        if (HTarget.S) getSystemService<UiModeManager>()!!.setApplicationNightMode(
            when (theme) {
                HailData.THEME_LIGHT -> UiModeManager.MODE_NIGHT_NO
                HailData.THEME_DARK -> UiModeManager.MODE_NIGHT_YES
                else -> UiModeManager.MODE_NIGHT_AUTO
            }
        )
        else AppCompatDelegate.setDefaultNightMode(
            when (theme) {
                HailData.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                HailData.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
    }

    companion object {
        lateinit var app: HailApp private set
    }
}
