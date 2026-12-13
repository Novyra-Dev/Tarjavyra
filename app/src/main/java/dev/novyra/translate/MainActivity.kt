package dev.novyra.translate

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { TranslatorScreen() } } }
    }
}

@Composable
fun TranslatorScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val modelDir = remember { ModelManager.dir(context) }
    val translatorHolder = remember { arrayOfNulls<Translator>(1) }

    var ready by remember { mutableStateOf(ModelManager.isReady(modelDir)) }
    var status by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose { translatorHolder[0]?.close(); translatorHolder[0] = null }
    }

    Column(
        Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Arabic → English", style = MaterialTheme.typography.headlineSmall)

        if (!ready) {
            Text("Download the translation model once (about 120 MB). After that, translation works offline.")
            Button(
                enabled = !downloading,
                onClick = {
                    downloading = true
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            ModelManager.download(modelDir) { msg -> status = msg }
                        }
                        ready = ok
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
                label = { Text("Arabic text") },
                minLines = 3,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
            Button(
                enabled = !busy && input.isNotBlank(),
                onClick = {
                    busy = true
                    progress = ""
                    val source = input
                    scope.launch {
                        output = withContext(Dispatchers.Default) {
                            try {
                                val t = translatorHolder[0] ?: Translator(modelDir).also { translatorHolder[0] = it }
                                t.translate(source) { done, total ->
                                    scope.launch(Dispatchers.Main) { progress = "Translating $done of $total" }
                                }
                            } catch (e: Exception) {
                                "Error: ${e.message}"
                            }
                        }
                        progress = ""
                        busy = false
                    }
                },
            ) { Text(if (busy) "Translating…" else "Translate") }
            if (progress.isNotEmpty()) Text(progress, style = MaterialTheme.typography.bodySmall)
            if (output.isNotEmpty()) {
                Text(output, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
                val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
                Button(onClick = { clipboard?.setPrimaryClip(ClipData.newPlainText("translation", output)) }) {
                    Text("Copy")
                }
            }
        }
    }
}
