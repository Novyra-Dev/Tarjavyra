package dev.novyra.translate

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mutableStateSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hard limit on input length, and the point where the app warns that a translation will take a while. */
private const val MAX_CHARS = 5000
private const val LONG_TEXT = 1500

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppRoot(sharedText = sharedTextFrom(intent)) }
    }

    /** Text shared from another app through the Android share sheet. */
    private fun sharedTextFrom(intent: Intent?): String? =
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
        } else {
            null
        }
}

private val directionSaver = Saver<Direction, Any>(
    save = { it.name },
    restore = { Direction.valueOf(it as String) },
)

private fun containsArabic(text: String): Boolean = text.any { it in '\u0600'..'\u06FF' }

@Composable
fun AppRoot(sharedText: String?) {
    val ctx = LocalContext.current
    var theme by remember { mutableStateOf(Storage.theme(ctx)) }
    var textScale by remember { mutableStateOf(Storage.textScale(ctx)) }
    val base = LocalDensity.current
    val factor = listOf(1f, 1.15f, 1.3f)[textScale]
    val dark = when (theme) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = base.fontScale * factor)) {
        MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
            Surface(Modifier.fillMaxSize()) {
                TranslatorScreen(
                    sharedText = sharedText,
                    theme = theme,
                    onThemeChange = { next ->
                        theme = next
                        Storage.setTheme(ctx, next)
                    },
                    textScale = textScale,
                    onTextScaleChange = { next ->
                        textScale = next
                        Storage.setTextScale(ctx, next)
                    },
                )
            }
        }
    }
}

@Composable
fun TranslatorScreen(
    sharedText: String?,
    theme: Int,
    onThemeChange: (Int) -> Unit,
    textScale: Int,
    onTextScaleChange: (Int) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val modelDirs = remember { Direction.values().associateWith { ModelManager.dir(ctx, it) } }
    val translators = remember { arrayOfNulls<Translator>(Direction.values().size) }

    var direction by rememberSaveable(stateSaver = mutableStateSaver(directionSaver)) { mutableStateOf(Direction.AR_EN) }
    var ready by remember(direction) { mutableStateOf(ModelManager.isReady(modelDirs.getValue(direction))) }
    val workManager = remember { WorkManager.getInstance(ctx) }
    val workInfos by remember(direction) {
        workManager.getWorkInfosForUniqueWorkLiveData(ModelManager.workName(direction))
    }.observeAsState(emptyList())
    val work = workInfos.lastOrNull()
    val workState = work?.state
    val downloadActive = workState == WorkInfo.State.RUNNING ||
        workState == WorkInfo.State.ENQUEUED || workState == WorkInfo.State.BLOCKED
    val downloadFailed = workState == WorkInfo.State.FAILED
    val livePercent = work?.progress?.getInt(ModelDownloadWorker.KEY_PERCENT, -1) ?: -1
    val liveFile = work?.progress?.getInt(ModelDownloadWorker.KEY_FILE, 0) ?: 0
    val liveFiles = work?.progress?.getInt(ModelDownloadWorker.KEY_FILES, 0) ?: 0
    val liveName = work?.progress?.getString(ModelDownloadWorker.KEY_NAME).orEmpty()
    val failReason = work?.outputData?.getString(ModelDownloadWorker.KEY_ERROR)
        ?: "The download did not finish. Tap Retry to continue where it stopped."

    LaunchedEffect(workState) {
        if (workState == WorkInfo.State.SUCCEEDED) ready = ModelManager.isReady(modelDirs.getValue(direction))
    }
    var input by rememberSaveable { mutableStateOf("") }
    var output by rememberSaveable { mutableStateOf("") }
    var sizeNote by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }

    // Text shared from another app becomes the input, in the direction that matches its script.
    LaunchedEffect(sharedText) {
        if (!sharedText.isNullOrBlank()) {
            input = sharedText.take(MAX_CHARS)
            output = ""
            direction = if (containsArabic(sharedText)) Direction.AR_EN else Direction.EN_AR
        }
    }
    var progress by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(Storage.loadHistory(ctx)) }
    var showSettings by remember { mutableStateOf(false) }
    var stopped by remember { mutableStateOf(false) }
    val clipboard = ctx.getSystemService(ClipboardManager::class.java)

    DisposableEffect(Unit) {
        onDispose {
            translators.forEach { it?.close() }
            translators.fill(null)
        }
    }

    if (showSettings) {
        SettingsScreen(
            theme = theme,
            textScale = textScale,
            onTextScaleChange = onTextScaleChange,
            modelDirs = modelDirs,
            installed = Direction.values().associateWith { ModelManager.isReady(modelDirs.getValue(it)) },
            onThemeChange = onThemeChange,
            onClearHistory = {
                Storage.clearHistory(ctx)
                history = emptyList()
            },
            onDeleteModel = { d ->
                ModelManager.cancel(ctx, d)
                translators[d.ordinal]?.close()
                translators[d.ordinal] = null
                ModelManager.delete(modelDirs.getValue(d))
                if (d == direction) ready = false
            },
            onBack = { showSettings = false },
        )
        return
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Tarjavyra", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(direction.label, style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = { showSettings = true }) { Text("Settings") }
        }

        // Model card: download state, or the translator itself
        if (!ready) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("One-time download", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "The ${direction.label} model is about 120 MB. After it finishes, translation works offline.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (downloadActive && livePercent >= 0 && liveFiles > 0) {
                        val overall = ((liveFile - 1) + livePercent / 100f) / liveFiles
                        LinearProgressIndicator(progress = { overall }, modifier = Modifier.fillMaxWidth())
                        Text(
                            "Step $liveFile of $liveFiles · $liveName · $livePercent%",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (workState == WorkInfo.State.ENQUEUED || workState == WorkInfo.State.BLOCKED) {
                        Text(
                            "Waiting for an internet connection. The download continues automatically.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (downloadFailed) {
                        Text(failReason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Text(
                        "You can leave the app or restart the phone. The download resumes where it stopped.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (sizeNote.isNotEmpty()) {
                        Text(sizeNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        enabled = !downloadActive && !checking,
                        modifier = Modifier.heightIn(min = 52.dp),
                        onClick = {
                            checking = true
                            sizeNote = ""
                            val dirNow = direction
                            scope.launch {
                                val need = withContext(Dispatchers.IO) { ModelManager.requiredBytes(dirNow) }
                                val free = ctx.filesDir.usableSpace
                                checking = false
                                val mb = 1024L * 1024L
                                if (need != null && free < need + 200 * mb) {
                                    sizeNote = "Not enough free space. The model needs about ${need / mb} MB and you have ${free / mb} MB free."
                                } else {
                                    ModelManager.enqueue(ctx, dirNow)
                                }
                            }
                        },
                    ) {
                        Text(
                            when {
                                checking -> "Checking…"
                                downloadActive -> "Downloading…"
                                downloadFailed -> "Retry"
                                else -> "Download model"
                            },
                        )
                    }
                }
            }
        } else {
            // Input
            val sourceDir = if (direction == Direction.AR_EN) LayoutDirection.Rtl else LayoutDirection.Ltr
            val targetDir = if (direction == Direction.AR_EN) LayoutDirection.Ltr else LayoutDirection.Rtl
            CompositionLocalProvider(LocalLayoutDirection provides sourceDir) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(if (direction == Direction.AR_EN) "Arabic text" else "English text") },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    minLines = 3,
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${input.length} / $MAX_CHARS",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    val pasted = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.coerceToText(ctx)?.toString()
                    if (!pasted.isNullOrBlank()) input = pasted.take(MAX_CHARS)
                }) { Text("Paste") }
                TextButton(
                    enabled = !busy,
                    onClick = {
                        input = ""
                        output = ""
                        stopped = false
                    },
                ) { Text("Clear") }
            }
            if (input.length > MAX_CHARS) {
                Text(
                    "This text is longer than $MAX_CHARS characters. Shorten it to translate.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (input.length > LONG_TEXT) {
                Text(
                    "Long text: translation may take a while. You can stop at any time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (input.isEmpty() && output.isEmpty()) {
                Text(
                    "Type or paste text, then tap Translate. The first translation can take a few seconds while the model loads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Actions
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    enabled = busy || (input.isNotBlank() && input.length <= MAX_CHARS),
                    modifier = Modifier.heightIn(min = 52.dp),
                    onClick = {
                        if (busy) {
                            translators[direction.ordinal]?.stop()
                            stopped = true
                            return@Button
                        }
                        busy = true
                        stopped = false
                        progress = ""
                        val source = input
                        val dirNow = direction
                        scope.launch {
                            output = withContext(Dispatchers.Default) {
                                try {
                                    val idx = dirNow.ordinal
                                    val t = translators[idx]
                                        ?: Translator(modelDirs.getValue(dirNow)).also { translators[idx] = it }
                                    t.translate(source) { done, total ->
                                        scope.launch(Dispatchers.Main) { progress = "Sentence $done of $total" }
                                    }
                                } catch (e: Exception) {
                                    "Error: Could not translate this text. Try again."
                                }
                            }
                            if (!output.startsWith("Error:")) {
                                history = Storage.addHistory(
                                    ctx,
                                    HistoryItem(dirNow.name, source, output, System.currentTimeMillis()),
                                )
                            }
                            progress = ""
                            busy = false
                        }
                    },
                ) { Text(if (busy) "Stop" else "Translate") }

                OutlinedButton(
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 52.dp).semantics { contentDescription = "Swap translation direction" },
                    onClick = {
                        if (output.isNotBlank() && !output.startsWith("Error:")) input = output
                        output = ""
                        direction = direction.other()
                    },
                ) { Text("⇄ Swap") }

            }

            if (progress.isNotEmpty()) {
                Text(progress, style = MaterialTheme.typography.bodySmall)
            }

            // Result
            if (output.isNotEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides targetDir) {
                            Text(output, style = MaterialTheme.typography.bodyLarge)
                        }
                        if (stopped) {
                            Text(
                                "Stopped. This is the part translated so far.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val clipboard = ctx.getSystemService(ClipboardManager::class.java)
                        OutlinedButton(onClick = {
                            clipboard?.setPrimaryClip(ClipData.newPlainText("translation", output))
                        }) { Text("Copy") }
                    }
                }
            }

            // History
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("History", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = {
                        Storage.clearHistory(ctx)
                        history = emptyList()
                    }) { Text("Clear") }
                }
                history.take(20).forEach { h ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            direction = Direction.valueOf(h.direction)
                            input = h.source
                            output = h.result
                        },
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(h.source, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            Text(
                                h.result,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }
    }
}
