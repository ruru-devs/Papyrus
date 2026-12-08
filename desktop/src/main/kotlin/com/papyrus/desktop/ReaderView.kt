package com.papyrus.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.rendering.PDFRenderer
import java.io.File
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderView(
    doc: DocumentMetadata,
    store: PapyrusStore,
    prefs: ReaderPreferences,
    onUpdatePrefs: (ReaderPreferences) -> Unit,
    onUpdateDoc: (DocumentMetadata) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var bundle by remember(doc.id) { mutableStateOf(store.loadCompanion(doc.id)) }
    var showToc by remember { mutableStateOf(false) }
    var showAppearance by remember { mutableStateOf(false) }
    var currentPage by remember(doc.id) { mutableIntStateOf(doc.lastPdfPage) }
    var totalPages by remember(doc.id) { mutableIntStateOf(doc.pageCount.coerceAtLeast(1)) }
    var currentChapter by remember(doc.id) { mutableIntStateOf(doc.lastChapterIndex) }
    var dictWord by remember { mutableStateOf<String?>(null) }
    var dictResults by remember { mutableStateOf<List<DictionaryEntry>>(emptyList()) }
    var quickNoteQuote by remember { mutableStateOf<String?>(null) }
    var quickNoteText by remember { mutableStateOf("") }

    val (bgColor, fgColor) = when (prefs.themePreset) {
        ThemePreset.PAPER_WHITE -> Color(0xFFFBF9F5) to Color(0xFF1E2328)
        ThemePreset.SEPIA -> Color(0xFFF4ECD8) to Color(0xFF3D2F20)
        ThemePreset.AMOLED, ThemePreset.CUSTOM -> Color(0xFF000000) to Color(0xFFE5E7EB)
    }

    val fontFamily = when (prefs.fontFamily) {
        "sans", "arial" -> FontFamily.SansSerif
        "mono" -> FontFamily.Monospace
        else -> FontFamily.Serif
    }

    val epub = remember(doc.id) {
        if (doc.type == DocumentType.EPUB) DesktopEpubParser.parse(File(doc.sourcePath)) else null
    }
    val mdText = remember(doc.id) {
        if (doc.type == DocumentType.MD) File(doc.sourcePath).takeIf { it.exists() }?.readText() ?: "" else ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Library")
                    }
                },
                title = {
                    Column {
                        Text(doc.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        val subtitle = when (doc.type) {
                            DocumentType.PDF -> "Page ${currentPage + 1} / $totalPages"
                            DocumentType.EPUB -> "Chapter ${currentChapter + 1} / ${epub?.chapters?.size ?: 1}"
                            DocumentType.MD -> "Markdown"
                        }
                        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                actions = {
                    if (doc.type == DocumentType.PDF) {
                        IconButton(onClick = { onUpdatePrefs(prefs.copy(pdfZoom = (prefs.pdfZoom - 0.25f).coerceAtLeast(0.75f))) }) {
                            Icon(Icons.Default.ZoomOut, contentDescription = "Zoom Out")
                        }
                        IconButton(onClick = { onUpdatePrefs(prefs.copy(pdfZoom = (prefs.pdfZoom + 0.25f).coerceAtMost(2.5f))) }) {
                            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom In")
                        }
                    }
                    IconButton(onClick = {
                        val bm = BookmarkItem(
                            id = UUID.randomUUID().toString(),
                            docId = doc.id,
                            label = if (doc.type == DocumentType.PDF) "Page ${currentPage + 1}" else "Chapter ${currentChapter + 1}",
                            pageIndex = currentPage,
                            chapterIndex = currentChapter
                        )
                        bundle = bundle.copy(bookmarks = bundle.bookmarks + bm)
                        store.saveCompanion(bundle)
                    }) {
                        Icon(Icons.Default.Bookmark, contentDescription = "Bookmark")
                    }
                    IconButton(onClick = { showToc = !showToc }) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Contents & Notes")
                    }
                    IconButton(onClick = { showAppearance = !showAppearance }) {
                        Icon(Icons.Default.Tune, contentDescription = "Appearance")
                    }
                }
            )
        }
    ) { padding ->
        Row(modifier = Modifier.fillMaxSize().padding(padding).background(bgColor)) {
            if (showToc) {
                Surface(
                    modifier = Modifier.width(280.dp).fillMaxHeight(),
                    tonalElevation = 3.dp
                ) {
                    Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                        Text("Contents & Bookmarks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (epub != null) {
                                itemsIndexed(epub.chapters) { idx, ch ->
                                    TextButton(
                                        onClick = { currentChapter = idx },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(ch.title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                            if (bundle.bookmarks.isNotEmpty()) {
                                item {
                                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                                    Text("Bookmarks", style = MaterialTheme.typography.labelMedium)
                                }
                                itemsIndexed(bundle.bookmarks) { _, bm ->
                                    TextButton(onClick = {
                                        currentPage = bm.pageIndex
                                        currentChapter = bm.chapterIndex
                                    }) {
                                        Text(bm.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                when (doc.type) {
                    DocumentType.PDF -> {
                        DesktopPdfViewer(
                            file = File(doc.sourcePath),
                            initialPage = currentPage,
                            zoom = prefs.pdfZoom,
                            invertDark = prefs.pdfInvertDark && prefs.themePreset == ThemePreset.AMOLED,
                            onPageChanged = { page, count ->
                                currentPage = page
                                totalPages = count
                                onUpdateDoc(
                                    doc.copy(
                                        lastPdfPage = page,
                                        pageCount = count,
                                        progress = (page + 1).toDouble() / count.coerceAtLeast(1),
                                        lastOpenedAt = System.currentTimeMillis()
                                    )
                                )
                            }
                        )
                    }

                    DocumentType.EPUB -> {
                        val chapters = epub?.chapters.orEmpty()
                        val ch = chapters.getOrNull(currentChapter.coerceIn(0, (chapters.size - 1).coerceAtLeast(0)))
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 48.dp, vertical = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            if (ch != null) {
                                Text(ch.title, style = MaterialTheme.typography.headlineSmall, color = fgColor, fontFamily = fontFamily)
                                SelectionContainer {
                                    Text(
                                        ch.text,
                                        color = fgColor,
                                        fontSize = prefs.fontSizeSp.sp,
                                        lineHeight = (prefs.fontSizeSp * prefs.lineHeightMultiplier).sp,
                                        fontFamily = fontFamily
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    OutlinedButton(enabled = currentChapter > 0, onClick = { currentChapter -= 1 }) {
                                        Text("Previous Chapter")
                                    }
                                    Button(enabled = currentChapter < chapters.lastIndex, onClick = { currentChapter += 1 }) {
                                        Text("Next Chapter")
                                    }
                                }
                            }
                        }
                    }

                    DocumentType.MD -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 48.dp, vertical = 24.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    mdText,
                                    color = fgColor,
                                    fontSize = prefs.fontSizeSp.sp,
                                    lineHeight = (prefs.fontSizeSp * prefs.lineHeightMultiplier).sp,
                                    fontFamily = fontFamily
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAppearance) {
        AlertDialog(
            onDismissRequest = { showAppearance = false },
            title = { Text("Reader Appearance") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Theme", style = MaterialTheme.typography.labelMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(ThemePreset.AMOLED, ThemePreset.PAPER_WHITE, ThemePreset.SEPIA).forEach { preset ->
                            FilterChip(
                                selected = prefs.themePreset == preset,
                                onClick = { onUpdatePrefs(prefs.copy(themePreset = preset)) },
                                label = { Text(preset.name.lowercase().replace('_', ' ')) }
                            )
                        }
                    }
                    Text("Font Size: ${prefs.fontSizeSp.toInt()}sp", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = prefs.fontSizeSp,
                        onValueChange = { onUpdatePrefs(prefs.copy(fontSizeSp = it)) },
                        valueRange = 13f..28f
                    )
                    if (doc.type == DocumentType.PDF) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Invert PDF in Dark Theme", modifier = Modifier.weight(1f))
                            Switch(checked = prefs.pdfInvertDark, onCheckedChange = { onUpdatePrefs(prefs.copy(pdfInvertDark = it)) })
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAppearance = false }) { Text("Done") } }
        )
    }

    dictWord?.let { w ->
        AlertDialog(
            onDismissRequest = { dictWord = null },
            title = { Text("Define: $w") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (dictResults.isEmpty()) Text("No offline WordNet entry found.")
                    dictResults.forEach { e ->
                        Text("${e.word} (${e.partOfSpeech}): ${e.definition}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { dictWord = null }) { Text("Close") } }
        )
    }

    quickNoteQuote?.let { q ->
        AlertDialog(
            onDismissRequest = { quickNoteQuote = null },
            title = { Text("Save Quote") },
            text = {
                OutlinedTextField(value = quickNoteText, onValueChange = { quickNoteText = it }, label = { Text("Commentary") })
            },
            confirmButton = {
                Button(onClick = {
                    val item = QuoteItem(
                        id = UUID.randomUUID().toString(),
                        docId = doc.id,
                        docTitle = doc.title,
                        text = q,
                        commentary = quickNoteText.trim(),
                        locationLabel = "Page ${currentPage + 1}"
                    )
                    bundle = bundle.copy(quotes = bundle.quotes + item)
                    store.saveCompanion(bundle)
                    quickNoteQuote = null
                    quickNoteText = ""
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { quickNoteQuote = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun DesktopPdfViewer(
    file: File,
    initialPage: Int,
    zoom: Float,
    invertDark: Boolean,
    onPageChanged: (Int, Int) -> Unit
) {
    val listState = rememberLazyListState()
    var pageCount by remember(file.absolutePath) { mutableIntStateOf(1) }
    val pageBitmaps = remember(file.absolutePath, zoom) { mutableStateMapOf<Int, ImageBitmap>() }

    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            if (file.exists()) {
                PDDocument.load(file).use { pdf -> pageCount = pdf.numberOfPages.coerceAtLeast(1) }
            }
        }
        listState.scrollToItem(initialPage.coerceIn(0, pageCount - 1))
    }

    val visiblePage by remember { derivedStateOf { listState.firstVisibleItemIndex } }
    LaunchedEffect(visiblePage, pageCount) {
        onPageChanged(visiblePage, pageCount)
    }

    val colorFilter = remember(invertDark) {
        if (!invertDark) null
        else ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(pageCount) { pageIdx ->
            LaunchedEffect(pageIdx, zoom) {
                if (!pageBitmaps.containsKey(pageIdx) && file.exists()) {
                    val bmp = withContext(Dispatchers.IO) {
                        PDDocument.load(file).use { pdf ->
                            val renderer = PDFRenderer(pdf)
                            renderer.renderImageWithDPI(pageIdx, (110f * zoom).coerceIn(85f, 240f)).toComposeImageBitmap()
                        }
                    }
                    pageBitmaps[pageIdx] = bmp
                }
            }
            val img = pageBitmaps[pageIdx]
            if (img != null) {
                Image(
                    bitmap = img,
                    contentDescription = "Page ${pageIdx + 1}",
                    colorFilter = colorFilter,
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier.width((720 * zoom).dp)
                )
            } else {
                Box(
                    modifier = Modifier.width((720 * zoom).dp).height(960.dp).background(Color.DarkGray),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Rendering page ${pageIdx + 1}...", color = Color.LightGray)
                }
            }
        }
    }
}
