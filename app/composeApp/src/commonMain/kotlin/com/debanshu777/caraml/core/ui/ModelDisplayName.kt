package com.debanshu777.caraml.core.ui

import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity

/** Resolve curated onboarding labels for UI without changing persisted model IDs. */
fun LocalModelEntity.modelDisplayName(includeOwner: Boolean = false): String =
    OnboardingModelCatalog.entryForStorage(modelId)?.displayName
        ?: if (includeOwner) modelId else modelId.substringAfterLast('/')

/** Keep the narrow composer button readable while full names remain in the picker. */
fun LocalModelEntity.modelPickerLabel(): String =
    when (modelId) {
        OnboardingModelCatalog.entry(OnboardingCapability.CHAT).storageModelId -> "LFM2.5 350M"
        OnboardingModelCatalog.legacyChat.storageModelId -> "SmolLM2 135M"
        else -> modelDisplayName()
    }
