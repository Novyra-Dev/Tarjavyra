package dev.novyra.translate

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppRoot() }
    }
}

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    var theme by remember { mutableStateOf(Storage.theme(ctx)) }
    val dark = when (theme) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) {
            TranslatorScreen(
                theme = theme,
                onThemeChange = { next ->
                    theme = next
                    Storage.setTheme(ctx, next)
                },
            )
        }
    }
}

@Composable
fun TranslatorScreen(theme: Int, onThemeChange: (Int) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val modelDirs = remember { Direction.values().associateWith { ModelManager.dir(ctx, it) } }
    val translators = remember { arrayOfNulls<Translator>(Direction.values().size) }

    var direction by remember { mutableStateOf(Direction.AR_EN) }
    var ready by remember(direction) { mutableStateOf(ModelManager.isReady(modelDirs.getValue(direction))) }
    var status by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(Storage.loadHistory(ctx)) }

    DisposableEffect(Unit) {
        onDispose {
            translators.forEach { it?.close() }
            translators.fill(null)
        }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                direction.label,
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onThemeChange((theme + 1) % 3) }) {
                Text(listOf("Theme: System", "Theme: Light", "Theme: Dark")[theme])
            }
        }
        Text(
            "Model: OPUS-MT by University of Helsinki (CC BY 4.0)",
            style = MaterialTheme.typography.bodySmall,
        )

        if (!ready) {
            Text("Download the ${direction.label} model once (about 120 MB). After that, it works offline.")
            Button(
                enabled = !downloading,
                onClick = {
                    downloading = true
                    val dirNow = direction
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            ModelManager.download(modelDirs.getValue(dirNow), dirNow) { msg -> status = msg }
                        }
                        if (direction == dirNow) ready = ok
                        downloading = false
                    }
                },
            ) { Text(if (downloading) "Downloading…" else "Download model") }
            if (status.isNotEmpty()) Text(status)
        } else {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Text") },
                minLines = 3,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !busy && input.isNotBlank(),
                    onClick = {
                        busy = true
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
                                        scope.launch(Dispatchers.Main) { progress = "Translating $done of $total" }
                                    }
                                } catch (e: Exception) {
                                    "Error: ${e.message}"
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
                ) { Text(if (busy) "Translating…" else "Translate") }

                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        // Swap direction; a good result becomes the new input.
                        if (output.isNotBlank() && !output.startsWith("Error:")) {
                            input = output
                        }
                        output = ""
                        direction = direction.other()
                    },
                ) { Text("⇄ Swap") }
            }

            if (progress.isNotEmpty()) Text(progress, style = MaterialTheme.typography.bodySmall)

            if (output.isNotEmpty()) {
                Text(output, style = MaterialTheme.typography.bodyLarge)
                val clipboard = ctx.getSystemService(ClipboardManager::class.java)
                OutlinedButton(onClick = {
                    clipboard?.setPrimaryClip(ClipData.newPlainText("translation", output))
                }) { Text("Copy") }
            }

            if (history.isNotEmpty()) {
                Text("History", style = MaterialTheme.typography.titleMedium)
                history.take(20).forEach { h ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            direction = Direction.valueOf(h.direction)
                            input = h.source
                            output = h.result
                        },
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(h.source, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            Text(h.result, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                        }
                    }
                }
                TextButton(onClick = {
                    Storage.clearHistory(ctx)
                    history = emptyList()
                }) { Text("Clear history") }
            }
        }
    }
}
