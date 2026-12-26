package com.debanshu777.caraml.features.modelhub.presentation.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.rating.ui.formatBytesHuman
import com.debanshu777.caraml.core.recommendation.LlmRunPlan
import com.debanshu777.caraml.core.recommendation.OptimizationPriority
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.modelhub.domain.DescriptorState
import com.debanshu777.caraml.features.modelhub.domain.RecommendedModelUiState
import com.debanshu777.caraml.features.modelhub.presentation.search.components.ModelHubAction

/** The caller owns the ranked candidate and preference. This row never starts a transfer. */
@Composable
internal fun ModelSuggestion(
    candidate: RecommendedModelUiState?,
    priority: OptimizationPriority?,
    onPriority: (OptimizationPriority?) -> Unit,
    onOpen: () -> Unit,
    onExplain: () -> Unit,
    modifier: Modifier = Modifier,
    noMatchReason: String? = null,
) {
    val assessed = candidate?.descriptorState == DescriptorState.ASSESSED && candidate.personalizedResult != null
    val variant = if (assessed) candidate?.selectedVariantName else candidate?.provisionalVariantName
    val model = candidate?.repositoryId
    val spacing = AppTheme.spacing
    Column(
        modifier.fillMaxWidth().testTag("model-suggestion"),
        verticalArrangement = Arrangement.spacedBy(spacing.spacing4),
    ) {
        PriorityPicker(
            title = if (candidate?.browseFit != null && !assessed) "Possible fit" else "For this device",
            priority = priority,
            onPriority = onPriority,
        )
        if (candidate == null || model.isNullOrBlank() || variant.isNullOrBlank()) {
            Text(
                noMatchReason ?: "No clear match among the loaded models yet.",
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurfaceVariant,
                modifier = Modifier.padding(bottom = spacing.spacing8),
            )
        } else {
            Text(
                model, style = AppTheme.typography.itemTitle, color = AppTheme.colors.onSurface,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                variant, style = AppTheme.typography.labelBase, color = AppTheme.colors.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
            )
            val evidence = remember(candidate) { candidate.suggestionEvidence() }
            Text(evidence, style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.spacing8),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                ModelHubAction("View model", onOpen, Modifier.testTag("suggestion-open"))
                if (assessed) {
                    TextButton(onClick = onExplain, modifier = Modifier.heightIn(min = spacing.spacing48)) {
                        Text("Why this model?", color = AppTheme.actionColor)
                    }
                }
            }
        }
        HorizontalDivider(color = AppTheme.colors.outlineVariant)
    }
}

private fun RecommendedModelUiState.suggestionEvidence(): String {
    browseFit?.takeIf { descriptorState == DescriptorState.NEEDS_INFORMATION }?.let { estimate ->
        val size = estimate.downloadBytes?.takeIf { it > 0 }?.let { "${formatBytesHuman(it)} download. " }.orEmpty()
        return "${size}Memory and storage likely fit. Compatibility is unverified."
    }
    val assessment = personalizedResult?.selectedPlanAssessment
    val plan = personalizedResult?.selectedPlan as? LlmRunPlan
    // A discrete GPU and host RAM have separate budgets. Never compare one pool against another.
    val (memory, budget, pool) = when {
        assessment?.sharedMemoryBytes != null ->
            Triple(assessment.sharedMemoryBytes, objectiveAssessment?.baseSharedBudgetBytes, "shared memory")
        assessment?.gpuMemoryBytes != null ->
            Triple(assessment.gpuMemoryBytes, objectiveAssessment?.baseGpuBudgetBytes, "GPU memory")
        else -> Triple(assessment?.hostMemoryBytes, objectiveAssessment?.baseHostBudgetBytes, "RAM")
    }
    return listOfNotNull(
        memory?.likelyBytes?.takeIf { it > 0 }?.let {
            val available = budget?.takeIf { bytes -> bytes > 0 }
                ?.let { bytes -> " · ${formatBytesHuman(bytes)} available" }.orEmpty()
            "${formatBytesHuman(it)} $pool estimated$available"
        },
        plan?.let { "${it.backend.name} · ${it.contextTokens} context tokens" },
    ).joinToString(" · ").ifBlank { "Based on your device and model preferences." }
}

@Composable
private fun PriorityPicker(
    title: String,
    priority: OptimizationPriority?,
    onPriority: (OptimizationPriority?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title, style = AppTheme.typography.labelLarge, color = AppTheme.colors.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.heightIn(min = AppTheme.spacing.spacing48).testTag("suggestion-priority")
                .semantics { stateDescription = if (expanded) "Priority expanded" else "Priority collapsed" },
        ) {
            Text(
                if (expanded) "Priority" else priority?.label() ?: "Saved priority",
                color = AppTheme.actionColor, style = AppTheme.typography.labelBase,
            )
            Icon(
                AppIcons.ChevronDown, null, tint = AppTheme.actionColor,
                modifier = Modifier.size(18.dp).rotate(if (expanded) 180f else 0f),
            )
        }
    }
    if (!expanded) return
    Text(
        "This only ranks assessed models while browsing. Nothing downloads automatically.",
        style = AppTheme.typography.bodySmall, color = AppTheme.colors.onSurfaceVariant,
    )
    FlowRow(
        Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12),
    ) {
        for (option in OptimizationPriority.entries + null) {
            val selected = priority == option
            Row(
                Modifier.heightIn(min = AppTheme.spacing.spacing48)
                    .selectable(selected, role = Role.RadioButton, onClick = {
                        expanded = false
                        onPriority(option)
                    }),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
            ) {
                RadioButton(selected = selected, onClick = null)
                Text(option?.label() ?: "Use saved", style = AppTheme.typography.labelBase, color = AppTheme.colors.onSurface)
            }
        }
    }
}

private fun OptimizationPriority.label(): String = when (this) {
    OptimizationPriority.SPEED_EFFICIENCY -> "Quick replies"
    OptimizationPriority.BALANCED -> "Balanced"
    OptimizationPriority.QUALITY_CONTEXT -> "More context"
}
