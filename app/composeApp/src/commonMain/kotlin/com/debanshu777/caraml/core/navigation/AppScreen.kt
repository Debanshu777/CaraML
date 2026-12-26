package com.debanshu777.caraml.core.navigation

import androidx.navigation3.runtime.NavKey
import com.debanshu777.caraml.features.modelhub.presentation.details.ModelDetailsPreview
import com.debanshu777.caraml.features.modelhub.presentation.search.ModelHubBrowseMode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

sealed interface AppScreen : NavKey {
    @Serializable
    data object Home : AppScreen

    @Serializable
    data object Search : AppScreen

    @Serializable
    data object ChatHistory : AppScreen

    @Serializable
    data class KnowledgeGraph(val focusId: String? = null) : AppScreen

    @Serializable
    data object Downloads : AppScreen

    @Serializable
    data object Device : AppScreen

    @Serializable
    data class Details(
        val modelId: String,
        val hubBrowseMode: ModelHubBrowseMode = ModelHubBrowseMode.LanguageModels,
        val preview: ModelDetailsPreview? = null,
    ) : AppScreen

    @Serializable
    data object Settings : AppScreen

    @Serializable
    @SerialName("com.debanshu777.caraml.core.navigation.AppScreen.StarterSetup")
    data object OnboardingSetup : AppScreen
}
