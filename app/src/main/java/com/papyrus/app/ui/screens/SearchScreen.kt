package com.papyrus.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.papyrus.app.AppContainer
import com.papyrus.app.data.companion.toModel
import com.papyrus.app.model.DocumentType
import kotlinx.serialization.json.Json

enum class SearchScope(val label: String) {
    CURRENT_DOC("Current Doc"),
    LIBRARY("Library"),
    QUOTES("Quotes"),
    NOTES("Notes"),
    BOOKMARKS("Bookmarks")
}

data class SearchResultRow(
    val id: String,
    val docId: String,
    val docTitle: String,
    val badge: String,
    val preview: String,
    val jumpQuery: String?
)

@Composable
fun SearchScreen(
    container: AppContainer,
    initialDocId: String? = null,
    onJumpToDocument: (docId: String, query: String?) -> Unit
) {
    val json = remember { Json { ignoreUnknownKeys = true } }
    val docs by container.db.documentDao().observeAll().collectAsState(initial = emptyList())
    val docMap = remember(docs) { docs.associateBy { it.id } }

    var query by remember { mutableStateOf("") }
    var scope by remember(initialDocId) {
        mutableStateOf(if (initialDocId != null) SearchScope.CURRENT_DOC else SearchScope.LIBRARY)
    }
    var docFilter by remember(initialDocId) { mutableStateOf(initialDocId ?: docs.firstOrNull()?.id) }
    var typeFilter by remember { mutableStateOf<DocumentType?>(null) }
    var tagFilter by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResultRow>>(emptyList()) }

    LaunchedEffect(query, scope, docFilter, typeFilter, tagFilter, docs) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            return@LaunchedEffect
        }
        val ftsQuery = q.split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ") { "$it*" }
        if (ftsQuery.isEmpty()) return@LaunchedEffect

        results = when (scope) {
            SearchScope.CURRENT_DOC -> {
                val targetId = docFilter ?: return@LaunchedEffect
                val chunks = runCatching { container.db.documentSearchDao().searchDoc(targetId, ftsQuery) }.getOrDefault(emptyList())
                chunks.map { c ->
                    SearchResultRow(
                        id = "c_${c.rowId}",
                        docId = c.docId,
                        docTitle = docMap[c.docId]?.title ?: "Document",
                        badge = c.sectionTitle,
                        preview = c.text.take(180),
                        jumpQuery = q
                    )
                }
            }
            SearchScope.LIBRARY -> {
                val chunks = runCatching { container.db.documentSearchDao().searchLibrary(ftsQuery) }.getOrDefault(emptyList())
                chunks.filter { c ->
                    val d = docMap[c.docId]
                    (typeFilter == null || d?.type == typeFilter?.name) &&
                        (docFilter == null || scope != SearchScope.CURRENT_DOC || c.docId == docFilter)
                }.map { c ->
                    SearchResultRow(
                        id = "c_${c.rowId}",
                        docId = c.docId,
                        docTitle = docMap[c.docId]?.title ?: "Document",
                        badge = "${docMap[c.docId]?.type ?: ""} · ${c.sectionTitle}",
                        preview = c.text.take(180),
                        jumpQuery = q
                    )
                }
            }
            SearchScope.QUOTES -> {
                val rows = runCatching { container.db.quoteDao().searchFts(ftsQuery) }.getOrDefault(emptyList())
                rows.map { it.toModel(json) }.filter { qt ->
                    val d = docMap[qt.docId]
                    (typeFilter == null || d?.type == typeFilter?.name) &&
                        (tagFilter.isBlank() || qt.tags.any { it.contains(tagFilter, ignoreCase = true) } ||
                            qt.category.contains(tagFilter, ignoreCase = true))
                }.map { qt ->
                    SearchResultRow(
                        id = "q_${qt.id}",
                        docId = qt.docId,
                        docTitle = qt.docTitle,
                        badge = "Quote · ${qt.locationLabel}",
                        preview = "\"${qt.text.take(160)}\"",
                        jumpQuery = qt.text.take(36)
                    )
                }
            }
            SearchScope.NOTES -> {
                val rows = runCatching { container.db.annotationDao().searchFts(ftsQuery) }.getOrDefault(emptyList())
                rows.map { it.toModel(json) }.filter { ann ->
                    val d = docMap[ann.docId]
                    typeFilter == null || d?.type == typeFilter?.name
                }.map { ann ->
                    SearchResultRow(
                        id = "a_${ann.id}",
                        docId = ann.docId,
                        docTitle = docMap[ann.docId]?.title ?: "Document",
                        badge = "Note (${ann.color.label})",
                        preview = "${ann.noteText}\n\"${ann.anchor.quotedText.take(100)}\"".trim(),
                        jumpQuery = ann.anchor.quotedText.take(36)
                    )
                }
            }
            SearchScope.BOOKMARKS -> {
                val all = docs.flatMap { d ->
                    container.db.bookmarkDao().getForDoc(d.id).map { d to it.toModel(json) }
                }
                all.filter { (d, bm) ->
                    (typeFilter == null || d.type == typeFilter?.name) &&
                        (bm.label.contains(q, ignoreCase = true) || d.title.contains(q, ignoreCase = true))
                }.map { (d, bm) ->
                    SearchResultRow(
                        id = "b_${bm.id}",
                        docId = d.id,
                        docTitle = d.title,
                        badge = "Bookmark",
                        preview = bm.label,
                        jumpQuery = null
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Search passages, quotes, notes, bookmarks") },
            singleLine = true
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SearchScope.entries.forEach { s ->
                FilterChip(
                    selected = scope == s,
                    onClick = { scope = s },
                    label = { Text(s.label, maxLines = 1, softWrap = false) }
                )
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            DocumentType.entries.forEach { t ->
                FilterChip(
                    selected = typeFilter == t,
                    onClick = { typeFilter = if (typeFilter == t) null else t },
                    label = { Text(t.name, maxLines = 1, softWrap = false) }
                )
            }
            if (scope == SearchScope.CURRENT_DOC) {
                docs.forEach { d ->
                    FilterChip(
                        selected = docFilter == d.id,
                        onClick = { docFilter = d.id },
                        label = { Text(d.title.take(18), maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        if (scope == SearchScope.QUOTES) {
            OutlinedTextField(
                value = tagFilter,
                onValueChange = { tagFilter = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Filter by tag or category") },
                singleLine = true
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(results, key = { it.id }) { row ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onJumpToDocument(row.docId, row.jumpQuery) }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.docTitle, fontWeight = FontWeight.Bold)
                        Text(row.badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(row.preview, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
