package com.debanshu777.caraml

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.savedstate.serialization.SavedStateConfiguration
import com.debanshu777.caraml.core.drawer.AppDrawerShell
import com.debanshu777.caraml.core.navigation.AppScreen
import com.debanshu777.caraml.core.navigation.NavigationHost
import com.debanshu777.caraml.core.platform.AppLogger
import com.debanshu777.caraml.core.performance.LocalAppStartupReporter
import com.debanshu777.caraml.core.performance.LocalChatInventoryReporter
import com.debanshu777.caraml.core.recommendation.LoadSessionCoordinator
import com.debanshu777.caraml.core.download.OnboardingInstallRepository
import com.debanshu777.caraml.core.download.OnboardingSetupSnapshot
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingRuntimeSupport
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeViewModel
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.serializer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val config =
    SavedStateConfiguration {
        serializersModule =
            SerializersModule {
                polymorphic(NavKey::class) {
                    subclass(AppScreen.Home::class, serializer<AppScreen.Home>())
                    subclass(AppScreen.Search::class, serializer<AppScreen.Search>())
                    subclass(AppScreen.Device::class, serializer<AppScreen.Device>())
                    subclass(AppScreen.Downloads::class, serializer<AppScreen.Downloads>())
                    subclass(AppScreen.Details::class, serializer<AppScreen.Details>())
                    subclass(AppScreen.Settings::class, serializer<AppScreen.Settings>())
                    subclass(AppScreen.OnboardingSetup::class, serializer<AppScreen.OnboardingSetup>())
                }
            }
    }

@Composable
fun App(onEffectiveDarkThemeChanged: (Boolean) -> Unit = {}) {
    val themeViewModel: ThemeViewModel = koinViewModel()
    val loadSessionCoordinator: LoadSessionCoordinator = koinInject()
    val onboardingRuntimeSupport: OnboardingRuntimeSupport = koinInject()
    val onboardingModelsSupported = remember(onboardingRuntimeSupport) {
        OnboardingCapability.entries.all(onboardingRuntimeSupport::isSupported)
    }
    val onboardingInstallRepository = if (onboardingModelsSupported) koinInject<OnboardingInstallRepository>() else null
    var recoveryComplete by remember { mutableStateOf(false) }
    var inventoryInitialized by remember { mutableStateOf(false) }
    var onboardingSnapshot by remember { mutableStateOf<OnboardingSetupSnapshot?>(null) }
    var initialRouteResolved by remember { mutableStateOf(false) }
    LaunchedEffect(loadSessionCoordinator) {
        try {
            loadSessionCoordinator.recoverAbandonedLoadAtStartup()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            AppLogger.e("LoadRecovery", "Startup recovery failed")
        }
        recoveryComplete = true
    }
    LaunchedEffect(onboardingInstallRepository, onboardingModelsSupported) {
        if (onboardingModelsSupported && onboardingInstallRepository != null) {
            onboardingInstallRepository.observe().collect { onboardingSnapshot = it }
        } else {
            initialRouteResolved = true
        }
    }
    val themePreferences by themeViewModel.preferences.collectAsState()
    val preferencesInitialized by themeViewModel.preferencesInitialized.collectAsState()
    val startupSignalsReady = recoveryComplete && preferencesInitialized &&
        (!onboardingModelsSupported || onboardingSnapshot != null)
    val startupReady = startupSignalsReady && inventoryInitialized && initialRouteResolved
    val reportStartup = LocalAppStartupReporter.current
    SideEffect { reportStartup(startupReady) }
    CaraMLTheme(
        preferences = themePreferences,
        onEffectiveDarkThemeChanged = onEffectiveDarkThemeChanged,
    ) {
        Box(
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime)
                .then(if (startupReady) Modifier.testTag("caraml-app-ready") else Modifier)
        ) {
            val backStack = rememberNavBackStack(config, AppScreen.Home)
            LaunchedEffect(startupSignalsReady, onboardingSnapshot) {
                val snapshot = onboardingSnapshot
                if (startupSignalsReady && !initialRouteResolved) {
                    if (snapshot?.shouldShowWelcome == true && backStack.size == 1 && backStack.lastOrNull() == AppScreen.Home) {
                        backStack.clear()
                        backStack.add(AppScreen.OnboardingSetup)
                    }
                    initialRouteResolved = true
                }
            }
            if (startupSignalsReady && initialRouteResolved) AppDrawerShell(backStack = backStack) {
                // Each route captures its own backdrop beneath fixed frosted chrome.
                CompositionLocalProvider(LocalChatInventoryReporter provides { inventoryInitialized = it }) {
                    NavigationHost(
                        modifier = Modifier.fillMaxSize(),
                        backStack = backStack,
                    )
                }
            }
            if (!startupSignalsReady || !initialRouteResolved) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("startup-preparing"),
                )
            }
        }
    }
}
