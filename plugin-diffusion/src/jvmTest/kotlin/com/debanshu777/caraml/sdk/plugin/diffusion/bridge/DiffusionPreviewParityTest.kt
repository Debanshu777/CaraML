package com.debanshu777.caraml.sdk.plugin.diffusion.bridge

import java.io.File
import java.util.concurrent.FutureTask
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Opt-in real inference check. The standard suite needs neither a model nor a graphics device. */
class DiffusionPreviewParityTest {
    @Test
    fun projectionsArriveBeforeTheCommittedImageAndAreThenCleared() {
        val model = System.getenv("CARAML_PREVIEW_MODEL") ?: return
        val runtime = requireNotNull(System.getProperty("caraml.native.lib.dir")) { "Enable CARAML_NATIVE_PARITY" }
        val evidence = System.getenv("CARAML_VISUAL_EVIDENCE_DIR")?.let { File(it).apply { mkdirs() } }
        val runner = DiffusionRunner()
        try {
            runner.initialize(runtime)
            assertTrue(runner.loadModel(DiffusionModelConfig(
                modelPath = model, nThreads = 4, enableMmap = true, samplingScheduler = 6,
            )))
            runner.enableImagePreviews()
            assertNull(runner.takeImagePreview())
            val generation = FutureTask {
                runner.txt2Img(ImageGenParams(
                    prompt = "A red lighthouse on a cliff above a blue sea, golden hour, travel poster",
                    width = 384, height = 384, steps = 4, cfgScale = 1f, seed = 42L,
                    sampleMethod = SampleMethod.EULER,
                ))
            }
            thread(name = "preview-inference") { generation.run() }
            var frames = 0
            while (!generation.isDone) {
                Thread.sleep(50)
                val frame = runner.takeImagePreview() ?: continue
                val image = assertNotNull(ImageIO.read(frame.inputStream()))
                assertTrue(image.width in 1..383 && image.height in 1..383)
                frames++
                evidence?.resolve("projection-$frames.png")?.writeBytes(frame)
            }
            val png = assertNotNull(generation.get())
            assertEquals(384, ImageIO.read(png.inputStream()).width)
            evidence?.resolve("projection-final.png")?.writeBytes(png)
            assertTrue(frames in 1..4, "Expected a projected preview while sampling")
            assertNull(runner.takeImagePreview())
        } finally {
            runner.release()
        }
    }
}
