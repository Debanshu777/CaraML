@file:OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)

package com.debanshu777.caraml.features.modelhub.presentation.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.debanshu777.caraml.core.recommendation.AssessmentReason
import com.debanshu777.caraml.core.recommendation.BrowseFitEstimate
import com.debanshu777.caraml.core.recommendation.BrowseResourceFit
import com.debanshu777.caraml.core.recommendation.Compatibility
import com.debanshu777.caraml.core.recommendation.MemoryPhaseEstimates
import com.debanshu777.caraml.core.recommendation.OptimizationPriority
import com.debanshu777.caraml.core.recommendation.PerformanceEstimate
import com.debanshu777.caraml.core.recommendation.PersonalizedRecommendation
import com.debanshu777.caraml.core.recommendation.RecommendationCategory
import com.debanshu777.caraml.core.recommendation.RecommendationProfile
import com.debanshu777.caraml.core.recommendation.task6Assessment
import com.debanshu777.caraml.core.recommendation.task6PlanAssessment
import com.debanshu777.caraml.features.modelhub.domain.DescriptorState
import com.debanshu777.caraml.features.modelhub.domain.RecommendedModelUiState
import com.debanshu777.caraml.sdk.discovery.huggingface.model.ListModelsResponse
import kotlin.test.Test
import kotlin.test.assertEquals

class ModelSuggestionUiTest {
    private val plan = task6PlanAssessment()
    private val assessment = task6Assessment(plans = listOf(plan))
    private val candidate = RecommendedModelUiState(
        sourceModel = ListModelsResponse.Model(id = "local/Maple"),
        repositoryId = "local/Maple",
        descriptorState = DescriptorState.ASSESSED,
        objectiveAssessment = assessment,
        personalizedResult = PersonalizedRecommendation(
            assessmentKey = assessment.assessmentKey,
            category = RecommendationCategory.RECOMMENDED,
            selectedPlan = plan.plan,
            selectedPlanAssessment = plan,
            reasons = emptyList(),
            profile = RecommendationProfile(),
        ),
        selectedVariantName = "Maple-Q4_0.gguf",
        stableModelId = "maple",
        sourceIndex = 0,
    )

    @Test
    fun assessedPickShowsItsVariantAndMemoryBudgetWithSeparateActions() = runComposeUiTest {
        val actions = mutableListOf<String>()
        setContent {
            MaterialTheme {
                ModelSuggestion(candidate, null, {}, { actions += "open" }, { actions += "explain" })
            }
        }
        onNodeWithText("local/Maple").assertIsDisplayed()
        onNodeWithText("Maple-Q4_0.gguf").assertIsDisplayed()
        onNodeWithText("1000 B available", substring = true).assertIsDisplayed()
        onNodeWithText("CPU · 4096 context tokens", substring = true).assertIsDisplayed()
        onNodeWithText("Why this model?").performClick()
        onNodeWithText("View model").performClick()
        runOnIdle { assertEquals(listOf("explain", "open"), actions) }
    }

    @Test
    fun provisionalPickUsesTheBrowseVariantAndDisclosesUnverifiedCompatibility() = runComposeUiTest {
        val provisional = candidate.copy(
            descriptorState = DescriptorState.NEEDS_INFORMATION,
            objectiveAssessment = null,
            personalizedResult = null,
            selectedVariantName = null,
            provisionalVariantName = "Maple-Q5_K_M.gguf",
            browseFit = BrowseFitEstimate(
                compatibility = Compatibility.Unknown(emptyList()),
                memoryFit = BrowseResourceFit.LIKELY_FIT,
                storageFit = BrowseResourceFit.LIKELY_FIT,
                memory = MemoryPhaseEstimates(),
                storageBytes = plan.storageBytes,
                downloadBytes = 512L * 1024 * 1024,
                performance = PerformanceEstimate.Unknown(AssessmentReason.SPEED_NOT_VERIFIED),
                resourceSnapshotFresh = true,
                resourceTimestampEpochMs = 1,
                reasons = emptyList(),
                evidence = emptyList(),
            ),
        )
        setContent {
            MaterialTheme { ModelSuggestion(provisional, OptimizationPriority.SPEED_EFFICIENCY, {}, {}, {}) }
        }
        onNodeWithText("Possible fit").assertIsDisplayed()
        onNodeWithText("Maple-Q5_K_M.gguf").assertIsDisplayed()
        onNodeWithText("512 MB download", substring = true).assertIsDisplayed()
        onNodeWithText("Compatibility is unverified.", substring = true).assertIsDisplayed()
        onNodeWithText("View model").assertIsDisplayed()
        onNodeWithText("Why this model?").assertDoesNotExist()
    }

    @Test
    fun noMatchStillAllowsChangingAndClearingTheBrowsingPriorityAtLargeType() = runComposeUiTest {
        val choices = mutableListOf<OptimizationPriority?>()
        var priority by mutableStateOf<OptimizationPriority?>(null)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, 2f)) {
                MaterialTheme {
                    Column(Modifier.requiredSize(320.dp, 480.dp).verticalScroll(rememberScrollState())) {
                        ModelSuggestion(null, priority, { priority = it; choices += it }, {}, {})
                    }
                }
            }
        }
        onNodeWithText("No clear match", substring = true).assertIsDisplayed()
        onNodeWithText("View model").assertDoesNotExist()
        onNodeWithTag("suggestion-priority").performClick()
        onNodeWithText("Nothing downloads automatically.", substring = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("Use saved").assertIsSelected()
        onNodeWithText("Balanced").performScrollTo().assertIsDisplayed()
        onNodeWithText("Quick replies").performScrollTo().assertIsDisplayed()
        onNodeWithText("More context").performScrollTo().performClick()
        onNodeWithTag("suggestion-priority").performScrollTo().performClick()
        onNodeWithText("More context").assertIsSelected()
        onNodeWithText("Use saved").performScrollTo().performClick()
        runOnIdle { assertEquals(listOf(OptimizationPriority.QUALITY_CONTEXT, null), choices) }
    }
}
