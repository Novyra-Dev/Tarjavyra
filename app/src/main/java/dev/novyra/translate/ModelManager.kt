package dev.novyra.translate

import android.content.Context
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/** A translation direction and the Hugging Face repository that holds its model. */
enum class Direction(val label: String, val repo: String, val folder: String) {
    AR_EN("Arabic → English", "Xenova/opus-mt-ar-en", "opus-ar-en"),
    EN_AR("English → Arabic", "Xenova/opus-mt-en-ar", "opus-en-ar");

    fun other(): Direction = if (this == AR_EN) EN_AR else AR_EN
}

/**
 * Downloads a model once, over HTTPS, into this app's private storage.
 * Each file is checked against a pinned SHA-256 when one is set in [PINNED_SHA256].
 */
object ModelManager {
    val FILES = listOf(
        "onnx/encoder_model_quantized.onnx",
        "onnx/decoder_model_quantized.onnx",
        "tokenizer.json",
        "config.json",
    )

    /**
     * SHA-256 of each file, pinned so a changed or corrupted download is rejected.
     * Fill these from the command in CHANGELOG.md (Maintainers section).
     * An empty map means files are accepted unverified.
     */
    private val PINNED_SHA256: Map<String, String> = emptyMap()

    fun dir(context: Context, direction: Direction): File =
        File(context.filesDir, direction.folder).apply { mkdirs() }

    private fun localName(path: String) = path.substringAfterLast('/')

    fun isReady(dir: File): Boolean =
        FILES.all { File(dir, localName(it)).let { f -> f.exists() && f.length() > 0 } }

    /** Returns true when all files are present. Runs on a background thread. */
    fun download(dir: File, direction: Direction, onProgress: (String) -> Unit): Boolean {
        val base = "https://huggingface.co/${direction.repo}/resolve/main/"
        for (path in FILES) {
            val name = localName(path)
            val target = File(dir, name)
            if (target.exists() && target.length() > 0) continue
            val part = File(dir, "$name.part")
            val conn = URL(base + path).openConnection() as HttpsURLConnection
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.instanceFollowRedirects = true
                val size = conn.contentLengthLong
                conn.inputStream.use { input ->
                    part.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            total += n
                            if (size > 0) onProgress("$name ${total * 100 / size}%")
                        }
                    }
                }
                PINNED_SHA256[name]?.let { expected ->
                    check(sha256(part).equals(expected, ignoreCase = true)) { "Checksum mismatch: $name" }
                }
                check(part.renameTo(target)) { "Could not save $name" }
            } catch (e: Exception) {
                part.delete()
                onProgress("Download failed: ${e.message}")
                return false
            } finally {
                conn.disconnect()
            }
        }
        onProgress("Model ready")
        return true
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
