package com.debanshu777.caraml.features.modelhub.presentation.components

import com.debanshu777.caraml.core.recommendation.BrowseFitEstimate
import com.debanshu777.caraml.core.recommendation.PersonalizedRecommendation
import com.debanshu777.caraml.core.rating.ui.formatStorageBytes
import com.debanshu777.caraml.core.download.diffusion.DIFFUSERS_BUNDLE_DB_FILENAME
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.core.ui.modelDisplayName
import com.debanshu777.caraml.core.recommendation.BrowseResourceFit
import com.debanshu777.caraml.core.recommendation.RecommendationCategory
import com.debanshu777.caraml.features.modelhub.domain.DescriptorState
import com.debanshu777.caraml.features.modelhub.domain.RecommendedModelUiState
import com.debanshu777.caraml.features.modelhub.presentation.search.components.*
import com.debanshu777.caraml.sdk.discovery.huggingface.model.ListModelsResponse
import com.debanshu777.caraml.sdk.discovery.huggingface.model.PipelineTag

internal fun discoveryModelRow(model: ListModelsResponse.Model?, recommendationState: RecommendedModelUiState? = null, downloadedVariantCount: Int = 0): ModelRowUiState? {
    model ?: return null
    val id = model.id ?: "Unknown"
    val state = recommendationState?.descriptorState ?: DescriptorState.NEEDS_INFORMATION
    val recommendation = recommendationState?.personalizedResult
    return ModelRowUiState(
        id = id, title = id, task = model.pipelineTag,
        avatar = ModelRowAvatar(model.authorData?.avatarUrl, model.author?.takeIf(String::isNotBlank) ?: id.substringBefore('/', "")),
        metrics = buildList {
            model.numParameters?.let { add(ModelRowMetric(AppIcons.Compute, formatCompactMetric(it), "$it parameters")) }
            model.downloads?.let { add(ModelRowMetric(AppIcons.Download, formatCompactMetric(it.toLong()), "$it downloads")) }
            model.likes?.let { add(ModelRowMetric(AppIcons.Favorite, formatCompactMetric(it.toLong()), "$it likes")) }
        },
        statuses = buildList {
            if (downloadedVariantCount > 0) {
                val label = if (downloadedVariantCount == 1) "1 variant downloaded" else "$downloadedVariantCount variants downloaded"
                add(ModelRowStatus(label, label, AppIcons.Check, ModelRowTone.Neutral))
            }
            add(modelFitStatus(state, recommendation, recommendationState?.browseFit))
        },
        recommendationAction = true, testTag = "model-row:$id",
    )
}

internal fun downloadedModelRow(model: LocalModelEntity, selectionMode: Boolean = false, isSelected: Boolean = false): ModelRowUiState {
    val supported = PipelineTag.isSupported(model.pipelineTag) || model.filename == DIFFUSERS_BUNDLE_DB_FILENAME ||
        listOf(".gguf", ".safetensors", ".ckpt", ".pth").any { model.filename.endsWith(it, ignoreCase = true) }
    val title = model.modelDisplayName(includeOwner = true)
    val partial = model.componentStatus == LocalModelEntity.STATUS_PARTIAL
    return ModelRowUiState(
        id = model.modelId, title = title, task = model.pipelineTag,
        metrics = model.sizeBytes?.takeIf { it > 0L }?.let {
            val size = formatStorageBytes(it)
            listOf(ModelRowMetric(AppIcons.Storage, size, "$size on disk"))
        } ?: emptyList(),
        statuses = buildList {
            if (partial) add(ModelRowStatus("Needs setup", "Partial download. Missing components need setup.", AppIcons.Warning, ModelRowTone.Caution))
            if (model.componentStatus == LocalModelEntity.STATUS_READY && supported) add(ModelRowStatus("Ready", "Ready for chat.", AppIcons.CheckCircle, ModelRowTone.Positive))
            if (!supported) add(ModelRowStatus("Unsupported", "Unsupported. Chat is not available for this model type.", AppIcons.Block, ModelRowTone.Neutral))
        },
        selectionMode = selectionMode, isSelected = isSelected, canOpen = supported, canRepair = partial && !selectionMode,
        description = if (!selectionMode) "Open model $title" else if (isSelected) "Selected $title, tap to deselect" else "Not selected $title, tap to select",
    )
}


/** The catalog and model overview must agree on the icon, verdict, accessible label and tone. */
internal fun modelFitStatus(
    state: DescriptorState,
    recommendation: PersonalizedRecommendation?,
    fit: BrowseFitEstimate?,
): ModelRowStatus {
    val presentation = recommendationStatusPresentation(state, recommendation)
    val browse = fit?.let(::browseVerdict)
    val tone = if (fit != null) when (fit.memoryFit) {
        BrowseResourceFit.LIKELY_FIT -> ModelRowTone.Positive
        BrowseResourceFit.TIGHT_FIT -> ModelRowTone.Caution
        BrowseResourceFit.TOO_LARGE -> ModelRowTone.Negative
        BrowseResourceFit.UNKNOWN -> ModelRowTone.Neutral
    } else if (state != DescriptorState.ASSESSED) ModelRowTone.Neutral else when (recommendation?.category) {
        RecommendationCategory.RECOMMENDED, RecommendationCategory.USABLE -> ModelRowTone.Positive
        RecommendationCategory.RISKY -> ModelRowTone.Caution
        RecommendationCategory.NOT_SUITABLE, RecommendationCategory.INCOMPATIBLE -> ModelRowTone.Negative
        else -> ModelRowTone.Neutral
    }
    return ModelRowStatus(
        browse?.label ?: presentation.label,
        browse?.description ?: presentation.stateDescription,
        browse?.icon ?: presentation.icon,
        tone,
    )
}
