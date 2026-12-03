package com.aistra.hail.app

object WorkingModePolicy {
    fun freezeMechanismOf(mode: String): String = when {
        mode.endsWith(HailData.STOP) -> HailData.STOP
        mode.endsWith(HailData.DISABLE) -> HailData.DISABLE
        mode.endsWith(HailData.HIDE) -> HailData.HIDE
        mode.endsWith(HailData.SUSPEND) -> HailData.SUSPEND
        else -> HailData.MODE_DEFAULT
    }

    private fun providerPrefixOf(mode: String): String = when {
        mode.startsWith(HailData.OWNER) -> HailData.OWNER
        mode.startsWith(HailData.DHIZUKU) -> HailData.DHIZUKU
        mode.startsWith(HailData.ISLAND) -> HailData.ISLAND
        mode.startsWith(HailData.SU) -> HailData.SU
        mode.startsWith(HailData.SHIZUKU) -> HailData.SHIZUKU
        mode.startsWith(HailData.PRIVAPP) -> HailData.PRIVAPP
        else -> HailData.MODE_DEFAULT
    }

    /**
     * Returns true when switching from [fromMode] to [toMode] could leave apps frozen
     * under [fromMode] unable to be unfrozen or launched under [toMode] (upstream #423).
     */
    fun isModeSwitchRisky(fromMode: String, toMode: String): Boolean {
        if (fromMode == toMode) return false
        val fromMechanism = freezeMechanismOf(fromMode)
        if (fromMechanism == HailData.MODE_DEFAULT || fromMechanism == HailData.STOP) {
            return false
        }
        val toMechanism = freezeMechanismOf(toMode)
        if (fromMechanism != toMechanism) return true
        val fromProvider = providerPrefixOf(fromMode)
        val toProvider = providerPrefixOf(toMode)
        val isolatedProviders = setOf(HailData.OWNER, HailData.DHIZUKU, HailData.ISLAND)
        return (fromProvider in isolatedProviders || toProvider in isolatedProviders) &&
            fromProvider != toProvider
    }

    /**
     * Filters apps eligible for freeze/unfreeze operations, strictly excluding self and
     * uninstalled apps so uninstalled entries are never counted as frozen/unfrozen (upstream #436).
     */
    fun filterActionableApps(
        list: List<AppInfo>,
        frozen: Boolean,
        skipWhitelisted: Boolean = false,
        selfPackageName: String,
        isInstalled: (AppInfo) -> Boolean,
        isFrozen: (String) -> Boolean
    ): List<AppInfo> = list.filter { info ->
        info.packageName != selfPackageName &&
            isInstalled(info) &&
            !(skipWhitelisted && info.whitelisted) &&
            isFrozen(info.packageName) != frozen
    }

    /**
     * Determines whether AutoFreezeService must run.
     * In STOP modes, launching an app from the system launcher clears FLAG_STOPPED outside Hail,
     * so AutoFreezeService must remain active as long as any non-whitelisted installed app is managed
     * (upstream #452 / PR #461).
     */
    fun shouldRunAutoFreezeService(
        autoFreezeAfterLock: Boolean,
        workingMode: String,
        checkedList: List<AppInfo>,
        selfPackageName: String,
        isInstalled: (AppInfo) -> Boolean,
        isFrozen: (String) -> Boolean
    ): Boolean {
        if (!autoFreezeAfterLock) return false
        val isStopMode = workingMode.endsWith(HailData.STOP)
        return checkedList.any { info ->
            info.packageName != selfPackageName &&
                isInstalled(info) &&
                !info.whitelisted &&
                (isStopMode || !isFrozen(info.packageName))
        }
    }
}
