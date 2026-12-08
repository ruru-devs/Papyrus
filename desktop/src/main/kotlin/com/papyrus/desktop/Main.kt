package com.papyrus.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter

private enum class DesktopTab(val label: String) {
    LIBRARY("Library"),
    DICTIONARY("Dictionary"),
    SOCIAL("Friends & Groups"),
    ACCOUNT("Account"),
    SETTINGS("Settings")
}

fun main() = application {
    val store = remember { PapyrusStore() }
    var settings by remember { mutableStateOf(store.loadSettings()) }
    var docs by remember { mutableStateOf(store.loadLibrary()) }
    var activeTab by remember { mutableStateOf(DesktopTab.LIBRARY) }
    var openedDocId by remember { mutableStateOf<String?>(null) }

    Window(
        onCloseRequest = ::exitApplication,
        title = "Papyrus",
        state = rememberWindowState(width = 1120.dp, height = 760.dp)
    ) {
        PapyrusDesktopTheme(darkTheme = settings.prefs.themePreset == ThemePreset.AMOLED || settings.prefs.themePreset == ThemePreset.CUSTOM) {
            val activeDoc = docs.firstOrNull { it.id == openedDocId }
            if (activeDoc != null) {
                ReaderView(
                    doc = activeDoc,
                    store = store,
                    prefs = settings.prefs,
                    onUpdatePrefs = { next ->
                        settings = settings.copy(prefs = next)
                        store.saveSettings(settings)
                    },
                    onUpdateDoc = { updated ->
                        docs = docs.map { if (it.id == updated.id) updated else it }
                        store.saveLibrary(docs)
                    },
                    onBack = { openedDocId = null }
                )
            } else {
                DesktopShell(
                    store = store,
                    settings = settings,
                    docs = docs,
                    activeTab = activeTab,
                    onSelectTab = { activeTab = it },
                    onOpenDoc = { doc ->
                        val updated = doc.copy(lastOpenedAt = System.currentTimeMillis())
                        docs = docs.map { if (it.id == doc.id) updated else it }
                        store.saveLibrary(docs)
                        settings = settings.copy(lastOpenedDocId = doc.id)
                        store.saveSettings(settings)
                        openedDocId = doc.id
                    },
                    onUpdateDocs = {
                        docs = it
                        store.saveLibrary(it)
                    },
                    onUpdateSettings = {
                        settings = it
                        store.saveSettings(it)
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DesktopShell(
    store: PapyrusStore,
    settings: DesktopSettings,
    docs: List<DocumentMetadata>,
    activeTab: DesktopTab,
    onSelectTab: (DesktopTab) -> Unit,
    onOpenDoc: (DocumentMetadata) -> Unit,
    onUpdateDocs: (List<DocumentMetadata>) -> Unit,
    onUpdateSettings: (DesktopSettings) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("Papyrus · ${activeTab.label}") },
                actions = {
                    if (activeTab == DesktopTab.LIBRARY) {
                        Button(onClick = {
                            val chooser = JFileChooser().apply {
                                fileFilter = FileNameExtensionFilter("EPUB, PDF, Markdown", "epub", "pdf", "md", "markdown")
                            }
                            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                val file = chooser.selectedFile
                                scope.launch {
                                    store.importFile(file).onSuccess {
                                        onUpdateDocs(store.loadLibrary())
                                        snackbar.showSnackbar("Imported ${it.title}")
                                    }.onFailure {
                                        snackbar.showSnackbar(it.message ?: "Import failed")
                                    }
                                }
                            }
                        }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Import Book")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Row(modifier = Modifier.fillMaxSize().padding(padding)) {
            NavigationRail(modifier = Modifier.fillMaxHeight()) {
                DesktopTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        DesktopTab.LIBRARY -> Icons.AutoMirrored.Filled.MenuBook
                        DesktopTab.DICTIONARY -> Icons.Default.Search
                        DesktopTab.SOCIAL -> Icons.Default.Group
                        DesktopTab.ACCOUNT -> Icons.Default.Person
                        DesktopTab.SETTINGS -> Icons.Default.Settings
                    }
                    NavigationRailItem(
                        selected = activeTab == tab,
                        onClick = { onSelectTab(tab) },
                        icon = { Icon(icon, contentDescription = tab.label) },
                        label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
            VerticalDivider()
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (activeTab) {
                    DesktopTab.LIBRARY -> DesktopLibraryScreen(docs, onOpenDoc) { doc ->
                        store.removeDocument(doc.id)
                        onUpdateDocs(store.loadLibrary())
                    }
                    DesktopTab.DICTIONARY -> DesktopDictionaryScreen(store)
                    DesktopTab.SOCIAL -> DesktopSocialScreen(settings.auth) { scope.launch { snackbar.showSnackbar(it) } }
                    DesktopTab.ACCOUNT -> DesktopAccountScreen(settings, onUpdateSettings) { scope.launch { snackbar.showSnackbar(it) } }
                    DesktopTab.SETTINGS -> DesktopSettingsScreen(store, settings, onUpdateSettings)
                }
            }
        }
    }
}

@Composable
private fun DesktopLibraryScreen(
    docs: List<DocumentMetadata>,
    onOpen: (DocumentMetadata) -> Unit,
    onRemove: (DocumentMetadata) -> Unit
) {
    if (docs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No books yet. Click \"Import Book\" to open an .epub, .pdf, or .md file.")
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(docs, key = { it.id }) { doc ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpen(doc) }
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(doc.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("${doc.type.name} · ${(doc.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { doc.progress.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    }
                    IconButton(onClick = { onRemove(doc) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove")
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopDictionaryScreen(store: PapyrusStore) {
    var query by remember { mutableStateOf("") }
    val results = remember(query) { if (query.isBlank()) emptyList() else store.lookupWord(query) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Offline WordNet Dictionary") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results) { e ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("${e.word} (${e.partOfSpeech})", fontWeight = FontWeight.Bold)
                        Text(e.definition, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopSocialScreen(auth: AuthSession, onMsg: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("Sign in on the Account tab to sync Reading Groups & Friends.") }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Friends & Reading Groups", style = MaterialTheme.typography.titleLarge)
        Text(if (auth.isSignedIn) "Signed in as ${auth.username}" else status)
        if (auth.isSignedIn) {
            Button(onClick = {
                scope.launch {
                    val res = AppsScriptClient.groupsList(auth.token)
                    onMsg(if (res.ok) "Synced groups from server" else res.message ?: "Sync failed")
                }
            }) { Text("Refresh Groups") }
        }
    }
}

@Composable
private fun DesktopAccountScreen(
    settings: DesktopSettings,
    onUpdate: (DesktopSettings) -> Unit,
    onMsg: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val auth = settings.auth
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Papyrus Account", style = MaterialTheme.typography.titleLarge)
        if (auth.isSignedIn) {
            Text("Signed in as ${auth.username} (${auth.role})")
            OutlinedButton(onClick = {
                scope.launch {
                    AppsScriptClient.logout(auth.token)
                    onUpdate(settings.copy(auth = AuthSession()))
                    onMsg("Signed out")
                }
            }) { Text("Sign Out") }
        } else {
            OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true)
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
            Button(onClick = {
                scope.launch {
                    val res = AppsScriptClient.login(username.trim(), password)
                    if (res.ok && res.data != null) {
                        val tok = res.data["token"]?.jsonPrimitive?.content.orEmpty()
                        val u = res.data["user"]?.jsonObject?.get("username")?.jsonPrimitive?.content ?: username.trim()
                        val role = res.data["user"]?.jsonObject?.get("role")?.jsonPrimitive?.content ?: "user"
                        onUpdate(settings.copy(auth = AuthSession(tok, u, role)))
                        onMsg("Signed in as $u")
                    } else {
                        onMsg(res.message ?: res.errorCode ?: "Sign in failed")
                    }
                }
            }) { Text("Sign In") }
        }
    }
}

@Composable
private fun DesktopSettingsScreen(
    store: PapyrusStore,
    settings: DesktopSettings,
    onUpdate: (DesktopSettings) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Settings", style = MaterialTheme.typography.titleLarge)
        Text("Storage directory: ${store.baseDir.absolutePath}", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(ThemePreset.AMOLED, ThemePreset.PAPER_WHITE, ThemePreset.SEPIA).forEach { preset ->
                FilterChip(
                    selected = settings.prefs.themePreset == preset,
                    onClick = { onUpdate(settings.copy(prefs = settings.prefs.copy(themePreset = preset))) },
                    label = { Text(preset.name.lowercase().replace('_', ' ')) }
                )
            }
        }
    }
}
