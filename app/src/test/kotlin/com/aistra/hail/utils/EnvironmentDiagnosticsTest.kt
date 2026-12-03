package com.aistra.hail.utils

import com.aistra.hail.app.HailData
import org.junit.Assert.assertEquals
import org.junit.Test

class EnvironmentDiagnosticsTest {

    @Test
    fun picksBestAvailableRecommendedModeInPriorityOrder() {
        assertEquals(
            HailData.MODE_OWNER_HIDE,
            EnvironmentDiagnostics.pickRecommendedMode(
                ownerReady = true,
                dhizukuReady = true,
                rootReady = true,
                shizukuRootReady = true,
                shizukuAdbReady = false
            )
        )
        assertEquals(
            HailData.MODE_SU_DISABLE,
            EnvironmentDiagnostics.pickRecommendedMode(
                ownerReady = false,
                dhizukuReady = false,
                rootReady = true,
                shizukuRootReady = false,
                shizukuAdbReady = true
            )
        )
        assertEquals(
            HailData.MODE_SHIZUKU_DISABLE,
            EnvironmentDiagnostics.pickRecommendedMode(
                ownerReady = false,
                dhizukuReady = false,
                rootReady = false,
                shizukuRootReady = false,
                shizukuAdbReady = true
            )
        )
        assertEquals(
            HailData.MODE_DEFAULT,
            EnvironmentDiagnostics.pickRecommendedMode(
                ownerReady = false,
                dhizukuReady = false,
                rootReady = false,
                shizukuRootReady = false,
                shizukuAdbReady = false
            )
        )
    }
}
