package com.debanshu777.caraml.core.drawer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.theme.AuroraSurfaceLevel
import com.debanshu777.caraml.core.ui.components.CaraMLPane
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.layout.AppNavigationLayout

@Composable
fun AppNavigationPanel(
    items: List<DrawerItem>,
    selectedItemId: String?,
    compact: Boolean,
    onItemClick: (DrawerItem) -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = WindowInsets(0),
    contentInsetSides: WindowInsetsSides = WindowInsetsSides.Top,
    surfaceLevel: AuroraSurfaceLevel = AuroraSurfaceLevel.Recessed,
    footerItems: List<DrawerItem> = emptyList(),
    onFooterItemClick: (DrawerItem) -> Unit = onItemClick,
    shape: Shape = RectangleShape,
    onClose: (() -> Unit)? = null,
    closeFocusRequester: FocusRequester? = null,
    navigationItemsWidth: Dp? = null,
    shortHeight: Boolean = false,
    historyContent: (@Composable () -> Unit)? = null,
) {
    val modal = onClose != null
    val hasHistory = !compact && historyContent != null
    val fixedHeader = shortHeight || (modal && hasHistory)
    // The modal backdrop spans the viewport, but interactive rows must end before the preview.
    val itemBounds = Modifier
        .padding(start = if (modal) 19.dp else 14.dp, end = if (modal) 0.dp else 14.dp)
        .then(navigationItemsWidth?.let { Modifier.width(it) } ?: Modifier.fillMaxWidth())
    val accent = AppTheme.brandColors.accent
    val panelBackground = if (!AppTheme.softEffects) Modifier.background(AppTheme.colors.background) else if (modal) {
        Modifier.background(AppTheme.colors.background).drawWithCache {
            val glow = Brush.radialGradient(
                0f to accent.copy(alpha = .17f),
                .65f to Color.Transparent,
                1f to Color.Transparent,
                center = Offset.Zero,
                radius = (size.height * 1.414214f).coerceAtLeast(1f),
            )
            onDrawBehind {
                // CSS's corner ellipse scales with both dimensions of the full sidebar.
                withTransform({ scale(size.width / size.height.coerceAtLeast(1f), 1f, Offset.Zero) }) {
                    drawRect(glow, size = Size(size.height, size.height))
                }
            }
        }
    } else {
        Modifier.background(Brush.verticalGradient(listOf(
            accent.copy(alpha = .09f),
            Color.Transparent,
            Color.Transparent,
        )))
    }
    CaraMLPane(
        modifier = modifier.fillMaxHeight(),
        level = surfaceLevel,
        shape = shape,
        showBorder = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(panelBackground)
                .windowInsetsPadding(contentInsets.only(contentInsetSides)),
        ) {
            val headerContent: @Composable () -> Unit = {
                if (!compact) {
                    Row(
                        modifier = itemBounds
                            .padding(
                                top = if (shortHeight) 0.dp else 12.dp,
                                bottom = if (shortHeight) 0.dp else 10.dp,
                            )
                            .heightIn(min = AppTheme.buttons.minimumTarget)
                            .then(if (onClose == null) Modifier else Modifier
                                .then(closeFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                                .clickable(role = Role.Button, onClick = onClose)
                                .semantics { contentDescription = "Close navigation menu" }),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp),
                    ) {
                        SidebarBrandMark()
                        Text(
                            text = "CaraML",
                            modifier = Modifier.weight(1f),
                            style = AppTheme.typography.sidebarWordmark25,
                            color = AppTheme.colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.padding(top = AppTheme.spacing.spacing16))
                }
            }
            if (fixedHeader) headerContent()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (!fixedHeader) headerContent()

                items.forEach { item ->
                    DrawerItemView(
                        item = item,
                        selected = item.id == selectedItemId,
                        showLabel = !compact,
                        dense = shortHeight,
                        onClick = { onItemClick(item) },
                        modifier = itemBounds
                            .padding(
                                top = if (modal || hasHistory) 0.dp else 6.dp,
                                bottom = when {
                                    hasHistory -> 2.dp
                                    shortHeight -> 4.dp
                                    modal -> 12.dp
                                    else -> 6.dp
                                },
                            ),
                    )
                }

                if (!compact && historyContent != null) {
                    Column(modifier = itemBounds.padding(top = 12.dp, bottom = 8.dp)) {
                        historyContent()
                    }
                }
            }

            if (footerItems.isNotEmpty()) {
                HorizontalDivider(
                    modifier = itemBounds.padding(vertical = if (shortHeight || compact) 4.dp else 8.dp),
                    color = AppTheme.colors.outlineVariant.copy(alpha = .5f),
                )
                val history = footerItems.first().takeIf { !compact && it.id == "history" }
                val actions: @Composable () -> Unit = {
                    footerItems.forEach { item ->
                        if (item == history) return@forEach
                        SidebarIconAction(
                            label = item.title,
                            icon = item.icon,
                            selected = item.id == selectedItemId,
                            onClick = { onFooterItemClick(item) },
                        )
                    }
                }
                if (history != null) {
                    Row(itemBounds, verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f).heightIn(min = AppTheme.buttons.minimumTarget)
                                .clip(AppTheme.shapes.medium)
                                .background(if (selectedItemId == history.id) AppTheme.colors.primary.copy(alpha = .17f)
                                    else Color.Transparent)
                                .selectable(selectedItemId == history.id, role = Role.Button) { onFooterItemClick(history) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(history.title, Modifier.weight(1f, fill = false),
                                style = AppTheme.typography.sidebarLabel16, color = AppTheme.actionColor)
                            Icon(AppIcons.Forward, null, Modifier.size(18.dp), tint = AppTheme.actionColor)
                        }
                        actions()
                    }
                } else if (compact) {
                    Column(modifier = itemBounds, horizontalAlignment = Alignment.CenterHorizontally) { actions() }
                } else {
                    Row(modifier = itemBounds, horizontalArrangement = Arrangement.SpaceBetween) { actions() }
                }
            }
            Spacer(modifier = Modifier.height(if (modal && !shortHeight && !hasHistory) 30.dp else 8.dp))
        }
    }
}

@Composable
private fun SidebarBrandMark() {
    val accent = AppTheme.brandColors.accent
    val ink = AppTheme.brandColors.ink
    val accentLuminance = accent.luminance()
    val inkLuminance = ink.luminance()
    val inkContrast = (maxOf(accentLuminance, inkLuminance) + .05f) / (minOf(accentLuminance, inkLuminance) + .05f)
    val eyeColor = if (inkContrast >= 1.05f / (accentLuminance + .05f)) ink else Color.White
    Canvas(Modifier.size(25.dp, 26.dp).graphicsLayer { rotationZ = -8f }.clearAndSetSemantics { }) {
        val body = Path().apply {
            addRoundRect(RoundRect(
                left = 0f, top = 0f, right = size.width, bottom = size.height,
                topLeftCornerRadius = CornerRadius(8.dp.toPx()),
                topRightCornerRadius = CornerRadius(10.dp.toPx()),
                bottomRightCornerRadius = CornerRadius(10.dp.toPx()),
                bottomLeftCornerRadius = CornerRadius(4.dp.toPx()),
            ))
        }
        drawPath(body, accent)
        listOf(7.dp, 15.dp).forEach { x ->
            drawRoundRect(eyeColor, Offset(x.toPx(), 9.dp.toPx()), Size(4.dp.toPx(), 7.dp.toPx()), CornerRadius(4.dp.toPx()))
        }
    }
}

/** Scale and round the entire page without cutting into its header or bottom controls. */
private class SidebarPageShape(
    private val reveal: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val radius = with(density) { 31.dp.toPx() * reveal }
        return Outline.Rounded(RoundRect(Rect(0f, 0f, size.width, size.height), CornerRadius(radius)))
    }
}

@Composable
fun AdaptiveNavigation(
    navigation: AppNavigationLayout,
    items: List<DrawerItem>,
    selectedItemId: String?,
    onItemClick: (DrawerItem) -> Unit,
    modifier: Modifier = Modifier,
    navigationInsets: WindowInsets = WindowInsets.safeDrawing,
    footerItems: List<DrawerItem> = emptyList(),
    onFooterItemClick: (DrawerItem) -> Unit = onItemClick,
    drawerController: DrawerController? = null,
    historyContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val effectiveDrawerController = drawerController ?: remember { DrawerController() }
    // Keep one saved-state identity for the route subtree across modal/rail/sidebar
    // call sites, including recreation at a different window width after rotation.
    val contentState = rememberSaveableStateHolder()
    val currentContent by rememberUpdatedState(content)
    val retainedContent = remember(contentState) {
        movableContentOf {
            contentState.SaveableStateProvider("navigation-content") { currentContent() }
        }
    }
    // The closed drawer releases its composition. Keep the user's disclosure choice across opens.
    val currentHistory by rememberUpdatedState(historyContent)
    val retainedHistory = if (historyContent == null) null else remember(contentState) {
        movableContentOf {
            contentState.SaveableStateProvider("navigation-history") { currentHistory?.invoke() }
        }
    }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val leadingInsets = navigationInsets.only(WindowInsetsSides.Start)
    // Extend the painted panel into the safe area without shifting the whole window.
    val leadingInset = with(density) {
        (leadingInsets.getLeft(density, layoutDirection) +
            leadingInsets.getRight(density, layoutDirection)).toDp()
    }
    LaunchedEffect(navigation) {
        if (navigation != AppNavigationLayout.ModalSidebar) {
            effectiveDrawerController.close()
        }
    }

    when (navigation) {
        AppNavigationLayout.ModalSidebar -> ModalSidebarNavigation(
            controller = effectiveDrawerController,
            items = items,
            footerItems = footerItems,
            historyContent = retainedHistory,
            selectedItemId = selectedItemId,
            onItemClick = onItemClick,
            onFooterItemClick = onFooterItemClick,
            navigationInsets = navigationInsets,
            modifier = modifier,
            content = retainedContent,
        )

        AppNavigationLayout.Rail -> Row(
            modifier = modifier.fillMaxSize(),
        ) {
            AppNavigationPanel(
                items = items,
                footerItems = footerItems,
                selectedItemId = selectedItemId,
                compact = true,
                onItemClick = onItemClick,
                onFooterItemClick = onFooterItemClick,
                modifier = Modifier.width(AppTheme.dimensions.size80 + leadingInset),
                contentInsets = navigationInsets,
                contentInsetSides = WindowInsetsSides.Vertical + WindowInsetsSides.Start,
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(1f)
                    .consumeWindowInsets(leadingInsets),
            ) {
                retainedContent()
            }
        }

        AppNavigationLayout.Sidebar -> Row(
            modifier = modifier.fillMaxSize(),
        ) {
            AppNavigationPanel(
                items = items,
                footerItems = footerItems,
                selectedItemId = selectedItemId,
                compact = false,
                historyContent = retainedHistory,
                onItemClick = onItemClick,
                onFooterItemClick = onFooterItemClick,
                modifier = Modifier.width(AppTheme.dimensions.size256 + leadingInset),
                contentInsets = navigationInsets,
                contentInsetSides = WindowInsetsSides.Vertical + WindowInsetsSides.Start,
            )
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .weight(1f)
                    .consumeWindowInsets(leadingInsets),
            ) {
                retainedContent()
            }
        }
    }
}

/** Includes the closing animation, when the page is still a scaled preview. */
internal val LocalDrawerVisible = compositionLocalOf { false }

@Composable
private fun ModalSidebarNavigation(
    controller: DrawerController,
    items: List<DrawerItem>,
    footerItems: List<DrawerItem>,
    historyContent: (@Composable () -> Unit)?,
    selectedItemId: String?,
    onItemClick: (DrawerItem) -> Unit,
    onFooterItemClick: (DrawerItem) -> Unit,
    navigationInsets: WindowInsets,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val progress = animateFloatAsState(
        targetValue = if (controller.isOpen) 1f else 0f,
        animationSpec = AppTheme.motion.drawerRevealSpec(opening = controller.isOpen),
        label = "Sidebar reveal",
    )
    val animatingOrOpen by remember(progress) { derivedStateOf { progress.value > 0f } }
    val showPanel = controller.isOpen || animatingOrOpen
    val closeFocusRequester = remember { FocusRequester() }
    val contentFocusRequester = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val returnFocus = remember(selectedItemId) { mutableStateOf(false) }
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val softEffects = AppTheme.softEffects
    val keyboard = LocalSoftwareKeyboardController.current
    val windowSize = LocalWindowInfo.current.containerSize
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    val selectAndClose: ((DrawerItem) -> Unit) -> (DrawerItem) -> Unit = { action ->
        { item ->
            action(item)
            controller.close()
        }
    }

    LaunchedEffect(controller.isOpen) {
        if (controller.isOpen) {
            // A dismissed text field can still own focus. Restoring it after a touch
            // would summon the keyboard again, even when returning to a different page.
            returnFocus.value = inputMode.inputMode == InputMode.Keyboard &&
                contentFocusRequester.saveFocusedChild()
            closeFocusRequester.requestFocus()
        } else if (returnFocus.value) {
            returnFocus.value = false
            contentFocusRequester.restoreFocusedChild()
        }
    }
    LaunchedEffect(controller.isOpen, windowSize) {
        if (controller.isOpen) keyboard?.hide()
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .background(AppTheme.colors.surfaceContainerLow)
            .focusProperties {
                onExit = {
                    if (controller.isOpen) closeFocusRequester.requestFocus()
                }
            }
            .focusGroup()
            .onPreviewKeyEvent { event ->
                if (controller.isOpen && event.type == KeyEventType.KeyUp && event.key == Key.Escape) {
                    controller.close()
                    true
                } else {
                    false
                }
            },
    ) {
        NavigationBackHandler(
            state = backState,
            isBackEnabled = controller.isOpen,
            onBackCompleted = controller::close,
        )

        // A closed drawer never needs the keyboard's animated bottom inset.
        val topInset = if (showPanel) navigationInsets.getTop(density).toFloat() else 0f
        val bottomInset = if (showPanel) navigationInsets.getBottom(density).toFloat() else 0f
        val safeWidth = maxWidth - with(density) {
            (navigationInsets.getLeft(density, layoutDirection) + navigationInsets.getRight(density, layoutDirection)).toDp()
        }
        val navigationItemsWidth = ((safeWidth - 38.dp) * .66f - 10.dp).coerceAtLeast(0.dp)
        val leadingInset = with(density) {
            if (layoutDirection == LayoutDirection.Ltr) navigationInsets.getLeft(density, layoutDirection).toDp()
            else navigationInsets.getRight(density, layoutDirection).toDp()
        }
        // Panel widths are inside the safe area; the preview boundary must start
        // in that same coordinate system on either camera-cutout edge.
        val revealedSafeWidth = safeWidth * .66f
        val translation = with(density) { (leadingInset + revealedSafeWidth).toPx() } *
            if (layoutDirection == LayoutDirection.Ltr) 1f else -1f
        val fullHeight = with(density) { maxHeight.toPx() }
        val safeHeight = (fullHeight - topInset - bottomInset).coerceAtLeast(0f)
        val openPageScale = if (fullHeight > 0f) .8f * safeHeight / fullHeight else .8f
        if (showPanel) {
            AppNavigationPanel(
                items = items,
                footerItems = footerItems,
                selectedItemId = selectedItemId,
                compact = false,
                historyContent = historyContent,
                onItemClick = selectAndClose(onItemClick),
                onFooterItemClick = selectAndClose(onFooterItemClick),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.CenterStart)
                    .testTag("modal-sidebar-panel")
                    .focusProperties {
                        onEnter = { if (!controller.isOpen) cancelFocusChange() }
                    }
                    .focusGroup()
                    .then(
                        if (controller.isOpen) {
                            Modifier.semantics {
                                paneTitle = "Navigation menu"
                                dismiss { controller.close(); true }
                            }
                        } else {
                            Modifier.clearAndSetSemantics { }
                        },
                    ),
                contentInsets = navigationInsets,
                contentInsetSides = WindowInsetsSides.Vertical + WindowInsetsSides.Horizontal,
                shape = RectangleShape,
                onClose = controller::close,
                closeFocusRequester = closeFocusRequester,
                navigationItemsWidth = navigationItemsWidth,
                shortHeight = with(density) { safeHeight.toDp() } < 400.dp,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val reveal = progress.value
                    translationX = translation * reveal
                    // Preserve a single coordinate system for the page, its chrome, and safe insets.
                    translationY = (topInset - bottomInset) * .5f * reveal
                    scaleX = 1f - (1f - openPageScale) * reveal
                    scaleY = 1f - (1f - openPageScale) * reveal
                    transformOrigin = TransformOrigin(
                        pivotFractionX = if (layoutDirection == LayoutDirection.Ltr) 0f else 1f,
                        pivotFractionY = 0.5f,
                    )
                    shape = if (reveal > 0f) SidebarPageShape(reveal) else RectangleShape
                    clip = reveal > 0f
                    shadowElevation = if (softEffects) 24.dp.toPx() * reveal else 0f
                }
                .testTag("sidebar-page-surface")
                .background(AppTheme.colors.background),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(contentFocusRequester)
                    .focusProperties {
                        onEnter = { if (controller.isOpen) cancelFocusChange() }
                    }
                    .focusGroup()
                    .then(if (controller.isOpen) Modifier.clearAndSetSemantics { } else Modifier),
            ) {
                CompositionLocalProvider(LocalDrawerVisible provides showPanel, content = content)
            }
            if (showPanel) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("modal-sidebar-scrim")
                        .clickable(
                            enabled = controller.isOpen,
                            role = Role.Button,
                            onClickLabel = "Dismiss navigation menu",
                            onClick = controller::close,
                        )
                        .then(
                            if (controller.isOpen) {
                                Modifier.semantics(mergeDescendants = true) {
                                    contentDescription = "Dismiss navigation menu"
                                }
                            } else {
                                Modifier.clearAndSetSemantics { }
                            },
                        ),
                )
            }
        }
    }
}
