package com.debanshu777.caraml.gradle

import org.gradle.api.GradleException
import org.gradle.api.provider.Provider
import org.gradle.api.provider.ProviderFactory
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/** Resolve tools only when iOS speech tasks execute; unrelated configuration needs no iOS tools. */
object IosSpeechTools {
    // Xcode 16 treats every argument after -verify_arch as an architecture name.
    internal fun verifyArm64Command(archive: Path) =
        listOf("xcrun", "lipo", archive.toString(), "-verify_arch", "arm64")

    fun executable(providers: ProviderFactory, name: String): Provider<String> {
        val variable = name.uppercase()
        return providers.gradleProperty("${variable}_PATH")
            .orElse(providers.environmentVariable(variable))
            .orElse(providers.environmentVariable("${variable}_PATH"))
            .orElse("")
            .map { resolve(name, it) }
    }

    internal fun resolve(
        name: String,
        override: String,
        environment: Map<String, String> = System.getenv(),
        home: Path = Path.of(System.getProperty("user.home")),
        fallbackDirectories: List<Path> = listOf(
            Path.of("/opt/homebrew/bin"),
            Path.of("/usr/local/bin"),
            Path.of("/Applications/CMake.app/Contents/bin"),
        ),
    ): String {
        fun executable(path: Path): String? = path.takeIf {
            it.isAbsolute && Files.isRegularFile(it) && Files.isExecutable(it)
        }?.toRealPath()?.toString()

        if (override.isNotBlank()) {
            return executable(Path.of(override.trim().removeSurrounding("\"")))
                ?: throw GradleException("${name.uppercase()}_PATH must name an absolute executable file: $override")
        }

        val pathDirectories = environment["PATH"].orEmpty().split(File.pathSeparatorChar)
            .filter(String::isNotBlank)
            .map { Path.of(it.trim().removeSurrounding("\"")) }
            .filter(Path::isAbsolute)
        (pathDirectories + fallbackDirectories).firstNotNullOfOrNull { executable(it.resolve(name)) }
            ?.let { return it }

        val sdkRoots = listOfNotNull(
            environment["ANDROID_HOME"]?.takeIf(String::isNotBlank)?.let(Path::of),
            environment["ANDROID_SDK_ROOT"]?.takeIf(String::isNotBlank)?.let(Path::of),
            home.resolve("Library/Android/sdk"),
        ).distinct()
        for (sdkRoot in sdkRoots) {
            val cmake = sdkRoot.resolve("cmake")
            if (!Files.isDirectory(cmake)) continue
            Files.list(cmake).use { versions ->
                versions.sorted(Comparator.reverseOrder()).toList()
                    .firstNotNullOfOrNull { executable(it.resolve("bin/$name")) }
                    ?.let { return it }
            }
        }
        throw GradleException(
            "Cannot find $name for the iOS speech build. Install CMake and Ninja, install Android SDK CMake, " +
                "or set -P${name.uppercase()}_PATH=/absolute/path/to/$name " +
                "(also accepts ${name.uppercase()} or ${name.uppercase()}_PATH environment variables)."
        )
    }
}
