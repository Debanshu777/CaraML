package com.debanshu777.caraml.core.download

/** Validates and atomically prepares the pinned Kitten archive into the app's durable model area. */
interface OnboardingArchivePreparer {
    suspend fun prepareKitten(
        storageRoot: String,
        archivePath: String,
        lexiconPath: String,
        destinationPath: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Boolean

    suspend fun inspectKitten(
        storageRoot: String,
        destinationPath: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Map<String, String>?
}

object UnsupportedOnboardingArchivePreparer : OnboardingArchivePreparer {
    override suspend fun prepareKitten(
        storageRoot: String,
        archivePath: String,
        lexiconPath: String,
        destinationPath: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Boolean = false

    override suspend fun inspectKitten(
        storageRoot: String,
        destinationPath: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Map<String, String>? = null
}
