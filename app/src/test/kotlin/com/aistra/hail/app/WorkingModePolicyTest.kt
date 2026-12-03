package com.aistra.hail.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkingModePolicyTest {

    @Test
    fun modeSwitchRiskyAcrossIncompatibleMechanisms() {
        assertTrue(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_DHIZUKU_HIDE, HailData.MODE_DHIZUKU_SUSPEND))
        assertTrue(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_SU_DISABLE, HailData.MODE_SU_HIDE))
        assertTrue(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_SHIZUKU_SUSPEND, HailData.MODE_DEFAULT))
        assertTrue(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_OWNER_HIDE, HailData.MODE_SU_HIDE))
    }

    @Test
    fun modeSwitchSafeFromIdleStopOrSameMechanism() {
        assertFalse(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_DEFAULT, HailData.MODE_SU_DISABLE))
        assertFalse(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_SU_STOP, HailData.MODE_SU_DISABLE))
        assertFalse(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_SHIZUKU_STOP, HailData.MODE_SHIZUKU_SUSPEND))
        assertFalse(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_SU_DISABLE, HailData.MODE_SHIZUKU_DISABLE))
        assertFalse(WorkingModePolicy.isModeSwitchRisky(HailData.MODE_SU_DISABLE, HailData.MODE_SU_DISABLE))
    }

    @Test
    fun filterActionableAppsExcludesUninstalledSelfAndAlreadyMatchingState() {
        val apps = listOf(
            AppInfo("com.aistra.hail.debug"),
            AppInfo("com.example.uninstalled"),
            AppInfo("com.example.whitelisted", whitelisted = true),
            AppInfo("com.example.already_frozen"),
            AppInfo("com.example.ready")
        )
        val installedSet = setOf(
            "com.aistra.hail.debug",
            "com.example.whitelisted",
            "com.example.already_frozen",
            "com.example.ready"
        )
        val frozenSet = setOf("com.example.already_frozen")

        val toFreeze = WorkingModePolicy.filterActionableApps(
            list = apps,
            frozen = true,
            skipWhitelisted = true,
            selfPackageName = "com.aistra.hail.debug",
            isInstalled = { it.packageName in installedSet },
            isFrozen = { it in frozenSet }
        )
        assertEquals(listOf("com.example.ready"), toFreeze.map { it.packageName })
    }

    @Test
    fun stopModesKeepAutoFreezeServiceAliveEvenWhenAllAppsStopped() {
        val apps = listOf(AppInfo("com.example.app1"))
        assertTrue(
            WorkingModePolicy.shouldRunAutoFreezeService(
                autoFreezeAfterLock = true,
                workingMode = HailData.MODE_SHIZUKU_STOP,
                checkedList = apps,
                selfPackageName = "com.aistra.hail.debug",
                isInstalled = { true },
                isFrozen = { true }
            )
        )
        assertFalse(
            WorkingModePolicy.shouldRunAutoFreezeService(
                autoFreezeAfterLock = true,
                workingMode = HailData.MODE_SHIZUKU_DISABLE,
                checkedList = apps,
                selfPackageName = "com.aistra.hail.debug",
                isInstalled = { true },
                isFrozen = { true }
            )
        )
        assertFalse(
            WorkingModePolicy.shouldRunAutoFreezeService(
                autoFreezeAfterLock = false,
                workingMode = HailData.MODE_SU_STOP,
                checkedList = apps,
                selfPackageName = "com.aistra.hail.debug",
                isInstalled = { true },
                isFrozen = { false }
            )
        )
    }
}
