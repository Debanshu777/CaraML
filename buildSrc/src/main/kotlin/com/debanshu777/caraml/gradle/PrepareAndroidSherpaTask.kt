package com.debanshu777.caraml.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.LocalState
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

abstract class PrepareAndroidSherpaTask : DefaultTask() {
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val onnxRuntimeAar: RegularFileProperty
    @get:Input abstract val androidSdk: Property<String>
    @get:Input abstract val minSdk: Property<Int>
    @get:Input abstract val offline: Property<Boolean>
    @get:Input abstract val sourceVersion: Property<String>
    @get:Input abstract val sourceSha256: Property<String>
    @get:Input abstract val wrapperSha256: Property<String>
    @get:Internal abstract val outputDirectory: DirectoryProperty
    @get:OutputFile abstract val wrapperJar: RegularFileProperty
    @get:OutputDirectory abstract val jniDirectory: DirectoryProperty
    @get:OutputDirectory abstract val assetsDirectory: DirectoryProperty
    @get:LocalState abstract val workspace: DirectoryProperty

    @TaskAction
    fun prepare() {
        val work = workspace.get().asFile.toPath().toAbsolutePath()
        val published = outputDirectory.get().asFile.toPath().toAbsolutePath()
        val publishedWrapper = wrapperJar.get().asFile.toPath().toAbsolutePath()
        Files.createDirectories(publishedWrapper.parent)
        Files.createDirectories(work)
        Files.createDirectories(published.parent)
        val stage = Files.createTempDirectory(published.parent, "kitten-stage-")
        try {
            prepareInto(work, stage)
            if (Files.exists(published)) SpeechBuildSupport.deleteTree(published)
            Files.move(stage, published, StandardCopyOption.ATOMIC_MOVE)
            Files.move(published.resolve("sherpa-onnx.jar"), publishedWrapper,
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            SpeechBuildSupport.deleteTree(stage)
        }
    }

    private fun prepareInto(work: Path, out: Path) {
        val version = sourceVersion.get()
        val sourceSha = sourceSha256.get()
        val wrapperSha = wrapperSha256.get()
        val sourceTar = work.resolve("sherpa-onnx-v$version.tar.gz")
        val wrapperAar = work.resolve("sherpa-onnx-$version.aar")
        SpeechBuildSupport.fetchPinned(sourceTar, "https://codeload.github.com/k2-fsa/sherpa-onnx/tar.gz/refs/tags/v$version", sourceSha, offline.get())
        SpeechBuildSupport.fetchPinned(wrapperAar, "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$version/sherpa-onnx-$version.aar", wrapperSha, offline.get())

        val source = work.resolve("sherpa-onnx-$version")
        val marker = source.resolve(".caraml-verified-source")
        if (!Files.isRegularFile(marker) || Files.readString(marker).trim() != sourceSha) {
            SpeechBuildSupport.extractPinnedTarGz(sourceTar, source, "sherpa-onnx-$version", ".caraml-verified-source", sourceSha)
        }

        val wrapper = out.resolve("sherpa-onnx.jar")
        SpeechBuildSupport.extractZipEntries(wrapperAar, work.resolve("wrapper")) { it == "classes.jar" }
        Files.copy(work.resolve("wrapper/classes.jar"), wrapper, StandardCopyOption.REPLACE_EXISTING)

        val aar = onnxRuntimeAar.get().asFile.toPath()
        val expectedAar = SpeechBuildSupport.sha256(aar)
        val ort = work.resolve("ort")
        val aarMarker = ort.resolve("aar.sha256")
        if (!Files.isRegularFile(aarMarker) || Files.readString(aarMarker).trim() != expectedAar) {
            SpeechBuildSupport.deleteTree(ort)
            Files.createDirectories(ort)
            SpeechBuildSupport.extractZipEntries(aar, ort) { it.startsWith("headers/") || it in setOf("jni/arm64-v8a/libonnxruntime.so", "jni/x86_64/libonnxruntime.so") }
            Files.writeString(aarMarker, expectedAar)
        }

        val sdk = Path.of(androidSdk.get())
        val cmakeBin = sdk.resolve("cmake/3.31.1/bin")
        val executableSuffix = if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) ".exe" else ""
        val cmake = cmakeBin.resolve("cmake$executableSuffix")
        val ninja = cmakeBin.resolve("ninja$executableSuffix")
        val toolchain = sdk.resolve("ndk/28.2.13676358/build/cmake/android.toolchain.cmake")
        listOf(cmake, ninja, toolchain).forEach { check(Files.isRegularFile(it)) { "Install project Android SDK component: $it" } }
        val abis = listOf("arm64-v8a", "x86_64")
        for (abi in abis) {
            val build = work.resolve("sherpa-$abi")
            val env = mapOf(
                "SHERPA_ONNXRUNTIME_INCLUDE_DIR" to ort.resolve("headers").toString(),
                "SHERPA_ONNXRUNTIME_LIB_DIR" to ort.resolve("jni/$abi").toString(),
            )
            run(listOf(cmake.toString(), "-S", source.toString(), "-B", build.toString(), "-G", "Ninja",
                "-DCMAKE_MAKE_PROGRAM=$ninja", "-DCMAKE_TOOLCHAIN_FILE=$toolchain", "-DANDROID_ABI=$abi",
                "-DANDROID_PLATFORM=android-${minSdk.get()}", "-DCMAKE_BUILD_TYPE=Release", "-DBUILD_SHARED_LIBS=OFF",
                "-DSHERPA_ONNX_ENABLE_JNI=ON", "-DSHERPA_ONNX_ENABLE_C_API=OFF", "-DSHERPA_ONNX_ENABLE_BINARY=OFF",
                "-DSHERPA_ONNX_ENABLE_TESTS=OFF", "-DSHERPA_ONNX_ENABLE_WEBSOCKET=OFF", "-DSHERPA_ONNX_ENABLE_SPEAKER_DIARIZATION=OFF",
                "-DFETCHCONTENT_FULLY_DISCONNECTED=${if (offline.get()) "ON" else "OFF"}"), env)
            run(listOf(cmake.toString(), "--build", build.toString(), "--target", "sherpa-onnx-jni", "--parallel", "6"), env)
            val target = out.resolve("jni/$abi/libsherpa-onnx-jni.so")
            Files.createDirectories(target.parent)
            Files.copy(build.resolve("lib/${target.fileName}"), target, StandardCopyOption.REPLACE_EXISTING)
        }

        val notices = out.resolve("assets/caraml-speech-notices")
        Files.createDirectories(notices)
        Files.copy(source.resolve("LICENSE"), notices.resolve("sherpa-onnx-LICENSE"))
        val deps = work.resolve("sherpa-arm64-v8a/_deps")
        if (Files.isDirectory(deps)) Files.list(deps).use { dirs ->
            dirs.filter { Files.isDirectory(it) && it.fileName.toString().endsWith("-src") }.sorted().forEach { dependency ->
                listOf("LICENSE", "LICENSE.md", "LICENSE.txt", "COPYING", "COPYRIGHT").forEach { name ->
                    val license = dependency.resolve(name)
                    if (Files.isRegularFile(license)) {
                        val base = dependency.fileName.toString().removeSuffix("-src")
                        Files.copy(license, notices.resolve("$base-$name"), StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }
    }

    private fun run(command: List<String>, environment: Map<String, String> = emptyMap()) {
        val process = ProcessBuilder(command).redirectErrorStream(true)
        process.environment().putAll(environment)
        val child = process.start()
        val output = child.inputStream.bufferedReader().readText()
        val exit = child.waitFor()
        check(exit == 0) { "Command failed ($exit): ${command.joinToString(" ")}\n$output" }
    }
}
