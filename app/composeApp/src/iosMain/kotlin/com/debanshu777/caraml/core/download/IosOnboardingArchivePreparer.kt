@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.debanshu777.caraml.core.download

import caraml.bzip2.caraml_bzip2_decompress_file
import com.debanshu777.caraml.core.download.transfer.SecureArtifactRoot
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.Path.Companion.toPath
import okio.Sink
import okio.use
import platform.Foundation.NSUUID

/** iOS implementation for the pinned Kitten `.tar.bz2` bundle. */
class IosOnboardingArchivePreparer : OnboardingArchivePreparer {
    override suspend fun prepareKitten(
        storageRoot: String,
        archivePath: String,
        lexiconPath: String,
        destinationPath: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Boolean = withContext(Dispatchers.Default) {
        val source = OnboardingModelCatalog.entries.singleOrNull { it.capability == OnboardingCapability.READ_ALOUD }
            ?: return@withContext false
        val archive = source.artifacts.singleOrNull { it.role == "archive" }
            ?: return@withContext false
        val lexicon = source.artifacts.singleOrNull { it.role == "lexicon" }
            ?: return@withContext false
        if (expectedFiles != source.derivedFiles) {
            return@withContext false
        }

        val root = runCatching { SecureArtifactRoot(storageRoot.toPath(normalize = true)) }.getOrNull()
            ?: return@withContext false
        try {
            val archiveRelative = relativePath(storageRoot, archivePath) ?: return@withContext false
            val lexiconRelative = relativePath(storageRoot, lexiconPath) ?: return@withContext false
            val destinationRelative = relativePath(storageRoot, destinationPath) ?: return@withContext false
            if (root.sha256(archiveRelative, archive.sizeBytes) != archive.sha256 ||
                root.sha256(lexiconRelative, lexicon.sizeBytes) != lexicon.sha256
            ) return@withContext false

            val expected = expectedFiles.associateBy(OnboardingArtifact::path)
            if (expected.isEmpty() || expected.keys.any { it.contains('/') || it == "." || it == ".." }) {
                return@withContext false
            }
            val parent = destinationRelative.substringBeforeLast('/')
            val name = destinationRelative.substringAfterLast('/')
            val staging = "$parent/.$name.staging"
            val backup = "$parent/.$name.recovery-backup"
            // Ensure the secure parent exists so cleanup/recovery of absent sibling paths can no-op safely.
            root.createParentDirectories("$parent/.onboarding-preparation")
            recoverInterruptedPublication(root, destinationRelative, expectedFiles)
            val unique = NSUUID().UUIDString.lowercase().replace("-", "")
            val archiveTemporary = "$parent/.$name.$unique.source.bz2"
            val tarTemporary = "$parent/.$name.$unique.tar"
            clearKnownFiles(root, staging, expectedFiles)
            root.removeEmptyDirectory(staging)
            clearKnownFiles(root, backup, expectedFiles)
            root.removeEmptyDirectory(backup)
            root.createParentDirectories("$staging/${expectedFiles.first().path}")

            try {
                check(writeVerifiedArchive(root, archiveRelative, archiveTemporary, archive))
                val sourcePath = "${storageRoot.trimEnd('/')}/$archiveTemporary"
                val destinationTarPath = "${storageRoot.trimEnd('/')}/$tarTemporary"
                val decompressed = memScoped {
                    caraml_bzip2_decompress_file(sourcePath.cstr.ptr, destinationTarPath.cstr.ptr)
                }
                check(decompressed == 1)
                val tarSize = root.size(tarTemporary) ?: error("Missing decompressed Kitten archive")
                check(tarSize in 1L..MAX_ARCHIVE_EXPANDED_BYTES)
                val tarBytes = root.readBounded(tarTemporary, tarSize.toInt())
                    ?: error("Could not read decompressed Kitten archive")
                check(tarBytes.size.toLong() == tarSize)
                val observed = mutableSetOf<String>()
                val tar = TarConsumer(root, staging, expected, observed)
                tar.accept(tarBytes, tarBytes.size)
                tar.finish()
                if (observed != expected.keys - "lexicon-en-us.txt") return@withContext false

                val lexiconSpec = expected["lexicon-en-us.txt"] ?: return@withContext false
                val lexiconOutput = "$staging/${lexiconSpec.path}"
                val lexiconBytes = root.readBounded(lexiconRelative, lexiconSpec.sizeBytes.toInt())
                    ?: error("Could not read verified Kitten lexicon")
                check(lexiconBytes.size.toLong() == lexiconSpec.sizeBytes)
                writeFile(root, lexiconOutput, lexiconBytes)
                root.syncFile(lexiconOutput)

                if (verifiedFiles(root, staging, expectedFiles) == null) return@withContext false
                root.revalidate()
                val hadPrevious = verifiedFiles(root, destinationRelative, expectedFiles) != null
                if (hadPrevious) root.atomicMove(destinationRelative, backup)
                else {
                    clearKnownFiles(root, destinationRelative, expectedFiles)
                    root.removeEmptyDirectory(destinationRelative)
                }
                try {
                    root.atomicMove(staging, destinationRelative)
                } catch (error: Exception) {
                    if (hadPrevious && verifiedFiles(root, backup, expectedFiles) != null) {
                        root.atomicMove(backup, destinationRelative)
                    }
                    throw error
                }
                clearKnownFiles(root, backup, expectedFiles)
                root.removeEmptyDirectory(backup)
                root.syncDirectory(parent)
                verifiedFiles(root, destinationRelative, expectedFiles) != null
            } catch (_: Exception) {
                false
            } finally {
                runCatching { root.delete(archiveTemporary) }
                runCatching { root.delete(tarTemporary) }
                clearKnownFiles(root, staging, expectedFiles)
                root.removeEmptyDirectory(staging)
                if (verifiedFiles(root, destinationRelative, expectedFiles) == null &&
                    verifiedFiles(root, backup, expectedFiles) != null
                ) {
                    root.removeEmptyDirectory(destinationRelative)
                    root.atomicMove(backup, destinationRelative)
                }
            }
        } catch (_: Exception) {
            false
        } finally {
            root.close()
        }
    }

    override suspend fun inspectKitten(
        storageRoot: String,
        destinationPath: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Map<String, String>? = withContext(Dispatchers.Default) {
        val root = runCatching { SecureArtifactRoot(storageRoot.toPath(normalize = true)) }.getOrNull()
            ?: return@withContext null
        try {
            val destination = relativePath(storageRoot, destinationPath) ?: return@withContext null
            recoverInterruptedPublication(root, destination, expectedFiles)
            verifiedFiles(root, destination, expectedFiles)?.mapValues { (path, _) ->
                "${storageRoot.trimEnd('/')}/$destination/$path"
            }
        } catch (_: Exception) {
            null
        } finally {
            root.close()
        }
    }

    private fun recoverInterruptedPublication(
        root: SecureArtifactRoot,
        destination: String,
        expectedFiles: List<OnboardingArtifact>,
    ) {
        val parent = destination.substringBeforeLast('/')
        val name = destination.substringAfterLast('/')
        val backup = "$parent/.$name.recovery-backup"
        val destinationValid = verifiedFiles(root, destination, expectedFiles) != null
        val backupValid = verifiedFiles(root, backup, expectedFiles) != null
        if (!destinationValid && backupValid) {
            clearKnownFiles(root, destination, expectedFiles)
            root.removeEmptyDirectory(destination)
            root.atomicMove(backup, destination)
        } else if (backupValid) {
            clearKnownFiles(root, backup, expectedFiles)
            root.removeEmptyDirectory(backup)
        }
    }

    private fun verifiedFiles(
        root: SecureArtifactRoot,
        directory: String,
        expectedFiles: List<OnboardingArtifact>,
    ): Map<String, String>? {
        if (expectedFiles.isEmpty()) return null
        val paths = linkedMapOf<String, String>()
        for (artifact in expectedFiles) {
            if (artifact.path.contains('/') || artifact.path == "." || artifact.path == "..") return null
            val path = "$directory/${artifact.path}"
            if (root.size(path) != artifact.sizeBytes || root.sha256(path, artifact.sizeBytes) != artifact.sha256) {
                return null
            }
            paths[artifact.path] = path
        }
        return paths
    }

    private fun clearKnownFiles(root: SecureArtifactRoot, directory: String, expectedFiles: List<OnboardingArtifact>) {
        expectedFiles.forEach { artifact ->
            runCatching { root.delete("$directory/${artifact.path}") }
        }
    }

    private fun writeFile(root: SecureArtifactRoot, path: String, bytes: ByteArray) {
        root.createParentDirectories(path)
        root.sink(path, mustCreate = true).use { sink ->
            val buffer = Buffer().write(bytes)
            sink.write(buffer, buffer.size)
        }
    }

    private fun writeVerifiedArchive(
        root: SecureArtifactRoot,
        sourcePath: String,
        destinationPath: String,
        artifact: OnboardingArtifact,
    ): Boolean {
        val bytes = root.readBounded(sourcePath, artifact.sizeBytes.toInt()) ?: return false
        if (bytes.size.toLong() != artifact.sizeBytes) return false
        writeFile(root, destinationPath, bytes)
        root.syncFile(destinationPath)
        return root.sha256(destinationPath, artifact.sizeBytes) == artifact.sha256
    }

    private fun relativePath(storageRoot: String, absolutePath: String): String? {
        val prefix = "${storageRoot.trimEnd('/')}/"
        if (!absolutePath.startsWith(prefix)) return null
        val relative = absolutePath.removePrefix(prefix)
        if (relative.isBlank() || relative.startsWith('/') || relative.split('/').any { it.isBlank() || it == "." || it == ".." }) {
            return null
        }
        return relative
    }

    private inner class TarConsumer(
        private val root: SecureArtifactRoot,
        private val staging: String,
        private val expected: Map<String, OnboardingArtifact>,
        private val observed: MutableSet<String>,
    ) {
        private val header = ByteArray(TAR_BLOCK_BYTES)
        private var headerBytes = 0
        private var currentSize = 0L
        private var currentPath: String? = null
        private var currentSink: Sink? = null
        private var paddingBytes = 0
        private var entries = 0
        private var expandedBytes = 0L
        private var ended = false

        fun accept(bytes: ByteArray, count: Int) {
            var offset = 0
            while (offset < count) {
                if (ended) {
                    check((offset until count).all { bytes[it] == 0.toByte() })
                    return
                }
                if (currentPath != null || currentSize > 0L || paddingBytes > 0) {
                    if (currentSize > 0L) {
                        val copied = minOf((count - offset).toLong(), currentSize).toInt()
                        currentSink?.write(bytes, offset, copied)
                        currentSize -= copied
                        offset += copied
                        if (currentSize == 0L) finishCurrentFile()
                    } else if (paddingBytes > 0) {
                        val skipped = minOf(count - offset, paddingBytes)
                        paddingBytes -= skipped
                        offset += skipped
                        if (paddingBytes == 0) currentPath = null
                    } else {
                        currentPath = null
                    }
                    continue
                }

                val copied = minOf(count - offset, TAR_BLOCK_BYTES - headerBytes)
                bytes.copyInto(header, headerBytes, offset, offset + copied)
                headerBytes += copied
                offset += copied
                if (headerBytes == TAR_BLOCK_BYTES) {
                    headerBytes = 0
                    parseHeader()
                }
            }
        }

        fun finish() {
            check(ended && headerBytes == 0 && currentPath == null && currentSize == 0L && paddingBytes == 0)
            check(observed == expected.keys - "lexicon-en-us.txt")
        }

        private fun parseHeader() {
            if (header.all { it == 0.toByte() }) {
                ended = true
                return
            }
            entries += 1
            check(entries <= MAX_ARCHIVE_ENTRIES)
            verifyChecksum(header)
            val name = tarText(header, 0, 100)
            val prefix = tarText(header, 345, 155)
            val path = if (prefix.isEmpty()) name else "$prefix/$name"
            val normalized = path.replace('\\', '/')
            check(!normalized.startsWith('/'))
            val trimmed = normalized.removeSuffix("/")
            check(trimmed.isNotEmpty() && trimmed.split('/').none { it.isEmpty() || it == "." || it == ".." })
            val size = tarOctal(header, 124, 12)
            check(size >= 0 && size <= MAX_ARCHIVE_EXPANDED_BYTES - expandedBytes)
            expandedBytes += size
            val type = header[156].toInt().toChar()
            val directory = type == '5'
            check(directory || type == '\u0000' || type == '0')
            if (directory) {
                check(size == 0L)
                val espeakDirectory = "$KITTEN_DIRECTORY/espeak-ng-data"
                check(trimmed == KITTEN_DIRECTORY || trimmed == espeakDirectory || trimmed.startsWith("$espeakDirectory/"))
                return
            }
            check(normalized.startsWith(KITTEN_DIRECTORY_PREFIX))
            val relative = normalized.removePrefix(KITTEN_DIRECTORY_PREFIX)
            check(relative.isNotEmpty())
            val artifact = expected[relative]
            val sink = if (artifact != null) {
                check(observed.add(relative))
                root.sink("$staging/$relative", mustCreate = true)
            } else {
                check(relative == "README.md" || relative == "LICENSE" || relative.startsWith("espeak-ng-data/"))
                null
            }
            currentPath = relative
            currentSize = size
            currentSink = sink
            paddingBytes = ((TAR_BLOCK_BYTES - (size % TAR_BLOCK_BYTES)) % TAR_BLOCK_BYTES).toInt()
            if (size == 0L) finishCurrentFile()
        }

        private fun finishCurrentFile() {
            val sink = currentSink
            val path = currentPath
            if (sink != null && path != null) {
                sink.close()
                val relative = "$staging/$path"
                root.syncFile(relative)
                val artifact = expected.getValue(path)
                check(root.size(relative) == artifact.sizeBytes)
                check(root.sha256(relative, artifact.sizeBytes) == artifact.sha256)
            }
            currentSink = null
            if (paddingBytes == 0) currentPath = null
        }

        private fun Sink.write(bytes: ByteArray, offset: Int, count: Int) {
            val buffer = Buffer().write(bytes, offset, count)
            write(buffer, count.toLong())
        }
    }

    private fun verifyChecksum(header: ByteArray) {
        val expected = tarOctal(header, 148, 8)
        var actual = 0L
        header.forEachIndexed { index, byte ->
            actual += if (index in 148..155) ' '.code else byte.toInt() and 0xff
        }
        check(expected == actual)
    }

    private fun tarText(header: ByteArray, offset: Int, length: Int): String =
        header.decodeToString(offset, (offset until offset + length).firstOrNull { header[it] == 0.toByte() } ?: offset + length)

    private fun tarOctal(header: ByteArray, offset: Int, length: Int): Long {
        var index = offset
        val end = offset + length
        while (index < end && (header[index] == 0.toByte() || header[index] == ' '.code.toByte())) index++
        var result = 0L
        var sawDigit = false
        while (index < end) {
            val value = header[index].toInt() and 0xff
            if (value == 0 || value == ' '.code) break
            check(value in '0'.code..'7'.code)
            sawDigit = true
            val digit = (value - '0'.code).toLong()
            check(result <= (Long.MAX_VALUE - digit) / 8L)
            result = result * 8L + digit
            index++
        }
        return if (sawDigit) result else 0L
    }

    private companion object {
        const val KITTEN_DIRECTORY = "kitten-nano-en-v0_8-int8"
        const val KITTEN_DIRECTORY_PREFIX = "$KITTEN_DIRECTORY/"
        const val TAR_BLOCK_BYTES = 512
        const val MAX_ARCHIVE_ENTRIES = 512
        const val MAX_ARCHIVE_EXPANDED_BYTES = 64L * 1024L * 1024L
    }
}
