package com.aistra.hail.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.inputmethod.InputMethodManager
import androidx.core.content.getSystemService

enum class CriticalPackageKind {
    NONE,
    SELF,
    CORE,
    LAUNCHER,
    IME,
    INSTALLER
}

/**
 * Identifies high-risk system/core packages (SystemUI, Settings, active launchers,
 * active input methods, package installers, and Hail itself) so Hail can warn before
 * adding them to the freeze list and help prevent bootloops or unusable devices.
 */
object CriticalPackageGuard {
    private val CORE_EXACT = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.providers.settings",
        "com.android.providers.telephony",
        "com.android.server.telecom",
        "com.android.keychain",
        "com.android.shell",
        "com.android.webview",
        "com.google.android.webview",
        "com.android.nfc",
        "com.android.bluetooth"
    )

    private val INSTALLER_EXACT = setOf(
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.miui.packageinstaller",
        "com.oplus.appdetail",
        "com.vivo.appinstaller",
        "com.huawei.appmarket"
    )

    private val LAUNCHER_EXACT = setOf(
        "com.android.launcher",
        "com.android.launcher2",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.miui.home",
        "com.huawei.android.launcher",
        "com.oppo.launcher",
        "com.bbk.launcher2",
        "com.sec.android.app.launcher",
        "com.oneplus.launcher",
        "com.netease.mumu.launcher"
    )

    private val IME_PREFIXES = listOf(
        "com.android.inputmethod.",
        "com.google.android.inputmethod.",
        "com.sohu.inputmethod.",
        "com.baidu.input",
        "com.iflytek.inputmethod",
        "com.tencent.wetype",
        "org.fcitx."
    )

    fun classify(
        packageName: String,
        selfPackageName: String,
        defaultLauncherPackage: String? = null,
        enabledImePackages: Set<String> = emptySet()
    ): CriticalPackageKind {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return CriticalPackageKind.NONE
        if (pkg == selfPackageName) return CriticalPackageKind.SELF
        if (pkg in CORE_EXACT) return CriticalPackageKind.CORE
        if (pkg in INSTALLER_EXACT) return CriticalPackageKind.INSTALLER
        if (pkg == defaultLauncherPackage || pkg in LAUNCHER_EXACT) return CriticalPackageKind.LAUNCHER
        if (pkg in enabledImePackages || IME_PREFIXES.any { pkg.startsWith(it) }) return CriticalPackageKind.IME
        return CriticalPackageKind.NONE
    }

    fun classifyOnDevice(context: Context, packageName: String): CriticalPackageKind {
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val defaultLauncher = runCatching {
            context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName
        }.getOrNull()
        val enabledImes = runCatching {
            context.getSystemService<InputMethodManager>()?.enabledInputMethodList
                ?.map { it.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        return classify(
            packageName = packageName,
            selfPackageName = context.packageName,
            defaultLauncherPackage = defaultLauncher,
            enabledImePackages = enabledImes
        )
    }
}
