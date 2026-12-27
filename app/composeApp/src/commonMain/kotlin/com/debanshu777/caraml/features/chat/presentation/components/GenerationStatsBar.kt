package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.chat.data.LiveGenerationStats
import com.debanshu777.caraml.features.chat.presentation.components.providers.LiveGenerationStatsPreviewProvider
import kotlin.math.round

@Preview
@Composable
private fun GenerationStatsBarPreview(
    @PreviewParameter(LiveGenerationStatsPreviewProvider::class) stats: LiveGenerationStats
) {
    MaterialTheme {
        Surface {
            GenerationStatsBar(stats.outputTokenCount, stats.tokensPerSecond)
        }
    }
}

internal fun tokenLabel(count: Int) = if (count == 1) "1 token" else "$count tokens"

@Composable
internal fun ReplyMetrics(count: Int, expanded: Boolean, onToggle: () -> Unit) {
    TextButton(
        onClick = onToggle,
        modifier = Modifier.testTag("chat-reply-metrics").heightIn(min = 48.dp).semantics {
            contentDescription = if (expanded) "Hide stats" else "Show stats, ${tokenLabel(count)} including reasoning"
            stateDescription = if (expanded) "Expanded" else "Collapsed"
        },
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
        val ink = if (expanded) AppTheme.actionColor else AppTheme.colors.onSurfaceVariant
        if (expanded) Icon(AppIcons.ChevronDown, null, Modifier.size(ChatIconSize).rotate(180f), tint = ink)
        else Icon(AppIcons.Chart, null, Modifier.size(ChatIconSize), tint = ink)
        Spacer(Modifier.width(6.dp))
        // Reserve five digits so advancing the count never shifts the chart or its target.
        Text(if (expanded) "Hide stats" else tokenLabel(count),
            style = AppTheme.typography.numeric12, color = ink, textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = with(LocalDensity.current) { 76.sp.toDp() }))
    }
}

@Composable
internal fun GenerationStatsBar(count: Int, tokensPerSecond: Double, modifier: Modifier = Modifier) {
    val ink = AppTheme.colors.onSurfaceVariant
    val style = AppTheme.typography.numeric12
    Row(
        modifier.fillMaxWidth().testTag("chat-stats-ribbon")
            .background(AppTheme.colors.surfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tokenLabel(count), style = style, color = ink, modifier = Modifier.weight(1f))
        if (tokensPerSecond.isFinite() && tokensPerSecond > 0) {
            val rate = round(tokensPerSecond * 10) / 10
            Text(
                if (rate > 0) "$rate tok/s" else "<0.1 tok/s",
                style = style, color = ink, textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).semantics {
                    contentDescription = if (rate > 0) "$rate tokens per second" else "Less than 0.1 tokens per second"
                },
            )
        }
    }
}
