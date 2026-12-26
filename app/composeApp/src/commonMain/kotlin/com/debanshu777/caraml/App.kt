package com.debanshu777.caraml

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.savedstate.serialization.SavedStateConfiguration
import com.debanshu777.caraml.core.domain.ModelReadinessReconciler
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.download.OnboardingInstallRepository
import com.debanshu777.caraml.core.download.OnboardingRuntimeSupport
import com.debanshu777.caraml.core.drawer.AppDrawerShell
import com.debanshu777.caraml.core.navigation.AppScreen
import com.debanshu777.caraml.core.navigation.NavigationHost
import com.debanshu777.caraml.core.performance.LocalAppStartupReporter
import com.debanshu777.caraml.core.platform.AppLogger
import com.debanshu777.caraml.core.recommendation.LoadSessionCoordinator
import com.debanshu777.caraml.core.theme.CaraMLTheme
import com.debanshu777.caraml.core.theme.ThemeViewModel
import com.debanshu777.caraml.features.chat.presentation.ChatViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.serializer
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private val config =
    SavedStateConfiguration {
        serializersModule =
            SerializersModule {
                polymorphic(NavKey::class) {
                    subclass(AppScreen.Home::class, serializer<AppScreen.Home>())
                    subclass(AppScreen.Search::class, serializer<AppScreen.Search>())
                    subclass(AppScreen.ChatHistory::class, serializer<AppScreen.ChatHistory>())
                    subclass(AppScreen.KnowledgeGraph::class, serializer<AppScreen.KnowledgeGraph>())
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
    val onboarding = if (onboardingRuntimeSupport.isSupported(OnboardingCapability.CHAT)) {
        koinInject<OnboardingInstallRepository>()
    } else null
    val backStack = rememberNavBackStack(config, AppScreen.Home)
    var recoveryComplete by remember { mutableStateOf(false) }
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
    // Only the first snapshot decides the launch destination. Progress belongs to setup.
    LaunchedEffect(backStack, onboarding) {
        val welcome = onboarding?.snapshot?.first { it != null }
        if (welcome?.shouldShowWelcome == true && backStack.singleOrNull() == AppScreen.Home) {
            backStack[0] = AppScreen.OnboardingSetup
        }
        initialRouteResolved = true
    }
    val themePreferences by themeViewModel.preferences.collectAsStateWithLifecycle()
    val preferencesInitialized by themeViewModel.preferencesInitialized.collectAsStateWithLifecycle()
    val chat = if (recoveryComplete && preferencesInitialized && initialRouteResolved) {
        val reconciler = koinInject<ModelReadinessReconciler>()
        LaunchedEffect(reconciler) {
            try {
                reconciler.reconcile()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AppLogger.e("ModelReadiness", "Could not refresh installed model status")
            }
        }
        koinViewModel<ChatViewModel>()
    } else null
    if (chat != null) {
        LifecycleStartEffect(chat) {
            chat.onAppForegrounded()
            onStopOrDispose { chat.onAppBackgrounded() }
        }
    }
    val startupReady = chat?.inventoryInitialized?.collectAsStateWithLifecycle()?.value == true
    val reportStartup = LocalAppStartupReporter.current
    SideEffect { reportStartup(startupReady) }
    CaraMLTheme(
        preferences = themePreferences,
        onEffectiveDarkThemeChanged = onEffectiveDarkThemeChanged,
    ) {
        // Each page owns its keyboard inset. Resizing the shell here also makes a
        // portrait editor look like a short landscape window during keyboard entry.
        Box(
            modifier = Modifier.fillMaxSize()
                .then(if (startupReady) Modifier.testTag("caraml-app-ready") else Modifier)
        ) {
            if (chat != null) {
                AppDrawerShell(backStack = backStack, chatViewModel = chat) {
                    NavigationHost(
                        modifier = Modifier.fillMaxSize(),
                        backStack = backStack,
                        chatViewModel = chat,
                        onboarding = onboarding,
                    )
                }
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).testTag("startup-preparing"),
                )
            }
        }
    }
}
