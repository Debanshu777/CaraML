package com.debanshu777.caraml.core.ui

import com.debanshu777.caraml.core.download.OnboardingModelCatalog
import com.debanshu777.caraml.core.download.OnboardingCapability
import com.debanshu777.caraml.core.storage.localmodel.LocalModelEntity

/** Resolve curated onboarding labels for UI without changing persisted model IDs. */
fun LocalModelEntity.modelDisplayName(includeOwner: Boolean = false): String =
    OnboardingModelCatalog.entries.firstOrNull { it.storageModelId == modelId }?.displayName
        ?: if (includeOwner) modelId else modelId.substringAfterLast('/')

/** Keep the narrow composer button readable while full names remain in the picker. */
fun LocalModelEntity.modelPickerLabel(): String =
    if (OnboardingModelCatalog.entries.firstOrNull { it.capability == OnboardingCapability.CHAT }?.storageModelId == modelId) {
        "SmolLM2 135M"
    } else {
        modelDisplayName()
    }
