package com.debanshu777.caraml.features.modelhub.presentation.search

import com.debanshu777.caraml.core.recommendation.BrowseResourceFit
import com.debanshu777.caraml.core.recommendation.Compatibility
import com.debanshu777.caraml.core.recommendation.FitBand
import com.debanshu777.caraml.core.recommendation.LlmModelDescriptor
import com.debanshu777.caraml.core.recommendation.RecommendationCategory
import com.debanshu777.caraml.features.modelhub.domain.DescriptorState
import com.debanshu777.caraml.features.modelhub.domain.DownloadAdmission
import com.debanshu777.caraml.features.modelhub.domain.DownloadAdmissionPolicy
import com.debanshu777.caraml.features.modelhub.domain.RecommendedModelUiState

private val admission = DownloadAdmissionPolicy()

/** Choose among loaded results without changing their display order or authorizing a download. */
internal fun suggestedModel(candidates: List<RecommendedModelUiState>): RecommendedModelUiState? =
    candidates.asSequence().filter { it.hasAssessedFit() }
        .minWithOrNull(compareBy<RecommendedModelUiState> { it.sortKey }.thenBy { it.stableModelId })
        // An unverified variant has no personalized utility score. Prefer the smaller download.
        ?: candidates.asSequence().filter { it.hasProvisionalFit() }
            .minWithOrNull(compareBy<RecommendedModelUiState> { it.browseFit?.downloadBytes }.thenBy { it.stableModelId })

/** Describe the evidence that is missing without promoting a borderline candidate. */
internal fun noSuggestionReason(candidates: List<RecommendedModelUiState>): String = when {
    candidates.any { it.descriptorState == DescriptorState.CHECKING } ->
        "Checking device fit…"
    candidates.any {
        it.browseFit?.memoryFit == BrowseResourceFit.TIGHT_FIT || it.personalizedResult?.memoryFit == FitBand.BORDERLINE
    } -> "Memory is tight for some models. Close other apps and refresh Device, or try a smaller model."
    candidates.any {
        it.browseFit?.memoryFit == BrowseResourceFit.TOO_LARGE || it.personalizedResult?.memoryFit == FitBand.NO_FIT
    } -> "Some models exceed available memory. Try filtering for fewer parameters."
    candidates.any {
        it.browseFit?.storageFit == BrowseResourceFit.TOO_LARGE || it.personalizedResult?.storageFit == FitBand.NO_FIT
    } -> "Some files need more space. Review installed models in Downloads."
    else -> "No clear match yet. Check individual files for more details."
}

private fun RecommendedModelUiState.hasAssessedFit(): Boolean {
    val descriptor = selectedDescriptor as? LlmModelDescriptor ?: return false
    val assessment = objectiveAssessment ?: return false
    val result = personalizedResult ?: return false
    return descriptorState == DescriptorState.ASSESSED && sortKey != null &&
        descriptor.repositoryId == repositoryId && !selectedVariantName.isNullOrBlank() &&
        assessment.compatibility == Compatibility.Compatible && assessment.assessmentKey == result.assessmentKey &&
        (result.category == RecommendationCategory.RECOMMENDED || result.category == RecommendationCategory.USABLE) &&
        result.memoryFit.isSafeFit() && result.storageFit.isSafeFit() &&
        admission.decide(result, allowForLater = false) == DownloadAdmission.Allowed
}

private fun FitBand?.isSafeFit() = this == FitBand.COMFORTABLE || this == FitBand.LIKELY

private fun RecommendedModelUiState.hasProvisionalFit(): Boolean {
    if (descriptorState != DescriptorState.NEEDS_INFORMATION || personalizedResult != null ||
        repositoryId.isNullOrBlank() || provisionalVariantName.isNullOrBlank()
    ) return false
    val fit = browseFit ?: return false
    val variant = browseVariants.singleOrNull { it.stableIdentity == stableModelId } ?: return false
    return fit.compatibility is Compatibility.Unknown && fit.resourceSnapshotFresh &&
        fit.memoryFit == BrowseResourceFit.LIKELY_FIT && fit.storageFit == BrowseResourceFit.LIKELY_FIT &&
        fit.memory != null && fit.storageBytes != null && (fit.downloadBytes ?: 0L) > 0L &&
        variant.estimate == fit && variant.displayName == provisionalVariantName &&
        variant.fileIdentities.isNotEmpty() && variant.fileIdentities.all { it.repositoryId == repositoryId }
}
