package com.debanshu777.caraml.features.chat.domain.usecase

import com.debanshu777.caraml.core.download.diffusion.SdCppRecommendedParams
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.ImageGenParams
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.SampleMethod
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.VideoGenParams
import kotlin.test.Test
import kotlin.test.assertEquals

class GenerateMediaUseCaseTest {
    @Test
    fun eachTurnUsesOnlyItsOwnModelDefaults() {
        val flux = mediaParams("sky", "black-forest-labs/FLUX.1-dev", "FLUX")
        assertEquals(1f, flux.cfgScale)
        val other = mediaParams("sky", "example/unknown", null)
        assertEquals(7f, other.cfgScale)
    }

    @Test
    fun unconfiguredModelUsesTheDefaultBudgetAndFreshSeed() {
        val params = mediaParams("sunrise", null, null, null, fallbackSeed = 321L)
        assertEquals(ImageGenParams(prompt = "sunrise", seed = 321L), params)
    }

    @Test
    fun bothModesPreserveOverridesAndOnlySplitOnTheFirstPipe() {
        val recommendations = SdCppRecommendedParams(
            width = 768, height = 448, steps = 12, cfgScale = 3.5f, samplingMethod = "heun", seed = -1L,
        )
        val image = mediaParams(" hills | blur | rain ", "example/turbo", "FLUX", recommendations, 123L)
        assertEquals(
            ImageGenParams("hills", "blur | rain", 768, 448, 12, 3.5f, -1L, SampleMethod.HEUN),
            image,
        )
        assertEquals(
            VideoGenParams("hills", "blur | rain", 768, 448, 16, 12, 3.5f, -1L, SampleMethod.HEUN),
            image.toVideoParams(),
        )
    }

    @Test
    fun stepsUseLoadedArchitectureThenModelHintsWhenUnpinned() {
        assertEquals(25, mediaParams("sky", "example/basic", "FLUX", null).steps)
        assertEquals(25, mediaParams("sky", "example/FLUX.1-dev", null, null).steps)
        val lcm = SdCppRecommendedParams(samplingMethod = "lcm")
        assertEquals(6, mediaParams("sky", "example/turbo", "FLUX", lcm).steps)
    }
}
