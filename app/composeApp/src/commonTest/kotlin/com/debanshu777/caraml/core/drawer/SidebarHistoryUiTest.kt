@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.core.drawer

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.layout.AppNavigationLayout
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SidebarHistoryUiTest {
    private val routes = listOf(
        DrawerItem("chat", "Chat", AppIcons.Chat),
        DrawerItem("images", "Images", AppIcons.Image),
        DrawerItem("videos", "Videos", AppIcons.Video),
        DrawerItem("models", "Models", AppIcons.Models),
    )
    private val footer = listOf(
        DrawerItem("history", "Search chats", AppIcons.Search),
        DrawerItem("settings", "Settings", AppIcons.Settings),
    )

    @Test
    fun disclosureKeepsNewChatAvailableAndRowsOpenTheExactConversation() = runComposeUiTest {
        val pinned = ChatThread("one", "Mountain light", 1, pinned = true, mode = GenerationMode.Image)
        val video = ChatThread("two", "Mountain light", 3, mode = GenerationMode.Video)
        val text = ChatThread("three", "Trail notes", 2)
        var enabled by mutableStateOf(true)
        var opened: ChatThread? = null
        var created = 0
        var allChats = 0
        setContent {
            MaterialTheme {
                SidebarHistory(
                    threads = listOf(pinned, video, text),
                    activeId = video.id,
                    enabled = enabled,
                    onOpen = { opened = it },
                    onNewChat = { created++ },
                    onShowAll = { allChats++ },
                    modifier = Modifier.width(228.dp),
                )
            }
        }

        val imageRow = onNodeWithContentDescription("Mountain light, Image chat, pinned")
        val videoRow = onNodeWithContentDescription("Mountain light, Video chat")
        imageRow.assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        videoRow.assertIsSelected()
        assertTrue(imageRow.fetchSemanticsNode().boundsInRoot.bottom <= videoRow.fetchSemanticsNode().boundsInRoot.top)
        imageRow.performClick()
        assertEquals(pinned, opened)
        onNodeWithText("Chats").assertHeightIsAtLeast(48.dp).performClick()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
        onNodeWithText("Trail notes").assertDoesNotExist()
        onNodeWithText("All chats").assertDoesNotExist()
        onNodeWithContentDescription("New chat").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        assertEquals(1, created)

        runOnIdle { enabled = false }
        onNodeWithText("Chats").performClick()
        onNodeWithContentDescription("New chat").assertIsNotEnabled()
        onNodeWithText("Trail notes").assertIsNotEnabled()
        videoRow.assertIsSelected().assertIsNotEnabled()
        onNodeWithText("All chats").performClick()
        assertEquals(1, allChats)
    }

    @Test
    fun emptyHistoryUpdatesWithoutResettingDisclosure() = runComposeUiTest {
        var threads by mutableStateOf(emptyList<ChatThread>())
        setContent {
            MaterialTheme {
                SidebarHistory(threads, null, true, {}, {}, {})
            }
        }
        onNodeWithText("No saved chats yet.").assertIsDisplayed()
        onNodeWithText("Chats").performClick()
        runOnIdle { threads = listOf(ChatThread("first", "  ", 1)) }
        onNodeWithText("Untitled chat").assertDoesNotExist()
        onNodeWithText("Chats").performClick()
        onNodeWithText("Untitled chat").assertIsDisplayed().assertIsNotSelected()
        onNodeWithText("No saved chats yet.").assertDoesNotExist()
    }

    @Test
    fun compactHistoryScrollsWithinPreviewBoundsAndKeepsFooterFixedAtDoubleTextSize() = runComposeUiTest {
        val controller = DrawerController(initiallyOpen = true)
        val threads = List(2_000) { index ->
            ChatThread(
                id = index.toString(),
                title = if (index == 0) "A ferry crossing at dusk in the Scottish islands" else "Trip $index",
                updatedAt = 2_000L - index,
                pinned = index == 0,
            )
        }
        var action: String? = null
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                MaterialTheme {
                    AdaptiveNavigation(
                        navigation = AppNavigationLayout.ModalSidebar,
                        items = routes,
                        selectedItemId = "chat",
                        onItemClick = {},
                        footerItems = footer,
                        onFooterItemClick = { action = it.id },
                        historyContent = { SidebarHistory(threads, threads.last().id, true, {}, {}, {}) },
                        drawerController = controller,
                        navigationInsets = WindowInsets(top = 32.dp, bottom = 24.dp),
                        modifier = Modifier.requiredSize(320.dp, 560.dp),
                    ) {}
                }
            }
        }
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollBy)).assertCountEquals(1)
        val preview = onNodeWithTag("sidebar-page-surface").fetchSemanticsNode().boundsInRoot
        val route = onNodeWithContentDescription("Chat, selected").assertHeightIsAtLeast(48.dp)
            .fetchSemanticsNode().boundsInRoot
        val search = onNodeWithContentDescription("Search chats").assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        val settings = onNodeWithContentDescription("Settings").assertHeightIsAtLeast(48.dp)
            .assertWidthIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot
        assertTrue(search.right <= settings.left && settings.right <= preview.left)
        assertEquals(search.top, settings.top)
        assertTrue(settings.bottom <= 560f - 24f)
        onNodeWithText("Search chats").assertDoesNotExist()
        onNodeWithText("Settings").assertDoesNotExist()
        val first = onNodeWithText(threads.first().title).performScrollTo().assertIsDisplayed()
            .fetchSemanticsNode().boundsInRoot
        assertEquals(route.left, first.left)
        assertEquals(route.right, first.right)
        assertTrue(first.height > 48f && first.right <= preview.left)
        onNodeWithText("Trip 8").assertDoesNotExist()
        onNodeWithText(threads.last().title).performScrollTo().assertIsDisplayed().assertIsSelected()
        val last = onNodeWithText("All chats").performScrollTo().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(last.bottom <= search.top && last.right <= preview.left)
        assertEquals(search, onNodeWithContentDescription("Search chats").fetchSemanticsNode().boundsInRoot)
        assertEquals(settings, onNodeWithContentDescription("Settings").fetchSemanticsNode().boundsInRoot)
        onNodeWithContentDescription("Close navigation menu").assertIsDisplayed()

        onNodeWithText("Chats").performScrollTo().performClick()
        onNodeWithContentDescription("Search chats").performClick()
        runOnIdle {
            assertEquals("history", action)
            assertFalse(controller.isOpen)
        }
        onNodeWithTag("modal-sidebar-panel").assertDoesNotExist()
        runOnIdle { controller.open() }
        onNodeWithText("Chats").performScrollTo().assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Collapsed"))
        onNodeWithText(threads.first().title).assertDoesNotExist()
    }

    @Test
    fun persistentSidebarShowsRecentsAndRailStacksOnlyTheFooterActions() = runComposeUiTest {
        var layout by mutableStateOf(AppNavigationLayout.Sidebar)
        var action: String? = null
        val threads = listOf(ChatThread("recent", "Night market", 1))
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    AdaptiveNavigation(
                        navigation = layout,
                        items = routes,
                        selectedItemId = "settings",
                        onItemClick = {},
                        footerItems = footer,
                        onFooterItemClick = { action = it.id },
                        historyContent = { SidebarHistory(threads, null, true, {}, {}, {}) },
                        modifier = Modifier.requiredSize(840.dp, 420.dp),
                    ) {}
                }
            }
        }
        onNodeWithText("Night market").performScrollTo().assertIsDisplayed()
        onNodeWithContentDescription("Settings").assertIsSelected().performClick()
        assertEquals("settings", action)
        runOnIdle { layout = AppNavigationLayout.Rail }
        onNodeWithText("Chats").assertDoesNotExist()
        onNodeWithText("Night market").assertDoesNotExist()
        val search = onNodeWithContentDescription("Search chats").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val settings = onNodeWithContentDescription("Settings").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        assertTrue(search.bottom <= settings.top && settings.right <= 80f)
        assertEquals(search.left, settings.left)
    }
}
