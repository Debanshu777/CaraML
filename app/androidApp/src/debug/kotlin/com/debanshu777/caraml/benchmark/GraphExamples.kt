package com.debanshu777.caraml.benchmark

import android.app.Activity
import android.app.Instrumentation
import android.graphics.BitmapFactory
import android.os.Bundle
import com.debanshu777.caraml.core.media.GeneratedMediaStore
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDao
import com.debanshu777.caraml.features.chat.data.history.ChatHistoryDatabase
import com.debanshu777.caraml.features.chat.data.history.ChatThread
import com.debanshu777.caraml.features.chat.data.history.StoredMessage
import com.debanshu777.caraml.features.chat.domain.GenerationMode
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.DiffusionModelConfig
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.DiffusionPreflightResult
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.DiffusionRunner
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.DiffusionRuntimeBackend
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.ImageGenParams
import com.debanshu777.caraml.sdk.plugin.diffusion.bridge.SampleMethod
import com.debanshu777.caraml.sdk.plugin.llama.bridge.LlamaRunner
import com.debanshu777.caraml.sdk.plugin.llama.bridge.NativeRunnerConfig
import com.debanshu777.caraml.sdk.plugin.llama.bridge.StopReason
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.koin.mp.KoinPlatform

/** Opt-in, shell-only debug fixture. Each chat is committed independently and never overwritten. */
class GraphExamples : Instrumentation() {
    private var action: String? = null
    private val history: ChatHistoryDao by lazy { KoinPlatform.getKoin().get<ChatHistoryDatabase>().history() }
    private val media by lazy { GeneratedMediaStore() }

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        action = arguments?.getString("action")
        start()
    }

    override fun onStart() {
        waitForIdleSync()
        try {
            runBlocking {
                val pending = graphQuestions.filter { history.thread(it.id) == null }
                when (action) {
                    "text" -> writeText(pending.filterNot { it.image }.sortedBy { it.followUp })
                    "images", "images-vulkan" -> writeImages(pending.filter { it.image }, action == "images-vulkan")
                    "verify" -> verify()
                    "remove" -> removeUnchangedExamples()
                    else -> error("Choose text, images, images-vulkan, verify or remove")
                }
            }
            finish(Activity.RESULT_OK, Bundle())
        } catch (error: Exception) {
            report("Failed: ${error.javaClass.simpleName} at ${error.stackTrace.firstOrNull { it.className == javaClass.name }?.lineNumber}")
            finish(Activity.RESULT_CANCELED, Bundle())
        }
    }

    private suspend fun writeText(prompts: List<GraphQuestion>) {
        if (prompts.isEmpty()) return
        val runner = LlamaRunner()
        runner.initialize(targetContext.applicationInfo.nativeLibraryDir)
        try {
            val config = NativeRunnerConfig(nCtx = 1536, nGpuLayers = 0, offloadKqv = false, temperature = 0f)
            check(runner.loadModel(targetContext.cacheDir.resolve("graph-review-qwen.gguf").path, config))
            for (item in prompts) {
                val source = if (item.followUp) history.recall(item.question, item.id) else null
                if (item.followUp && source?.id != item.sourceId) {
                    report("No matching source for ${item.title}")
                    continue
                }
                val prompt = source?.prompt(item.question) ?: item.question
                runner.clearContext()
                val instruction = if (source == null) "Answer the user briefly in one or two sentences."
                else "Answer the question in one short sentence using the exact facts, names and numbers in the note."
                check(runner.processSystemPrompt(instruction) == 0)
                check(runner.processUserPrompt(prompt, 112) == 0)
                while (runner.nextToken() != null) Unit
                runner.finalizeGeneration()
                val answer = runner.getContent().trim()
                if (answer.isEmpty() || !item.matches(answer)) {
                    report("Answer did not pass the fact check for ${item.title}")
                    continue
                }
                val delivery = when (runner.getStopReason()) {
                    StopReason.EOG -> "Complete"
                    StopReason.MAX_TOKENS -> "TokenLimit"
                    else -> error("Unexpected stop")
                }
                save(item, answer, delivery, source?.id)
                report("Saved ${item.title}" + if (source != null) " with verified source and answer" else "")
            }
        } finally {
            runner.unloadModel()
            runner.shutdown()
        }
    }

    private suspend fun writeImages(prompts: List<GraphQuestion>, vulkan: Boolean) {
        if (prompts.isEmpty()) return
        val runner = DiffusionRunner()
        runner.initialize(targetContext.applicationInfo.nativeLibraryDir)
        try {
            val config = DiffusionModelConfig(
                modelPath = targetContext.cacheDir.resolve("graph-review-sd-turbo.gguf").path,
                runtimeBackend = if (vulkan) DiffusionRuntimeBackend.VULKAN else DiffusionRuntimeBackend.CPU,
                nThreads = 4, keepClipOnCpu = true, keepVaeOnCpu = !vulkan, offloadToCpu = true,
                samplingScheduler = 6, // Simple schedule used in the SD-Turbo device checks.
                prediction = 0, diffusionFlashAttn = true, enableMmap = true,
            )
            check(runner.preflightModel(config) is DiffusionPreflightResult.Fit)
            check(runner.loadModel(config))
            for (item in prompts) {
                val bytes = checkNotNull(runner.txt2Img(ImageGenParams(
                    prompt = item.question, width = 384, height = 384, steps = 2, cfgScale = 1f,
                    seed = 42, sampleMethod = SampleMethod.EULER,
                )))
                val bitmap = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                check(bitmap.width == 384 && bitmap.height == 384)
                bitmap.recycle()
                val path = media.saveImage("answer", bytes)
                media.retain(item.id, mapOf("answer" to listOf(path))) {
                    save(item, "", "Complete", null)
                }
                media.clear()
                report("Saved ${item.title} with a generated image")
            }
        } finally {
            media.clear()
            runner.release()
        }
    }

    private suspend fun save(item: GraphQuestion, text: String, delivery: String, sourceId: String?) {
        val thread = ChatThread(
            item.id, item.title, System.currentTimeMillis(), tags = item.topic, titleSource = Marker,
            mode = if (item.image) GenerationMode.Image else GenerationMode.Text,
        )
        history.save(thread, listOf(
            StoredMessage(item.id, 0, "question", "User", item.question),
            StoredMessage(item.id, 1, "answer", "Assistant", text, delivery,
                mediaCount = if (item.image) 1 else null, sourceChatId = sourceId),
        ))
    }

    private suspend fun verify() {
        val links = history.references(graphQuestions.map { it.id }).first()
        var checked = 0
        for (item in graphQuestions) {
            val thread = history.thread(item.id) ?: continue
            val rows = history.messages(item.id)
            check(thread.titleSource == Marker && rows.first().text == item.question)
            val reply = rows[1]
            if (item.image) {
                val file = targetContext.noBackupFilesDir.resolve("chat-media/${item.id}/answer.0000.png")
                check(reply.mediaCount == 1 && file.length() > 0)
            } else check(reply.text.isNotBlank())
            if (item.followUp) {
                check(reply.sourceChatId == item.sourceId && item.matches(reply.text))
                check(links.any { it.followUpId == item.id && it.sourceId == item.sourceId })
                check(history.connections(item.id).first().linked.any { it.id == item.sourceId })
                report("${item.title} → ${graphQuestions.first { it.id == item.sourceId }.title}: ${reply.text.take(150)}")
            }
            checked++
        }
        report("Verified $checked of ${graphQuestions.size} examples, ${links.size} cross-chat references")
        check(checked == graphQuestions.size)
    }

    private suspend fun removeUnchangedExamples() {
        for (item in graphQuestions) {
            val thread = history.thread(item.id) ?: continue
            val rows = history.messages(item.id)
            if (thread.titleSource != Marker || thread.pinned || thread.tags != item.topic || thread.summaryManual ||
                rows.size != 2 || rows.first().text != item.question
            ) continue
            history.delete(item.id)
            if (item.image) media.deleteHistory(item.id)
        }
    }

    private val GraphQuestion.sourceId get() = graphQuestions.first { it.topic == topic }.id
    private fun GraphQuestion.matches(answer: String) = expected.all { answer.contains(it, ignoreCase = true) }
    private fun report(message: String) = sendStatus(0, Bundle().apply { putString("stream", "$message\n") })

    private companion object {
        const val Marker = "graph-example-v1"
    }
}
