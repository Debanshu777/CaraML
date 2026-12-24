package com.debanshu777.caraml.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.LocalState
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

abstract class PrepareIosBzip2Task : DefaultTask() {
    @get:Input abstract val target: Property<String>
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val bridgeDirectory: DirectoryProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun prepare() {
        val targetName = target.get()
        val simulator = targetName == "iosSimulatorArm64"
        require(simulator || targetName == "iosArm64")
        val sdk = if (simulator) "iphonesimulator" else "iphoneos"
        val sdkPath = command(listOf("xcrun", "--sdk", sdk, "--show-sdk-path")).trim()
        val output = outputDirectory.get().asFile.toPath()
        Files.createDirectories(output)
        val source = bridgeDirectory.get().asFile.toPath().resolve("bzip2_bridge.cpp")
        val obj = output.resolve("bzip2_bridge.o")
        command(listOf("xcrun", "--sdk", sdk, "clang++", "-std=c++17", "-O2", "-fvisibility=hidden",
            "-target", "arm64-apple-ios17.2" + if (simulator) "-simulator" else "",
            "-isysroot", sdkPath, "-I${bridgeDirectory.get().asFile}", source.toString(), "-c", "-o", obj.toString()))
        command(listOf("xcrun", "libtool", "-static", "-o", output.resolve("libcaraml_bzip2.a").toString(), obj.toString()))
    }
}

abstract class PrepareIosSherpaTask : DefaultTask() {
    @get:Input abstract val target: Property<String>
    @get:Input abstract val cmakeExecutable: Property<String>
    @get:Input abstract val ninjaExecutable: Property<String>
    @get:Input abstract val offline: Property<Boolean>
    @get:Input abstract val sourceVersion: Property<String>
    @get:Input abstract val sourceSha256: Property<String>
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val bridgeDirectory: DirectoryProperty
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE)
    abstract val onnxRuntimeArchive: RegularFileProperty
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val onnxHeaders: DirectoryProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty
    @get:LocalState abstract val workspace: DirectoryProperty

    @TaskAction
    fun prepare() {
        val targetName = target.get()
        val simulator = targetName == "iosSimulatorArm64"
        require(simulator || targetName == "iosArm64")
        val version = sourceVersion.get()
        val sourceSha = sourceSha256.get()
        val root = workspace.get().asFile.toPath().toAbsolutePath()
        val output = outputDirectory.get().asFile.toPath().toAbsolutePath()
        Files.createDirectories(root)
        val archive = root.resolve("sherpa-onnx-v$version.tar.gz")
        SpeechBuildSupport.fetchPinned(archive, "https://codeload.github.com/k2-fsa/sherpa-onnx/tar.gz/refs/tags/v$version", sourceSha, offline.get())
        val source = root.resolve("sherpa-onnx-$version")
        if (!Files.isRegularFile(source.resolve(".caraml-verified-source")) || Files.readString(source.resolve(".caraml-verified-source")).trim() != sourceSha) {
            SpeechBuildSupport.extractPinnedTarGz(archive, source, "sherpa-onnx-$version", ".caraml-verified-source", sourceSha)
        }
        val sdk = if (simulator) "iphonesimulator" else "iphoneos"
        val platform = if (simulator) "SIMULATORARM64" else "OS64"
        val sdkPath = command(listOf("xcrun", "--sdk", sdk, "--show-sdk-path")).trim()
        val ninja = ninjaExecutable.get()
        val build = root.resolve("cmake/$targetName")
        val runtime = onnxRuntimeArchive.get().asFile.toPath().toAbsolutePath()
        val runtimeSha = SpeechBuildSupport.sha256(runtime)
        Files.createDirectories(output)
        val runtimeCopy = output.resolve("libonnxruntime.a")
        Files.copy(runtime, runtimeCopy, StandardCopyOption.REPLACE_EXISTING)
        val environment = mapOf(
            "SHERPA_ONNXRUNTIME_INCLUDE_DIR" to onnxHeaders.get().asFile.absolutePath,
            "SHERPA_ONNXRUNTIME_LIB_DIR" to output.toString(),
        )
        command(listOf(cmakeExecutable.get(), "-S", source.toString(), "-B", build.toString(), "-G", "Ninja",
            "-DCMAKE_MAKE_PROGRAM=$ninja",
            "-DFETCHCONTENT_FULLY_DISCONNECTED=${if (offline.get()) "ON" else "OFF"}", "-DCMAKE_TOOLCHAIN_FILE=${source.resolve("toolchains/ios.toolchain.cmake")}",
            "-DPLATFORM=$platform", "-DENABLE_BITCODE=0", "-DENABLE_ARC=1", "-DENABLE_VISIBILITY=0",
            "-DBUILD_SHARED_LIBS=OFF", "-DSHERPA_ONNX_ENABLE_PYTHON=OFF", "-DSHERPA_ONNX_ENABLE_BINARY=OFF",
            "-DSHERPA_ONNX_ENABLE_TESTS=OFF", "-DSHERPA_ONNX_ENABLE_CHECK=OFF", "-DSHERPA_ONNX_ENABLE_PORTAUDIO=OFF",
            "-DSHERPA_ONNX_ENABLE_JNI=OFF", "-DSHERPA_ONNX_ENABLE_C_API=ON", "-DSHERPA_ONNX_ENABLE_WEBSOCKET=OFF",
            "-DSHERPA_ONNX_USE_PRE_INSTALLED_ONNXRUNTIME_IF_AVAILABLE=ON", "-DSHERPA_ONNX_ENABLE_COREML=OFF", "-DDEPLOYMENT_TARGET=17.2"), environment)
        command(listOf(cmakeExecutable.get(), "--build", build.toString(), "--parallel", "6"), environment)
        val appSources = bridgeDirectory.get().asFile.toPath()
        val targetFlag = "arm64-apple-ios17.2" + if (simulator) "-simulator" else ""
        val bridgeObject = output.resolve("sherpa_bridge.o")
        val audioObject = output.resolve("audio_bridge.o")
        command(listOf("xcrun", "--sdk", sdk, "clang++", "-std=c++17", "-O2", "-fvisibility=hidden", "-target", targetFlag,
            "-isysroot", sdkPath, "-I$source", appSources.resolve("sherpa_bridge.cpp").toString(), "-c", "-o", bridgeObject.toString()))
        command(listOf("xcrun", "--sdk", sdk, "clang++", "-x", "objective-c++", "-fobjc-arc", "-std=c++17", "-O2", "-fvisibility=hidden",
            "-target", targetFlag, "-isysroot", sdkPath, "-I$appSources", appSources.resolve("audio_bridge.mm").toString(),
            "-framework", "AVFoundation", "-framework", "Foundation", "-c", "-o", audioObject.toString()))
        val archives = Files.list(build.resolve("lib")).use { paths -> paths.filter { it.fileName.toString().endsWith(".a") }.sorted().map(Path::toString).toList() }
        check(archives.isNotEmpty()) { "sherpa-onnx build produced no static libraries" }
        val combined = output.resolve("libcaraml_sherpa_apple.a")
        command(listOf("xcrun", "libtool", "-static", "-o", combined.toString(), bridgeObject.toString(), audioObject.toString(), *archives.toTypedArray()))
        command(listOf("xcrun", "lipo", "-verify_arch", "arm64", combined.toString()))
        val sourceFiles = listOf("sherpa_bridge.cpp", "sherpa_bridge.h", "audio_bridge.mm")
            .associateWith { SpeechBuildSupport.sha256(appSources.resolve(it)) }
        val buildMarker = output.resolve(".caraml-build.json")
        val sourcesJson = sourceFiles.entries.joinToString(",", "{", "}") { "\"${it.key}\":\"${it.value}\"" }
        Files.writeString(buildMarker, "{\"target\":\"$targetName\",\"sherpa\":\"$version\",\"sourceSha256\":\"$sourceSha\",\"onnxRuntimeSha256\":\"$runtimeSha\",\"sources\":$sourcesJson}\n")
    }
}

private fun command(arguments: List<String>, environment: Map<String, String> = emptyMap()): String {
    val process = ProcessBuilder(arguments).redirectErrorStream(true)
    process.environment().putAll(environment)
    val child = process.start()
    val output = child.inputStream.bufferedReader().readText()
    val exit = child.waitFor()
    if (exit != 0) error("Command failed ($exit): ${arguments.joinToString(" ")}\n$output")
    return output
}
