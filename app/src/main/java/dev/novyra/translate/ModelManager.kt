package dev.novyra.translate

import android.content.Context
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/**
 * Downloads the Arabic->English model once, over HTTPS, into this app's private storage.
 * Every file is checked against a pinned SHA-256 when one is set in [PINNED_SHA256].
 */
object ModelManager {
    private const val BASE = "https://huggingface.co/Xenova/opus-mt-ar-en/resolve/main/"

    val FILES = listOf(
        "onnx/encoder_model_quantized.onnx",
        "onnx/decoder_model_quantized.onnx",
        "tokenizer.json",
        "config.json",
    )

    /** Fill these after the first download (SHA-256 of each file). Until then, files are accepted unverified. */
    private val PINNED_SHA256: Map<String, String> = emptyMap()

    fun dir(context: Context): File = File(context.filesDir, "opus-ar-en").apply { mkdirs() }

    private fun localName(path: String) = path.substringAfterLast('/')

    fun isReady(dir: File): Boolean = FILES.all { File(dir, localName(it)).let { f -> f.exists() && f.length() > 0 } }

    /** Returns true when all files are present. Runs on a background thread. */
    fun download(dir: File, onProgress: (String) -> Unit): Boolean {
        for (path in FILES) {
            val name = localName(path)
            val target = File(dir, name)
            if (target.exists() && target.length() > 0) continue
            val part = File(dir, "$name.part")
            val conn = URL(BASE + path).openConnection() as HttpsURLConnection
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
