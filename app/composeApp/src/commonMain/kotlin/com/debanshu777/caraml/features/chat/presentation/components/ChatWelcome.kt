package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandHorizon
import com.debanshu777.caraml.core.ui.components.BrandNavigationButton
import com.debanshu777.caraml.core.ui.components.BrandPalAppearance
import com.debanshu777.caraml.core.ui.components.CommandSurface
import com.debanshu777.caraml.core.ui.components.LocalCompactImeLayout
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.features.chat.presentation.emptyStateCopy

@Composable
internal fun CreateWelcome(mode: GenerationMode, compact: Boolean) {
    val copy = emptyStateCopy(mode)
    val appearance = when (mode) {
        GenerationMode.Text -> BrandPalAppearance.Write
        GenerationMode.Image -> BrandPalAppearance.Imagine
        GenerationMode.Video -> BrandPalAppearance.Animate
    }
    val largeText = LocalDensity.current.fontScale >= 1.5f
    Column(
        Modifier.fillMaxWidth().testTag("create-empty-state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!LocalCompactImeLayout.current) {
            val height = when {
                compact -> 76.dp
                largeText -> 94.dp
                else -> 148.dp
            }
            BrandHorizon(
                appearance,
                Modifier.widthIn(max = if (compact) 220.dp else 510.dp).fillMaxWidth().height(height),
                palModifier = Modifier.testTag("chat-empty-pal").then(if (compact) Modifier.size(48.dp) else Modifier),
            )
        }
        Text(
            copy.title,
            style = (if (largeText) AppTheme.typography.heading24 else AppTheme.typography.heroTitle)
                .copy(letterSpacing = (-.7).sp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            color = AppTheme.colors.onSurface,
            modifier = Modifier.testTag("chat-empty-title"),
        )
        Text(copy.supportingText, style = AppTheme.typography.bodyBase,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = AppTheme.colors.onSurface.copy(alpha = .78f))
    }
}

@Composable
internal fun CreateModelPrompt(mode: GenerationMode, onBrowseModels: () -> Unit) {
    CommandSurface(focused = false, active = false, contentPadding = PaddingValues(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Choose a local ${when (mode) { GenerationMode.Text -> "language"; GenerationMode.Image -> "image"; GenerationMode.Video -> "video" }} model to begin.",
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
            )
            BrandButton(onClick = onBrowseModels, modifier = Modifier.heightIn(min = 44.dp)) {
                Text("Browse models")
                Spacer(Modifier.size(8.dp))
                Icon(AppIcons.Forward, contentDescription = null, modifier = Modifier.size(ChatIconSize))
            }
        }
    }
}

@Composable
internal fun WelcomeAction(label: String, icon: ImageVector, tag: String, iconOnly: Boolean = false, onClick: () -> Unit) {
    if (iconOnly || LocalDensity.current.fontScale >= 1.5f) {
        BrandNavigationButton(onClick, Modifier.testTag(tag), icon, label)
        return
    }
    TextButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag).widthIn(max = 154.dp).heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        Icon(icon, null, Modifier.size(17.dp), tint = AppTheme.actionColor)
        Spacer(Modifier.size(6.dp))
        Text(label, style = AppTheme.typography.labelBase, color = AppTheme.actionColor)
    }
}

@Composable
internal fun SuggestedPrompts(
    mode: GenerationMode,
    page: Int,
    onPageChange: (Int) -> Unit,
    onChoose: (String) -> Unit,
) {
    val prompts = remember(mode, page) { starterIdeas(mode, page) }
    val motion = AppTheme.motion.spatialTransitionsEnabled
    val arrival = remember(mode, page, motion) { Animatable(if (motion) 0f else 1f) }
    LaunchedEffect(arrival) { if (motion) arrival.animateTo(1f, tween(220)) }
    val colors = AppTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Try an idea", Modifier.weight(1f), style = AppTheme.typography.sectionTitle, color = colors.onSurface)
            WelcomeAction("Shuffle", AppIcons.Refresh, "shuffle-ideas") {
                onPageChange((page + 1) % IdeaPageCount)
            }
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            prompts.forEachIndexed { index, idea ->
                Row(
                    Modifier.fillMaxWidth().clip(AppTheme.shapes.medium)
                        .clickable(role = Role.Button, onClickLabel = "Use as a draft") { onChoose(idea.prompt) }
                        .heightIn(min = 62.dp).padding(horizontal = 4.dp, vertical = 8.dp)
                        .graphicsLayer {
                            val t = (arrival.value * 1.2f - index * .1f).coerceIn(0f, 1f)
                            alpha = .48f + t * .52f
                            translationY = (1f - t) * 8.dp.toPx()
                        },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    IdeaStamp(idea.subject)
                    Text(idea.title, Modifier.weight(1f), style = AppTheme.typography.conversationBody, color = colors.onSurface)
                    Icon(AppIcons.Forward, null, Modifier.size(ChatIconSize).rotate(-45f), tint = colors.onSurfaceVariant)
                }
                if (index < prompts.lastIndex) {
                    Spacer(Modifier.fillMaxWidth().padding(start = 66.dp).height(1.dp)
                        .background(colors.onSurface.copy(alpha = .10f)))
                }
            }
        }
    }
}
