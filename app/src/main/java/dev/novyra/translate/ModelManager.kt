package dev.novyra.translate

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import java.net.SocketTimeoutException
import java.net.UnknownHostException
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
    internal val PINNED_SHA256: Map<String, String> = emptyMap()

    fun dir(context: Context, direction: Direction): File =
        File(context.filesDir, direction.folder).apply { mkdirs() }

    internal fun localName(path: String) = path.substringAfterLast('/')

    /** Removes a direction's model files, including partial downloads. */
    fun delete(dir: File) {
        FILES.forEach { path ->
            val name = localName(path)
            File(dir, name).delete()
            File(dir, "$name.part").delete()
        }
    }

    /** Total size of the installed model files, in MB. */
    fun sizeMb(dir: File): Int =
        FILES.sumOf { File(dir, localName(it)).length() } .let { (it / (1024 * 1024)).toInt() }

    fun isReady(dir: File): Boolean =
        FILES.all { File(dir, localName(it)).let { f -> f.exists() && f.length() > 0 } }

    /** Total download size in bytes, read from the server without downloading anything. Null when offline. */
    fun requiredBytes(direction: Direction): Long? = runCatching {
        FILES.sumOf { path ->
            val conn = URL("https://huggingface.co/${direction.repo}/resolve/main/$path").openConnection() as HttpsURLConnection
            try {
                conn.requestMethod = "HEAD"
                conn.connectTimeout = 10_000
                conn.readTimeout = 10_000
                conn.instanceFollowRedirects = true
                conn.connect()
                conn.contentLengthLong.coerceAtLeast(0L)
            } finally {
                conn.disconnect()
            }
        }
    }.getOrNull()?.takeIf { it > 0 }

    /** Unique name per direction, so there is only ever one download for each model. */
    fun workName(direction: Direction): String = "model-${direction.folder}"

    /**
     * Starts (or retries) the download as background work. It keeps going if the app is closed,
     * waits for a connection, and resumes partial files after a failure or a restart.
     */
    fun enqueue(context: Context, direction: Direction) {
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(
                workDataOf(
                    ModelDownloadWorker.KEY_FOLDER to direction.folder,
                    ModelDownloadWorker.KEY_REPO to direction.repo,
                ),
            )
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(workName(direction), ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context, direction: Direction) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(direction))
    }

    internal fun sha256(file: File): String {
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
