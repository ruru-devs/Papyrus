package com.papyrus.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papyrus.app.AppContainer
import com.papyrus.app.data.companion.toEntity
import com.papyrus.app.data.companion.toModel
import com.papyrus.app.model.BacklinkItem
import com.papyrus.app.model.QuoteItem
import com.papyrus.app.model.SharedGroupItem
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun QuoteVaultScreen(
    container: AppContainer,
    filterDocId: String? = null,
    onJumpToDocument: (docId: String, query: String?) -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }

    val quotesRaw by container.db.quoteDao().observeAll().collectAsState(initial = emptyList())
    val bookmarksRaw by container.db.bookmarkDao().observeAll().collectAsState(initial = emptyList())
    val backlinksRaw by container.db.backlinkDao().observeAll().collectAsState(initial = emptyList())
    val docsRaw by container.db.documentDao().observeAll().collectAsState(initial = emptyList())
    val groups by container.db.groupDao().observeAll().collectAsState(initial = emptyList())
    val auth by container.settings.authSessionFlow.collectAsState(initial = com.papyrus.app.data.prefs.AuthSession())

    val quotes = remember(quotesRaw) { quotesRaw.map { it.toModel(json) } }
    val bookmarks = remember(bookmarksRaw) { bookmarksRaw.map { it.toModel(json) } }
    val docTitles = remember(docsRaw) { docsRaw.associate { it.id to it.title } }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Quotes, 1 = Bookmarks, 2 = Graph
    var docFilter by remember(filterDocId) { mutableStateOf(filterDocId) }
    var tagFilter by remember { mutableStateOf<String?>(null) }

    var linkingQuote by remember { mutableStateOf<QuoteItem?>(null) }
    var sharingQuote by remember { mutableStateOf<QuoteItem?>(null) }
    var selectedQuoteIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedBookmarkIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedBacklinkIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showRemoveSelectedConfirm by remember { mutableStateOf(false) }

    val activeSelectionCount = selectedQuoteIds.size + selectedBookmarkIds.size + selectedBacklinkIds.size

    fun clearVaultSelection() {
        selectedQuoteIds = emptySet()
        selectedBookmarkIds = emptySet()
        selectedBacklinkIds = emptySet()
    }

    BackHandler(enabled = activeSelectionCount > 0) {
        clearVaultSelection()
    }

    val allTags = remember(quotes) { quotes.flatMap { it.tags }.distinct().sorted() }

    val filteredQuotes = remember(quotes, docFilter, tagFilter) {
        quotes.filter { q ->
            (docFilter == null || q.docId == docFilter) &&
                (tagFilter == null || tagFilter in q.tags)
        }
    }
    val filteredBookmarks = remember(bookmarks, docFilter) {
        bookmarks.filter { b -> docFilter == null || b.docId == docFilter }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (activeSelectionCount > 0) {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = ::clearVaultSelection) {
                        Icon(Icons.Default.Close, contentDescription = "Clear selection")
                    }
                },
                title = { Text("$activeSelectionCount selected", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                actions = {
                    IconButton(onClick = { showRemoveSelectedConfirm = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "Remove selected")
                    }
                }
            )
        }
        ScrollableTabRow(selectedTabIndex = selectedTab, edgePadding = 12.dp) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0; clearVaultSelection() },
                text = { Text("Quotes (${filteredQuotes.size})", maxLines = 1, softWrap = false) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1; clearVaultSelection() },
                text = { Text("Bookmarks (${filteredBookmarks.size})", maxLines = 1, softWrap = false) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2; clearVaultSelection() },
                text = { Text("Graph", maxLines = 1, softWrap = false) },
                icon = { Icon(Icons.Default.Hub, null) }
            )
        }

        // Document & Tag Filters
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = docFilter == null,
                onClick = { docFilter = null },
                label = { Text("All Books", maxLines = 1, softWrap = false) }
            )
            docsRaw.forEach { d ->
                FilterChip(
                    selected = docFilter == d.id,
                    onClick = { docFilter = if (docFilter == d.id) null else d.id },
                    label = { Text(d.title.take(18), maxLines = 1, softWrap = false) }
                )
            }
            allTags.forEach { t ->
                FilterChip(
                    selected = tagFilter == t,
                    onClick = { tagFilter = if (tagFilter == t) null else t },
                    label = { Text("#$t", maxLines = 1, softWrap = false) }
                )
            }
        }

        when (selectedTab) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredQuotes, key = { it.id }) { q ->
                        val linkedCount = backlinksRaw.count { it.sourceItemId == q.id || it.targetItemId == q.id }
                        val isSelected = q.id in selectedQuoteIds
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (selectedQuoteIds.isNotEmpty()) {
                                            selectedQuoteIds = if (isSelected) selectedQuoteIds - q.id else selectedQuoteIds + q.id
                                        } else {
                                            onJumpToDocument(q.docId, q.text.take(40))
                                        }
                                    },
                                    onLongClick = {
                                        selectedQuoteIds = if (isSelected) selectedQuoteIds - q.id else selectedQuoteIds + q.id
                                    }
                                ),
                            colors = if (isSelected) {
                                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                            } else {
                                CardDefaults.cardColors()
                            },
                            border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("\"${q.text}\"", fontStyle = FontStyle.Italic)
                                if (q.commentary.isNotBlank()) {
                                    Text(q.commentary, style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    "${q.docTitle}${if (q.docAuthor.isNotBlank()) " · ${q.docAuthor}" else ""} · ${q.locationLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (q.tags.isNotEmpty() || q.category.isNotBlank() || linkedCount > 0) {
                                    Text(
                                        (q.tags.map { "#$it" } + listOfNotNull(q.category.takeIf { it.isNotBlank() }) +
                                            listOfNotNull(if (linkedCount > 0) "$linkedCount backlink(s)" else null)).joinToString(" · "),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        IconButton(onClick = { linkingQuote = q }) {
                                            Icon(Icons.Default.Link, contentDescription = "Add Backlink")
                                        }
                                        IconButton(onClick = { sharingQuote = q }) {
                                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Share Quote")
                                        }
                                        IconButton(onClick = {
                                            scope.launch {
                                                container.db.quoteDao().deleteById(q.id)
                                                container.companionManager.syncDocumentPackage(container.db, q.docId)
                                            }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete Quote")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredBookmarks, key = { it.id }) { bm ->
                        val isSelected = bm.id in selectedBookmarkIds
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (selectedBookmarkIds.isNotEmpty()) {
                                            selectedBookmarkIds = if (isSelected) selectedBookmarkIds - bm.id else selectedBookmarkIds + bm.id
                                        } else {
                                            onJumpToDocument(bm.docId, null)
                                        }
                                    },
                                    onLongClick = {
                                        selectedBookmarkIds = if (isSelected) selectedBookmarkIds - bm.id else selectedBookmarkIds + bm.id
                                    }
                                ),
                            colors = if (isSelected) {
                                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                            } else {
                                CardDefaults.cardColors()
                            },
                            border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(docTitles[bm.docId] ?: "Document", fontWeight = FontWeight.Bold)
                                    Text("Bookmark · ${bm.label}", style = MaterialTheme.typography.bodySmall)
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    IconButton(onClick = {
                                        scope.launch {
                                            container.db.bookmarkDao().deleteById(bm.id)
                                            container.companionManager.syncDocumentPackage(container.db, bm.docId)
                                        }
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete bookmark")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> {
                // Phase 6 Backlinks & Cross-Book Knowledge Graph View
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Cross-Book Knowledge Graph (${quotes.size} quotes, ${backlinksRaw.size} backlinks)",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Card(modifier = Modifier.fillMaxWidth().height(260.dp)) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(20.dp)) {
                            val nodes = quotes.take(18)
                            if (nodes.isNotEmpty()) {
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val radius = minOf(cx, cy) * 0.78f
                                val positions = nodes.mapIndexed { idx, q ->
                                    val angle = (2.0 * Math.PI * idx) / nodes.size
                                    q.id to Offset(
                                        cx + (radius * cos(angle)).toFloat(),
                                        cy + (radius * sin(angle)).toFloat()
                                    )
                                }.toMap()

                                backlinksRaw.forEach { link ->
                                    val p1 = positions[link.sourceItemId]
                                    val p2 = positions[link.targetItemId]
                                    if (p1 != null && p2 != null) {
                                        drawLine(Color(0xFFC26D27), p1, p2, strokeWidth = 3f)
                                    }
                                }
                                nodes.forEach { q ->
                                    val p = positions[q.id] ?: return@forEach
                                    drawCircle(Color(0xFF8C4A19), radius = 14f, center = p)
                                }
                            }
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(backlinksRaw, key = { it.id }) { bl ->
                            val srcTitle = docTitles[bl.sourceDocId] ?: "Doc"
                            val dstTitle = docTitles[bl.targetDocId] ?: "Doc"
                            val isSelected = bl.id in selectedBacklinkIds
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            if (selectedBacklinkIds.isNotEmpty()) {
                                                selectedBacklinkIds = if (isSelected) selectedBacklinkIds - bl.id else selectedBacklinkIds + bl.id
                                            }
                                        },
                                        onLongClick = {
                                            selectedBacklinkIds = if (isSelected) selectedBacklinkIds - bl.id else selectedBacklinkIds + bl.id
                                        }
                                    ),
                                colors = if (isSelected) {
                                    CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                                } else {
                                    CardDefaults.cardColors()
                                },
                                border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("$srcTitle ↔ $dstTitle${if (bl.label.isNotBlank()) " (${bl.label})" else ""}", modifier = Modifier.weight(1f))
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        IconButton(onClick = { scope.launch { container.db.backlinkDao().deleteById(bl.id) } }) {
                                            Icon(Icons.Default.Delete, contentDescription = "Remove link")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar)
    }

    if (showRemoveSelectedConfirm && activeSelectionCount > 0) {
        AlertDialog(
            onDismissRequest = { showRemoveSelectedConfirm = false },
            title = { Text("Remove $activeSelectionCount selected item(s)?") },
            text = { Text("Selected items will be deleted from your vault and synced to the book's .papyrus companion.") },
            confirmButton = {
                Button(onClick = {
                    val qIds = selectedQuoteIds.toList()
                    val bIds = selectedBookmarkIds.toList()
                    val lIds = selectedBacklinkIds.toList()
                    showRemoveSelectedConfirm = false
                    clearVaultSelection()
                    scope.launch {
                        val affectedDocIds = mutableSetOf<String>()
                        qIds.forEach { id ->
                            quotes.firstOrNull { it.id == id }?.docId?.let(affectedDocIds::add)
                            container.db.quoteDao().deleteById(id)
                        }
                        bIds.forEach { id ->
                            bookmarks.firstOrNull { it.id == id }?.docId?.let(affectedDocIds::add)
                            container.db.bookmarkDao().deleteById(id)
                        }
                        lIds.forEach { id ->
                            backlinksRaw.firstOrNull { it.id == id }?.sourceDocId?.let(affectedDocIds::add)
                            container.db.backlinkDao().deleteById(id)
                        }
                        affectedDocIds.forEach { docId ->
                            container.companionManager.syncDocumentPackage(container.db, docId)
                        }
                        snackbar.showSnackbar("Removed ${qIds.size + bIds.size + lIds.size} item(s).")
                    }
                }) {
                    Text("Remove", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveSelectedConfirm = false }) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // Backlink Picker Dialog
    linkingQuote?.let { src ->
        var label by remember { mutableStateOf("") }
        val candidates = quotes.filter { it.id != src.id }
        AlertDialog(
            onDismissRequest = { linkingQuote = null },
            title = { Text("Link Quote to Another Passage") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Relationship label (optional)") })
                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(candidates, key = { it.id }) { target ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        linkingQuote = null
                                        scope.launch {
                                            val bl = BacklinkItem(
                                                id = UUID.randomUUID().toString(),
                                                sourceItemId = src.id,
                                                sourceDocId = src.docId,
                                                targetItemId = target.id,
                                                targetDocId = target.docId,
                                                label = label.trim(),
                                                createdAt = System.currentTimeMillis()
                                            )
                                            container.db.backlinkDao().upsert(bl.toEntity())
                                            container.companionManager.syncDocumentPackage(container.db, src.docId)
                                            snackbar.showSnackbar("Backlink created")
                                        }
                                    }
                            ) {
                                Column(modifier = Modifier.padding(8.dp)) {
                                    Text(target.docTitle, style = MaterialTheme.typography.labelSmall)
                                    Text("\"${target.text.take(70)}\"", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { linkingQuote = null }) { Text("Close") } }
        )
    }

    // Share Quote to Group or Friend Chat
    sharingQuote?.let { q ->
        var friendUsername by remember { mutableStateOf("") }
        val matchingGroup = groups.firstOrNull { it.docId == q.docId }
        AlertDialog(
            onDismissRequest = { sharingQuote = null },
            title = { Text("Share Quote") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (matchingGroup != null && auth.isSignedIn) {
                        Button(onClick = {
                            sharingQuote = null
                            scope.launch {
                                val now = System.currentTimeMillis()
                                container.syncManager.queueUpsertItem(
                                    matchingGroup.groupId,
                                    SharedGroupItem(
                                        id = UUID.randomUUID().toString(),
                                        kind = "quote",
                                        author = auth.username,
                                        createdAt = now,
                                        updatedAt = now,
                                        text = "${q.text}\n— ${q.commentary}".trim(),
                                        anchor = q.anchor
                                    )
                                )
                                container.syncManager.syncGroup(matchingGroup.groupId)
                                snackbar.showSnackbar("Quote shared to ${matchingGroup.title}")
                            }
                        }) { Text("Post to Group: ${matchingGroup.title}") }
                    }
                    OutlinedTextField(
                        value = friendUsername,
                        onValueChange = { friendUsername = it },
                        label = { Text("Send to friend username") },
                        singleLine = true
                    )
                    Button(enabled = friendUsername.isNotBlank() && auth.isSignedIn, onClick = {
                        val peer = friendUsername.trim()
                        sharingQuote = null
                        scope.launch {
                            val res = container.chatManager.sendMessage(
                                peerUsername = peer,
                                text = "Quote from ${q.docTitle}: \"${q.text}\"",
                                quote = q
                            )
                            snackbar.showSnackbar(if (res.isSuccess) "Sent to $peer" else res.exceptionOrNull()?.message ?: "Failed")
                        }
                    }) { Text("Send in Chat") }
                }
            },
            confirmButton = { TextButton(onClick = { sharingQuote = null }) { Text("Close") } }
        )
    }
}
