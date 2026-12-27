package com.debanshu777.caraml.features.chat.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.chat.data.InferenceMetrics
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
            GenerationStatsBar(stats = stats, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun GenerationStatsBar(
    stats: LiveGenerationStats,
    modifier: Modifier = Modifier
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Live output", style = AppTheme.typography.labelSmall, color = AppTheme.colors.onSurfaceVariant)
        Text(tokenLabel(stats.outputTokenCount), style = AppTheme.typography.itemTitle)
        speedLabel(stats.tokensPerSecond)?.let { speed ->
            Text("$speed tok/s", style = AppTheme.typography.bodyBase,
                modifier = Modifier.semantics { contentDescription = "Generation speed $speed tokens per second" })
        }
    }
}

internal fun tokenLabel(count: Int) = if (count == 1) "1 token" else "$count tokens"

private fun speedLabel(rate: Double): Double? =
    (round(rate * 10) / 10).takeIf { it.isFinite() && it > 0 }

@Composable
internal fun ReplyMetrics(messageId: String, metrics: InferenceMetrics, modifier: Modifier = Modifier) {
    var open by rememberSaveable(messageId) { mutableStateOf(false) }
    val count = tokenLabel(metrics.tokenCount)
    val label = "Generation details, $count"
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterEnd) {
        val scale = LocalDensity.current.fontScale
        // Keep Copy and playback fixed even with a long count or enlarged text.
        val minLabelWidth = 44.dp + (count.length * 7).dp * scale
        val target = Modifier.testTag("chat-reply-metrics")
        if (maxWidth < minLabelWidth) {
            ChatIconAction(label, AppIcons.Chart, { open = true }, target)
        } else {
            TextButton(
                onClick = { open = true },
                modifier = target.heightIn(min = 48.dp).semantics { contentDescription = label },
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Icon(AppIcons.Chart, null, Modifier.size(ChatIconSize), tint = AppTheme.colors.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(count, style = AppTheme.typography.numeric12, color = AppTheme.colors.onSurfaceVariant)
            }
        }
    }
    if (open) {
        GenerationDetailsDialog(onDismiss = { open = false }) {
            Text(count, style = AppTheme.typography.itemTitle)
            speedLabel(metrics.tokensPerSecond)?.let { speed ->
                Text("$speed tok/s", style = AppTheme.typography.bodyBase)
            }
            if (metrics.generationTimeMs > 0) {
                val time = if (metrics.generationTimeMs < 1000) "${metrics.generationTimeMs} ms"
                    else "${round(metrics.generationTimeMs / 100.0) / 10} s"
                Text("$time from first to last token", style = AppTheme.typography.bodyBase)
            }
        }
    }
}

@Composable
internal fun GenerationDetailsDialog(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Generation details", style = AppTheme.typography.stateTitle) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)) {
                content()
                Text("Generated tokens include reasoning and the answer.", style = AppTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
