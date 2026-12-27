package com.debanshu777.caraml.benchmark

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.os.Debug
import android.os.PowerManager
import android.os.SystemClock.elapsedRealtimeNanos as now
import com.debanshu777.caraml.sdk.plugin.llama.bridge.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Only the isolated benchmark init script includes this source. One fresh process per trial. */
class CppStudy : Instrumentation() {
    private lateinit var args: Bundle

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        args = arguments ?: Bundle()
        start()
    }

    private fun report(event: String, data: JSONObject) {
        data.put("event", event)
        sendStatus(0, Bundle().apply { putString("stream", "CARAML_CPP $data\n") })
    }

    private fun pss() = Debug.MemoryInfo().also(Debug::getMemoryInfo).totalPss
    private fun temperature() = targetContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.let { it / 10.0 } ?: -1.0

    private fun digest(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun reportMemory(model: File) {
        // Read smaps after the timing region. A failed read must not look like zero file-backed memory.
        val stats = JSONObject()
        val process = File("/proc/self/status").readLines()
        for (name in listOf("VmRSS", "VmHWM", "RssAnon", "RssFile")) {
            val line = process.firstOrNull { it.startsWith("$name:") } ?: continue
            stats.put(name, line.substringAfter(':').trim().substringBefore(' ').toLong())
        }
        runCatching {
            var active = false
            var rss = 0L
            var found = false
            File("/proc/self/smaps").forEachLine { line ->
                if (line.isNotEmpty() && (line[0] in '0'..'9' || line[0] in 'a'..'f')) {
                    active = line.endsWith("/" + model.name)
                    found = found || active
                } else if (active && line.startsWith("Rss:")) {
                    rss += line.substringAfter(':').trim().substringBefore(' ').toLong()
                }
            }
            if (found) stats.put("gguf_rss_kib", rss)
        }
        report("memory", stats)
    }

    override fun onStart() = runBlocking {
        var screen: PerformanceForegroundActivity? = null
        var runner: LlamaRunner? = null
        var result = Activity.RESULT_CANCELED
        try {
            check(targetContext.packageName in setOf("com.debanshu777.caraml.cppstudyprod", "com.debanshu777.caraml.cppstudytune"))
            val variant = requireNotNull(args.getString("variant"))
            require(variant == "production")
            val gpu = args.getString("gpu", "0").toInt().also { require(it == 0 || it == 99) }
            val ctx = args.getString("ctx", "2048").toInt().also { require(it in 2048..8192) }
            val test = args.getString("test", "speed")
            val root = File(targetContext.filesDir, "benchmarks").canonicalFile
            val model = File(root, requireNotNull(args.getString("model"))).canonicalFile
            require(model.parentFile == root && model.isFile && model.extension == "gguf")
            waitForIdleSync()
            val activity = startActivitySync(Intent(targetContext, PerformanceForegroundActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as PerformanceForegroundActivity
            screen = activity
            runOnMainSync { activity.window.attributes = activity.window.attributes.apply { screenBrightness = 0.1f } }
            val power = targetContext.getSystemService(PowerManager::class.java)
            fun focused() = activity.validationResumed && activity.validationFocused && power.isInteractive
            withTimeout(10_000) { while (!focused()) delay(50) }

            val probe = RunnerProbe(args.getString("preset", "stock"), gpu, ctx)
            val config = probe.config()
            // Count private cache entries outside timing. Present files alone
            // cannot prove a hit, since the backend checks their identity too.
            val shaderDir = File(targetContext.codeCacheDir, "caraml-vulkan")
            fun cacheEntries(): Int {
                if (android.system.Os.getenv("CARAML_VK_SPIRV_CACHE") != shaderDir.absolutePath) return -1
                return shaderDir.listFiles()?.count { it.name.endsWith(".spv") && it.length() > 0 } ?: -1
            }
            val entriesAtStart = cacheEntries()
            val diagnostic = args.getString("diagnostic") == "1"
            if (diagnostic) android.system.Os.setenv("CARAML_VK_DIAG", "1", true)
            fun snapshot(phase: String) {
                if (diagnostic) {
                    val data = probe.memory(phase, model)
                    sendStatus(0, Bundle().apply { putString("stream", "CARAML_MEMORY $data\n") })
                }
            }
            snapshot("start")
            val startTemp = temperature()
            val initStart = now()
            val engine = LlamaRunner()
            runner = engine
            engine.initialize(targetContext.applicationInfo.nativeLibraryDir)
            val loadStart = now()
            check(engine.loadModel(model.path, config))
            val loadEnd = now()
            val actual = engine.getGpuLayers()
            check(if (gpu == 0) actual == 0 else actual > 0)
            check(engine.getContextLimit() == ctx)
            report("load", JSONObject().put("probe", probe.describe(config)).put("variant", variant).put("model", model.name).put("layers", actual)
                .put("shader_files", entriesAtStart)
                .put("init_ms", (loadStart - initStart) / 1e6).put("load_ms", (loadEnd - loadStart) / 1e6)
                .put("pss_kib", pss()).put("start_c", startTemp).put("thermal", power.currentThermalStatus)
                .put("context", ctx).put("pid", android.os.Process.myPid()).put("engine", engine.engineVersion()))

            snapshot("loaded")
            suspend fun turn(label: String, prompt: String, limit: Int, fresh: Boolean, cancel: Boolean = false) {
                check(focused())
                val peak = AtomicLong(pss().toLong())
                val stayedFocused = AtomicBoolean(true)
                val monitor = launch(Dispatchers.IO) {
                    while (isActive) {
                        if (!focused()) stayedFocused.set(false)
                        peak.accumulateAndGet(pss().toLong(), ::maxOf)
                        delay(100)
                    }
                }
                val content = StringBuilder()
                val thought = StringBuilder()
                val events = ArrayList<InferenceChunk>(limit + 1)
                var first = 0L
                var last = 0L
                var count = 0
                val start = now()
                if (fresh) {
                    engine.clearContext()
                    check(engine.getContextUsed() == 0)
                    check(engine.processSystemPrompt("You are a helpful assistant.") == 0)
                }
                check(engine.processUserPrompt(prompt, limit) == 0)
                val ready = now()
                val stream = engine.generateStructuredChunks()
                stream.collect { chunk ->
                    if (chunk.isTokenEvent) {
                        last = now()
                        if (++count == 1) first = last
                        if (cancel && count == 4) engine.cancelGenerate()
                    }
                    events.add(chunk)
                    if (chunk.reasoningResync) thought.clear()
                    if (chunk.contentResync) content.clear()
                    thought.append(chunk.reasoningDelta)
                    content.append(chunk.contentDelta)
                }
                engine.finalizeGeneration()
                val end = now()
                monitor.cancelAndJoin()
                val reason = engine.getStopReason()
                check(focused() && stayedFocused.get())
                check(count in 1..limit)
                if (cancel) check(count == 4 && reason == StopReason.CANCELLED)
                else check(reason == StopReason.MAX_TOKENS || reason == StopReason.EOG)
                check(engine.getReasoning() == thought.toString() && engine.getContent() == content.toString())
                check(engine.getContentDelta().isEmpty() && engine.getReasoningDelta().isEmpty())
                check(cancel || content.isNotBlank() || thought.isNotBlank())
                val trace = JSONArray()
                events.forEach { trace.put(JSONArray().put(it.isTokenEvent).put(it.reasoningResync)
                    .put(it.contentResync).put(it.reasoningDelta).put(it.contentDelta)) }
                report("turn", JSONObject().put("label", label).put("tokens", count).put("stop", reason)
                    .put("used", engine.getContextUsed()).put("events_sha256", digest(trace.toString()))
                    .put("content_sha256", digest(content.toString())).put("reasoning_sha256", digest(thought.toString()))
                    .put("prefill_ms", (ready - start) / 1e6).put("first_ms", (first - start) / 1e6)
                    .put("decode_tps", if (count > 1 && last > first) (count - 1) * 1e9 / (last - first) else 0.0)
                    .put("finish_ms", (end - last) / 1e6).put("reply_ms", (end - start) / 1e6)
                    .put("peak_pss_kib", maxOf(peak.get(), pss().toLong())).put("thermal", power.currentThermalStatus))
            }
            withContext(Dispatchers.Default) {
                val prompt = "Explain how rain forms in simple language. Write a detailed answer of at least 100 words."
                when (test) {
                    "speed" -> {
                        turn("warmup", prompt, 32, true)
                        snapshot("warm")
                        turn("speed", prompt, 96, true)
                        turn("followup", "Explain the first step again in one sentence.", 24, false)
                    }
                    "lifecycle" -> {
                        val longPrompt = "North winds bring clouds over the mountains. ".repeat(56) +
                            "Remember that our project name is Maple. Repeat only the project name."
                        turn("long", longPrompt, 32, true)
                        snapshot("warm")
                        turn("followup", "What is the project name?", 32, false)
                        turn("cancel", prompt, 64, false, true)
                        turn("recovery", "Please recall the project name.", 24, false)
                        engine.clearContext()
                        check(engine.getContextUsed() == 0)
                        engine.unloadModel()
                        snapshot("beforeReload")
                        check(engine.loadModel(model.path, config) && engine.getGpuLayers() == actual)
                        turn("reload", "Write the word blue.", 16, true)
                    }
                    else -> error("Unknown test")
                }
            }
            reportMemory(model)
            snapshot("generated")
            if (diagnostic) {
                delay(1500)
                snapshot("idle")
            }
            engine.unloadModel()
            snapshot("unloaded")
            if (diagnostic) {
                delay(1500)
                snapshot("released")
                engine.shutdown()
                runner = null
                snapshot("shutdown")
                delay(1500)
                snapshot("settled")
            }
            report("complete", JSONObject().put("end_c", temperature()).put("pss_kib", pss())
                .put("shader_files", cacheEntries())
                .put("thermal", power.currentThermalStatus))
            result = Activity.RESULT_OK
        } catch (e: Exception) {
            report("error", JSONObject().put("type", e.javaClass.simpleName)
                .put("where", e.stackTrace.firstOrNull()?.toString()))
        } finally {
            runner?.shutdown()
            screen?.let { runOnMainSync { it.finish() } }
            finish(result, Bundle())
        }
    }
}
