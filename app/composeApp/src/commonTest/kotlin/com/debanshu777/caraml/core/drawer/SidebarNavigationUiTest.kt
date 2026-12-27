@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.core.drawer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.debanshu777.caraml.core.navigation.AppScreen
import com.debanshu777.caraml.core.ui.components.CaraMLPrimaryTopBar
import com.debanshu777.caraml.core.ui.layout.AppNavigationLayout
import com.debanshu777.caraml.core.ui.layout.LocalAppNavigationLayout
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.core.ui.motion.auroraMotionPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SidebarNavigationUiTest {

    @Test
    fun shortModalSidebarKeepsCloseAndRowsClearOfEitherCutoutPreview() {
        for (scale in listOf(1f, 2f)) runComposeUiTest {
            var leftCutout by mutableStateOf(true)
            var portrait by mutableStateOf(false)
            val controller = DrawerController(initiallyOpen = true)
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, scale)) {
                    MaterialTheme {
                        Box(Modifier.requiredSize(if (portrait) 376.dp else 844.dp,
                            if (portrait) 844.dp else 376.dp)) {
                            AdaptiveNavigation(
                                navigation = AppNavigationLayout.ModalSidebar,
                                items = sidebarPrimaryItems().dropLast(1),
                                footerItems = sidebarPrimaryItems().takeLast(1),
                                selectedItemId = "create", onItemClick = {}, drawerController = controller,
                                navigationInsets = WindowInsets(
                                    left = if (!portrait && leftCutout) 52.dp else 0.dp,
                                    right = if (!portrait && !leftCutout) 52.dp else 0.dp,
                                    top = 24.dp, bottom = 16.dp,
                                ), content = { Box(Modifier.fillMaxSize()) },
                            )
                        }
                    }
                }
            }
            for (left in listOf(true, false)) {
                runOnIdle { leftCutout = left }
                mainClock.advanceTimeBy(500)
                waitForIdle()
                val preview = onNodeWithTag("sidebar-page-surface").fetchSemanticsNode().boundsInRoot
                val close = onNodeWithContentDescription("Close navigation menu")
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val chat = onNodeWithContentDescription("Chat, selected").performScrollTo()
                    .assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                assertTrue(close.right <= preview.left, "Close must be before preview at either cutout edge")
                assertTrue(chat.right <= preview.left, "Selected row must be before preview at either cutout edge")
                onNodeWithContentDescription("Models").performScrollTo().assertIsDisplayed()
                assertEquals(close, onNodeWithContentDescription("Close navigation menu").fetchSemanticsNode().boundsInRoot,
                    "Close stays pinned while routes scroll")
                onNodeWithContentDescription("Settings").assertIsDisplayed()
            }
            runOnIdle { portrait = true }
            runOnIdle { assertTrue(controller.isOpen) }
            onNodeWithContentDescription("Close navigation menu").assertIsDisplayed()
        }
    }

    @Test
    fun persistentNavigationPaintsTheLeadingLandscapeSafeArea() = runComposeUiTest {
        var navigation by mutableStateOf(AppNavigationLayout.Rail)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    Box(Modifier.requiredSize(840.dp, 360.dp).background(Color.Magenta).testTag("navigation-root")) {
                        AdaptiveNavigation(
                            navigation = navigation,
                            items = sidebarPrimaryItems().dropLast(1),
                            footerItems = sidebarPrimaryItems().takeLast(1),
                            selectedItemId = "create",
                            onItemClick = {},
                            navigationInsets = WindowInsets(left = 32.dp),
                            modifier = Modifier.fillMaxSize(),
                            content = { Box(Modifier.fillMaxSize()) },
                        )
                    }
                }
            }
        }

        fun assertInsetPainted() {
            val pixels = onNodeWithTag("navigation-root").captureToImage().toPixelMap()
            assertTrue(pixels[0, 180] != Color.Magenta, "$navigation leaves the leading safe area unpainted")
            assertEquals(pixels[34, 180], pixels[0, 180], "$navigation safe area does not match the sidebar")
        }
        assertInsetPainted()
        runOnIdle { navigation = AppNavigationLayout.Sidebar }
        assertInsetPainted()
    }

    @Test
    fun dismissingDrawerRestoresKeyboardFocusButLeavesTouchSearchClosed() {
        for (mode in listOf(InputMode.Touch, InputMode.Keyboard)) runComposeUiTest {
            val controller = DrawerController()
            val search = FocusRequester()
            val input = object : InputModeManager {
                override val inputMode = mode
                override fun requestInputMode(inputMode: InputMode) = inputMode == mode
            }
            setContent {
                CompositionLocalProvider(LocalInputModeManager provides input) {
                    MaterialTheme {
                        AdaptiveNavigation(
                            navigation = AppNavigationLayout.ModalSidebar,
                            items = sidebarPrimaryItems(),
                            selectedItemId = "create",
                            onItemClick = {},
                            drawerController = controller,
                            modifier = Modifier.requiredSize(420.dp, 720.dp),
                        ) {
                            BasicTextField(
                                value = "saved query",
                                onValueChange = {},
                                modifier = Modifier.focusRequester(search).testTag("query"),
                            )
                        }
                    }
                }
            }
            runOnIdle { search.requestFocus() }
            onNodeWithTag("query").assertIsFocused()
            runOnIdle { controller.open() }
            onNodeWithContentDescription("Close navigation menu").assertIsFocused()
            runOnIdle { controller.close() }
            if (mode == InputMode.Keyboard) onNodeWithTag("query").assertIsFocused()
            else onNodeWithTag("query").assertIsNotFocused()
        }
    }

    @Test
    fun modalMenuTakesKeyboardFocusAndEscapeDismissesIt() = runComposeUiTest {
        val controller = DrawerController()
        setContent {
            MaterialTheme {
                AdaptiveNavigation(
                    navigation = AppNavigationLayout.ModalSidebar,
                    items = sidebarPrimaryItems().dropLast(1),
                    footerItems = sidebarPrimaryItems().takeLast(1),
                    selectedItemId = "create",
                    onItemClick = {},
                    drawerController = controller,
                    modifier = Modifier.requiredSize(width = 420.dp, height = 720.dp),
                    content = { Box(Modifier.fillMaxSize()) },
                )
            }
        }

        runOnIdle { controller.open() }
        onNodeWithContentDescription("Close navigation menu")
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Escape) }
        runOnIdle { assertFalse(controller.isOpen) }
        onAllNodesWithContentDescription("Chat, selected").assertCountEquals(0)
    }

    @Test
    fun compactShellRevealsSidebarByMovingAndScalingThePageThenRestoresIt() = runComposeUiTest {
        lateinit var backStack: NavBackStack<NavKey>

        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    backStack = remember { NavBackStack(AppScreen.Home) }
                    AppDrawerShell(
                        backStack = backStack,
                        modifier = Modifier.requiredSize(width = 420.dp, height = 720.dp),
                    ) {
                        Column(Modifier.fillMaxSize().testTag("route-surface")) {
                            CaraMLPrimaryTopBar(title = "Chat")
                            Box(Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }

        val closedBounds = onNodeWithTag("sidebar-page-surface", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        onNodeWithContentDescription("Open navigation menu")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        onAllNodesWithContentDescription("Chat, selected").assertCountEquals(0)
        onAllNodesWithContentDescription("Models").assertCountEquals(0)
        onAllNodesWithContentDescription("Settings").assertCountEquals(0)

        onNodeWithContentDescription("Open navigation menu").performClick()
        mainClock.advanceTimeBy(90)

        val midpointPanel = onNodeWithTag("modal-sidebar-panel")
            .fetchSemanticsNode().boundsInRoot
        assertEquals(420f, midpointPanel.width, "The sidebar background/header spans the full viewport")
        onNodeWithContentDescription("Chat, selected").assertIsDisplayed()
        onNodeWithContentDescription("Models").assertIsDisplayed()
        onNodeWithContentDescription("Settings").assertIsDisplayed()
        onNodeWithContentDescription("Dismiss navigation menu").assertIsDisplayed()
        onAllNodesWithContentDescription("Open navigation menu").assertCountEquals(0)
        val movingBounds = onNodeWithTag("sidebar-page-surface", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertTrue(movingBounds.left > closedBounds.left)
        assertTrue(movingBounds.height < closedBounds.height)

        mainClock.advanceTimeBy(500)
        mainClock.advanceTimeByFrame()
        assertTrue(
            onNodeWithContentDescription("Chat, selected")
                .fetchSemanticsNode().boundsInRoot.left >= 0f,
        )

        onNodeWithContentDescription("Dismiss navigation menu").performClick()
        mainClock.advanceTimeBy(600)
        mainClock.advanceTimeByFrame()
        onAllNodesWithContentDescription("Chat, selected").assertCountEquals(0)
        assertEquals(AppScreen.Home, backStack.last())
        assertEquals(
            closedBounds,
            onNodeWithTag("sidebar-page-surface", useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot,
        )
    }

    @Test
    fun width840UsesTheLabeledSidebarInsteadOfWaitingUntilDesktopWide() = runComposeUiTest {
        lateinit var observedLayout: AppNavigationLayout

        setContent {
            MaterialTheme {
                val backStack = remember { NavBackStack<NavKey>(AppScreen.Home) }
                AppDrawerShell(
                    backStack = backStack,
                    modifier = Modifier.requiredSize(width = 840.dp, height = 720.dp),
                ) {
                    observedLayout = LocalAppNavigationLayout.current
                    Box(Modifier.fillMaxSize())
                }
            }
        }

        runOnIdle { assertEquals(AppNavigationLayout.Sidebar, observedLayout) }
        onNodeWithContentDescription("Chat, selected").assertIsDisplayed()
    }

    @Test
    fun resizingAnOpenModalSidebarToRailClearsItsTransientState() = runComposeUiTest {
        var width by mutableStateOf(599.dp)
        lateinit var controller: DrawerController

        setContent {
            MaterialTheme {
                val backStack = remember { NavBackStack<NavKey>(AppScreen.Home) }
                Box(Modifier.width(width).height(720.dp)) {
                    AppDrawerShell(backStack = backStack, modifier = Modifier.fillMaxSize()) {
                        controller = LocalDrawerController.current
                        CaraMLPrimaryTopBar(title = "Chat")
                    }
                }
            }
        }

        onNodeWithContentDescription("Open navigation menu").performClick()
        runOnIdle { assertTrue(controller.isOpen) }

        runOnIdle { width = 600.dp }
        waitForIdle()
        runOnIdle { assertFalse(controller.isOpen) }

        runOnIdle { width = 599.dp }
        waitForIdle()
        onNodeWithContentDescription("Open navigation menu").assertIsDisplayed()
        onAllNodesWithContentDescription("Chat, selected").assertCountEquals(0)
    }

    @Test
    fun resizingInsideCompactModeKeepsTheUserOpenedSidebarAndAdaptsItsWidth() =
        runComposeUiTest {
            var width by mutableStateOf(320.dp)
            lateinit var controller: DrawerController

            setContent {
                MaterialTheme {
                    val backStack = remember { NavBackStack<NavKey>(AppScreen.Home) }
                    Box(Modifier.width(width).height(720.dp)) {
                        AppDrawerShell(backStack = backStack, modifier = Modifier.fillMaxSize()) {
                            controller = LocalDrawerController.current
                            CaraMLPrimaryTopBar(title = "Chat")
                        }
                    }
                }
            }

            onNodeWithContentDescription("Open navigation menu").performClick()
            waitForIdle()
            val narrowPanel = onNodeWithTag("modal-sidebar-panel")
                .fetchSemanticsNode().boundsInRoot
            assertEquals(320f, narrowPanel.width)
            val narrowItem = onNodeWithContentDescription("Chat, selected").fetchSemanticsNode().boundsInRoot
            assertEquals(19f, narrowItem.left)
            assertEquals(176.12f, narrowItem.width, absoluteTolerance = 1f)

            runOnIdle { width = 500.dp }
            waitForIdle()
            runOnIdle { assertTrue(controller.isOpen) }
            val widePanel = onNodeWithTag("modal-sidebar-panel")
                .fetchSemanticsNode().boundsInRoot
            assertEquals(500f, widePanel.width)
            val wideItem = onNodeWithContentDescription("Chat, selected").fetchSemanticsNode().boundsInRoot
            assertEquals(19f, wideItem.left)
            assertEquals(294.92f, wideItem.width, absoluteTolerance = 1f)
        }

    @Test
    fun pendingModalSelectionSurvivesAResizeIntoPersistentNavigation() = runComposeUiTest {
        var navigation by mutableStateOf(AppNavigationLayout.ModalSidebar)
        var selectedItemId by mutableStateOf("create")
        val controller = DrawerController(initiallyOpen = true)
        mainClock.autoAdvance = false

        setContent {
            MaterialTheme {
                AdaptiveNavigation(
                    navigation = navigation,
                    items = sidebarPrimaryItems().dropLast(1),
                    footerItems = sidebarPrimaryItems().takeLast(1),
                    selectedItemId = selectedItemId,
                    onItemClick = { selectedItemId = it.id },
                    drawerController = controller,
                    modifier = Modifier.requiredSize(width = 840.dp, height = 720.dp),
                    content = { Box(Modifier.fillMaxSize()) },
                )
            }
        }

        mainClock.advanceTimeBy(181)
        onNodeWithContentDescription("Models").performClick()

        runOnIdle {
            assertEquals(
                "models",
                selectedItemId,
                "Selection must update in the same event that begins closing the sidebar",
            )
            assertFalse(controller.isOpen)
        }

        runOnIdle { navigation = AppNavigationLayout.Rail }
        mainClock.advanceTimeBy(181)
        mainClock.advanceTimeByFrame()

        runOnIdle { assertEquals("models", selectedItemId) }
        onNodeWithContentDescription("Models, selected").assertIsDisplayed()
    }

    @Test
    fun persistentNavigationConsumesTheLeadingSafeInsetExactlyOnce() = runComposeUiTest {
        var navigation by mutableStateOf(AppNavigationLayout.Rail)

        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    val safeInsets = WindowInsets(left = 32.dp)
                    AdaptiveNavigation(
                        navigation = navigation,
                        items = sidebarPrimaryItems().dropLast(1),
                        footerItems = sidebarPrimaryItems().takeLast(1),
                        selectedItemId = "create",
                        onItemClick = {},
                        navigationInsets = safeInsets,
                        modifier = Modifier.requiredSize(width = 840.dp, height = 720.dp),
                        content = {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(safeInsets.only(WindowInsetsSides.Start)),
                            ) {
                                Box(Modifier.fillMaxSize().testTag("safe-route-content"))
                            }
                        },
                    )
                }
            }
        }

        val railItem = onNodeWithContentDescription("Chat, selected")
            .fetchSemanticsNode().boundsInRoot
        val railContent = onNodeWithTag("safe-route-content")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(railItem.left >= 40f)
        assertEquals(112f, railContent.left)

        runOnIdle { navigation = AppNavigationLayout.Sidebar }
        val sidebarItem = onNodeWithContentDescription("Chat, selected")
            .fetchSemanticsNode().boundsInRoot
        val sidebarContent = onNodeWithTag("safe-route-content")
            .fetchSemanticsNode().boundsInRoot
        assertTrue(sidebarItem.left >= 40f)
        assertEquals(288f, sidebarContent.left)
    }

    @Test
    fun backClosesTheModalSidebarBeforeFallingBackToRouteNavigation() = runComposeUiTest {
        val controller = DrawerController()
        val input = DirectNavigationEventInput()
        var fallbackCount = 0
        val dispatcher = NavigationEventDispatcher { fallbackCount += 1 }.also {
            it.addInput(input)
        }
        val owner = object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = dispatcher
        }

        setContent {
            CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) {
                MaterialTheme {
                    AdaptiveNavigation(
                        navigation = AppNavigationLayout.ModalSidebar,
                        items = sidebarPrimaryItems().dropLast(1),
                        footerItems = sidebarPrimaryItems().takeLast(1),
                        selectedItemId = "create",
                        onItemClick = {},
                        drawerController = controller,
                        modifier = Modifier.requiredSize(width = 420.dp, height = 720.dp),
                        content = { Box(Modifier.fillMaxSize()) },
                    )
                }
            }
        }

        runOnIdle { controller.open() }
        waitForIdle()
        runOnIdle { input.backCompleted() }
        runOnIdle {
            assertFalse(controller.isOpen)
            assertEquals(0, fallbackCount)
        }

        waitForIdle()
        runOnIdle { input.backCompleted() }
        runOnIdle { assertEquals(1, fallbackCount) }
    }

    @Test
    fun reducedMotionKeepsTheModalPanelStationaryAndSettlesWithinNinetyMillis() =
        runComposeUiTest {
            val controller = DrawerController()
            mainClock.autoAdvance = false

            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalAuroraMotionPolicy provides auroraMotionPolicy(durationScale = 0f),
                ) {
                    MaterialTheme {
                        AdaptiveNavigation(
                            navigation = AppNavigationLayout.ModalSidebar,
                            items = sidebarPrimaryItems().dropLast(1),
                            footerItems = sidebarPrimaryItems().takeLast(1),
                            selectedItemId = "create",
                            onItemClick = {},
                            drawerController = controller,
                            modifier = Modifier.requiredSize(width = 420.dp, height = 720.dp),
                            content = { Box(Modifier.fillMaxSize()) },
                        )
                    }
                }
            }

            runOnIdle { controller.open() }
            mainClock.advanceTimeByFrame()
            val enteringLeft = onNodeWithContentDescription("Chat, selected")
                .fetchSemanticsNode().boundsInRoot.left
            mainClock.advanceTimeBy(45)
            val midpointLeft = onNodeWithContentDescription("Chat, selected")
                .fetchSemanticsNode().boundsInRoot.left
            assertTrue(enteringLeft >= 0f)
            assertEquals(enteringLeft, midpointLeft)

            mainClock.advanceTimeBy(46)
            mainClock.advanceTimeByFrame()
            onNodeWithContentDescription("Chat, selected").assertIsDisplayed()
            assertTrue(
                onNodeWithContentDescription("Chat, selected")
                    .fetchSemanticsNode().boundsInRoot.left >= 0f,
            )

            val motion = sidebarMotionSpec(auroraMotionPolicy(durationScale = 0f))
            assertEquals(90, motion.panelDurationMillis)
            assertEquals(90, motion.scrimDurationMillis)
            assertFalse(motion.spatialMovementEnabled)
        }
}

private fun sidebarPrimaryItems() = listOf(
    DrawerItem("create", "Chat", Icons.Default.ChatBubbleOutline),
    DrawerItem("models", "Models", Icons.Default.Storage),
    DrawerItem("settings", "Settings", Icons.Default.Settings),
)
