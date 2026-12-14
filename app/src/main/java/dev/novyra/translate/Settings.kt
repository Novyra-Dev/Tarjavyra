package dev.novyra.translate

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.io.File

@Composable
fun SettingsScreen(
    theme: Int,
    textScale: Int,
    onTextScaleChange: (Int) -> Unit,
    modelDirs: Map<Direction, File>,
    installed: Map<Direction, Boolean>,
    onThemeChange: (Int) -> Unit,
    onClearHistory: () -> Unit,
    onDeleteModel: (Direction) -> Unit,
    onBack: () -> Unit,
) {
    val ctx = LocalContext.current
    val version: String = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }
        .getOrNull() ?: ""

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(
                onClick = onBack,
                modifier = Modifier.semantics { contentDescription = "Back to translator" },
            ) { Text("← Back") }
            Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Text size", style = MaterialTheme.typography.titleMedium)
                listOf("Normal", "Large", "Extra large").forEachIndexed { i, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = textScale == i, onClick = { onTextScaleChange(i) })
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                listOf("System", "Light", "Dark").forEachIndexed { i, label ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = theme == i, onClick = { onThemeChange(i) })
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Storage", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Translation models are stored only on this phone. Deleting one frees space; you can download it again later.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Direction.values().forEach { d ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(d.label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (installed[d] == true) "Installed · ${ModelManager.sizeMb(modelDirs.getValue(d))} MB"
                                else "Not installed",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (installed[d] == true) {
                            OutlinedButton(onClick = { onDeleteModel(d) }) { Text("Delete") }
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = onClearHistory) { Text("Clear translation history") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("About", style = MaterialTheme.typography.titleMedium)
                Text("From Novyra", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Tarjavyra ${if (version.isNotEmpty()) "v$version" else ""}".trim(), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Translation model: OPUS-MT by the University of Helsinki, licensed CC BY 4.0.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Translation runs on your phone. Your text is never sent anywhere.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Button(onClick = onBack) { Text("Done") }
    }
}
