package com.debanshu777.caraml.gradle

import org.gradle.api.GradleException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class IosSpeechToolsTest {
    private val root = Files.createTempDirectory("ios-speech-tools-")

    @AfterTest
    fun cleanup() = SpeechBuildSupport.deleteTree(root)

    @Test
    fun `lipo receives the archive before the architecture list on Xcode 16`() {
        val archive = root.resolve("speech files/libcaraml_sherpa_apple.a")
        val command = IosSpeechTools.verifyArm64Command(archive)
        assertEquals(listOf("xcrun", "lipo", archive.toString(), "-verify_arch", "arm64"), command)
    }

    @Test
    fun `IDE PATH without Homebrew still finds installed CMake`() {
        val cmake = tool("homebrew/bin/cmake")
        assertEquals(cmake.toRealPath().toString(), resolve("cmake", fallbacks = listOf(cmake.parent)))
    }

    @Test
    fun `CMake and Ninja fall back to Android SDK with an empty PATH`() {
        val sdk = root.resolve("android-sdk")
        val cmake = tool("android-sdk/cmake/3.31.1/bin/cmake")
        val ninja = tool("android-sdk/cmake/3.31.1/bin/ninja")
        for ((name, expected) in listOf("cmake" to cmake, "ninja" to ninja)) {
            assertEquals(expected.toRealPath().toString(), resolve(name, environment = mapOf("ANDROID_HOME" to sdk.toString())))
        }
    }

    @Test
    fun `default macOS SDK location supplies Ninja when no SDK environment is set`() {
        val ninja = tool("home/Library/Android/sdk/cmake/3.31.1/bin/ninja")
        assertEquals(ninja.toRealPath().toString(), resolve("ninja"))
    }

    @Test
    fun `explicit executable with spaces takes precedence over PATH and fallbacks`() {
        val explicit = tool("custom tools/cmake")
        val onPath = tool("path/bin/cmake")
        val fallback = tool("fallback/bin/cmake")
        assertEquals(explicit.toRealPath().toString(), resolve(
            "cmake", "\"$explicit\"", mapOf("PATH" to onPath.parent.toString()), listOf(fallback.parent),
        ))
        assertEquals(onPath.toRealPath().toString(), resolve(
            "cmake", environment = mapOf("PATH" to onPath.parent.toString()), fallbacks = listOf(fallback.parent),
        ))
    }

    @Test
    fun `invalid explicit executable fails with actionable override guidance`() {
        val fallback = tool("fallback/bin/cmake")
        val error = assertFailsWith<GradleException> {
            resolve("cmake", root.resolve("missing").toString(), fallbacks = listOf(fallback.parent))
        }
        assertTrue(error.message.orEmpty().contains("CMAKE_PATH must name an absolute executable file"))
    }

    @Test
    fun `non-executable file is skipped and missing tool explains how to configure it`() {
        val invalid = root.resolve("bin/ninja")
        Files.createDirectories(invalid.parent)
        Files.writeString(invalid, "not executable")
        val error = assertFailsWith<GradleException> {
            resolve("ninja", environment = mapOf("PATH" to invalid.parent.toString()))
        }
        assertTrue(error.message.orEmpty().contains("-PNINJA_PATH=/absolute/path/to/ninja"))
    }

    private fun resolve(
        name: String,
        override: String = "",
        environment: Map<String, String> = emptyMap(),
        fallbacks: List<Path> = emptyList(),
    ) = IosSpeechTools.resolve(name, override, environment, root.resolve("home"), fallbacks)

    private fun tool(relative: String): Path {
        val path = root.resolve(relative)
        Files.createDirectories(path.parent)
        Files.writeString(path, "#!/bin/sh\nexit 0\n")
        check(path.toFile().setExecutable(true))
        return path
    }
}
