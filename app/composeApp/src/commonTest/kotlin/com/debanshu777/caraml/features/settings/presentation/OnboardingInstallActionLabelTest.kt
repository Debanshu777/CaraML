package com.debanshu777.caraml.features.settings.presentation

import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRow
import com.debanshu777.caraml.core.download.OnboardingInstallStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OnboardingInstallActionLabelTest {
    @Test
    fun activeBatchSuppressesInstallForStillMissingCapabilities() {
        assertNull(onboardingInstallActionLabel(listOf(
            row(OnboardingCapability.DICTATION, OnboardingInstallStatus.VERIFYING),
            row(OnboardingCapability.READ_ALOUD, OnboardingInstallStatus.NOT_INSTALLED),
        )))
    }

    @Test
    fun missingModelsShowInstallWhenNoBatchIsActive() {
        assertEquals("Install models", onboardingInstallActionLabel(listOf(
            row(OnboardingCapability.CHAT, OnboardingInstallStatus.NOT_INSTALLED),
            row(OnboardingCapability.DICTATION, OnboardingInstallStatus.NOT_INSTALLED),
        )))
    }

    @Test
    fun failedRowKeepsRetryActionWhileOtherRowsAreActive() {
        assertEquals("Retry setup", onboardingInstallActionLabel(listOf(
            row(OnboardingCapability.DICTATION, OnboardingInstallStatus.FAILED),
            row(OnboardingCapability.READ_ALOUD, OnboardingInstallStatus.DOWNLOADING),
        )))
    }

    private fun row(capability: OnboardingCapability, status: OnboardingInstallStatus) = OnboardingInstallRow(
        capability = capability,
        title = capability.name,
        details = capability.name,
        sizeBytes = 100L,
        status = status,
        bytesReceived = 0L,
        expectedBytes = 100L,
    )
}
