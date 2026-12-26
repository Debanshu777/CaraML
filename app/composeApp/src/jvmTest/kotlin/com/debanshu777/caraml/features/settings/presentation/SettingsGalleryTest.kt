@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.settings.presentation

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRow
import com.debanshu777.caraml.core.download.OnboardingInstallStatus
import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.download.OnboardingSetupSnapshot
import com.debanshu777.caraml.core.drawer.LocalNavigationMenuAction
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeMode
import com.debanshu777.caraml.core.theme.ThemePreferences
import com.debanshu777.caraml.features.modelhub.presentation.search.saveModelHubEvidence
import kotlin.test.Test

class SettingsGalleryTest {
    @Test
    fun setupKeepsItsActionAvailableThroughoutInstallation() = runComposeUiTest {
        var status by mutableStateOf(OnboardingInstallStatus.NOT_INSTALLED)
        setContent {
            ReviewWindow {
                val snapshot = OnboardingSetupSnapshot(
                    shouldShowWelcome = true, setupDeferred = false,
                    requested = if (status == OnboardingInstallStatus.DOWNLOADING) setOf(OnboardingCapability.CHAT) else emptySet(),
                    canInstall = true, actionError = null,
                    rows = OnboardingModelCatalog.entries.map { entry ->
                        val chat = entry.capability == OnboardingCapability.CHAT
                        OnboardingInstallRow(
                            entry.capability, entry.displayName, entry.description, entry.downloadBytes,
                            if (chat) status else OnboardingInstallStatus.NOT_INSTALLED,
                            if (chat && status == OnboardingInstallStatus.DOWNLOADING) entry.downloadBytes / 3 else 0L,
                            entry.downloadBytes,
                        )
                    },
                )
                OnboardingSetupLayout(snapshot, null, {}, {}, {}, { _, _ -> })
            }
        }
        onNodeWithTag("onboarding-install").assertIsDisplayed()
        onNodeWithText("Speak to draft a message.").assertExists()
        onNodeWithText("Listen to replies.").assertExists()
        saveModelHubEvidence("setup-welcome.png")
        onNodeWithTag("onboarding-row-dictation").performScrollTo().performClick().assertIsOn()
        onNodeWithTag("onboarding-row-dictation").performClick().assertIsOff()
        runOnIdle { status = OnboardingInstallStatus.DOWNLOADING }
        onNodeWithTag("onboarding-overall-progress").assertIsDisplayed()
        onNodeWithTag("onboarding-continue-later").assertIsDisplayed()
        saveModelHubEvidence("setup-installing.png")
        runOnIdle { status = OnboardingInstallStatus.READY }
        onNodeWithTag("onboarding-ready").assertIsDisplayed()
        saveModelHubEvidence("setup-ready.png")
    }

    @Test
    fun preferencesRemainReachableWithSetupAndPalette() = runComposeUiTest {
        val fixture = SettingsFixture()
        setContent { ReviewWindow(menu = {}) { fixture.Screen(setupReady = true) } }
        onNodeWithTag("settings-onboarding-setup").assertIsDisplayed()
        saveModelHubEvidence("settings.png")
        onNodeWithContentDescription("Jump to section").performClick()
        onNodeWithTag("settings-jump-Runtime").performClick()
        onNodeWithText("Runtime").assertIsDisplayed()
        onNodeWithContentDescription("Jump to section").performClick()
        onNodeWithTag("settings-jump-General").performClick()
        onNodeWithTag("settings-onboarding-setup").assertIsDisplayed()
        onNodeWithText("A little color").performClick()
        onNodeWithText("Seed color").performScrollTo().assertIsDisplayed()
        alignBelowHeader("A little color")
        saveModelHubEvidence("settings-color.png")
        onNodeWithText("A little color").performClick()
        onNodeWithContentDescription("GPU acceleration (Vulkan)").performScrollTo().assertIsDisplayed()
        saveModelHubEvidence("settings-runtime.png")
        onNodeWithContentDescription("Jump to section").performClick()
        onNodeWithTag("settings-jump-Privacy").performClick()
        onNodeWithText("Privacy & inference").assertIsDisplayed()
        onNodeWithText("Reset data").assertIsDisplayed()
        saveModelHubEvidence("settings-privacy.png")
        alignBelowHeader("Generation")
        saveModelHubEvidence("settings-generation.png")
        alignBelowHeader("Recommendations")
        saveModelHubEvidence("settings-profile.png")
    }

    private fun ComposeUiTest.alignBelowHeader(label: String) {
        val title = onNodeWithText(label)
        val delta = title.fetchSemanticsNode().positionInRoot.y - 104f
        onNodeWithTag("settings-scroll").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, delta) }
        title.assertIsDisplayed()
    }
}

@Composable
private fun ReviewWindow(menu: (() -> Unit)? = null, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDensity provides Density(1f), LocalNavigationMenuAction provides menu) {
        CaraMLTheme(ThemePreferences(themeMode = ThemeMode.LIGHT, reduceMotion = true)) {
            Box(Modifier.requiredSize(390.dp, 740.dp).testTag("visual-root")) { content() }
        }
    }
}
