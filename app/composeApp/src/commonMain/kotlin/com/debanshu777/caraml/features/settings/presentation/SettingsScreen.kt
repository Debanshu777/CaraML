package com.debanshu777.caraml.features.settings.presentation

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.semantics.heading
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.AppBarIconSize
import com.debanshu777.caraml.core.recommendation.RecommendationRolloutModeSource
import com.debanshu777.caraml.core.settings.AppSettings
import com.debanshu777.caraml.core.settings.KvQuantPreset
import com.debanshu777.caraml.core.theme.ThemeViewModel
import com.debanshu777.caraml.core.ui.components.FrostedPageScaffold
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.layout.AppContentKind
import com.debanshu777.caraml.features.modelhub.presentation.search.components.QuickCalibrationDialog
import com.debanshu777.caraml.features.modelhub.presentation.search.profileUiState
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import kotlin.math.round

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
    themeViewModel: ThemeViewModel = koinViewModel(),
    rolloutModeSource: RecommendationRolloutModeSource = koinInject(),
    onOpenDownloads: () -> Unit = {},
    onOpenDevice: (() -> Unit)? = null,
    onOpenOnboardingSetup: (() -> Unit)? = null,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val settingsLoaded by viewModel.settingsLoaded.collectAsStateWithLifecycle()
    val profile by viewModel.effectiveRecommendationProfile.collectAsStateWithLifecycle()
    val profileSaving by viewModel.isRecommendationProfileSaving.collectAsStateWithLifecycle()
    val profileError by viewModel.recommendationProfileError.collectAsStateWithLifecycle()
    val quickCalibration by viewModel.quickCalibration.collectAsStateWithLifecycle()
    val privacyChange by viewModel.privacyChange.collectAsStateWithLifecycle()
    val resetting = privacyChange == PrivacyChange(PrivacyAction.Performance, PrivacyStatus.Working)
    var calibrationDialogVisible by remember { mutableStateOf(false) }
    val profileUiState = profileUiState(
        settings = settings,
        rolloutMode = rolloutModeSource.current(),
        settingsLoaded = settingsLoaded,
    )
    val spacing = AppTheme.spacing
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val motion = LocalAuroraMotionPolicy.current
    // Positions are relative to one column inside the scroller. Scroll never changes them.
    val positions = remember { mutableMapOf<SettingsSection, Int>() }
    fun Modifier.anchor(section: SettingsSection) = onPlaced {
        positions[section] = it.positionInParent().y.roundToInt()
    }

    FrostedPageScaffold(
        kind = AppContentKind.Settings,
        modifier = modifier,
        contentHandlesIme = true,
        header = {
            BrandPageHeader(title = "Settings") {
                SettingsSections(profileUiState.isAvailable) { section ->
                    focus.clearFocus()
                    val offset = positions[section] ?: return@SettingsSections
                    val target = offset - (positions[SettingsSection.General] ?: 0)
                    scope.launch {
                        if (motion.spatialTransitionsEnabled) scroll.animateScrollTo(target)
                        else scroll.scrollTo(target)
                    }
                }
            }
        },
    ) { paddingValues ->
        Box(Modifier.fillMaxSize().imePadding().testTag("settings-scroll").verticalScroll(scroll)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(paddingValues)
                    .padding(top = spacing.spacing16, bottom = spacing.spacing48),
                verticalArrangement = Arrangement.spacedBy(spacing.spacing24),
            ) {
                Column(Modifier.anchor(SettingsSection.General)) {
                    if (onOpenOnboardingSetup != null) {
                        SettingsPreferenceRow(
                            title = "Voice & dictation",
                            description = "Check offline speech and chat models.",
                        ) {
                            BrandButton(
                                style = BrandButtonStyle.Secondary,
                                onClick = onOpenOnboardingSetup,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("settings-onboarding-setup"),
                            ) { Text("Manage") }
                        }
                        SettingsRowDivider("settings-divider-onboarding-setup")
                    }
                    AppearanceSection(viewModel = themeViewModel)
                    SettingsPreferenceRow(
                        title = "Downloaded models",
                        description = "Models saved on this device.",
                    ) {
                        BrandButton(
                            style = BrandButtonStyle.Secondary,
                            onClick = onOpenDownloads,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text("Open downloads") }
                    }
                    SettingsRowDivider("settings-divider-shelf")
                    if (onOpenDevice != null) {
                        SettingsPreferenceRow(
                            title = "Your device",
                            description = "Check memory, storage and model compatibility.",
                        ) {
                            BrandButton(
                                style = BrandButtonStyle.Secondary,
                                onClick = onOpenDevice,
                                modifier = Modifier.heightIn(min = 48.dp).testTag("settings-device"),
                            ) { Text("View details") }
                        }
                        SettingsRowDivider("settings-divider-device")
                    }
                }

                if (profileUiState.isAvailable) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .anchor(SettingsSection.Recommendations)
                            .testTag("settings-section-recommendations"),
                    ) {
                        SettingsSectionHeader(
                            title = "Recommendations",
                            supportingText =
                                "Choose which models CaraML should recommend for this device.",
                        )
                        RecommendationProfileSection(
                            profile = profile,
                            onRiskToleranceChange = viewModel::updateRiskTolerance,
                            onOptimizationPriorityChange = viewModel::updateOptimizationPriority,
                            enabled = !profileSaving,
                            listStyle = true,
                        )
                        if (profileError != null) {
                            Text(
                                text = profileError.orEmpty(),
                                style = AppTheme.typography.bodySmall,
                                color = AppTheme.colors.error,
                                modifier = Modifier.padding(top = spacing.spacing8),
                            )
                        }
                        CalibrationSetting(
                            onRunCalibration = { calibrationDialogVisible = true },
                            enabled = !resetting,
                            modifier = Modifier.padding(vertical = spacing.spacing16),
                        )
                        SettingsRowDivider(tag = "settings-divider-recommendations")
                    }
                }

                GenerationSettingsSection(
                    modifier = Modifier.anchor(SettingsSection.Generation),
                    settings = settings,
                    onSystemPromptChange = viewModel::updateSystemPrompt,
                    onTemperatureChange = viewModel::updateTemperature,
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .anchor(SettingsSection.Runtime)
                        .testTag("settings-section-runtime"),
                ) {
                    SettingsSectionHeader(
                        title = "Runtime",
                        supportingText =
                            "Control how models use memory and graphics hardware.",
                    )
                    KvCacheSection(
                        selected = settings.kvQuantPreset,
                        onSelect = viewModel::updateKvQuantPreset,
                    )
                    GpuAccelerationSection(
                        enabled = settings.useGpu,
                        onToggle = viewModel::updateUseGpu,
                    )
                }
                PrivacySettingsSection(
                    change = privacyChange,
                    canResetCalibration = viewModel.canResetCalibration && !quickCalibration.running,
                    onConfirm = viewModel::confirmPrivacyAction,
                    modifier = Modifier.anchor(SettingsSection.Privacy),
                )
            }
        }
    }

    if (calibrationDialogVisible) {
        QuickCalibrationDialog(
            state = quickCalibration,
            onRun = { viewModel.runQuickCalibration() },
            onRunWithUnknownPower = { viewModel.runQuickCalibration(allowUnknownPower = true) },
            onCancel = viewModel::cancelQuickCalibration,
            onSkip = {
                viewModel.skipQuickCalibration()
                calibrationDialogVisible = false
            },
        )
    }
}

private enum class SettingsSection { General, Recommendations, Generation, Runtime, Privacy }

@Composable
private fun SettingsSections(showRecommendations: Boolean, onChoose: (SettingsSection) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp)
                .semantics { contentDescription = "Jump to section" },
        ) {
            if (LocalDensity.current.fontScale < 1.5f) Text("Sections", color = AppTheme.actionColor)
            Icon(AppIcons.ChevronDown, null, Modifier.size(AppBarIconSize), tint = AppTheme.actionColor)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SettingsSection.entries.forEach { section ->
                if (section != SettingsSection.Recommendations || showRecommendations) {
                    DropdownMenuItem(
                        text = { Text(if (section == SettingsSection.Privacy) "Privacy & inference" else section.name) },
                        modifier = Modifier.testTag("settings-jump-${section.name}"),
                        onClick = { expanded = false; onChoose(section) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsSectionHeader(
    title: String,
    supportingText: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppTheme.spacing.spacing4),
    ) {
        Text(
            text = title,
            style = AppTheme.typography.brandTitle,
            color = AppTheme.colors.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = supportingText,
            style = AppTheme.typography.bodySmall,
            color = AppTheme.colors.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SettingsRowDivider(
    tag: String,
    modifier: Modifier = Modifier,
) {
    HorizontalDivider(
        modifier = modifier
            .fillMaxWidth()
            .testTag(tag),
        thickness = AppTheme.dimensions.size1,
        color = AppTheme.colors.onSurface.copy(alpha = .12f),
    )
}

@Composable
private fun CalibrationSetting(
    onRunCalibration: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacing = AppTheme.spacing
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings-calibration-group"),
        shape = AppTheme.shapes.medium,
        color = AppTheme.colors.surface.copy(alpha = if (AppTheme.softEffects) .64f else 1f),
    ) {
        Column(
            modifier = Modifier.padding(spacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(spacing.spacing12),
        ) {
            Text(
                text = "Calibrate this device",
                style = AppTheme.typography.headingSmall,
            )
            Text(
                text = "Run a short local benchmark to tune device-specific estimates.",
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurface,
            )
            BrandButton(
                onClick = onRunCalibration,
                enabled = enabled,
                modifier = Modifier.heightIn(min = AppTheme.spacing.spacing48),
            ) {
                Text("Run calibration")
            }
        }
    }
}

@Composable
private fun GenerationSettingsSection(
    settings: AppSettings,
    onSystemPromptChange: (String) -> Unit,
    onTemperatureChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = AppTheme.spacing
    val displayTemperature = round(settings.temperature * 10f) / 10f
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings-section-generation"),
    ) {
        SettingsSectionHeader(
            title = "Generation",
            supportingText = "Set defaults for new local conversations.",
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = spacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(spacing.spacing12),
        ) {
            Text(
                text = "System prompt",
                style = AppTheme.typography.headingSmall,
            )
            Text(
                text = "Tell the model how to respond in new chats.",
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurface,
            )
            OutlinedTextField(
                value = settings.systemPrompt,
                onValueChange = onSystemPromptChange,
                label = { Text("Instructions") },
                shape = AppTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = AppTheme.colors.surface,
                    unfocusedContainerColor = AppTheme.colors.surface.copy(alpha = if (AppTheme.softEffects) .64f else 1f),
                    unfocusedBorderColor = AppTheme.colors.onSurface.copy(alpha = .16f),
                    focusedBorderColor = AppTheme.actionColor,
                    focusedLabelColor = AppTheme.actionColor,
                    cursorColor = AppTheme.actionColor,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppTheme.dimensions.size140),
                maxLines = 5,
            )
        }
        SettingsRowDivider(tag = "settings-divider-system-prompt")
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = spacing.spacing16),
            verticalArrangement = Arrangement.spacedBy(spacing.spacing8),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Temperature",
                    style = AppTheme.typography.headingSmall,
                )
                Text(
                    text = displayTemperature.toString(),
                    style = AppTheme.typography.bodyBase,
                    color = AppTheme.actionColor,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppTheme.spacing.spacing48)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "Temperature $displayTemperature"
                    },
                contentAlignment = Alignment.Center,
            ) {
                Slider(
                    value = settings.temperature,
                    onValueChange = onTemperatureChange,
                    valueRange = 0f..2f,
                    steps = 19,
                    colors = SliderDefaults.colors(
                        inactiveTrackColor = AppTheme.colors.onSurface.copy(alpha = .1f),
                        inactiveTickColor = AppTheme.colors.onSurface.copy(alpha = .28f),
                        activeTickColor = AppTheme.colors.onPrimary.copy(alpha = .52f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Text(
                text = "Lower values give more predictable replies. Higher values add variety.",
                style = AppTheme.typography.bodySmall,
                color = AppTheme.colors.onSurface,
            )
        }
        SettingsRowDivider(tag = "settings-divider-generation")
    }
}

@Composable
internal fun GpuAccelerationSection(
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = AppTheme.spacing
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = AppTheme.spacing.spacing48)
                .toggleable(
                    value = enabled,
                    role = Role.Switch,
                    onValueChange = onToggle,
                )
                .semantics(mergeDescendants = true) {
                    contentDescription = "GPU acceleration (Vulkan)"
                    stateDescription = if (enabled) {
                        "GPU acceleration enabled"
                    } else {
                        "GPU acceleration disabled"
                    }
                }
                .padding(vertical = spacing.spacing16),
            horizontalArrangement = Arrangement.spacedBy(spacing.spacing12),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.spacing4),
            ) {
                Text(
                    text = "GPU acceleration",
                    style = AppTheme.typography.headingSmall,
                )
                Text(
                    text = "Use Vulkan when available for faster local inference.",
                    style = AppTheme.typography.bodySmall,
                    color = AppTheme.colors.onSurface,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = null,
                modifier = Modifier.sizeIn(minWidth = AppTheme.spacing.spacing48, minHeight = AppTheme.spacing.spacing48),
            )
        }
        SettingsRowDivider(tag = "settings-divider-runtime")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KvCacheSection(
    selected: KvQuantPreset,
    onSelect: (KvQuantPreset) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = AppTheme.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = spacing.spacing16),
        verticalArrangement = Arrangement.spacedBy(spacing.spacing8),
    ) {
        Text(
            text = "KV cache quality",
            style = AppTheme.typography.headingSmall,
        )
        Text(
            text = "Current: ${selected.chipLabel()}",
            style = AppTheme.typography.bodySmall,
            color = AppTheme.actionColor,
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.spacing8),
            verticalArrangement = Arrangement.spacedBy(spacing.spacing8),
        ) {
            KvQuantPreset.entries.forEach { preset ->
                val isSelected = selected == preset
                SettingFilterChip(
                    selected = isSelected,
                    onClick = { onSelect(preset) },
                    label = preset.chipLabel(),
                    selectedIndicatorTestTag =
                        "Selected KV cache ${preset.chipLabel()}",
                    modifier = Modifier.semantics {
                        contentDescription = "KV cache ${preset.chipLabel()}, " +
                            if (isSelected) "selected" else "not selected"
                        stateDescription = if (isSelected) "Selected" else "Not selected"
                    },
                )
            }
        }
        Text(
            text = selected.description(),
            style = AppTheme.typography.bodySmall,
            color = AppTheme.colors.onSurface,
        )
        ExpandableSettingDescription(
            summary = "Lower precision saves memory and speeds up prefill; " +
                "higher precision improves output quality.",
            details = "The attention key/value cache stores reusable inference state. " +
                "Lower precision reduces its memory footprint and can speed up prefill, while " +
                "higher precision preserves more numeric detail.",
        )
        SettingsRowDivider(
            tag = "settings-divider-kv-cache",
            modifier = Modifier.padding(top = spacing.spacing8),
        )
    }
}

private fun KvQuantPreset.chipLabel(): String = when (this) {
    KvQuantPreset.AUTO -> "Auto"
    KvQuantPreset.Q4_F16 -> "Q4/F16"
    KvQuantPreset.Q8_Q8 -> "Q8/Q8"
    KvQuantPreset.F16_F16 -> "F16/F16"
}

private fun KvQuantPreset.description(): String = when (this) {
    KvQuantPreset.AUTO ->
        "Automatic — selects Q4/F16 below 3 GB RAM, Q8/Q8 below 6 GB, " +
            "F16/F16 above 6 GB."
    KvQuantPreset.Q4_F16 ->
        "Q4/F16 — minimum memory footprint. Slight quality trade-off on long contexts."
    KvQuantPreset.Q8_Q8 ->
        "Q8/Q8 — balanced precision and memory. Good for most devices."
    KvQuantPreset.F16_F16 ->
        "F16/F16 — highest quality. Requires the most memory; best for high-RAM devices."
}
