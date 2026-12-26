package com.debanshu777.caraml.features.modelhub.presentation.search

import com.debanshu777.caraml.core.platform.PowerPolicyState
import com.debanshu777.caraml.core.platform.ResourceSnapshot
import com.debanshu777.caraml.core.platform.ThermalState
import com.debanshu777.caraml.features.modelhub.presentation.search.components.deviceGuidance
import kotlin.test.Test
import kotlin.test.assertTrue

class DeviceGuidanceTest {
    @Test
    fun distinguishesMissingReadingsAndPrioritizesHeatAndMemoryOverBattery() {
        assertTrue("unknown" in deviceGuidance(null))
        assertTrue("unknown" in deviceGuidance(reading(null)))
        assertTrue("low" in deviceGuidance(reading(0)))
        assertTrue("low" in deviceGuidance(reading(100, low = true, saving = true)))
        assertTrue("cool" in deviceGuidance(reading(0, low = true, hot = true, saving = true)))
        assertTrue("Power saving" in deviceGuidance(reading(100, saving = true)))
        assertTrue("Refresh" in deviceGuidance(reading(100)))
    }

    private fun reading(bytes: Long?, low: Boolean = false, hot: Boolean = false, saving: Boolean = false) =
        ResourceSnapshot(
            additionalAllocatableHostBytes = bytes,
            additionalAllocatableGpuBytes = null,
            currentProcessBytes = null,
            freeStorageBytes = null,
            osPressureReserveHostBytes = null,
            observedAppFootprintNoiseP95Bytes = null,
            platformMinimumReserveHostBytes = null,
            lowMemory = low,
            thermalState = if (hot) ThermalState.SERIOUS else ThermalState.NOMINAL,
            powerPolicyState = if (saving) PowerPolicyState.POWER_SAVER else PowerPolicyState.NORMAL,
            capturedAtEpochMs = 1L,
            evidence = emptyList(),
        )
}
