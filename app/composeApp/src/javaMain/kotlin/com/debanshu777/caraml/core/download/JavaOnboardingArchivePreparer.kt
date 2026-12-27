package com.debanshu777.caraml.core.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID

/** Java-compatible Android/JVM implementation for the pinned Kitten `.tar.bz2` asset. */
class JavaOnboardingArchivePreparer : OnboardingArchivePreparer {
    override suspend fun prepareKitten(
        storageRoot: String,
        archivePath: String,
        lexiconPath: String,
        destinationPath: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Boolean = withContext(Dispatchers.IO) {
        val root = File(storageRoot).canonicalFile
        val archive = File(archivePath).canonicalFile
        val lexicon = File(lexiconPath).canonicalFile
        val destination = File(destinationPath).canonicalFile
        val parent = destination.parentFile ?: return@withContext false
        if (!archive.isFile || !lexicon.isFile || !archive.isInside(root) || !lexicon.isInside(root) ||
            !parent.isInside(root) || expectedFiles.isEmpty()
        ) return@withContext false

        recoverInterruptedPublication(root, destination, expectedFiles)
        parent.listFiles()?.filter { file ->
            file.name.startsWith(".${destination.name}.") && file.name.endsWith(".staging")
        }?.forEach(File::deleteRecursively)
        val staging = File(destination.parentFile, ".${destination.name}.${UUID.randomUUID()}.staging")
        val backup = File(destination.parentFile, ".${destination.name}.recovery-backup")
        try {
            if (!parent.isDirectory && !parent.mkdirs()) return@withContext false
            if (backup.exists() && !backup.deleteRecursively()) return@withContext false
            if (!staging.mkdir()) return@withContext false
            val expected = expectedFiles.associateBy(OnboardingArtifact::path)
            val observed = mutableSetOf<String>()
            val input = TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archive))))
            input.use { tar ->
                var entries = 0
                var expandedBytes = 0L
                while (true) {
                    val entry = tar.nextEntry ?: break
                    entries += 1
                    if (entries > MAX_ARCHIVE_ENTRIES) return@withContext false
                    val normalized = entry.name.replace('\\', '/')
                    if (normalized.startsWith('/') || normalized.split('/').any { it == ".." || it == "." } ||
                        entry.isSymbolicLink || entry.isLink || entry.isCharacterDevice || entry.isBlockDevice || entry.isFIFO
                    ) return@withContext false
                    if (entry.size < 0L || entry.size > MAX_ARCHIVE_EXPANDED_BYTES - expandedBytes) {
                        return@withContext false
                    }
                    expandedBytes += entry.size
                    if (entry.isDirectory) continue
                    if (!entry.isFile) return@withContext false
                    val relative = normalized.removePrefix(KITTEN_DIRECTORY_PREFIX)
                    if (relative == normalized) return@withContext false
                    val artifact = expected[relative]
                    if (artifact == null) {
                        // The upstream archive also carries eSpeak data, which the pinned 2.0.1
                        // adapter does not use. Validate its path and bounds, but do not publish it.
                        if (relative !in setOf("README.md", "LICENSE") && !relative.startsWith("espeak-ng-data/")) {
                            return@withContext false
                        }
                        drain(tar, entry.size)
                        continue
                    }
                    val outFile = File(staging, relative).canonicalFile
                    if (!outFile.isInside(staging.canonicalFile) || !observed.add(relative)) return@withContext false
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { output -> copyExactly(tar, output, entry.size) }
                    if (!matches(outFile, artifact)) return@withContext false
                }
            }
            if (observed != expected.keys - "lexicon-en-us.txt") return@withContext false
            val lexiconSpec = expected["lexicon-en-us.txt"] ?: return@withContext false
            val lexiconOutput = File(staging, lexiconSpec.path)
            Files.copy(lexicon.toPath(), lexiconOutput.toPath(), StandardCopyOption.REPLACE_EXISTING)
            if (!matches(lexiconOutput, lexiconSpec)) return@withContext false

            val hadPrevious = destination.exists()
            if (hadPrevious) {
                if (Files.isSymbolicLink(destination.toPath())) return@withContext false
                move(destination, backup)
            }
            try {
                move(staging, destination)
            } catch (error: Exception) {
                if (hadPrevious && backup.exists() && !destination.exists()) move(backup, destination)
                throw error
            }
            backup.deleteRecursively()
            true
        } catch (_: Exception) {
            false
        } finally {
            staging.deleteRecursively()
            if (backup.exists() && !destination.exists()) runCatching { move(backup, destination) }
            backup.deleteRecursively()
        }
    }

    override suspend fun inspectKitten(
        storageRoot: String,
        destinationPath: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Map<String, String>? = withContext(Dispatchers.IO) {
        try {
            val root = File(storageRoot).canonicalFile
            val destination = File(destinationPath).canonicalFile
            recoverInterruptedPublication(root, destination, expectedFiles)
            if (!destination.isDirectory || !destination.isInside(root) || Files.isSymbolicLink(destination.toPath())) {
                return@withContext null
            }
            verifiedFiles(root, destination, expectedFiles)
        } catch (_: Exception) {
            null
        }
    }

    private fun recoverInterruptedPublication(
        root: File,
        destination: File,
        expectedFiles: List<OnboardingArtifact>,
    ) {
        val backup = File(destination.parentFile, ".${destination.name}.recovery-backup")
        if (!backup.exists()) return
        val destinationValid = verifiedFiles(root, destination, expectedFiles) != null
        val backupValid = verifiedFiles(root, backup, expectedFiles) != null
        if (!destinationValid && backupValid) {
            destination.deleteRecursively()
            move(backup, destination)
        } else {
            backup.deleteRecursively()
        }
    }

    private fun verifiedFiles(
        root: File,
        directory: File,
        expectedFiles: List<OnboardingArtifact>,
    ): Map<String, String>? {
        if (!directory.isDirectory || !directory.isInside(root) || Files.isSymbolicLink(directory.toPath()) ||
            expectedFiles.isEmpty()
        ) return null
        val paths = linkedMapOf<String, String>()
        for (artifact in expectedFiles) {
            val file = File(directory, artifact.path).canonicalFile
            if (!file.isFile || !file.isInside(directory) || Files.isSymbolicLink(file.toPath()) ||
                !matches(file, artifact)
            ) return null
            paths[artifact.path] = file.absolutePath
        }
        return paths
    }

    private fun matches(file: File, artifact: OnboardingArtifact): Boolean =
        file.length() == artifact.sizeBytes && digest(file) == artifact.sha256

    private fun digest(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(BufferedInputStream(FileInputStream(file)), digest).use { input ->
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            while (input.read(buffer) != -1) { /* Consume the file into the digest. */ }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }

    private fun copyExactly(input: InputStream, output: FileOutputStream, byteCount: Long) {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var remaining = byteCount
        while (remaining > 0L) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            check(read > 0) { "Truncated archive entry" }
            output.write(buffer, 0, read)
            remaining -= read
        }
        output.fd.sync()
    }

    private fun drain(input: InputStream, byteCount: Long) {
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var remaining = byteCount
        while (remaining > 0L) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            check(read > 0) { "Truncated archive entry" }
            remaining -= read
        }
    }

    private fun move(source: File, destination: File) {
        try {
            Files.move(source.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath())
        }
    }

    private fun File.isInside(parent: File): Boolean {
        val parentPath = parent.canonicalPath.trimEnd(File.separatorChar) + File.separator
        return canonicalPath == parent.canonicalPath || canonicalPath.startsWith(parentPath)
    }


    private companion object {
        const val KITTEN_DIRECTORY_PREFIX = "kitten-nano-en-v0_8-int8/"
        const val MAX_ARCHIVE_ENTRIES = 512
        const val MAX_ARCHIVE_EXPANDED_BYTES = 64L * 1024L * 1024L
        const val COPY_BUFFER_BYTES = 128 * 1024
    }
}
