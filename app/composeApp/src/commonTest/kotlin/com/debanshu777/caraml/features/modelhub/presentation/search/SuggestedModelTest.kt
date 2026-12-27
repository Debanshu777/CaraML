package com.debanshu777.caraml.features.modelhub.presentation.search

import com.debanshu777.caraml.core.platform.BackendKind
import com.debanshu777.caraml.core.platform.MemoryTopology
import com.debanshu777.caraml.core.recommendation.*
import com.debanshu777.caraml.features.modelhub.domain.BrowseVariantUiState
import com.debanshu777.caraml.features.modelhub.domain.DescriptorState
import com.debanshu777.caraml.features.modelhub.domain.RecommendedModelUiState
import com.debanshu777.caraml.sdk.discovery.huggingface.model.ListModelsResponse
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SuggestedModelTest {
    @Test
    fun usesEngineRankRegardlessOfServerOrderAndPrefersAssessedModels() {
        val first = assessed("org/first", utility = .1)
        val best = assessed("org/best", utility = .8)
        val usable = assessed("org/usable", category = RecommendationCategory.USABLE)
        val provisional = provisional("org/small")
        val page = listOf(provisional, first, usable, best)
        assertSame(best, suggestedModel(page))
        assertSame(best, suggestedModel(page.reversed()))
        assertSame(usable, suggestedModel(listOf(provisional, usable)))
    }

    @Test
    fun neverSuggestsRiskyIncompleteOrBorderlineAssessments() {
        val safe = assessed("org/safe")
        assertNull(suggestedModel(listOf(
            assessed("org/risky", category = RecommendationCategory.RISKY),
            assessed("org/tight", memory = FitBand.BORDERLINE),
            assessed("org/no-space", storage = FitBand.NO_FIT),
            assessed("org/unknown", storage = null),
            assessed("org/no-plan", withPlan = false),
            safe.copy(selectedDescriptor = null),
            safe.copy(sortKey = null),
            safe.copy(descriptorState = DescriptorState.CHECKING),
        )))
    }

    @Test
    fun noMatchExplainsTheRelevantConstraintWithoutPickingATightFit() {
        val tight = provisional("org/tight", memory = BrowseResourceFit.TIGHT_FIT)
        val disk = provisional("org/disk", storage = BrowseResourceFit.TOO_LARGE)
        assertNull(suggestedModel(listOf(tight, disk)))
        assertTrue("refresh Device" in noSuggestionReason(listOf(tight, disk)))
        assertTrue("Downloads" in noSuggestionReason(listOf(disk)))
        assertTrue("Checking" in noSuggestionReason(listOf(tight.copy(descriptorState = DescriptorState.CHECKING))))
    }

    @Test
    fun noMatchAlsoExplainsAssessedMemoryAndStorageLimits() {
        val tight = assessed("org/tight", category = RecommendationCategory.RISKY, memory = FitBand.BORDERLINE)
        val large = assessed("org/large", category = RecommendationCategory.NOT_SUITABLE, memory = FitBand.NO_FIT)
        val disk = assessed("org/disk", category = RecommendationCategory.NOT_SUITABLE, storage = FitBand.NO_FIT)
        assertNull(suggestedModel(listOf(tight, large, disk)))
        assertTrue("refresh Device" in noSuggestionReason(listOf(tight)))
        assertTrue("exceed available memory" in noSuggestionReason(listOf(large)))
        assertTrue("Downloads" in noSuggestionReason(listOf(disk)))
    }

    @Test
    fun provisionalChoiceNeedsFreshEvidenceForBothResourcesAndAMatchingVariant() {
        val small = provisional("org/small", bytes = 100)
        val large = provisional("org/large", bytes = 200)
        assertSame(small, suggestedModel(listOf(large, small)))
        assertSame(small, suggestedModel(listOf(small, large)))
        assertNull(suggestedModel(listOf(
            provisional("org/stale", fresh = false),
            provisional("org/no-space", storage = BrowseResourceFit.TOO_LARGE),
            provisional("org/tight", memory = BrowseResourceFit.TIGHT_FIT),
            provisional("org/unknown", storage = BrowseResourceFit.UNKNOWN),
            small.copy(browseVariants = emptyList()),
            small.copy(provisionalVariantName = "different.gguf"),
            small.copy(stableModelId = "different"),
        )))
    }

    private val confidence = AssessmentConfidence(Confidence.HIGH, Confidence.HIGH, Confidence.HIGH, Confidence.HIGH)
    private val range = (EstimateRange.create(100, 120, 140) as CheckedEstimateRange.Value).range

    private fun file(id: String, bytes: Long) = ModelFileIdentity(
        id, "a".repeat(40), "model.gguf", bytes, "b".repeat(40), null, null, emptyList(),
    )

    private fun assessed(
        id: String,
        utility: Double = 1.0,
        category: RecommendationCategory = RecommendationCategory.RECOMMENDED,
        memory: FitBand = FitBand.COMFORTABLE,
        storage: FitBand? = FitBand.LIKELY,
        withPlan: Boolean = true,
    ): RecommendedModelUiState {
        val file = file(id, 100)
        val plan = LlmRunPlan(
            2048, 128, 64, 1, KvCacheType.F16, KvCacheType.F16,
            BackendKind.CPU, MemoryTopology.UNIFIED, null, compromises = emptyList(),
        )
        val selected = PlanAssessment(plan, null, null, range, range, confidence, emptyList())
        val assessment = ModelAssessment(
            id, Compatibility.Compatible, AssessedPlans(listOf(selected), assessmentKey = id),
            null, null, 1024, 1024, confidence, emptyList(),
        )
        return RecommendedModelUiState(
            sourceModel = ListModelsResponse.Model(id = id),
            repositoryId = id,
            descriptorState = DescriptorState.ASSESSED,
            objectiveAssessment = assessment,
            personalizedResult = PersonalizedRecommendation(
                id, category, plan.takeIf { withPlan }, emptyList(), RecommendationProfile(),
                confidence, memory, storage, selected,
            ),
            selectedVariantName = file.path,
            stableModelId = id,
            sourceIndex = 0,
            selectedDescriptor = LlmModelDescriptor(
                id, file.revision, file, "llama", QuantizationEvidence.Known("Q4_K_M"),
                1_000_000L, 4096, null, 3, emptySet(), emptyList(),
            ),
            sortKey = RecommendationSortKey.create(category, confidence, utility, .5, id),
        )
    }

    private fun provisional(
        id: String,
        bytes: Long = 100,
        fresh: Boolean = true,
        memory: BrowseResourceFit = BrowseResourceFit.LIKELY_FIT,
        storage: BrowseResourceFit = BrowseResourceFit.LIKELY_FIT,
    ): RecommendedModelUiState {
        val file = file(id, bytes)
        val fit = BrowseFitEstimate(
            compatibility = Compatibility.Unknown(listOf(AssessmentReason.GGUF_VERSION_UNKNOWN)),
            memoryFit = memory,
            storageFit = storage,
            memory = MemoryPhaseEstimates(load = MemoryPoolEstimates(sharedMemoryBytes = range)),
            storageBytes = range,
            downloadBytes = bytes,
            performance = PerformanceEstimate.Unknown(AssessmentReason.SPEED_NOT_VERIFIED),
            resourceSnapshotFresh = fresh,
            resourceTimestampEpochMs = 1,
            reasons = emptyList(),
            evidence = emptyList(),
        )
        return RecommendedModelUiState(
            sourceModel = ListModelsResponse.Model(id = id),
            repositoryId = id,
            descriptorState = DescriptorState.NEEDS_INFORMATION,
            objectiveAssessment = null,
            personalizedResult = null,
            selectedVariantName = null,
            stableModelId = id,
            sourceIndex = 0,
            browseFit = fit,
            provisionalVariantName = file.path,
            browseVariants = listOf(BrowseVariantUiState(id, file.path, listOf(file.path), listOf(file), fit)),
        )
    }
}
