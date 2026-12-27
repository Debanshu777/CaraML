package com.debanshu777.caraml.core.drawer

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.ChatViewModel
import com.debanshu777.caraml.core.ui.icons.AppIcons
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.debanshu777.caraml.core.navigation.AppScreen
import com.debanshu777.caraml.core.ui.layout.AppContentKind
import com.debanshu777.caraml.core.ui.layout.AppNavigationLayout
import com.debanshu777.caraml.core.ui.layout.LocalAppNavigationLayout
import com.debanshu777.caraml.core.ui.layout.adaptiveLayoutPolicy

/** Full app-window width before persistent navigation consumes horizontal space. */
internal val LocalAppWindowWidth = compositionLocalOf<Dp?> { null }
internal val LocalAppWindowHeight = compositionLocalOf<Dp?> { null }

private val generationDestinations = mapOf(
    "chat" to GenerationMode.Text,
    "images" to GenerationMode.Image,
    "videos" to GenerationMode.Video,
)

private val generationModeSaver = Saver<GenerationModeController, String>(
    save = { it.mode.name },
    restore = { name -> GenerationModeController(GenerationMode.entries.firstOrNull { it.name == name } ?: GenerationMode.Text) },
)

internal val LocalConversationNavigation = compositionLocalOf<ConversationNavigation?> { null }

internal val drawerDestinations = listOf(
    DrawerItem(id = "chat", title = "Chat", icon = AppIcons.Chat),
    DrawerItem(id = "images", title = "Images", icon = AppIcons.Image),
    DrawerItem(id = "videos", title = "Videos", icon = AppIcons.Video),
    DrawerItem(id = "models", title = "Models", icon = BrandNavigationIcons.Models),
)

private val utilityNavigationItems = listOf(
    DrawerItem(id = "history", title = "All chats", icon = AppIcons.Notes),
    DrawerItem(
        id = "settings",
        title = "Settings",
        icon = BrandNavigationIcons.Settings,
    ),
)

@Composable
fun AppDrawerShell(
    modifier: Modifier = Modifier,
    backStack: NavBackStack<NavKey>,
    chatViewModel: ChatViewModel? = null,
    content: @Composable () -> Unit,
) {
    val drawerController = remember { DrawerController() }
    val modeController = rememberSaveable(saver = generationModeSaver) { GenerationModeController() }
    val focusModeController = remember { FocusModeController() }
    var expanded by rememberSaveable { mutableStateOf(true) }
    val conversations = remember(chatViewModel, drawerController, modeController, backStack) {
        chatViewModel?.let { ConversationNavigation(it, drawerController, modeController, backStack) }
    }

    CompositionLocalProvider(
        LocalDrawerController provides drawerController,
        LocalConversationNavigation provides conversations,
        LocalGenerationModeController provides modeController,
        LocalFocusModeController provides focusModeController,
    ) {
        val currentScreen = backStack.lastOrNull()
        // A first turn can already fill the screen before a saved row exists. Keep the
        // mode selected until the active conversation is actually available in Recents.
        val selectedChat = if (chatViewModel != null && currentScreen == AppScreen.Home &&
            focusModeController.isActive && expanded && drawerController.isOpen
        ) {
            val history = chatViewModel.conversations
            val active by history.active.collectAsStateWithLifecycle()
            val recent by history.recent.collectAsStateWithLifecycle()
            active.id.takeIf { id -> !active.temporary && recent.any { it.id == id } }
        } else null
        val selectedItemId = when (currentScreen) {
            AppScreen.Home -> generationDestinations.entries.first { it.value == modeController.mode }.key
            AppScreen.Search -> "models"
            AppScreen.ChatHistory, is AppScreen.KnowledgeGraph -> "history"
            AppScreen.Downloads -> "models"
            AppScreen.Device -> "settings"
            is AppScreen.Details -> "models"
            AppScreen.Settings -> "settings"
            else -> null
        }
        val navigateToItem: (DrawerItem) -> Unit = { item ->
            val requestedMode = generationDestinations[item.id]
            val target = if (requestedMode != null) AppScreen.Home else when (item.id) {
                "models" -> AppScreen.Search
                "history" -> {
                    conversations?.showLibrary()
                    null
                }
                "settings" -> AppScreen.Settings
                else -> null
            }
            if (target != null) {
                Snapshot.withMutableSnapshot {
                    requestedMode?.let(modeController::setState)
                    if (currentScreen != target) {
                        backStack.clear()
                        backStack.add(target)
                    }
                }
            }
        }
        BoxWithConstraints(modifier = modifier) {
            val appWindowWidth = maxWidth
            val appWindowHeight = maxHeight
            val navigation = adaptiveLayoutPolicy(maxWidth, AppContentKind.Chat).navigation
            val effectiveNavigation = if (
                focusModeController.isActive && currentScreen == AppScreen.Home
            ) {
                AppNavigationLayout.ModalSidebar
            } else {
                navigation
            }
            AdaptiveNavigation(
                navigation = effectiveNavigation,
                items = drawerDestinations,
                footerItems = if (conversations == null) utilityNavigationItems.takeLast(1) else utilityNavigationItems,
                historyContent = if (conversations == null) null else ({
                    conversations.Recents(selectedChat, expanded) { expanded = it }
                }),
                selectedItemId = selectedItemId.takeIf { selectedChat == null },
                onItemClick = navigateToItem,
                onFooterItemClick = navigateToItem,
                drawerController = drawerController,
                content = {
                    CompositionLocalProvider(
                        LocalAppWindowWidth provides appWindowWidth,
                        LocalAppWindowHeight provides appWindowHeight,
                        LocalAppNavigationLayout provides effectiveNavigation,
                        LocalNavigationMenuAction provides if (
                            effectiveNavigation == AppNavigationLayout.ModalSidebar &&
                            currentScreen !is AppScreen.Details
                        ) {
                            drawerController::toggle
                        } else {
                            null
                        },
                    ) {
                        content()
                    }
                },
            )
        }
        conversations?.Dialogs()
    }
}
