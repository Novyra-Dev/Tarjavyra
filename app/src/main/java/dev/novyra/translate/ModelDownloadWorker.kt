package dev.novyra.translate

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Downloads one direction's model in the background. WorkManager keeps it going when the app is closed,
 * retries when the network drops, and resumes from the partial file (HTTP Range) instead of starting over.
 */
class ModelDownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground("Downloading the translation model")

    override suspend fun doWork(): Result {
        val folder = inputData.getString(KEY_FOLDER) ?: return Result.failure()
        val repo = inputData.getString(KEY_REPO) ?: return Result.failure()
        val dir = File(applicationContext.filesDir, folder).apply { mkdirs() }

        return try {
            withContext(Dispatchers.IO) {
                for ((index, path) in ModelManager.FILES.withIndex()) {
                    val name = ModelManager.localName(path)
                    val target = File(dir, name)
                    if (target.exists() && target.length() > 0) continue

                    val part = File(dir, "$name.part")
                    fetch(repo, path, part, index + 1, name)

                    ModelManager.PINNED_SHA256[name]?.let { expected ->
                        if (!ModelManager.sha256(part).equals(expected, ignoreCase = true)) {
                            part.delete()
                            throw IllegalStateException("The $name file did not match its checksum.")
                        }
                    }
                    if (!part.renameTo(target)) throw IOException("Could not save $name")
                }
            }
            Result.success()
        } catch (e: IOException) {
            // Network trouble: keep the partial files, WorkManager retries with backoff and resumes them.
            Result.retry()
        } catch (e: Exception) {
            Result.failure(workDataOf(KEY_ERROR to (e.message ?: "The download failed.")))
        }
    }

    private suspend fun fetch(repo: String, path: String, part: File, fileNumber: Int, name: String) {
        val existing = if (part.exists()) part.length() else 0L
        val conn = URL("https://huggingface.co/$repo/resolve/main/$path").openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true
            if (existing > 0) conn.setRequestProperty("Range", "bytes=$existing-")

            val code = conn.responseCode
            val resuming = code == 206 && existing > 0
            if (code != 200 && !resuming) throw IllegalStateException("The server returned HTTP $code for $name.")

            val base = if (resuming) existing else 0L
            val remaining = conn.contentLengthLong
            val total = if (remaining > 0) base + remaining else -1L
            var done = base
            var lastPercent = -1

            conn.inputStream.use { input ->
                FileOutputStream(part, resuming).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                setProgress(
                                    workDataOf(
                                        KEY_FILE to fileNumber,
                                        KEY_FILES to ModelManager.FILES.size,
                                        KEY_NAME to name,
                                        KEY_PERCENT to percent,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun foreground(text: String): ForegroundInfo {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = applicationContext.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Model download", NotificationManager.IMPORTANCE_LOW),
            )
        }
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Tarjavyra")
            .setContentText(text)
            .setOngoing(true)
            .setProgress(0, 0, true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification)
    }

    companion object {
        const val KEY_FOLDER = "folder"
        const val KEY_REPO = "repo"
        const val KEY_FILE = "file"
        const val KEY_FILES = "files"
        const val KEY_NAME = "name"
        const val KEY_PERCENT = "percent"
        const val KEY_ERROR = "error"
        private const val CHANNEL = "model_download"
        private const val NOTIFICATION_ID = 4101
    }
}
