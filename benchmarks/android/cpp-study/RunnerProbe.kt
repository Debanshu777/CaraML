package com.debanshu777.caraml.benchmark

import android.os.Debug
import android.system.Os
import com.debanshu777.caraml.sdk.plugin.llama.bridge.NativeRunnerConfig
import org.json.JSONObject
import java.io.File

/** Debug instrumentation only. Each configuration is applied before the first native library load. */
internal class RunnerProbe(val preset: String, private val gpu: Int, private val ctx: Int) {
    private val capacities = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { cpu ->
        runCatching { File("/sys/devices/system/cpu/cpu$cpu/cpu_capacity").readText().trim().toInt() }
            .getOrNull()?.takeIf { it > 0 }?.let { cpu to it }
    }
    private val fast = capacities.filter { it.second >= ((capacities.maxOfOrNull { p -> p.second } ?: 0) * 0.7).toInt() }
    private val mask = fast.joinToString(",") { it.first.toString() }

    fun config(): NativeRunnerConfig {
        val base = NativeRunnerConfig(nCtx = ctx, nThreads = 4, nThreadsBatch = 4, nBatch = 256, nUbatch = 64,
            nGpuLayers = gpu, temperature = 0f, offloadKqv = gpu != 0, autoFit = false)
        fun option(key: String, value: String = "1"): NativeRunnerConfig {
            Os.setenv(key, value, true)
            return base
        }
        fun pinned(count: Int): NativeRunnerConfig {
            require(fast.size >= count)
            return base.copy(nThreads = count, nThreadsBatch = fast.size, cpuMask = mask, cpuMaskBatch = mask)
        }
        return when (preset) {
            "stock" -> base
            "barrier" -> option("CARAML_CPU_ATOMIC_BARRIER")
            "pinAtomic" -> { option("CARAML_CPU_ATOMIC_BARRIER"); pinned(4) }
            "concat" -> option("CARAML_FAST_CONCAT")
            "both" -> { option("CARAML_CPU_ATOMIC_BARRIER"); option("CARAML_FAST_CONCAT") }
            "sparse" -> option("CARAML_VK_SPARSE_EMBEDDING")
            "release" -> option("CARAML_VK_RELEASE_POOL")
            "rows1" -> option("CARAML_VK_ROWS")
            "rows4" -> option("CARAML_VK_ROWS", "4")
            "vk8" -> option("CARAML_VK_SUBMIT_DIVISOR", "8")
            "vk0" -> option("CARAML_VK_SUBMIT_DIVISOR", "0")
            "vkfew" -> {
                option("CARAML_VK_SUBMIT_DIVISOR", "0")
                option("GGML_VK_MAX_NODES_PER_SUBMIT", "384")
            }
            "vkcombined" -> {
                option("CARAML_VK_SPARSE_EMBEDDING")
                option("CARAML_VK_SUBMIT_DIVISOR", "0")
            }
            "pin" -> pinned(4)
            "noReplay" -> { option("GGML_VK_DISABLE_GRAPH_REPLAY"); pinned(4) }
            "noReuse" -> { option("GGML_VK_DISABLE_DESCRIPTOR_REUSE"); pinned(4) }
            "noOpt" -> { option("GGML_VK_SPIRV_OPT", "0"); pinned(4) }
            "mmvq" -> { option("GGML_VK_FORCE_MMVQ"); pinned(4) }
            "cluster" -> { option("CARAML_CPU_CLUSTER"); pinned(4) }
            "micro4" -> base.copy(nUbatch = 4)
            "micro8" -> base.copy(nUbatch = 8)
            "micro16" -> base.copy(nUbatch = 16)
            "pin8" -> pinned(4).copy(nUbatch = 8)
            "pin4" -> pinned(4).copy(nUbatch = 4)
            "pin3" -> pinned(3)
            "two" -> base.copy(nThreads = 2)
            "three" -> base.copy(nThreads = 3)
            "five" -> base.copy(nThreads = 5)
            "chunk1" -> option("GGML_KLEIDIAI_CHUNK_MULTIPLIER")
            "chunk8" -> option("GGML_KLEIDIAI_CHUNK_MULTIPLIER", "8")
            "short" -> option("GGML_VK_MAX_NODES_PER_SUBMIT", "32")
            "submit" -> option("GGML_VK_MAX_NODES_PER_SUBMIT", "384")
            "sync" -> option("GGML_VK_DISABLE_ASYNC")
            "app" -> pinned(4).copy(nBatch = 512, nUbatch = 256)
            "unpin" -> base.copy(nBatch = 512, nUbatch = 256)
            else -> error("Unknown study configuration")
        }
    }

    fun describe(config: NativeRunnerConfig) = JSONObject().put("preset", preset)
        .put("sparseHit", Os.getenv("CARAML_VK_SPARSE_EMBEDDING_HIT") == "1")
        .put("threads", config.nThreads).put("batchThreads", config.nThreadsBatch)
        .put("batch", config.nBatch).put("microbatch", config.nUbatch).put("mask", config.cpuMask)
        .put("mmap", config.useMmap).put("capabilities", capacities.joinToString(",") { "${it.first}=${it.second}" })

    // Never store raw mapping names or addresses. smaps is read outside timed regions
    // in dedicated diagnostic runs, separately from the timing and peak PSS comparison.
    fun memory(phase: String, model: File): JSONObject {
        val info = Debug.MemoryInfo().also(Debug::getMemoryInfo)
        val groups = mutableMapOf<String, Long>()
        val result = JSONObject().put("phase", phase).put("total", info.totalPss)
            .put("heap", info.nativePss).put("java", info.dalvikPss).put("other", info.otherPss)
            .put("allocated", Debug.getNativeHeapAllocatedSize() / 1024).put("android", JSONObject(info.memoryStats))
        for (key in listOf("LIVE_BYTES", "PEAK_BYTES", "ALLOC_BYTES", "FREE_BYTES", "SHADER_COUNT", "SPIRV_BYTES")) {
            Os.getenv("CARAML_VK_$key")?.toLongOrNull()?.let { result.put(key, it) }
        }
        var group = "unknown"
        File("/proc/self/smaps").forEachLine { line ->
            if (line.isNotEmpty() && (line[0] in '0'..'9' || line[0] in 'a'..'f')) {
                group = when {
                    line.endsWith("/" + model.name) -> "gguf"
                    "/dev/mali" in line || "dmabuf" in line || "dma_buf" in line || "kgsl" in line -> "gpu"
                    "dalvik" in line || "art-" in line -> "art"
                    "scudo" in line || "libc_malloc" in line || "[heap]" in line -> "malloc"
                    "stack" in line -> "stack"
                    ".apk" in line || ".so" in line || ".odex" in line || ".vdex" in line -> "code"
                    "/" in line -> "file"
                    else -> "anonymous"
                }
            } else if (line.startsWith("Pss:")) {
                val kib = line.substringAfter(':').trim().substringBefore(' ').toLong()
                groups[group] = (groups[group] ?: 0L) + kib
            }
        }
        check(groups.values.sum() > 0)
        return result.put("pss", JSONObject(groups))
    }
}
