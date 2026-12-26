package com.debanshu777.caraml.core.navigation

import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.CompositionLocalProvider
import com.debanshu777.caraml.core.ui.motion.LocalModelIdentityNavigation
import com.debanshu777.caraml.core.ui.motion.LocalModelSharedTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.metadata
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.drawer.LocalDrawerVisible
import com.debanshu777.caraml.core.drawer.LocalConversationNavigation
import com.debanshu777.caraml.core.drawer.LocalGenerationModeController
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.domain.matchesGenerationMode
import com.debanshu777.caraml.features.chat.presentation.ChatScreen
import com.debanshu777.caraml.features.chat.presentation.ChatViewModel
import com.debanshu777.caraml.features.modelhub.presentation.details.DetailsScreen
import com.debanshu777.caraml.features.modelhub.presentation.downloaded.DownloadsScreen
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelDeviceScreen
import com.debanshu777.caraml.features.modelhub.presentation.search.SearchScreen
import com.debanshu777.caraml.features.settings.presentation.SettingsScreen
import com.debanshu777.caraml.features.settings.presentation.OnboardingSetupScreen
import com.debanshu777.caraml.core.download.OnboardingInstallRepository
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.ui.motion.AuroraMotionPolicy
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import org.koin.compose.viewmodel.koinViewModel
import org.koin.compose.koinInject

internal enum class NavigationTransitionFamily {
    Peer,
    Hierarchical,
}

internal enum class NavigationTransitionDirection {
    Forward,
    Pop,
}

internal fun returnHomeAfterModelSelection(backStack: NavBackStack<NavKey>) {
    Snapshot.withMutableSnapshot {
        backStack.clear()
        backStack.add(AppScreen.Home)
    }
}

/** A page opened from the sidebar returns to its caller. Re-selecting it never grows the stack. */
internal fun openConversationPage(backStack: NavBackStack<NavKey>, page: AppScreen) {
    val index = backStack.indexOf(page)
    if (index < 0) backStack.add(page)
    else while (backStack.lastIndex > index) backStack.removeLastOrNull()
}

internal fun openDownloads(backStack: NavBackStack<NavKey>) {
    backStack.add(AppScreen.Downloads)
}

internal fun popNavigationEntry(backStack: NavBackStack<NavKey>) {
    if (backStack.size > 1) backStack.removeLastOrNull()
}

internal enum class NavigationTransitionAxis {
    None,
    Vertical,
    Horizontal,
}

internal data class NavigationTransitionDescriptor(
    val family: NavigationTransitionFamily,
    val direction: NavigationTransitionDirection,
    val axis: NavigationTransitionAxis,
    val enterDurationMillis: Int,
    val exitDurationMillis: Int,
    private val detailOffsetPx: Int,
) {
    private val directionSign: Int
        get() = if (direction == NavigationTransitionDirection.Pop) -1 else 1

    fun enterOffset(containerSize: Int): Int = spatialOffset(containerSize) * directionSign

    fun exitOffset(containerSize: Int): Int {
        val distance = spatialOffset(containerSize)
        return -(if (axis == NavigationTransitionAxis.Vertical) distance / 2 else distance) * directionSign
    }

    private fun spatialOffset(containerSize: Int): Int = when (axis) {
        NavigationTransitionAxis.None -> 0
        NavigationTransitionAxis.Vertical -> minOf(containerSize / 12, detailOffsetPx * 2)
        NavigationTransitionAxis.Horizontal -> detailOffsetPx
    }
}

private const val PeerTransitionMillis = 260
private const val DetailEnterMillis = 220
private const val DetailExitMillis = 180
private const val ReducedMotionTransitionMillis = 90

internal fun navigationTransitionFamily(target: NavKey?): NavigationTransitionFamily =
    if (target is AppScreen.Details) {
        NavigationTransitionFamily.Hierarchical
    } else {
        NavigationTransitionFamily.Peer
    }

internal fun navigationTransitionDescriptor(
    family: NavigationTransitionFamily,
    direction: NavigationTransitionDirection,
    motionPolicy: AuroraMotionPolicy,
    detailOffsetPx: Int,
): NavigationTransitionDescriptor = if (!motionPolicy.spatialTransitionsEnabled) {
    NavigationTransitionDescriptor(
        family = family,
        direction = direction,
        axis = NavigationTransitionAxis.None,
        enterDurationMillis = minOf(
            motionPolicy.opacityDurationMillis,
            ReducedMotionTransitionMillis,
        ),
        exitDurationMillis = minOf(
            motionPolicy.opacityDurationMillis,
            ReducedMotionTransitionMillis,
        ),
        detailOffsetPx = detailOffsetPx,
    )
} else {
    NavigationTransitionDescriptor(
        family = family,
        direction = direction,
        axis = when (family) {
            NavigationTransitionFamily.Peer -> NavigationTransitionAxis.Vertical
            NavigationTransitionFamily.Hierarchical -> NavigationTransitionAxis.Horizontal
        },
        enterDurationMillis = when (family) {
            NavigationTransitionFamily.Peer -> PeerTransitionMillis
            NavigationTransitionFamily.Hierarchical -> DetailEnterMillis
        },
        exitDurationMillis = when (family) {
            NavigationTransitionFamily.Peer -> 160
            NavigationTransitionFamily.Hierarchical -> DetailExitMillis
        },
        detailOffsetPx = detailOffsetPx,
    )
}

private fun navigationContentTransform(
    descriptor: NavigationTransitionDescriptor,
): ContentTransform = when (descriptor.axis) {
    NavigationTransitionAxis.None ->
        fadeIn(tween(descriptor.enterDurationMillis)) togetherWith
            fadeOut(tween(descriptor.exitDurationMillis))

    // Primary pages trade places vertically. Detail pushes keep their horizontal axis.
    NavigationTransitionAxis.Vertical -> {
        val enter = slideInVertically(
            tween(descriptor.enterDurationMillis, easing = LinearOutSlowInEasing),
        ) { descriptor.enterOffset(it) } + fadeIn(tween(200))
        val exit = slideOutVertically(
            tween(descriptor.exitDurationMillis, easing = FastOutLinearInEasing),
        ) { descriptor.exitOffset(it) } + fadeOut(tween(descriptor.exitDurationMillis))
        enter togetherWith exit
    }
    NavigationTransitionAxis.Horizontal -> {
        val enter = fadeIn(tween(descriptor.enterDurationMillis)) +
            slideInHorizontally(tween(descriptor.enterDurationMillis)) {
                descriptor.enterOffset(it)
            }
        val exit = fadeOut(tween(descriptor.exitDurationMillis)) +
            slideOutHorizontally(tween(descriptor.exitDurationMillis)) {
                descriptor.exitOffset(it)
            }
        enter togetherWith exit
    }
}

@Composable
internal fun NavigationTransitionDisplay(
    modifier: Modifier,
    backStack: NavBackStack<NavKey>,
    motionPolicy: AuroraMotionPolicy,
    detailOffsetPx: Int,
    entryDecorators: List<NavEntryDecorator<NavKey>>,
    entryProvider: (NavKey) -> NavEntry<NavKey>,
) {
    // Selection updates the real stack immediately. Finish sliding the existing preview
    // before NavDisplay measures a new destination. Discard the snapshot on close or resize.
    val pages = if (LocalDrawerVisible.current) {
        remember(backStack) { backStack.toList() }
    } else backStack
    SharedTransitionLayout(modifier) {
      CompositionLocalProvider(
          LocalModelSharedTransitionScope provides if (motionPolicy.spatialTransitionsEnabled) this else null,
          LocalModelIdentityNavigation provides ((pages.lastOrNull() as? AppScreen.Details)?.preview?.transitionKey != null),
      ) {
    NavDisplay(
        modifier = Modifier,
        backStack = pages,
        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
        entryDecorators = entryDecorators,
        entryProvider = entryProvider,
        transitionSpec = {
            navigationContentTransform(
                navigationTransitionDescriptor(
                    family = navigationTransitionFamily(pages.lastOrNull()),
                    direction = NavigationTransitionDirection.Forward,
                    motionPolicy = motionPolicy,
                    detailOffsetPx = detailOffsetPx,
                ),
            )
        },
        popTransitionSpec = {
            navigationContentTransform(
                navigationTransitionDescriptor(
                    family = NavigationTransitionFamily.Peer,
                    direction = NavigationTransitionDirection.Pop,
                    motionPolicy = motionPolicy,
                    detailOffsetPx = detailOffsetPx,
                ),
            )
        },
        predictivePopTransitionSpec = { _ ->
            navigationContentTransform(
                navigationTransitionDescriptor(
                    family = NavigationTransitionFamily.Peer,
                    direction = NavigationTransitionDirection.Pop,
                    motionPolicy = motionPolicy,
                    detailOffsetPx = detailOffsetPx,
                ),
            )
        },
    )
      }
    }
}

@Composable
fun NavigationHost(
    modifier: Modifier,
    backStack: NavBackStack<NavKey>,
    chatViewModel: ChatViewModel,
    onboarding: OnboardingInstallRepository?,
) {
    val motionPolicy = LocalAuroraMotionPolicy.current
    val detailOffsetPx = with(LocalDensity.current) { AppTheme.spacing.spacing16.roundToPx() }
    val modeController = LocalGenerationModeController.current
    // Resolve these only in the entries that need them. The host keeps the same
    // catalog across Search/Details and lets pending writes finish after navigation.
    val host = checkNotNull(LocalViewModelStoreOwner.current)
    val openSetup: () -> Unit = { backStack.add(AppScreen.OnboardingSetup) }

    NavigationTransitionDisplay(
        modifier = modifier,
        backStack = backStack,
        motionPolicy = motionPolicy,
        detailOffsetPx = detailOffsetPx,
        entryDecorators =
            listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
        entryProvider =
            entryProvider {
                entry(AppScreen.Home) {
                    val setup = onboarding?.snapshot?.collectAsStateWithLifecycle()?.value
                    ChatScreen(
                        viewModel = chatViewModel,
                        onNavigateToSearch = { backStack.add(AppScreen.Search) },
                        onNavigateToOnboardingSetup = openSetup,
                        dictationReady = setup?.isReady(OnboardingCapability.DICTATION) == true,
                        readAloudReady = setup?.isReady(OnboardingCapability.READ_ALOUD) == true,
                        showOnboardingSetupResume = setup?.shouldResumeSetup == true,
                        onNavigateToModelDetail = { modelId, mode ->
                            backStack.add(AppScreen.Search)
                            backStack.add(AppScreen.Details(modelId, mode))
                        },
                    )
                }
                entry(AppScreen.ChatHistory) {
                    checkNotNull(LocalConversationNavigation.current).HistoryPage()
                }
                entry<AppScreen.KnowledgeGraph> { route ->
                    checkNotNull(LocalConversationNavigation.current).GraphPage(route.focusId)
                }
                entry(AppScreen.OnboardingSetup) {
                    OnboardingSetupScreen(
                        repository = onboarding ?: koinInject<OnboardingInstallRepository>(),
                        onStartChat = {
                            backStack.clear()
                            backStack.add(AppScreen.Home)
                        },
                    )
                }
                entry(AppScreen.Search) {
                    SearchScreen(
                        modelViewModel = koinViewModel(viewModelStoreOwner = host),
                        settingsViewModel = koinViewModel(viewModelStoreOwner = host),
                        onOpenDownloads = { openDownloads(backStack) },
                        onNavigateToDetails = { modelId, hubMode, preview ->
                            backStack.add(AppScreen.Details(modelId, hubMode, preview))
                        },
                    )
                }
                entry(AppScreen.Device) {
                    ModelDeviceScreen(
                        modelViewModel = koinViewModel(viewModelStoreOwner = host),
                        settingsViewModel = koinViewModel(viewModelStoreOwner = host),
                        onBack = { popNavigationEntry(backStack) },
                        onOpenDownloads = { openDownloads(backStack) },
                    )
                }
                entry(AppScreen.Downloads) {
                    DownloadsScreen(
                        modelViewModel = koinViewModel(viewModelStoreOwner = host),
                        downloadedModelsViewModel = koinViewModel(viewModelStoreOwner = host),
                        onBack = { popNavigationEntry(backStack) },
                        onSelectModelAndGoBack = { model ->
                            val mode = modeController.mode.takeIf(model::matchesGenerationMode)
                                ?: GenerationMode.entries.firstOrNull(model::matchesGenerationMode)
                            if (mode != null) {
                                modeController.setState(mode)
                                chatViewModel.selectModel(model, mode)
                                returnHomeAfterModelSelection(backStack)
                            }
                        },
                        onNavigateToDetails = { modelId, hubMode ->
                            backStack.add(AppScreen.Details(modelId, hubMode))
                        },
                        onExploreModels = {
                            if (backStack.getOrNull(backStack.lastIndex - 1) == AppScreen.Search) {
                                popNavigationEntry(backStack)
                            } else {
                                backStack.add(AppScreen.Search)
                            }
                        },
                    )
                }
                entry<AppScreen.Details>(
                    metadata = metadata {
                        put(NavDisplay.PopTransitionKey) {
                            navigationContentTransform(
                                navigationTransitionDescriptor(
                                    family = NavigationTransitionFamily.Hierarchical,
                                    direction = NavigationTransitionDirection.Pop,
                                    motionPolicy = motionPolicy,
                                    detailOffsetPx = detailOffsetPx,
                                ),
                            )
                        }
                        put(NavDisplay.PredictivePopTransitionKey) { _ ->
                            navigationContentTransform(
                                navigationTransitionDescriptor(
                                    family = NavigationTransitionFamily.Hierarchical,
                                    direction = NavigationTransitionDirection.Pop,
                                    motionPolicy = motionPolicy,
                                    detailOffsetPx = detailOffsetPx,
                                ),
                            )
                        }
                    },
                ) { key ->
                    DetailsScreen(
                        viewModel = koinViewModel(viewModelStoreOwner = host),
                        modelId = key.modelId,
                        hubBrowseMode = key.hubBrowseMode,
                        preview = key.preview,
                        onBack = { popNavigationEntry(backStack) },
                    )
                }
                entry(AppScreen.Settings) {
                    SettingsScreen(
                        viewModel = koinViewModel(viewModelStoreOwner = host),
                        onOpenDownloads = { openDownloads(backStack) },
                        onOpenOnboardingSetup = openSetup.takeIf { onboarding != null },
                        onOpenDevice = { backStack.add(AppScreen.Device) },
                    )
                }
            },
    )
}
