package com.papyrus.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.papyrus.app.AppContainer
import com.papyrus.app.data.prefs.AuthSession
import com.papyrus.app.engine.dictionary.DictionaryEngine
import com.papyrus.app.model.ReaderPreferences
import com.papyrus.app.model.ThemePreset
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenPrototypeLab: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    val auth by container.settings.authSessionFlow.collectAsState(initial = AuthSession())
    val prefs by container.settings.readerPreferencesFlow.collectAsState(initial = ReaderPreferences())
    val folders by container.settings.folderUrisFlow.collectAsState(initial = emptySet())

    var serverUrl by remember(auth.serverUrl) { mutableStateOf(auth.serverUrl) }
    var customBgHex by remember(prefs.customBackgroundHex) { mutableStateOf("%06X".format(0xFFFFFF and prefs.customBackgroundHex.toInt())) }
    var customTextHex by remember(prefs.customTextHex) { mutableStateOf("%06X".format(0xFFFFFF and prefs.customTextHex.toInt())) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                val count = context.contentResolver.openOutputStream(uri)?.use { out ->
                    container.companionManager.exportBackupArchive(out)
                } ?: 0
                snackbar.showSnackbar("Exported $count .papyrus package(s).")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val restored = context.contentResolver.openInputStream(uri)?.use { inp ->
                    container.companionManager.importBackupArchive(inp, container.db)
                } ?: 0
                snackbar.showSnackbar("Imported & rebuilt $restored .papyrus package(s).")
            }
        }
    }

    val dictImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                DictionaryEngine.loadExternalEntries(content)
                snackbar.showSnackbar("Loaded offline dictionary wordlist.")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Apps Script Server", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Web App URL") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Button(onClick = {
                    scope.launch {
                        container.settings.setServerUrl(serverUrl)
                        snackbar.showSnackbar("Server URL saved")
                    }
                }) { Text("Save URL") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Default Reader Theme", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ThemePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = prefs.themePreset == preset,
                            onClick = { scope.launch { container.settings.updateReaderPreferences { it.copy(themePreset = preset) } } },
                            label = { Text(preset.name.lowercase().replace('_', ' ')) }
                        )
                    }
                }
                if (prefs.themePreset == ThemePreset.CUSTOM) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = customBgHex, onValueChange = { customBgHex = it }, label = { Text("Bg Hex") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = customTextHex, onValueChange = { customTextHex = it }, label = { Text("Text Hex") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    OutlinedButton(onClick = {
                        val bg = customBgHex.toLongOrNull(16) ?: 0xFBF9F5L
                        val fg = customTextHex.toLongOrNull(16) ?: 0x1F2328L
                        scope.launch {
                            container.settings.updateReaderPreferences { it.copy(customBackgroundHex = bg, customTextHex = fg) }
                            snackbar.showSnackbar("Custom colors saved")
                        }
                    }) { Text("Apply Custom Hex") }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Companion .papyrus Backup & Restore", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Stored privately at filesDir/papyrus_data/*.papyrus. Export regularly before uninstalling.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { exportLauncher.launch("papyrus_backup.zip") }) { Text("Export All") }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) }) { Text("Import") }
                }
                OutlinedButton(onClick = {
                    scope.launch {
                        val count = container.companionManager.rebuildDatabaseFromDisk(container.db)
                        snackbar.showSnackbar("Rebuilt index from $count .papyrus package(s).")
                    }
                }) { Text("Rebuild Room Index from .papyrus") }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Watched Folders (${folders.size})", style = MaterialTheme.typography.titleMedium)
                folders.forEach { uriStr ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(Uri.parse(uriStr).lastPathSegment ?: uriStr, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { scope.launch { container.settings.removeFolderUri(uriStr) } }) { Text("Remove") }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Offline Dictionary & Diagnostics", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { dictImportLauncher.launch(arrayOf("text/*")) }) { Text("Import TSV Wordlist") }
                    OutlinedButton(onClick = onOpenPrototypeLab) { Text("Phase 0 Prototype Lab") }
                }
            }
        }

        SnackbarHost(snackbar)
    }
}
