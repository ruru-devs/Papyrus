package com.papyrus.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.papyrus.app.AppContainer
import com.papyrus.app.data.companion.toEntity
import com.papyrus.app.data.companion.toModel
import com.papyrus.app.data.library.ImportOutcome
import com.papyrus.app.model.BookshelfStatus
import com.papyrus.app.model.DocumentMetadata
import com.papyrus.app.model.DocumentType
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

private enum class LibrarySort(val label: String) {
    RECENT("Recent"),
    TITLE("Title"),
    PROGRESS("Progress")
}

@Composable
fun LibraryScreen(
    container: AppContainer,
    onOpenDocument: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }

    val docEntities by container.db.documentDao().observeAll().collectAsState(initial = emptyList())
    val docs = remember(docEntities) { docEntities.map { it.toModel(json) } }
    val lastDocId by container.settings.lastOpenedDocIdFlow.collectAsState(initial = null)
    val folderUris by container.settings.folderUrisFlow.collectAsState(initial = emptySet())

    var statusFilter by remember { mutableStateOf<BookshelfStatus?>(null) }
    var typeFilter by remember { mutableStateOf<DocumentType?>(null) }
    var collectionFilter by remember { mutableStateOf<String?>(null) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var sortMode by remember { mutableStateOf(LibrarySort.RECENT) }

    var pendingChangedImport by remember { mutableStateOf<ImportOutcome.ChangedFileNeedsConfirmation?>(null) }
    var editingDoc by remember { mutableStateOf<DocumentMetadata?>(null) }

    val allCollections = remember(docs) { docs.flatMap { it.collections }.distinct().sorted() }
    val allTags = remember(docs) { docs.flatMap { it.tags }.distinct().sorted() }

    // Auto-rescan watched folders when opening Library
    androidx.compose.runtime.LaunchedEffect(folderUris) {
        if (folderUris.isNotEmpty()) {
            folderUris.forEach { uriStr ->
                runCatching { container.libraryImporter.scanFolderTree(Uri.parse(uriStr)) }
            }
        }
    }

    val resumeDoc = remember(docs, lastDocId) {
        docs.firstOrNull { it.id == lastDocId } ?: docs.firstOrNull { it.lastOpenedAt > 0L }
    }

    val filteredDocs = remember(docs, statusFilter, typeFilter, collectionFilter, tagFilter, sortMode) {
        docs.filter { d ->
            (statusFilter == null || d.bookshelfStatus == statusFilter) &&
                (typeFilter == null || d.type == typeFilter) &&
                (collectionFilter == null || collectionFilter in d.collections) &&
                (tagFilter == null || tagFilter in d.tags)
        }.let { list ->
            when (sortMode) {
                LibrarySort.RECENT -> list.sortedByDescending { maxOf(it.lastOpenedAt, it.addedAt) }
                LibrarySort.TITLE -> list.sortedBy { it.title.lowercase() }
                LibrarySort.PROGRESS -> list.sortedByDescending { it.progress }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            scope.launch {
                when (val res = container.libraryImporter.importUri(uri)) {
                    is ImportOutcome.Imported -> snackbarHostState.showSnackbar("Imported ${res.document.title}")
                    is ImportOutcome.DuplicateDetected -> snackbarHostState.showSnackbar("Already in library: ${res.existing.title}")
                    is ImportOutcome.MovedPathUpdated -> snackbarHostState.showSnackbar("Updated moved path: ${res.document.title}")
                    is ImportOutcome.ChangedFileNeedsConfirmation -> pendingChangedImport = res
                    is ImportOutcome.Unsupported -> snackbarHostState.showSnackbar(res.reason)
                }
            }
        }
    }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            scope.launch {
                container.settings.addFolderUri(uri.toString())
                val outcomes = container.libraryImporter.scanFolderTree(uri)
                val importedCount = outcomes.count { it is ImportOutcome.Imported }
                val movedCount = outcomes.count { it is ImportOutcome.MovedPathUpdated }
                snackbarHostState.showSnackbar("Scanned folder: $importedCount new, $movedCount moved.")
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FloatingActionButton(
                    onClick = { folderPicker.launch(null) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = "Scan Folder")
                }
                FloatingActionButton(
                    onClick = { filePicker.launch(arrayOf("*/*")) }
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Import Document")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (resumeDoc != null) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDocument(resumeDoc.id) },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DocCoverThumb(resumeDoc, modifier = Modifier.size(52.dp, 72.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Continue reading", style = MaterialTheme.typography.labelMedium)
                                Text(
                                    resumeDoc.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${resumeDoc.type.name} · ${(resumeDoc.progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Spacer(Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { resumeDoc.progress.toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Icon(Icons.Default.PlayArrow, contentDescription = "Resume")
                        }
                    }
                }
            }

            if (folderUris.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${folderUris.size} watched folder(s)", style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = {
                            scope.launch {
                                var count = 0
                                folderUris.forEach { u ->
                                    count += container.libraryImporter.scanFolderTree(Uri.parse(u))
                                        .count { it is ImportOutcome.Imported }
                                }
                                snackbarHostState.showSnackbar("Rescan complete: $count new file(s).")
                            }
                        }) {
                            Text("Rescan Folders")
                        }
                    }
                }
            }

            // Bookshelf status & format filter chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = statusFilter == null,
                            onClick = { statusFilter = null },
                            label = { Text("All (${docs.size})") }
                        )
                        FilterChip(
                            selected = statusFilter == BookshelfStatus.CURRENTLY_READING,
                            onClick = { statusFilter = BookshelfStatus.CURRENTLY_READING },
                            label = { Text("Reading") }
                        )
                        FilterChip(
                            selected = statusFilter == BookshelfStatus.COMPLETED,
                            onClick = { statusFilter = BookshelfStatus.COMPLETED },
                            label = { Text("Completed") }
                        )
                        DocumentType.entries.forEach { t ->
                            FilterChip(
                                selected = typeFilter == t,
                                onClick = { typeFilter = if (typeFilter == t) null else t },
                                label = { Text(t.name) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LibrarySort.entries.forEach { s ->
                            AssistChip(
                                onClick = { sortMode = s },
                                label = { Text("Sort: ${s.label}${if (sortMode == s) " ✓" else ""}") }
                            )
                        }
                        allCollections.forEach { c ->
                            FilterChip(
                                selected = collectionFilter == c,
                                onClick = { collectionFilter = if (collectionFilter == c) null else c },
                                label = { Text("Collection: $c") }
                            )
                        }
                        allTags.forEach { tag ->
                            FilterChip(
                                selected = tagFilter == tag,
                                onClick = { tagFilter = if (tagFilter == tag) null else tag },
                                label = { Text("#$tag") }
                            )
                        }
                    }
                }
            }

            if (filteredDocs.isEmpty()) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Your bookshelf is quiet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Tap + to import an .epub, .pdf, or .md file, or scan a folder. Source files are never modified.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            } else {
                items(filteredDocs, key = { it.id }) { doc ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDocument(doc.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DocCoverThumb(doc, modifier = Modifier.size(48.dp, 68.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (doc.author.isNotBlank()) {
                                    Text(doc.author, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(
                                    "${doc.type.name} · ${doc.wordCount} words · ${(doc.progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall
                                )
                                if (doc.collections.isNotEmpty() || doc.tags.isNotEmpty()) {
                                    Text(
                                        (doc.collections + doc.tags.map { "#$it" }).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { doc.progress.toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            IconButton(onClick = { editingDoc = doc }) {
                                Icon(Icons.AutoMirrored.Filled.Label, contentDescription = "Organize")
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    pendingChangedImport?.let { pending ->
        AlertDialog(
            onDismissRequest = { pendingChangedImport = null },
            title = { Text("Document changed") },
            text = {
                Text("\"${pending.displayName}\" matches existing \"${pending.candidateExisting.title}\" by name, but its contents changed. Relink and re-anchor existing notes, or keep separate?")
            },
            confirmButton = {
                Button(onClick = {
                    val uri = Uri.parse(pending.newUri)
                    val targetId = pending.candidateExisting.id
                    pendingChangedImport = null
                    scope.launch {
                        container.libraryImporter.linkChangedDocumentToExisting(targetId, uri)
                        snackbarHostState.showSnackbar("Relinked & verified annotations.")
                    }
                }) {
                    Text("Relink & Re-anchor")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingChangedImport = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    editingDoc?.let { doc ->
        var collectionsText by remember(doc.id) { mutableStateOf(doc.collections.joinToString(", ")) }
        var tagsText by remember(doc.id) { mutableStateOf(doc.tags.joinToString(", ")) }
        var status by remember(doc.id) { mutableStateOf(doc.bookshelfStatus) }

        AlertDialog(
            onDismissRequest = { editingDoc = null },
            title = { Text("Organize \"${doc.title}\"") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        BookshelfStatus.entries.forEach { st ->
                            FilterChip(
                                selected = status == st,
                                onClick = { status = st },
                                label = { Text(st.name.lowercase().replace('_', ' ')) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = collectionsText,
                        onValueChange = { collectionsText = it },
                        label = { Text("Collections (comma separated)") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = tagsText,
                        onValueChange = { tagsText = it },
                        label = { Text("Tags (comma separated)") },
                        singleLine = true
                    )
                    OutlinedButton(onClick = {
                        scope.launch {
                            container.libraryImporter.removeDocument(doc.id)
                            editingDoc = null
                            snackbarHostState.showSnackbar("Removed from library (source file untouched).")
                        }
                    }) {
                        Icon(Icons.Default.Delete, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Remove from Library")
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val cols = collectionsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    val tags = tagsText.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }.distinct()
                    val updated = doc.copy(bookshelfStatus = status, collections = cols, tags = tags)
                    editingDoc = null
                    scope.launch {
                        container.db.documentDao().upsert(updated.toEntity(json))
                        container.companionManager.syncDocumentPackage(container.db, doc.id)
                    }
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingDoc = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DocCoverThumb(doc: DocumentMetadata, modifier: Modifier = Modifier) {
    val coverFile = doc.coverPath?.let { File(it) }?.takeIf { it.exists() }
    if (coverFile != null) {
        AsyncImage(
            model = coverFile,
            contentDescription = doc.title,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(6.dp))
        )
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Book, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
