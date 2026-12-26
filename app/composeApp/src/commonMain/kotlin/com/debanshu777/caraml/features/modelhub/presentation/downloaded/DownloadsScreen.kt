package com.debanshu777.caraml.features.modelhub.presentation.downloaded

import androidx.compose.runtime.key
import com.debanshu777.caraml.core.download.DownloadBatchSnapshot
import androidx.compose.foundation.layout.FlowRow
import com.debanshu777.caraml.core.rating.ui.formatStorageBytes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalFocusManager
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.storage.localmodel.ModelType
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.theme.AuroraSurfaceLevel
import com.debanshu777.caraml.core.ui.components.BrandButton
import com.debanshu777.caraml.core.ui.components.BrandButtonStyle
import com.debanshu777.caraml.core.ui.components.BrandPageHeader
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.motion.LocalAuroraMotionPolicy
import com.debanshu777.caraml.features.modelhub.presentation.components.ModelRow
import com.debanshu777.caraml.features.modelhub.presentation.components.downloadedModelRow
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelHubBrowseMode
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelHubTabLayout
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelViewModel
import com.debanshu777.caraml.features.modelhub.presentation.search.components.ModelDownloadBatch
import com.debanshu777.caraml.features.modelhub.presentation.search.components.ModelHubStateKind
import com.debanshu777.caraml.features.modelhub.presentation.search.components.ModelHubStateView
import com.debanshu777.caraml.features.modelhub.presentation.search.components.SearchBar
import com.debanshu777.caraml.features.modelhub.presentation.search.components.pendingArtifacts

@Composable
fun DownloadsScreen(
    modelViewModel: ModelViewModel,
    onBack: () -> Unit,
    downloadedModelsViewModel: DownloadedModelsViewModel,
    onSelectModelAndGoBack: (LocalModelEntity) -> Unit,
    onNavigateToDetails: (modelId: String, hubBrowseMode: ModelHubBrowseMode) -> Unit,

    modifier: Modifier = Modifier,
    onExploreModels: (() -> Unit)? = null,
) {
    val viewModel = downloadedModelsViewModel
    val snackbarHostState = remember { SnackbarHostState() }
    val downloadControlError by modelViewModel.downloadControlError.collectAsStateWithLifecycle()
    val downloadQueue = modelViewModel.downloadQueue.collectAsStateWithLifecycle()
    LaunchedEffect(downloadControlError) {
        val message = downloadControlError ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        modelViewModel.clearDownloadControlError()
    }
    val downloadedModels by viewModel.downloadedModels.collectAsStateWithLifecycle()
    val selection by viewModel.selectedIds.collectAsStateWithLifecycle()
    val selectionMode = selection != null
    val selectedIds = selection.orEmpty()
    val isDeleting by viewModel.isDeleting.collectAsStateWithLifecycle()
    val deleteResultMessage by viewModel.deleteResultMessage.collectAsStateWithLifecycle()

    val motion = LocalAuroraMotionPolicy.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var localQuery by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    if (LocalNavigationEventDispatcherOwner.current != null) {
        NavigationBackHandler(
            state = rememberNavigationEventState(NavigationEventInfo.None),
            isBackEnabled = selectionMode && !isDeleting && !showDeleteConfirm,
            onBackCompleted = viewModel::clearSelection,
        )
    }

    LaunchedEffect(deleteResultMessage) {
        val message = deleteResultMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.acknowledgeDeleteResult()
    }

    val normalizedQuery = localQuery.trim()
    val visibleDownloadedModels = remember(downloadedModels, normalizedQuery, selectedIds) {
        if (normalizedQuery.isEmpty()) downloadedModels else downloadedModels.filter { model ->
            model.id in selectedIds ||
                model.modelId.contains(normalizedQuery, ignoreCase = true) ||
                model.filename.contains(normalizedQuery, ignoreCase = true) ||
                model.author?.contains(normalizedQuery, ignoreCase = true) == true
        }
    }
    ModelHubTabLayout(
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        header = {
            BrandPageHeader(
                title = "Downloads",
                navigationAction = if (selectionMode && !isDeleting) viewModel::clearSelection else onBack,
                navigationIcon = AppIcons.Back,
                navigationContentDescription = if (selectionMode && !isDeleting) "Cancel selection" else "Back",
                modifier = Modifier.padding(bottom = AppTheme.spacing.spacing8),
            ) {
                if (!selectionMode && visibleDownloadedModels.isNotEmpty()) {
                    TextButton(
                        onClick = { focus.clearFocus(); viewModel.beginSelection() },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("downloads-select"),
                    ) { Text("Select", color = AppTheme.actionColor) }
                }
            }
        },
        command = {
            SearchBar(
                query = localQuery,
                onQueryChange = { localQuery = it.take(MAX_LOCAL_MODEL_QUERY_LENGTH) },
                onSearch = { focus.clearFocus() },
                onClear = { localQuery = "" },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "Search downloads",
            )
        },
        context = {
            // Read updates inside the queue item, independently of the search and installed list.
            DownloadQueue(downloadQueue.value, modelViewModel)
        },
        toolbar = {
            if (selectionMode && downloadedModels.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("model-toolbar"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BrandButton(
                        style = BrandButtonStyle.Secondary,
                        onClick = viewModel::clearSelection,
                        enabled = !isDeleting,
                    ) {
                        Text("Cancel")
                    }
                    BrandButton(
                        style = BrandButtonStyle.Destructive,
                        onClick = { showDeleteConfirm = true },
                        enabled = selectedIds.isNotEmpty() && !isDeleting,
                    ) {
                        Text("Delete (${selectedIds.size})")
                    }
                }
            }
        },
        summary = {
            val bytes = remember(visibleDownloadedModels) {
                visibleDownloadedModels.sumOf { model ->
                    model.sizeBytes?.takeIf { it > 0L } ?: return@remember null
                }.takeIf { it > 0L }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("model-summary"),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (selectionMode) "${selectedIds.size} selected" else
                        "${visibleDownloadedModels.size} downloaded ${if (visibleDownloadedModels.size == 1) "model" else "models"}",
                    style = AppTheme.typography.sectionTitle,
                    color = AppTheme.colors.onSurface,
                )
                if (bytes != null && !selectionMode) Text(
                    formatStorageBytes(bytes), style = AppTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = AppTheme.colors.onSurfaceVariant,
                )
            }
        },
        results = {
            if (visibleDownloadedModels.isEmpty()) {
                item(key = "downloaded-empty") {
                    ModelHubStateView(
                        kind = ModelHubStateKind.Empty,
                        title = if (normalizedQuery.isEmpty()) "No downloaded models" else "No matching models",
                        message = if (normalizedQuery.isNotEmpty()) {
                            "No downloaded models match “$localQuery”."
                        } else {
                            "Choose a model in Models to use it offline. Your downloads will appear here."
                        },
                        actionLabel = if (normalizedQuery.isNotEmpty()) "Clear search" else onExploreModels?.let { "Explore models" },
                        onAction = if (normalizedQuery.isNotEmpty()) ({ localQuery = "" }) else onExploreModels,
                    )
                }
            } else {
                itemsIndexed(
                    items = visibleDownloadedModels,
                    key = { _, model -> model.id },
                    contentType = { _, _ -> "downloaded-model" },
                ) { index, model ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = null,
                                placementSpec = if (motion.spatialTransitionsEnabled) {
                                    tween(motion.peerTransitionMillis)
                                } else {
                                    null
                                },
                                fadeOutSpec = null,
                            )
                            .then(
                                if (index == 0) {
                                    Modifier
                                        .testTag("model-results")
                                        .semantics { stateDescription = "Model results loaded" }
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        ModelRow(
                            state = remember(model, selectionMode, model.id in selectedIds) {
                                downloadedModelRow(model, selectionMode, model.id in selectedIds)
                            },
                            showDivider = index != visibleDownloadedModels.lastIndex,
                            onOpenModel = { onSelectModelAndGoBack(model) },
                            onToggleSelect = { viewModel.toggleSelection(model) },
                            onLongPress = {
                                if (selectionMode) {
                                    viewModel.toggleSelection(model)
                                } else {
                                    viewModel.beginSelection(model)
                                }
                            },
                            onFixComponents = if (
                                model.componentStatus ==
                                LocalModelEntity.STATUS_PARTIAL
                            ) {
                                {
                                    val mode = when (model.modelType) {
                                        ModelType.VIDEO ->
                                            ModelHubBrowseMode.DiffusionVideo

                                        ModelType.IMAGE ->
                                            ModelHubBrowseMode.DiffusionImage

                                        else -> ModelHubBrowseMode.DiffusionImage
                                    }
                                    onNavigateToDetails(model.modelId, mode)
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        },
    )

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isDeleting) showDeleteConfirm = false },
            shape = AppTheme.shapes.extraLarge,
            containerColor = AuroraSurfaceLevel.Floating.containerColor(AppTheme.colors),
            title = { Text("Remove downloads?") },
            text = { Text("This deletes the selected files from this device. You can download them again from Models.") },
            confirmButton = {
                BrandButton(
                    style = BrandButtonStyle.Destructive,
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteSelected()
                    },
                    enabled = !isDeleting
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                BrandButton(
                    style = BrandButtonStyle.Secondary,
                    onClick = { showDeleteConfirm = false },
                    enabled = !isDeleting
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun DownloadQueue(batches: List<DownloadBatchSnapshot>, viewModel: ModelViewModel) {
    var hasHeader = false
    batches.forEach { batch ->
        val pending = batch.pendingArtifacts
        val artifact = pending.firstOrNull() ?: return@forEach
        if (!hasHeader) {
            Text("Download queue", style = AppTheme.typography.brandTitle,
                modifier = Modifier.padding(bottom = AppTheme.spacing.spacing8))
            hasHeader = true
        }
        key(batch.batchId) {
            ModelDownloadBatch(
                batch = batch,
                pending = pending,
                onPause = { viewModel.pauseDownload(batch.batchId, artifact.artifactId) },
                onResume = { viewModel.resumeDownload(batch.batchId, artifact.artifactId) },
                onRetry = { viewModel.retryDownload(batch.batchId, artifact.artifactId) },
                onCancel = { viewModel.cancelDownload(batch.batchId, artifact.artifactId) },
            )
        }
    }
}

private const val MAX_LOCAL_MODEL_QUERY_LENGTH = 200
