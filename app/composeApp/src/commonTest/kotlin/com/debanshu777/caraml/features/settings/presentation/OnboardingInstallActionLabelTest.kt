package com.debanshu777.caraml.features.settings.presentation

import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRow
import com.debanshu777.caraml.core.download.OnboardingInstallStatus
import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.download.OnboardingSetupSnapshot
import com.debanshu777.caraml.core.download.selectedCapabilities
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertFalse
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

    @Test
    fun onlyExplicitSpeechChoicesIncreaseTheChatDownload() {
        val rows = OnboardingModelCatalog.entries.map {
            row(it.capability, OnboardingInstallStatus.NOT_INSTALLED).copy(sizeBytes = it.downloadBytes)
        }
        fun bytes(vararg ids: String) =
            rows.filter { it.capability in selectedCapabilities(ids.toSet()) }.remainingDownloadBytes()
        assertEquals(219_312_832L, bytes())
        assertEquals(219_312_832L, bytes("unknown"))
        assertEquals(322_922_735L, bytes("dictation"))
        assertEquals(256_839_295L, bytes("read-aloud"))
        assertEquals(360_449_198L, bytes("dictation", "read-aloud"))
    }

    @Test
    fun optionalModelsDoNotBlockChatOrCountInstalledBytesAgain() {
        val rows = listOf(
            row(OnboardingCapability.CHAT, OnboardingInstallStatus.READY),
            row(OnboardingCapability.DICTATION, OnboardingInstallStatus.NOT_INSTALLED),
            row(OnboardingCapability.READ_ALOUD, OnboardingInstallStatus.FAILED).copy(bytesReceived = 40),
        )
        val snapshot = OnboardingSetupSnapshot(false, false, emptySet(), true, null, rows)
        assertTrue(snapshot.chatReady)
        assertFalse(snapshot.shouldResumeSetup)
        assertTrue(snapshot.copy(requested = setOf(OnboardingCapability.DICTATION)).shouldResumeSetup)
        assertFalse(snapshot.isReady(OnboardingCapability.DICTATION))
        assertFalse(snapshot.isReady(OnboardingCapability.READ_ALOUD))
        assertNull(onboardingInstallActionLabel(rows.filter { it.capability in selectedCapabilities(emptySet()) }))
        assertEquals(160L, rows.remainingDownloadBytes())
        assertEquals(100L, rows.filter { it.capability != OnboardingCapability.READ_ALOUD }.remainingDownloadBytes())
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
