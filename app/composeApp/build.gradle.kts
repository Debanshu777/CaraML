import com.debanshu777.caraml.gradle.IosSpeechTools
import com.debanshu777.caraml.gradle.PrepareIosSherpaTask
import com.debanshu777.caraml.gradle.SpeechBuildSupport
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlinSerialization)
}

// Generate resource accessors under the same root as the application code.
compose.resources {
    packageOfResClass = "com.debanshu777.caraml.generated.resources"
}

val minIos = "17.2"

kotlin {
    android {
        namespace = "com.debanshu777.caraml.shared"
        androidResources.enable = true
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
        withHostTest {}
    }

    val nativeEngineProject = project(":nativeEngine")
    val nativeEngineBuildDir =
        nativeEngineProject.layout.buildDirectory
            .get()
            .asFile

    listOf(
        Triple(iosArm64(), "iPhoneOS", "iosArm64"),
        Triple(iosSimulatorArm64(), "iPhoneSimulator", "iosSimulatorArm64"),
    ).forEach { (target, sdkName, archName) ->
        val bzipOutput = layout.buildDirectory.dir("bzip2/${target.name}")
        val prepareBzip2 = tasks.register<com.debanshu777.caraml.gradle.PrepareIosBzip2Task>("prepareBzip2${target.name.replaceFirstChar { it.uppercase() }}") {
            this.target.set(target.name)
            bridgeDirectory.set(layout.projectDirectory.dir("src/iosMain/cpp"))
            outputDirectory.set(bzipOutput)
        }
        target.compilations.getByName("main").cinterops.create("bzip2") {
            defFile("src/iosMain/cpp/bzip2.def")
            compilerOpts("-I${projectDir}/src/iosMain/cpp")
            extraOpts("-libraryPath", bzipOutput.get().asFile.absolutePath)
            tasks.named(interopProcessingTaskName).configure {
                dependsOn(prepareBzip2)
                inputs.file(bzipOutput.map { it.file("libcaraml_bzip2.a") })
            }
        }
        val sherpaOutput = layout.buildDirectory.dir("sherpa/${target.name}")
        val suffix = target.name.replaceFirstChar { it.uppercase() }
        val prepareSherpa = tasks.register<PrepareIosSherpaTask>("prepareSherpa$suffix") {
            dependsOn(":plugin-onnx:prepareOnnx$suffix")
            this.target.set(target.name)
            cmakeExecutable.set(IosSpeechTools.executable(providers, "cmake"))
            ninjaExecutable.set(IosSpeechTools.executable(providers, "ninja"))
            offline.set(gradle.startParameter.isOffline)
            sourceVersion.set(SpeechBuildSupport.VERSION)
            sourceSha256.set(SpeechBuildSupport.SOURCE_SHA256)
            bridgeDirectory.set(layout.projectDirectory.dir("src/iosMain/cpp"))
            onnxRuntimeArchive.set(project(":plugin-onnx").layout.buildDirectory.file("apple/${target.name}/runtime.a"))
            onnxHeaders.set(project(":plugin-onnx").layout.buildDirectory.dir("apple/${target.name}/Headers"))
            outputDirectory.set(sherpaOutput)
            workspace.set(layout.buildDirectory.dir("sherpa-build/${target.name}"))
        }
        target.compilations.getByName("main").cinterops.create("sherpaBridge") {
            defFile("src/iosMain/cpp/sherpa_bridge.def")
            compilerOpts("-I${projectDir}/src/iosMain/cpp")
            extraOpts("-libraryPath", sherpaOutput.get().asFile.absolutePath)
            tasks.named(interopProcessingTaskName).configure {
                dependsOn(prepareSherpa)
                inputs.file(sherpaOutput.map { it.file("libcaraml_sherpa_apple.a") })
            }
        }
        val mergeTaskName = "mergeLlamaRunnerStatic${archName.replaceFirstChar { it.uppercase() }}"
        val libPath = nativeEngineBuildDir.resolve("llama-runner-ios/$sdkName/$archName").absolutePath
        val mergedLib = "$libPath/libllama_runner_merged.a"
        // Link both the app and its test executable against the exact archive that
        // CMake produced. Depending on the merge alone can reuse stale Kotlin binaries.
        target.binaries.configureEach {
            linkTaskProvider.configure {
                dependsOn(":nativeEngine:$mergeTaskName")
                inputs.file(mergedLib)
            }
            linkerOpts(
                "-L$libPath",
                "-Wl,-force_load",
                mergedLib,
                "-framework",
                "Metal",
                "-framework",
                "Accelerate",
                "-framework",
                "Foundation",
                "-framework",
                "UserNotifications",
                "-framework",
                "AVFoundation",
                "-framework",
                "AVFAudio",
                "-lbz2",
                "-Wl,-no_implicit_dylibs",
            )
        }
        target.binaries.framework {
            baseName = "ComposeApp"
            isStatic = false
            freeCompilerArgs += "-Xbinary=bundleId=com.debanshu777.caraml"
            freeCompilerArgs += "-Xoverride-konan-properties=osVersionMin.ios_simulator_arm64=$minIos;osVersionMin.ios_arm64=$minIos"
        }
    }

    jvm()

    sourceSets {
        // Share Java-compatible downloads; platform HTTP factories remain separate.
        androidMain { kotlin.srcDir("src/javaMain/kotlin") }
        jvmMain {
            kotlin.srcDir("src/javaMain/kotlin")
            kotlin.srcDir("src/skiaMain/kotlin")
        }
        iosMain { kotlin.srcDir("src/skiaMain/kotlin") }
        // Opt-in physical-device harness; excluded from ordinary app/framework builds.
        if (providers.gradleProperty("iosBenchmark").orNull == "true") {
            iosMain { kotlin.srcDir("src/iosBenchmark/kotlin") }
        }
        androidMain.dependencies {
            implementation(project(":plugin-speech"))
            implementation(libs.commons.compress)
            implementation(libs.androidx.activity.compose)
            implementation(libs.ktor.client.okhttp)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.uiTooling)
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.work.runtime.ktx)
        }
        commonMain.dependencies {
            implementation(libs.coil.compose)
            implementation(libs.coil.network.ktor)
            implementation(libs.coil.svg)
            implementation(libs.haze.blur)
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            implementation(libs.androidx.datastore)
            implementation(libs.androidx.datastore.preferences)
            implementation(project(":model-discovery"))
            implementation(project.dependencies.platform(libs.ktor))
            implementation(libs.ktor.client.core)
            implementation(project(":plugin-llama"))
            implementation(project(":plugin-diffusion"))
            implementation(project(":plugin-onnx"))
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.androidx.paging.common)
            implementation(libs.icons.extended)
            implementation(libs.androidx.room.runtime)
            implementation(project(":room-graph"))
            implementation(libs.androidx.sqlite.bundled)
            implementation(libs.navigation3.compose.ui)
            implementation(libs.navigation3.viewmodel)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.materialkolor)
            implementation(libs.okio)
            implementation(libs.markdown.m3)
            implementation(libs.markdown.coil3)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutinesTest)
            implementation(libs.compose.ui.test)
            implementation(project.dependencies.platform(libs.ktor))
            implementation("io.ktor:ktor-client-mock")
            implementation(libs.okio.fakefilesystem)
        }
        jvmTest.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(project.dependencies.platform(libs.ktor))
            implementation(libs.ktor.serialization.kotlinx.json)
        }
        jvmMain.dependencies {
            implementation(libs.shaderx)
            implementation(libs.commons.compress)
            implementation(project(":native-runtime"))
            implementation(libs.ktor.client.cio)
            implementation(libs.kotlinx.coroutinesSwing)
            implementation("org.slf4j:slf4j-simple:2.0.9")
        }
        iosMain.dependencies {
            implementation(libs.shaderx)
            implementation(libs.ktor.client.darwin)
        }
    }
}

// JVM tests exercise the native artifact filesystem from the selected producer profile.
val desktopArtifactFs by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}
dependencies {
    add(desktopArtifactFs.name, project(path = ":nativeEngine", configuration = "desktopArtifactFs"))
}

tasks.matching { it.name == "jvmTest" }.configureEach {
    dependsOn(desktopArtifactFs)
    (this as Test).apply {
        inputs.files(desktopArtifactFs)
        providers.gradleProperty("caramlVisualEvidenceDir").orNull?.let { path ->
            val directory = rootProject.file(path)
            environment("CARAML_VISUAL_EVIDENCE_DIR", directory.absolutePath)
            outputs.upToDateWhen { false } // An explicit capture also recreates any missing PNGs.
        }
        doFirst { systemProperty("caraml.native.lib.dir", desktopArtifactFs.singleFile.parentFile.absolutePath) }
        testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

dependencies {
    add("kspAndroid", libs.androidx.room.compiler)
    add("kspIosArm64", libs.androidx.room.compiler)
    add("kspIosSimulatorArm64", libs.androidx.room.compiler)
    add("kspJvm", libs.androidx.room.compiler)
}
