package com.debanshu777.caraml.gradle

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.net.URL
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.util.zip.ZipFile

object SpeechBuildSupport {
    const val VERSION = "2.0.1"
    const val SOURCE_SHA256 = "24ecc0fccf6344c2556e7c229c849e9f61bf9456b915615197d85f35e3f177e7"

    private const val MAX_DOWNLOAD_BYTES = 64L * 1024 * 1024
    private const val MAX_SOURCE_BYTES = 2L * 1024 * 1024 * 1024

    fun sha256(path: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(path).use { input -> input.copyToDigest(digest) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun InputStream.copyToDigest(digest: MessageDigest) {
        val buffer = ByteArray(1024 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }

    fun fetchPinned(path: Path, url: String, sha256: String, offline: Boolean) {
        if (Files.isRegularFile(path) && sha256(path) == sha256) return
        check(!offline) { "Run a speech-enabled build online once to prepare ${path.fileName}" }
        Files.createDirectories(path.parent)
        val partial = Files.createTempFile(path.parent, "${path.fileName}.", ".partial")
        try {
            URL(url).openConnection().apply {
                connectTimeout = 30_000
                readTimeout = 90_000
            }.getInputStream().use { input ->
                Files.newOutputStream(partial).use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        check(total <= MAX_DOWNLOAD_BYTES) { "Pinned speech download exceeds size bound: $url" }
                        output.write(buffer, 0, count)
                    }
                }
            }
            check(sha256(partial) == sha256) { "Pinned speech download SHA-256 mismatch: $url" }
            Files.move(partial, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(partial)
        }
    }

    /** Extracts only regular files/directories; archive links and special entries are deliberately omitted. */
    fun extractPinnedTarGz(archive: Path, destination: Path, expectedTop: String, marker: String, markerValue: String) {
        val temp = Files.createTempDirectory(destination.parent, "speech-source-")
        try {
            var expanded = 0L
            TarArchiveInputStream(GZIPInputStream(BufferedInputStream(Files.newInputStream(archive)))).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    val raw = entry.name.replace('\\', '/')
                    val normalized = Path.of(raw).normalize()
                    check(!normalized.isAbsolute && normalized.nameCount > 0 && normalized.toString() != "." &&
                        !normalized.startsWith("..")) { "Unsafe path in pinned speech archive: $raw" }
                    check(normalized.getName(0).toString() == expectedTop) {
                        "Unexpected top-level path in pinned speech archive: $raw"
                    }
                    if (entry.isSymbolicLink || entry.isLink || entry.isCharacterDevice || entry.isBlockDevice || entry.isFIFO) continue
                    check(entry.isDirectory || entry.isFile) { "Unsupported entry in pinned speech archive: $raw" }
                    val out = temp.resolve(normalized).normalize()
                    check(out.startsWith(temp)) { "Archive path escaped staging directory: $raw" }
                    if (entry.isDirectory) {
                        Files.createDirectories(out)
                    } else {
                        expanded += entry.size
                        check(entry.size >= 0 && expanded <= MAX_SOURCE_BYTES) { "Pinned speech source exceeds extraction bound" }
                        Files.createDirectories(out.parent)
                        check(!Files.isSymbolicLink(out.parent)) { "Symlink parent in speech source staging" }
                        Files.newOutputStream(out).use { tar.copyTo(it) }
                    }
                }
            }
            val extracted = temp.resolve(expectedTop)
            Files.writeString(extracted.resolve(marker), "$markerValue\n")
            if (Files.exists(destination)) deleteTree(destination)
            Files.move(extracted, destination, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            deleteTree(temp)
        }
    }

    fun extractZipEntries(zip: Path, destination: Path, predicate: (String) -> Boolean) {
        ZipFile(zip.toFile()).use { archive ->
            val entries = archive.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name.replace('\\', '/')
                if (!predicate(name)) continue
                val normalized = Path.of(name).normalize()
                check(!normalized.isAbsolute && !normalized.startsWith("..")) { "Unsafe path in pinned speech AAR: $name" }
                val output = destination.resolve(normalized).normalize()
                check(output.startsWith(destination)) { "AAR path escaped staging directory: $name" }
                if (entry.isDirectory) Files.createDirectories(output) else {
                    Files.createDirectories(output.parent)
                    archive.getInputStream(entry).use { input -> Files.newOutputStream(output).use(input::copyTo) }
                }
            }
        }
    }

    fun deleteTree(path: Path) {
        if (!Files.exists(path)) return
        Files.walk(path).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach(Files::deleteIfExists) }
    }
}
