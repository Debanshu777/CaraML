package com.debanshu777.caraml.features.modelhub.presentation.search.components

import com.debanshu777.caraml.core.ui.icons.AppIcons
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelHubBrowseMode
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelOrdering
import com.debanshu777.caraml.sdk.discovery.huggingface.model.ModelSort
import com.debanshu777.caraml.sdk.discovery.huggingface.model.ParameterRange
import kotlin.math.roundToInt

/** One entry point for all Discover refinements, beside the pinned search field. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelHubFilterButton(
    mode: ModelHubBrowseMode,
    ordering: ModelOrdering,
    minParams: ParameterRange,
    maxParams: ParameterRange,
    onApply: (ModelHubBrowseMode, ModelOrdering, ParameterRange, ParameterRange) -> Unit,
    languageModelFormat: String = "gguf",
    onOpen: () -> Unit = {},
    onApplyWithFormat: ((ModelHubBrowseMode, ModelOrdering, ParameterRange, ParameterRange, String) -> Unit)? = null,
) {
    var visible by remember { mutableStateOf(false) }
    val count = effectiveModelFilterGroupCount(mode, languageModelFormat)
    ModelSearchAction(
        icon = AppIcons.Filters,
        iconSize = 20.dp,
        label = "Sort and filter models",
        badge = count,
        compactBadge = true,
        badgeDescription = "$count ${if (count == 1) "filter group" else "filter groups"}",
        modifier = Modifier.testTag("model-sort-filter-button"),
        onClick = {
            onOpen()
            visible = true
        },
    )
    if (!visible) return

    ModalBottomSheet(
        onDismissRequest = { visible = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        ModelHubFilterPanel(mode, ordering, minParams, maxParams, languageModelFormat) { selectedMode, selectedOrdering, selectedMin, selectedMax, format ->
            onApplyWithFormat?.invoke(selectedMode, selectedOrdering, selectedMin, selectedMax, format)
                ?: onApply(selectedMode, selectedOrdering, selectedMin, selectedMax)
            visible = false
        }
    }
}

/** Also rendered inline by compact layout fixtures, avoiding dialog-window test sizing. */
@Composable
internal fun ModelHubFilterPanel(
    mode: ModelHubBrowseMode,
    ordering: ModelOrdering,
    minParams: ParameterRange,
    maxParams: ParameterRange,
    languageModelFormat: String = "gguf",
    onApply: (ModelHubBrowseMode, ModelOrdering, ParameterRange, ParameterRange, String) -> Unit,
) {
    var draftMode by remember { mutableStateOf(mode) }
    var draftOrdering by remember { mutableStateOf(ordering) }
    var draftMin by remember { mutableStateOf(minParams) }
    var draftMax by remember { mutableStateOf(maxParams) }
    var draftFormat by remember { mutableStateOf(languageModelFormat) }
    var section by remember { mutableStateOf("Type") }
    val sections = listOf("Type", "Sort", "Size")
    Column(Modifier.fillMaxWidth().heightIn(max = 620.dp)) {
        val spacing = AppTheme.spacing
        Row(
            Modifier.fillMaxWidth().padding(horizontal = spacing.spacing12, vertical = spacing.spacing8),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Filters", style = AppTheme.typography.headingBase, modifier = Modifier.weight(1f))
            BrandButton(style = BrandButtonStyle.Secondary, onClick = {
                draftMode = ModelHubBrowseMode.LanguageModels
                draftOrdering = ModelOrdering.Server(ModelSort.TRENDING)
                draftMin = ParameterRange.ZERO
                draftMax = ParameterRange.SIX_B
                draftFormat = "gguf"
            }) { Text("Reset") }
        }
        // Measure header and Apply first; only the choices consume the remaining
        // sheet height. A fixed minimum here pushed Apply below landscape windows.
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false)
            .heightIn(max = AppTheme.dimensions.size440)) {
            val railWidth = (maxWidth * 0.32f).coerceAtMost(AppTheme.dimensions.size132)
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(railWidth).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    sections.forEach { item ->
                        FilterSection(item, section == item) { section = item }
                    }
                }
                Box(Modifier.fillMaxHeight().width(AppTheme.dimensions.size1).background(AppTheme.colors.outlineVariant.copy(alpha = .5f)))
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    FilterChoices(section, draftMode, draftOrdering, draftMin, draftMax, draftFormat,
                        { draftMode = it }, { draftOrdering = it },
                        { draftMin = it; if (draftMax.ordinal < it.ordinal) draftMax = it },
                        { draftMax = it; if (draftMin.ordinal > it.ordinal) draftMin = it },
                        { draftFormat = it })
                }
            }
        }
        HorizontalDivider(color = AppTheme.colors.outlineVariant.copy(alpha = .5f))
        BrandButton(
            onClick = { onApply(draftMode, draftOrdering, draftMin, draftMax, draftFormat) },
            modifier = Modifier.fillMaxWidth().padding(spacing.spacing12).heightIn(min = AppTheme.spacing.spacing48),
        ) { Text("View models") }
    }
}

@Composable
private fun FilterSection(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = AppTheme.dimensions.size56)
            .background(if (selected) AppTheme.colors.surfaceContainerHigh else Color.Transparent)
            .selectable(selected, onClick = onClick, role = Role.Tab),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(AppTheme.spacing.spacing4).height(AppTheme.dimensions.size56)
            .background(if (selected) AppTheme.colors.primary else Color.Transparent))
        Text(
            text = label,
            style = if (selected) AppTheme.typography.labelLarge else AppTheme.typography.bodyBase,
            color = if (selected) AppTheme.colors.onSurface else AppTheme.colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = AppTheme.spacing.spacing12, vertical = AppTheme.dimensions.size14),
        )
    }
}

@Composable
private fun FilterChoices(
    section: String,
    mode: ModelHubBrowseMode,
    ordering: ModelOrdering,
    min: ParameterRange,
    max: ParameterRange,
    format: String,
    onMode: (ModelHubBrowseMode) -> Unit,
    onOrdering: (ModelOrdering) -> Unit,
    onMin: (ParameterRange) -> Unit,
    onMax: (ParameterRange) -> Unit,
    onFormat: (String) -> Unit,
) {
    when (section) {
        "Type" -> {
            listOf(
                ModelHubBrowseMode.LanguageModels to "Text",
                ModelHubBrowseMode.DiffusionImage to "Image",
                ModelHubBrowseMode.DiffusionVideo to "Video",
            ).forEach { (value, label) -> FilterOption(label, value == mode) { onMode(value) } }
            if (mode == ModelHubBrowseMode.LanguageModels) {
                Spacer(Modifier.height(AppTheme.spacing.spacing12))
                Text(
                    "Format",
                    style = AppTheme.typography.headingXSmall,
                    modifier = Modifier.padding(horizontal = AppTheme.spacing.spacing16, vertical = AppTheme.spacing.spacing8),
                )
                listOf("gguf" to "GGUF", "onnx" to "ONNX").forEach { (value, label) ->
                    FilterOption(label, value == format) { onFormat(value) }
                }
            }
        }
        "Sort" -> {
            if (mode != ModelHubBrowseMode.LanguageModels) {
                Text("Sorting applies to the online text catalog.",
                    style = AppTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(AppTheme.spacing.spacing16))
            } else {
                listOf(
                    ModelOrdering.Server(ModelSort.TRENDING) to "Trending",
                    ModelOrdering.Server(ModelSort.DOWNLOADS) to "Most downloads",
                    ModelOrdering.Server(ModelSort.LIKES) to "Most liked",
                    ModelOrdering.Server(ModelSort.CREATED) to "Newest",
                    ModelOrdering.Server(ModelSort.MODIFIED) to "Recently updated",
                    ModelOrdering.Personalized to "Best fit among loaded",
                ).forEach { (value, label) -> FilterOption(label, value == ordering) { onOrdering(value) } }
            }
        }
        "Size" -> {
            if (mode != ModelHubBrowseMode.LanguageModels || format != "gguf") {
                Text("Parameter size filtering applies to GGUF models.",
                    style = AppTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(AppTheme.spacing.spacing16))
            } else {
                Column(Modifier.fillMaxWidth().padding(horizontal = AppTheme.spacing.spacing16, vertical = AppTheme.dimensions.size20),
                    verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12)) {
                    Text("Parameters", style = AppTheme.typography.headingXSmall)
                    Text("Minimum ${min.apiValue}", style = AppTheme.typography.bodyBase,
                        color = AppTheme.colors.onSurfaceVariant)
                    RangeSlider(
                        value = min.ordinal.toFloat()..max.ordinal.toFloat(),
                        modifier = Modifier.testTag("model-size-range").semantics {
                            contentDescription = "Model parameter size range"
                            stateDescription = "Minimum ${min.apiValue}, maximum ${max.apiValue} parameters"
                        },
                        onValueChange = { range ->
                            val lower = range.start.roundToInt().coerceIn(0, ParameterRange.entries.lastIndex)
                            val upper = range.endInclusive.roundToInt().coerceIn(lower, ParameterRange.entries.lastIndex)
                            onMin(ParameterRange.entries[lower])
                            onMax(ParameterRange.entries[upper])
                        },
                        valueRange = 0f..ParameterRange.entries.lastIndex.toFloat(),
                        steps = ParameterRange.entries.size - 2,
                    )
                    Text("Maximum ${max.apiValue}", style = AppTheme.typography.bodyBase,
                        color = AppTheme.colors.onSurfaceVariant)
                }
            }
        }
    }
}

/** Counts the effective filter groups. Sort is intentionally excluded. */
internal fun effectiveModelFilterGroupCount(mode: ModelHubBrowseMode, format: String): Int = when (mode) {
    ModelHubBrowseMode.LanguageModels -> 2 + if (format == "gguf") 1 else 0
    ModelHubBrowseMode.DiffusionImage, ModelHubBrowseMode.DiffusionVideo -> 1
}

@Composable
private fun FilterOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = AppTheme.dimensions.size52).selectable(selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = AppTheme.spacing.spacing16),
        horizontalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = AppTheme.typography.bodyLarge,
            color = if (selected) AppTheme.colors.onSurface else AppTheme.colors.onSurfaceVariant)
    }
}
