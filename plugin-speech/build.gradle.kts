import com.debanshu777.caraml.gradle.PrepareAndroidSherpaTask
import com.debanshu777.caraml.gradle.SpeechBuildSupport

plugins {
    alias(libs.plugins.androidLibrary)
}

val minAndroid = libs.versions.android.minSdk.get().toInt()
android {
    namespace = "com.debanshu777.caraml.sdk.plugin.speech"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    defaultConfig {
        minSdk = minAndroid
        consumerProguardFiles("sherpa-consumer-rules.pro")
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

val ortVersion = providers.gradleProperty("onnxRuntimeVersion").getOrElse(libs.versions.onnx.runtime.get())
val runtimeAar by configurations.creating {
    isCanBeConsumed = false
    isTransitive = false
}
val sdkDirectory = androidComponents.sdkComponents.sdkDirectory
val prepareSherpa = tasks.register<PrepareAndroidSherpaTask>("prepareAndroidSherpa") {
    group = "build"
    description = "Build sherpa-onnx JNI against the same ONNX Runtime as text inference"
    onnxRuntimeAar.set(layout.file(runtimeAar.elements.map { it.single().asFile }))
    androidSdk.set(sdkDirectory.map { it.asFile.absolutePath })
    minSdk.set(minAndroid)
    offline.set(gradle.startParameter.isOffline)
    sourceVersion.set(SpeechBuildSupport.VERSION)
    sourceSha256.set(SpeechBuildSupport.SOURCE_SHA256)
    wrapperSha256.set("a8d09d1d32f3eb8520482c6d3d43fae674681c5b050385967c70a3c2c9bf0ee7")
    outputDirectory.set(layout.buildDirectory.dir("generated/kitten"))
    jniDirectory.set(outputDirectory.dir("jni"))
    assetsDirectory.set(outputDirectory.dir("assets"))
    wrapperJar.set(layout.buildDirectory.file("generated/sherpa/sherpa-onnx.jar"))
    workspace.set(layout.buildDirectory.dir("kitten-build"))
}
dependencies {
    runtimeAar("com.microsoft.onnxruntime:onnxruntime-android:$ortVersion@aar")
    implementation(files(prepareSherpa.flatMap { it.wrapperJar }))
}
androidComponents.onVariants {
    it.sources.jniLibs?.addGeneratedSourceDirectory(prepareSherpa, PrepareAndroidSherpaTask::jniDirectory)
    it.sources.assets?.addGeneratedSourceDirectory(prepareSherpa, PrepareAndroidSherpaTask::assetsDirectory)
}
