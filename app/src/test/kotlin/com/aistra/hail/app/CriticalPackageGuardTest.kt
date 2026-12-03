package com.aistra.hail.app

import org.junit.Assert.assertEquals
import org.junit.Test

class CriticalPackageGuardTest {

    @Test
    fun classifiesCriticalPackagesAccurately() {
        assertEquals(
            CriticalPackageKind.SELF,
            CriticalPackageGuard.classify("com.aistra.hail.debug", "com.aistra.hail.debug")
        )
        assertEquals(
            CriticalPackageKind.CORE,
            CriticalPackageGuard.classify("com.android.systemui", "com.aistra.hail.debug")
        )
        assertEquals(
            CriticalPackageKind.CORE,
            CriticalPackageGuard.classify("com.android.settings", "com.aistra.hail.debug")
        )
        assertEquals(
            CriticalPackageKind.INSTALLER,
            CriticalPackageGuard.classify("com.google.android.packageinstaller", "com.aistra.hail.debug")
        )
        assertEquals(
            CriticalPackageKind.LAUNCHER,
            CriticalPackageGuard.classify(
                "com.custom.home",
                "com.aistra.hail.debug",
                defaultLauncherPackage = "com.custom.home"
            )
        )
        assertEquals(
            CriticalPackageKind.IME,
            CriticalPackageGuard.classify(
                "com.custom.keyboard",
                "com.aistra.hail.debug",
                enabledImePackages = setOf("com.custom.keyboard")
            )
        )
        assertEquals(
            CriticalPackageKind.IME,
            CriticalPackageGuard.classify("org.fcitx.fcitx5.android.haoke", "com.aistra.hail.debug")
        )
    }

    @Test
    fun allowsOrdinaryUserAppsWithoutWarning() {
        assertEquals(
            CriticalPackageKind.NONE,
            CriticalPackageGuard.classify("org.haoke.pixelartist", "com.aistra.hail.debug")
        )
        assertEquals(
            CriticalPackageKind.NONE,
            CriticalPackageGuard.classify("com.example.shop", "com.aistra.hail.debug")
        )
    }
}
