@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.settings.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRow
import com.debanshu777.caraml.core.download.OnboardingInstallStatus
import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.download.OnboardingSetupSnapshot
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.core.ui.components.AuroraBackdrop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OnboardingSetupUiTest {
    @Test
    fun optionalRowsChangeDownloadAndNeverBlockVerifiedChat() = runComposeUiTest {
        val initial = OnboardingSetupSnapshot(
            shouldShowWelcome = true,
            setupDeferred = false,
            requested = emptySet(),
            canInstall = true,
            actionError = null,
            rows = OnboardingModelCatalog.entries.map { entry ->
                OnboardingInstallRow(
                    entry.capability, entry.displayName, entry.description, entry.downloadBytes,
                    OnboardingInstallStatus.NOT_INSTALLED, 0L, entry.downloadBytes,
                )
            },
        )
        var snapshot by mutableStateOf(initial)
        var requested = emptyList<OnboardingCapability>()
        var chatStarted = false
        setContent {
            CaraMLTheme(ThemePreferences(reduceMotion = true)) {
                AuroraBackdrop {
                    OnboardingSetupLayout(
                        snapshot, actionError = null,
                        onInstall = { rows -> requested = rows.map { it.capability } },
                        onDefer = {}, onStartChat = { chatStarted = true }, onRetry = { _, _ -> },
                    )
                }
            }
        }
        val total = onNodeWithTag("onboarding-total-size", useUnmergedTree = true)
        val dictation = onNodeWithTag("onboarding-row-dictation")
        val voice = onNodeWithTag("onboarding-row-read-aloud")
        total.assertTextEquals("209.2 MiB download")
        onNodeWithTag("onboarding-install").performClick()
        assertEquals(listOf(OnboardingCapability.CHAT), requested)
        dictation.assertIsOff().performClick()
        total.assertTextEquals("308 MiB download")
        voice.assertIsOff().performClick()
        total.assertTextEquals("343.8 MiB download")
        dictation.assertIsOn().performClick()
        total.assertTextEquals("244.9 MiB download")
        onNodeWithTag("onboarding-install").performClick()
        assertEquals(listOf(OnboardingCapability.CHAT, OnboardingCapability.READ_ALOUD), requested)
        snapshot = initial.copy(
            requested = OnboardingCapability.entries.toSet(),
            rows = initial.rows.map { row ->
                if (row.capability == OnboardingCapability.CHAT) row.copy(status = OnboardingInstallStatus.CANCELLED)
                else row
            },
        )
        dictation.assertIsOn().assertIsNotEnabled()
        voice.assertIsOn().assertIsNotEnabled()
        total.assertTextEquals("343.8 MiB download")
        snapshot = initial.copy(
            requested = requested.toSet(),
            rows = initial.rows.map { row ->
                when (row.capability) {
                    OnboardingCapability.CHAT -> row.copy(status = OnboardingInstallStatus.READY)
                    OnboardingCapability.READ_ALOUD -> row.copy(status = OnboardingInstallStatus.DOWNLOADING)
                    else -> row
                }
            },
        )
        onNodeWithTag("onboarding-ready").performClick()
        assertTrue(chatStarted)
    }
}
