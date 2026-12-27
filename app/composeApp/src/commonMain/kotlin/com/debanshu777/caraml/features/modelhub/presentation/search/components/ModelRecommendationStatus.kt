package com.debanshu777.caraml.features.modelhub.presentation.search.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.debanshu777.caraml.core.rating.ui.recommendationCategoryLabel
import com.debanshu777.caraml.core.rating.ui.recommendationSemantics
import com.debanshu777.caraml.core.recommendation.BrowseFitEstimate
import com.debanshu777.caraml.core.recommendation.BrowseResourceFit
import com.debanshu777.caraml.core.recommendation.PersonalizedRecommendation
import com.debanshu777.caraml.core.recommendation.RecommendationCategory
import com.debanshu777.caraml.core.theme.AppTheme
import com.debanshu777.caraml.core.ui.components.StatusMark
import com.debanshu777.caraml.core.ui.icons.AppIcons
import com.debanshu777.caraml.features.modelhub.domain.DescriptorState
import com.debanshu777.caraml.features.modelhub.presentation.components.ink
import com.debanshu777.caraml.features.modelhub.presentation.components.modelFitStatus

internal data class BrowseVerdictPresentation(
    val label: String,
    val description: String,
    val icon: ImageVector,
)

internal fun browseVerdict(estimate: BrowseFitEstimate): BrowseVerdictPresentation = when (estimate.memoryFit) {
    BrowseResourceFit.LIKELY_FIT -> BrowseVerdictPresentation("Likely fits", "Estimated memory may fit", AppIcons.CheckCircle)
    BrowseResourceFit.TIGHT_FIT -> BrowseVerdictPresentation("Tight fit", "Estimated memory fit is tight", AppIcons.Warning)
    BrowseResourceFit.TOO_LARGE -> BrowseVerdictPresentation("Too large", "Estimated memory exceeds current budget",  AppIcons.Block)
    BrowseResourceFit.UNKNOWN -> BrowseVerdictPresentation("Resource fit unknown", "There is not enough current resource evidence", AppIcons.Info)
}

@Composable
internal fun ModelRecommendationStatus(
    state: DescriptorState,
    recommendation: PersonalizedRecommendation?,
    onInfoClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    browseFit: BrowseFitEstimate? = null,
    compact: Boolean = false,
    plain: Boolean = false,
) {
    val status = modelFitStatus(state, recommendation, browseFit)
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val interactionModifier = if (onInfoClick != null) {
        Modifier
            .heightIn(min = AppTheme.spacing.spacing48)
            .clickable(role = Role.Button, onClick = onInfoClick)
            .semantics { contentDescription = "Open recommendation details" }
    } else {
        Modifier
    }
    Box(
        modifier = modifier.then(interactionModifier),
        contentAlignment = Alignment.Center,
    ) {
        val label = status.label
        val display = when {
            !compact -> label
            largeText -> when (label) {
                "Needs information" -> "Info"
                "Resource fit unknown" -> "Unknown"
                "Too large" -> "Large"
                "Tight fit" -> "Tight"
                "Recommended" -> "Best"
                "Select variant" -> "Select"
                else -> label
            }
            else -> when (label) {
                "Needs information" -> "Needs info"
                "Resource fit unknown" -> "Unknown fit"
                "Select variant" -> "Select"
                "Recommended" -> "Best fit"
                else -> label
            }
        }
        ModelStatusIndicator(
            label = if (plain) label else display,
            icon = status.icon,
            color = status.tone.ink(),
            modifier = Modifier.semantics {
                stateDescription = status.description
                contentDescription = status.description
            },
        )
    }
}

internal data class RecommendationStatusPresentation(
    val label: String,
    val stateDescription: String,
    val icon: ImageVector,
)

internal fun recommendationStatusPresentation(
    state: DescriptorState,
    recommendation: PersonalizedRecommendation?,
): RecommendationStatusPresentation {
    if (state == DescriptorState.ASSESSED && recommendation != null) {
        return RecommendationStatusPresentation(
            label = recommendationCategoryLabel(recommendation.category),
            stateDescription = recommendationSemantics(recommendation),
            icon = recommendation.category.statusIcon,
        )
    }
    return when (state) {
        DescriptorState.PENDING,
        DescriptorState.CHECKING,
        -> RecommendationStatusPresentation(
            label = "Checking",
            stateDescription = "Checking model compatibility.",
            icon = AppIcons.Hourglass,
        )

        DescriptorState.SELECT_VARIANT -> RecommendationStatusPresentation(
            label = "Select variant",
            stateDescription = "Select a model variant to assess compatibility.",
            icon = AppIcons.Filters,
        )

        DescriptorState.NEEDS_INFORMATION,
        DescriptorState.ASSESSED,
        -> RecommendationStatusPresentation(
            label = "Needs information",
            stateDescription = "Needs information. Compatibility has not been determined.",
            icon = AppIcons.Help,
        )
    }
}

private val RecommendationCategory.statusIcon: ImageVector
    get() = when (this) {
        RecommendationCategory.RECOMMENDED -> AppIcons.Spark
        RecommendationCategory.USABLE -> AppIcons.CheckCircle
        RecommendationCategory.RISKY -> AppIcons.Warning
        RecommendationCategory.NOT_SUITABLE,
        RecommendationCategory.INCOMPATIBLE,
        -> AppIcons.Block

        RecommendationCategory.NEEDS_INFORMATION -> AppIcons.Info
    }


/** Icon shape and accessible text communicate the state independently of color. */
@Composable
internal fun ModelStatusIndicator(
    label: String,
    icon: ImageVector,
    color: Color,
    modifier: Modifier = Modifier,
) {
    // Secondary ink loses contrast on its own tinted fill, particularly over the page wash.
    val contentColor = when {
        color == AppTheme.colors.onSurfaceVariant -> AppTheme.colors.onSurface
        color == AppTheme.colors.error && AppTheme.colors.background.luminance() >= .5f ->
            lerp(color, AppTheme.colors.onSurface, .16f)
        else -> color
    }
    StatusMark(
        label = label,
        contentDescription = label,
        icon = icon,
        modifier = modifier.semantics { contentDescription = label },
        containerColorOverride = color.copy(alpha = .09f),
        contentColorOverride = contentColor,
    )
}
