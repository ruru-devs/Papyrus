package com.papyrus.app.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.util.Log
import android.util.LruCache
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import com.papyrus.app.AppContainer
import com.papyrus.app.data.companion.toEntity
import com.papyrus.app.data.companion.toModel
import com.papyrus.app.data.db.ReadingSessionEntity
import com.papyrus.app.data.db.SharedItemEntity
import com.papyrus.app.engine.common.Anchoring
import com.papyrus.app.engine.dictionary.DictionaryEngine
import com.papyrus.app.engine.markdown.MarkdownEngine
import com.papyrus.app.engine.markdown.ParsedMarkdown
import com.papyrus.app.engine.pdf.PdfEngine
import com.papyrus.app.engine.pdf.PdfPageText
import com.papyrus.app.model.AnnotationItem
import com.papyrus.app.model.BookmarkItem
import com.papyrus.app.model.BookshelfStatus
import com.papyrus.app.model.DocumentAnchor
import com.papyrus.app.model.DocumentMetadata
import com.papyrus.app.model.DocumentType
import com.papyrus.app.model.GroupMemberInfo
import com.papyrus.app.model.HighlightColor
import com.papyrus.app.model.PdfColorFilter
import com.papyrus.app.model.PdfFitMode
import com.papyrus.app.model.QuoteItem
import com.papyrus.app.model.ReaderPreferences
import com.papyrus.app.model.ReadingMode
import com.papyrus.app.model.ReadingPosition
import com.papyrus.app.model.SharedGroupItem
import com.papyrus.app.model.TextAlignment
import com.papyrus.app.model.ThemePreset
import com.papyrus.app.ui.theme.readerPaletteFor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

private const val TAG_READER = "PapyrusReader"

private data class ReaderTocItem(
    val id: String,
    val title: String,
    val level: Int,
    val epubLink: Link? = null,
    val pdfPage: Int? = null,
    val mdProgression: Double? = null
)

private data class ReaderJumpTarget(
    val nonce: Long = System.currentTimeMillis(),
    val epubLink: Link? = null,
    val epubLocatorJson: String? = null,
    val epubProgression: Double? = null,
    val pdfPage: Int? = null,
    val mdProgression: Double? = null
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalReadiumApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun ReaderScreen(
    container: AppContainer,
    docId: String,
    initialSearchQuery: String? = null,
    onBack: () -> Unit,
    onOpenSearchForDoc: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val json = remember { Json { ignoreUnknownKeys = true; encodeDefaults = true } }

    val prefs by container.settings.readerPreferencesFlow.collectAsState(initial = ReaderPreferences())
    val auth by container.settings.authSessionFlow.collectAsState(initial = com.papyrus.app.data.prefs.AuthSession())
    val groupShareMap by container.settings.groupNoteSharingFlow.collectAsState(initial = emptyMap())
    val palette = remember(prefs) {
        readerPaletteFor(prefs.themePreset, prefs.customBackgroundHex, prefs.customTextHex)
    }

    val isDarkChrome = prefs.themePreset == ThemePreset.AMOLED || prefs.themePreset == ThemePreset.CUSTOM
    val barBg = if (isDarkChrome) Color(0xFF1F1F24) else Color(0xFFF3EFE6)
    val barFg = if (isDarkChrome) Color(0xFFF9FAFB) else Color(0xFF1F2328)
    val barSubtle = if (isDarkChrome) Color(0xFFB5B9C4) else Color(0xFF575049)

    var docMeta by remember { mutableStateOf<DocumentMetadata?>(null) }
    var cachedFile by remember { mutableStateOf<File?>(null) }
    var position by remember { mutableStateOf(ReadingPosition(docId = docId)) }
    var positionLoaded by remember(docId) { mutableStateOf(false) }

    val annotations by container.db.annotationDao().observeForDoc(docId).collectAsState(initial = emptyList())
    val decodedAnnotations = remember(annotations) { annotations.map { it.toModel(json) } }
    val bookmarksRaw by container.db.bookmarkDao().observeForDoc(docId).collectAsState(initial = emptyList())
    val decodedBookmarks = remember(bookmarksRaw) { bookmarksRaw.map { it.toModel(json) } }

    val tocDrawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var tocTab by remember { mutableIntStateOf(0) }
    var tocItems by remember(docId) { mutableStateOf<List<ReaderTocItem>>(emptyList()) }
    var jumpTarget by remember { mutableStateOf<ReaderJumpTarget?>(null) }

    val groupsForDoc by container.db.groupDao()
        .observeForDoc(docId, docMeta?.contentHash.orEmpty())
        .collectAsState(initial = emptyList())
    val activeGroup = groupsForDoc.firstOrNull()
    val sharedItems by (if (activeGroup != null) {
        container.db.sharedItemDao().observeForGroup(activeGroup.groupId)
    } else {
        kotlinx.coroutines.flow.flowOf(emptyList())
    }).collectAsState(initial = emptyList())

    var controlsVisible by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showTypographySheet by remember { mutableStateOf(false) }
    var showGroupSheet by remember { mutableStateOf(false) }

    // Bottom slider scrubbing state
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    var pendingAnchor by remember { mutableStateOf<DocumentAnchor?>(null) }
    var showSelectionPopup by remember { mutableStateOf(false) }
    var showDictionaryFor by remember { mutableStateOf<String?>(null) }
    var showQuoteEditor by remember { mutableStateOf<DocumentAnchor?>(null) }
    var showNoteEditor by remember { mutableStateOf<DocumentAnchor?>(null) }
    var showVoiceRecorderFor by remember { mutableStateOf<DocumentAnchor?>(null) }
    var activeSharedDotAnchor by remember { mutableStateOf<String?>(null) }
    var expandedSharedNote by remember { mutableStateOf<SharedItemEntity?>(null) }

    var lastInteractionAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var activeSessionMillis by remember { mutableLongStateOf(0L) }
    val sessionStartAt = remember(docId) { System.currentTimeMillis() }
    var pagesTurnedInSession by remember { mutableIntStateOf(0) }

    fun markActive() {
        lastInteractionAt = System.currentTimeMillis()
    }

    LaunchedEffect(Unit) {
        container.syncManager.syncErrors.collect { err ->
            snackbar.showSnackbar(err)
        }
    }

    LaunchedEffect(docId) {
        positionLoaded = false
        val entity = container.db.documentDao().getById(docId)
        if (entity != null) {
            val model = entity.toModel(json)
            docMeta = model
            cachedFile = container.libraryImporter.ensureCachedFile(model)
            container.settings.setLastOpenedDocId(docId)
            val loadedPos = container.companionManager.loadPosition(docId)
            if (loadedPos != null) {
                position = loadedPos
            }
        }
        positionLoaded = true
    }

    LaunchedEffect(docId) {
        while (true) {
            delay(5_000)
            val now = System.currentTimeMillis()
            if (now - lastInteractionAt <= 60_000L) {
                activeSessionMillis += 5_000L
            }
        }
    }

    LaunchedEffect(activeGroup?.groupId) {
        val gid = activeGroup?.groupId ?: return@LaunchedEffect
        while (true) {
            container.syncManager.syncGroup(gid, position.progress, position.progressLabel)
            delay(60_000L)
        }
    }

    DisposableEffect(docId) {
        onDispose {
            container.voiceNoteManager.release()
            val elapsed = activeSessionMillis
            val doc = docMeta
            val gid = activeGroup?.groupId
            val finalPos = position
            val steps = pagesTurnedInSession
            val loaded = positionLoaded
            container.appScope.launch {
                if (loaded) {
                    container.companionManager.savePosition(finalPos)
                }
                if (doc != null && elapsed >= 5_000L) {
                    val estWords = ((doc.wordCount * 0.01) * steps.coerceAtLeast(1)).toInt()
                    container.db.sessionDao().insert(
                        ReadingSessionEntity(
                            id = UUID.randomUUID().toString(),
                            docId = docId,
                            startedAt = sessionStartAt,
                            endedAt = System.currentTimeMillis(),
                            activeMillis = elapsed,
                            pagesRead = steps,
                            wordsRead = estWords
                        )
                    )
                }
                if (gid != null) {
                    container.syncManager.syncGroup(gid, finalPos.progress, finalPos.progressLabel)
                }
            }
        }
    }

    fun updateProgress(newProgress: Double, label: String, mutator: (ReadingPosition) -> ReadingPosition) {
        if (!positionLoaded) return
        markActive()
        pagesTurnedInSession += 1
        val clamped = newProgress.coerceIn(0.0, 1.0)
        val next = mutator(position).copy(
            progress = clamped,
            furthestProgress = maxOf(position.furthestProgress, clamped),
            progressLabel = label,
            updatedAt = System.currentTimeMillis()
        )
        position = next
        container.appScope.launch {
            container.companionManager.savePosition(next)
            val status = if (clamped >= 0.98) BookshelfStatus.COMPLETED.name else BookshelfStatus.CURRENTLY_READING.name
            container.db.documentDao().updateProgress(docId, clamped, System.currentTimeMillis(), status)
        }
    }

    suspend fun toggleOrSaveHighlight(anchor: DocumentAnchor, color: HighlightColor, autoShare: Boolean) {
        val doc = docMeta ?: return
        val existing = decodedAnnotations.firstOrNull {
            !it.deleted && it.anchor.quotedText == anchor.quotedText
        }
        val now = System.currentTimeMillis()
        if (existing != null && existing.color == color) {
            container.db.annotationDao().upsert(existing.copy(deleted = true, updatedAt = now).toEntity(json))
            container.companionManager.syncDocumentPackage(container.db, doc.id)
            if (existing.isShared && existing.groupId != null && auth.isSignedIn) {
                container.syncManager.queueDeleteItem(existing.groupId, existing.id, existing.voiceDriveFileId)
                container.syncManager.syncGroup(existing.groupId, position.progress, position.progressLabel)
            }
            snackbar.showSnackbar("Highlight removed")
            return
        }
        if (existing != null) {
            container.db.annotationDao().upsert(existing.copy(color = color, updatedAt = now).toEntity(json))
            container.companionManager.syncDocumentPackage(container.db, doc.id)
            snackbar.showSnackbar("Updated highlight (${color.label})")
            return
        }
        val id = UUID.randomUUID().toString()
        val author = auth.username.ifBlank { "local" }
        val groupId = activeGroup?.groupId
        val item = AnnotationItem(
            id = id,
            docId = doc.id,
            author = author,
            createdAt = now,
            updatedAt = now,
            isShared = autoShare && groupId != null,
            groupId = if (autoShare) groupId else null,
            color = color,
            noteText = "",
            anchor = anchor
        )
        container.db.annotationDao().upsert(item.toEntity(json))
        container.companionManager.syncDocumentPackage(container.db, doc.id)
        if (autoShare && groupId != null && auth.isSignedIn) {
            container.syncManager.queueUpsertItem(
                groupId,
                SharedGroupItem(
                    id = id,
                    kind = "note",
                    author = author,
                    createdAt = now,
                    updatedAt = now,
                    text = "",
                    color = color.name,
                    anchor = anchor
                )
            )
            container.syncManager.syncGroup(groupId, position.progress, position.progressLabel)
        }
        snackbar.showSnackbar("Highlighted (${color.label})")
    }

    suspend fun saveAnnotation(
        anchor: DocumentAnchor,
        color: HighlightColor,
        noteText: String,
        shareWithGroup: Boolean,
        voiceFileName: String? = null,
        voiceDurationMs: Long = 0L,
        voiceSizeBytes: Long = 0L,
        voiceLocalFile: File? = null
    ) {
        val doc = docMeta ?: return
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()
        val author = auth.username.ifBlank { "local" }
        val groupId = activeGroup?.groupId
        val item = AnnotationItem(
            id = id,
            docId = doc.id,
            author = author,
            createdAt = now,
            updatedAt = now,
            isShared = shareWithGroup && groupId != null,
            groupId = if (shareWithGroup) groupId else null,
            color = color,
            noteText = noteText,
            anchor = anchor,
            voiceNoteFileName = voiceFileName,
            voiceDurationMs = voiceDurationMs,
            voiceSizeBytes = voiceSizeBytes
        )
        container.db.annotationDao().upsert(item.toEntity(json))
        container.companionManager.syncDocumentPackage(container.db, doc.id)

        if (shareWithGroup && groupId != null && auth.isSignedIn) {
            container.syncManager.queueUpsertItem(
                groupId = groupId,
                item = SharedGroupItem(
                    id = id,
                    kind = if (voiceFileName != null) "voice" else "note",
                    author = author,
                    createdAt = now,
                    updatedAt = now,
                    text = noteText,
                    color = color.name,
                    anchor = anchor,
                    voiceDurationMs = voiceDurationMs,
                    voiceSizeBytes = voiceSizeBytes
                ),
                voiceLocalPath = voiceLocalFile?.absolutePath
            )
            container.syncManager.syncGroup(groupId, position.progress, position.progressLabel)
        }
    }

    val doc = docMeta
    val file = cachedFile
    if (doc == null || file == null || !positionLoaded) {
        Box(modifier = Modifier.fillMaxSize().background(palette.background), contentAlignment = Alignment.Center) {
            Text("Loading document...", color = palette.text)
        }
        return
    }

    val unplacedCount = remember(decodedAnnotations) { decodedAnnotations.count { !it.deleted && it.isUnplaced } }

    BackHandler(enabled = tocDrawerState.isOpen) {
        scope.launch { tocDrawerState.close() }
    }

    // Drawer gestures enabled only when open so WebView vertical scrolling is never intercepted
    ModalNavigationDrawer(
        drawerState = tocDrawerState,
        gesturesEnabled = tocDrawerState.isOpen,
        drawerContent = {
            ModalDrawerSheet {
                Text(
                    doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
                )
                TabRow(selectedTabIndex = tocTab) {
                    Tab(selected = tocTab == 0, onClick = { tocTab = 0 }, text = { Text("Chapters", maxLines = 1, softWrap = false) })
                    Tab(selected = tocTab == 1, onClick = { tocTab = 1 }, text = { Text("Bookmarks", maxLines = 1, softWrap = false) })
                    Tab(selected = tocTab == 2, onClick = { tocTab = 2 }, text = { Text("Highlights", maxLines = 1, softWrap = false) })
                }
                HorizontalDivider()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when (tocTab) {
                        0 -> {
                            if (tocItems.isEmpty()) {
                                item {
                                    Text("No chapters found in this document.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                                }
                            } else {
                                items(tocItems, key = { it.id }) { item ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = (item.level * 12).dp)
                                            .clickable {
                                                jumpTarget = ReaderJumpTarget(
                                                    epubLink = item.epubLink,
                                                    pdfPage = item.pdfPage,
                                                    mdProgression = item.mdProgression
                                                )
                                                scope.launch { tocDrawerState.close() }
                                            }
                                    ) {
                                        Text(
                                            item.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(12.dp),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                        1 -> {
                            if (decodedBookmarks.isEmpty()) {
                                item {
                                    Text("No bookmarks yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                                }
                            } else {
                                items(decodedBookmarks, key = { it.id }) { bm ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                jumpTarget = ReaderJumpTarget(
                                                    epubLocatorJson = bm.anchor.epubLocatorJson,
                                                    pdfPage = bm.anchor.pdfPage,
                                                    mdProgression = bm.anchor.progression
                                                )
                                                scope.launch { tocDrawerState.close() }
                                            }
                                    ) {
                                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(bm.label.ifBlank { "Bookmark" }, fontWeight = FontWeight.Medium)
                                                Text("${(bm.anchor.progression * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    container.db.bookmarkDao().deleteById(bm.id)
                                                    container.companionManager.syncDocumentPackage(container.db, doc.id)
                                                }
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete bookmark")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        else -> {
                            val activeAnns = decodedAnnotations.filter { !it.deleted }
                            if (unplacedCount > 0) {
                                item {
                                    Text(
                                        "$unplacedCount unplaced annotation(s) kept safely after document update.",
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(8.dp)
                                    )
                                }
                            }
                            if (activeAnns.isEmpty()) {
                                item {
                                    Text("No highlights or notes yet.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                                }
                            } else {
                                items(activeAnns, key = { it.id }) { ann ->
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                jumpTarget = ReaderJumpTarget(
                                                    epubLocatorJson = ann.anchor.epubLocatorJson,
                                                    pdfPage = ann.anchor.pdfPage,
                                                    mdProgression = ann.anchor.progression
                                                )
                                                scope.launch { tocDrawerState.close() }
                                            }
                                    ) {
                                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                if (ann.isUnplaced) {
                                                    Text("Unplaced", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                                }
                                                Text("\"${ann.anchor.quotedText.take(80)}\"", style = MaterialTheme.typography.bodySmall)
                                                if (ann.noteText.isNotBlank()) {
                                                    Text(ann.noteText, style = MaterialTheme.typography.bodyMedium)
                                                }
                                                if (ann.voiceNoteFileName != null) {
                                                    TextButton(onClick = {
                                                        val vf = container.companionManager.localVoiceFileFor(doc.id, ann.voiceNoteFileName)
                                                        container.voiceNoteManager.playFile(vf)
                                                    }) {
                                                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                                                        Text("Play Voice (${ann.voiceDurationMs / 1000}s)")
                                                    }
                                                }
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    container.db.annotationDao().upsert(ann.copy(deleted = true, updatedAt = System.currentTimeMillis()).toEntity(json))
                                                    container.companionManager.syncDocumentPackage(container.db, doc.id)
                                                }
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.background)
        ) {
            when (doc.type) {
                DocumentType.MD -> {
                    // MD forces scroll mode
                    val mdPrefs = remember(prefs) { prefs.copy(readingMode = ReadingMode.SCROLL) }
                    MarkdownReaderView(
                        file = file,
                        prefs = mdPrefs,
                        initialScrollY = position.mdScrollOffset,
                        jumpTarget = jumpTarget,
                        annotations = decodedAnnotations,
                        sharedItems = sharedItems,
                        initialSearchQuery = initialSearchQuery,
                        onTocLoaded = { tocItems = it },
                        onTapSurface = {
                            markActive()
                            controlsVisible = !controlsVisible
                            Log.d(TAG_READER, "MD toggle controls=$controlsVisible")
                        },
                        onProgressChanged = { prog, scrollY ->
                            updateProgress(prog, "${(prog * 100).toInt()}%") { it.copy(mdScrollOffset = scrollY) }
                        },
                        onTextSelected = { selectedText, parsed ->
                            markActive()
                            val idx = parsed.plainText.indexOf(selectedText)
                            val anchor = if (idx >= 0) {
                                MarkdownEngine.createAnchor(parsed, idx, idx + selectedText.length)
                            } else {
                                DocumentAnchor(
                                    docType = DocumentType.MD,
                                    quotedText = selectedText,
                                    progression = position.progress
                                )
                            }
                            pendingAnchor = anchor
                            showSelectionPopup = true
                        },
                        onTapSharedDots = { quote ->
                            markActive()
                            activeSharedDotAnchor = quote
                        }
                    )
                }

                DocumentType.PDF -> {
                    PdfReaderView(
                        file = file,
                        prefs = prefs,
                        initialPage = position.pdfPage,
                        jumpTarget = jumpTarget,
                        annotations = decodedAnnotations,
                        sharedItems = sharedItems,
                        onTocLoaded = { tocItems = it },
                        onTapSurface = {
                            markActive()
                            controlsVisible = !controlsVisible
                        },
                        onPageChanged = { page, total ->
                            val prog = if (total <= 1) 1.0 else page.toDouble() / (total - 1).toDouble()
                            updateProgress(prog, "Page ${page + 1} / $total") { it.copy(pdfPage = page) }
                        },
                        onSelectionAnchor = { anchor ->
                            markActive()
                            pendingAnchor = anchor
                            showSelectionPopup = true
                        },
                        onTapSharedDots = { quote ->
                            markActive()
                            activeSharedDotAnchor = quote
                        }
                    )
                }

                DocumentType.EPUB -> {
                    EpubReaderView(
                        container = container,
                        file = file,
                        prefs = prefs,
                        initialLocatorJson = position.epubLocatorJson,
                        jumpTarget = jumpTarget,
                        annotations = decodedAnnotations,
                        sharedItems = sharedItems,
                        onTocLoaded = { tocItems = it },
                        onTapSurface = {
                            markActive()
                            controlsVisible = !controlsVisible
                            Log.d(TAG_READER, "EPUB toggle controls=$controlsVisible")
                        },
                        onLocatorChanged = { locator ->
                            val prog = locator.locations.totalProgression ?: 0.0
                            val label = "${(prog * 100).toInt()}%"
                            updateProgress(prog, label) { it.copy(epubLocatorJson = locator.toJSON().toString()) }
                        },
                        onSelectionAnchor = { anchor ->
                            markActive()
                            pendingAnchor = anchor
                            showSelectionPopup = true
                        },
                        onTapSharedItem = { item ->
                            markActive()
                            expandedSharedNote = item
                        }
                    )
                }
            }

            // Narrow left-edge swipe strip to open TOC drawer without interfering with page scrolling
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxHeight()
                    .width(20.dp)
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures { _, dragAmount ->
                            if (dragAmount > 14f) {
                                scope.launch { tocDrawerState.open() }
                            }
                        }
                    }
            )

            // Compact 2-row Top Bar (hidden until tapped)
            if (controlsVisible) {
                val remainingWords = ((1.0 - position.progress) * doc.wordCount).toInt().coerceAtLeast(0)
                val minutesLeft = (remainingWords / 230).coerceAtLeast(if (remainingWords > 0) 1 else 0)
                val statusSummary = "${position.progressLabel.ifBlank { "${(position.progress * 100).toInt()}%" }} · ~$minutesLeft min left"

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    color = barBg.copy(alpha = 0.96f),
                    contentColor = barFg,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = barFg)
                            }
                            Text(
                                doc.title,
                                style = MaterialTheme.typography.titleSmall,
                                color = barFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                tocTab = 0
                                scope.launch { tocDrawerState.open() }
                            }) {
                                Icon(Icons.AutoMirrored.Filled.List, contentDescription = "Chapters", tint = barFg)
                            }
                            IconButton(onClick = { onOpenSearchForDoc(doc.id) }) {
                                Icon(Icons.Default.Search, contentDescription = "Search", tint = barFg)
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    val bm = BookmarkItem(
                                        id = UUID.randomUUID().toString(),
                                        docId = doc.id,
                                        author = auth.username.ifBlank { "local" },
                                        createdAt = System.currentTimeMillis(),
                                        updatedAt = System.currentTimeMillis(),
                                        label = position.progressLabel.ifBlank { "${(position.progress * 100).toInt()}%" },
                                        anchor = DocumentAnchor(
                                            docType = doc.type,
                                            epubLocatorJson = position.epubLocatorJson,
                                            pdfPage = position.pdfPage,
                                            mdStartOffset = position.mdCharOffset,
                                            progression = position.progress
                                        )
                                    )
                                    container.db.bookmarkDao().upsert(bm.toEntity(json))
                                    container.companionManager.syncDocumentPackage(container.db, doc.id)
                                    snackbar.showSnackbar("Bookmark saved")
                                }
                            }) {
                                Icon(Icons.Default.Bookmark, contentDescription = "Bookmark", tint = barFg)
                            }
                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "More", tint = barFg)
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Reading Group") },
                                        onClick = {
                                            showOverflowMenu = false
                                            showGroupSheet = true
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            val suffix = if (unplacedCount > 0) " ($unplacedCount unplaced)" else ""
                                            Text("Annotations$suffix")
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            tocTab = 2
                                            scope.launch { tocDrawerState.open() }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Appearance") },
                                        onClick = {
                                            showOverflowMenu = false
                                            showTypographySheet = true
                                        }
                                    )
                                }
                            }
                        }
                        Text(
                            statusSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = barSubtle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
                        )
                    }
                }

                // Bottom Bar with Scrubbing Slider & Value Bubble
                val displayFraction = if (isScrubbing) scrubFraction else position.progress.toFloat().coerceIn(0f, 1f)
                val totalPdfPages = doc.pageCount.coerceAtLeast(1)
                val scrubLabel = if (doc.type == DocumentType.PDF) {
                    val p = (displayFraction * (totalPdfPages - 1)).roundToInt().coerceIn(0, totalPdfPages - 1) + 1
                    "Page $p / $totalPdfPages"
                } else {
                    "${(displayFraction * 100).roundToInt()}%"
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isScrubbing) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = barBg,
                            contentColor = barFg,
                            shadowElevation = 4.dp,
                            modifier = Modifier.padding(bottom = 6.dp)
                        ) {
                            Text(
                                scrubLabel,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = barBg.copy(alpha = 0.96f),
                        contentColor = barFg,
                        shadowElevation = 6.dp
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                            Slider(
                                value = displayFraction,
                                onValueChange = { v ->
                                    isScrubbing = true
                                    scrubFraction = v.coerceIn(0f, 1f)
                                },
                                onValueChangeFinished = {
                                    val frac = scrubFraction.toDouble().coerceIn(0.0, 1.0)
                                    isScrubbing = false
                                    jumpTarget = when (doc.type) {
                                        DocumentType.PDF -> ReaderJumpTarget(
                                            pdfPage = (frac * (totalPdfPages - 1)).roundToInt().coerceIn(0, totalPdfPages - 1)
                                        )
                                        DocumentType.EPUB -> ReaderJumpTarget(epubProgression = frac)
                                        DocumentType.MD -> ReaderJumpTarget(mdProgression = frac)
                                    }
                                }
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(scrubLabel, style = MaterialTheme.typography.labelSmall, color = barSubtle, maxLines = 1)
                                Text("${doc.wordCount} words", style = MaterialTheme.typography.labelSmall, color = barSubtle, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Instant Floating Selection Popup
            if (showSelectionPopup && pendingAnchor != null) {
                val sel = pendingAnchor!!
                val autoShare = activeGroup != null && (groupShareMap[activeGroup.groupId] ?: false)
                val existingMatch = decodedAnnotations.firstOrNull { !it.deleted && it.anchor.quotedText == sel.quotedText }

                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 14.dp, vertical = 22.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = barBg,
                    contentColor = barFg,
                    shadowElevation = 10.dp
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "\"${sel.quotedText.take(64)}\"",
                                style = MaterialTheme.typography.labelMedium,
                                color = barSubtle,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            IconButton(onClick = { showSelectionPopup = false }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = barSubtle)
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HighlightColor.entries.forEach { c ->
                                val isActive = existingMatch?.color == c
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(c.argb or 0xFF000000))
                                        .then(
                                            if (isActive) Modifier.border(2.dp, barFg, CircleShape) else Modifier
                                        )
                                        .clickable {
                                            showSelectionPopup = false
                                            scope.launch { toggleOrSaveHighlight(sel, c, autoShare) }
                                        }
                                )
                            }
                            if (existingMatch != null) {
                                TextButton(onClick = {
                                    showSelectionPopup = false
                                    scope.launch { toggleOrSaveHighlight(sel, existingMatch.color, autoShare) }
                                }) { Text("Clear", color = Color(0xFFF87171), maxLines = 1, softWrap = false) }
                            }
                        }
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(onClick = {
                                showSelectionPopup = false
                                showNoteEditor = sel
                            }) { Text("Note", color = barFg, maxLines = 1, softWrap = false) }
                            OutlinedButton(onClick = {
                                showSelectionPopup = false
                                showVoiceRecorderFor = sel
                            }) { Text("Voice", color = barFg, maxLines = 1, softWrap = false) }
                            OutlinedButton(onClick = {
                                showSelectionPopup = false
                                showQuoteEditor = sel
                            }) { Text("Quote", color = barFg, maxLines = 1, softWrap = false) }
                            OutlinedButton(onClick = {
                                showSelectionPopup = false
                                showDictionaryFor = sel.quotedText.split(Regex("\\s+")).firstOrNull() ?: sel.quotedText
                            }) { Text("Define", color = barFg, maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbar,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp)
            )
        }
    }

    showDictionaryFor?.let { word ->
        val entries = remember(word) { DictionaryEngine.lookup(word, pendingAnchor?.quotedText.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showDictionaryFor = null },
            title = { Text("Dictionary: $word") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    entries.forEach { entry ->
                        Text("${entry.word} · ${entry.partOfSpeech}", fontWeight = FontWeight.Bold)
                        entry.definitions.forEachIndexed { idx, def ->
                            Text("${idx + 1}. $def", style = MaterialTheme.typography.bodySmall)
                        }
                        if (!entry.example.isNullOrBlank()) {
                            Text("Context: \"${entry.example}\"", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pendingAnchor?.let { anchor ->
                            OutlinedButton(onClick = {
                                showDictionaryFor = null
                                scope.launch {
                                    toggleOrSaveHighlight(anchor, HighlightColor.AMBER, false)
                                }
                            }) { Text("Highlight", maxLines = 1, softWrap = false) }
                        }
                        Button(onClick = { DictionaryEngine.openGoogleSearch(context, word) }) {
                            Text("Google Search", maxLines = 1, softWrap = false)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDictionaryFor = null }) { Text("Done") }
            }
        )
    }

    showNoteEditor?.let { anchor ->
        var noteText by remember { mutableStateOf("") }
        var color by remember { mutableStateOf(HighlightColor.AMBER) }
        val defaultShare = activeGroup != null && (groupShareMap[activeGroup.groupId] ?: false)
        var shareToGroup by remember(anchor) { mutableStateOf(defaultShare) }

        AlertDialog(
            onDismissRequest = { showNoteEditor = null },
            title = { Text("Add Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Your note") },
                        minLines = 3
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HighlightColor.entries.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(if (color == c) 32.dp else 26.dp)
                                    .clip(CircleShape)
                                    .background(Color(c.argb or 0xFF000000))
                                    .clickable { color = c }
                            )
                        }
                    }
                    if (activeGroup != null && auth.isSignedIn) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Share with group", modifier = Modifier.weight(1f))
                            Switch(checked = shareToGroup, onCheckedChange = { shareToGroup = it })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showNoteEditor = null
                    scope.launch {
                        saveAnnotation(anchor, color, noteText, shareToGroup)
                        snackbar.showSnackbar("Note saved")
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showNoteEditor = null }) { Text("Cancel") }
            }
        )
    }

    showQuoteEditor?.let { anchor ->
        var commentary by remember { mutableStateOf("") }
        var tagsText by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showQuoteEditor = null },
            title = { Text("Save to Quote Vault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("\"${anchor.quotedText.take(120)}\"", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = commentary, onValueChange = { commentary = it }, label = { Text("Commentary") })
                    OutlinedTextField(value = tagsText, onValueChange = { tagsText = it }, label = { Text("Tags (comma separated)") })
                    OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") })
                }
            },
            confirmButton = {
                Button(onClick = {
                    showQuoteEditor = null
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val quote = QuoteItem(
                            id = UUID.randomUUID().toString(),
                            docId = doc.id,
                            docTitle = doc.title,
                            docAuthor = doc.author,
                            author = auth.username.ifBlank { "local" },
                            createdAt = now,
                            updatedAt = now,
                            text = anchor.quotedText,
                            commentary = commentary,
                            locationLabel = position.progressLabel.ifBlank { "${(anchor.progression * 100).toInt()}%" },
                            tags = tagsText.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() },
                            category = category.trim(),
                            anchor = anchor
                        )
                        container.db.quoteDao().upsert(quote.toEntity(json))
                        container.companionManager.syncDocumentPackage(container.db, doc.id)
                        snackbar.showSnackbar("Saved to Quote Vault")
                    }
                }) { Text("Save Quote") }
            },
            dismissButton = {
                TextButton(onClick = { showQuoteEditor = null }) { Text("Cancel") }
            }
        )
    }

    showVoiceRecorderFor?.let { anchor ->
        VoiceRecorderDialog(
            container = container,
            docId = doc.id,
            canShareToGroup = activeGroup != null && auth.isSignedIn,
            onDismiss = { showVoiceRecorderFor = null },
            onSave = { voiceFile, durationMs, sizeBytes, caption, confirmShare ->
                showVoiceRecorderFor = null
                scope.launch {
                    saveAnnotation(
                        anchor = anchor,
                        color = HighlightColor.AMBER,
                        noteText = caption,
                        shareWithGroup = confirmShare,
                        voiceFileName = voiceFile.name,
                        voiceDurationMs = durationMs,
                        voiceSizeBytes = sizeBytes,
                        voiceLocalFile = voiceFile
                    )
                    snackbar.showSnackbar(if (confirmShare) "Voice note saved & queued for group" else "Private voice note saved")
                }
            }
        )
    }

    activeSharedDotAnchor?.let { quoted ->
        val matchingShared = sharedItems.filter {
            !it.deleted && (it.kind == "note" || it.kind == "voice") &&
                it.anchorJson?.contains(quoted.take(24)) == true
        }
        AlertDialog(
            onDismissRequest = { activeSharedDotAnchor = null },
            title = { Text("Shared Notes (${matchingShared.size})") },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(matchingShared, key = { it.id }) { item ->
                        val anchor = item.anchorJson?.let { runCatching { json.decodeFromString(DocumentAnchor.serializer(), it) }.getOrNull() }
                        val isSpoiler = anchor != null && Anchoring.isAheadOfReader(anchor.progression, position.furthestProgress)
                        var revealed by remember(item.id) { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        if (!isSpoiler || revealed) {
                                            activeSharedDotAnchor = null
                                            expandedSharedNote = item
                                        }
                                    },
                                    onDoubleClick = { revealed = true }
                                )
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(item.author, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                                if (isSpoiler && !revealed) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFF2B2B2E), RoundedCornerShape(4.dp))
                                            .padding(8.dp)
                                    ) {
                                        Text("Spoiler ahead — double-tap to reveal", color = Color(0xFFD1D5DB), style = MaterialTheme.typography.bodySmall)
                                    }
                                } else {
                                    val preview = if (item.kind == "voice") {
                                        "Voice note (${item.voiceDurationMs / 1000}s) ${item.text}".trim()
                                    } else {
                                        item.text
                                    }
                                    Text(preview, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeSharedDotAnchor = null }) { Text("Close") }
            }
        )
    }

    expandedSharedNote?.let { note ->
        val comments = sharedItems.filter { !it.deleted && it.kind == "comment" && it.parentItemId == note.id }
        val existingAnchor = remember(note.anchorJson) {
            note.anchorJson?.let { runCatching { json.decodeFromString(DocumentAnchor.serializer(), it) }.getOrNull() }
        }
        var replyText by remember { mutableStateOf("") }
        var editingNoteText by remember(note.id) { mutableStateOf<String?>(null) }
        val gid = activeGroup?.groupId

        AlertDialog(
            onDismissRequest = { expandedSharedNote = null },
            title = { Text("Note by ${note.author}") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (note.kind == "voice" && gid != null) {
                        Button(onClick = {
                            scope.launch {
                                val res = container.syncManager.downloadSharedVoice(gid, note)
                                res.onSuccess { vf -> container.voiceNoteManager.playFile(vf) }
                                    .onFailure { err -> snackbar.showSnackbar(err.message ?: "Unable to play") }
                            }
                        }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Play (${note.voiceDurationMs / 1000}s)")
                        }
                    }
                    if (editingNoteText != null) {
                        OutlinedTextField(value = editingNoteText!!, onValueChange = { editingNoteText = it }, label = { Text("Edit note") })
                        Button(onClick = {
                            val newTxt = editingNoteText.orEmpty()
                            editingNoteText = null
                            if (gid != null) {
                                scope.launch {
                                    container.syncManager.queueUpsertItem(
                                        gid,
                                        SharedGroupItem(
                                            id = note.id,
                                            kind = note.kind,
                                            author = note.author,
                                            createdAt = note.createdAt,
                                            updatedAt = System.currentTimeMillis(),
                                            text = newTxt,
                                            color = note.color,
                                            anchor = existingAnchor,
                                            voiceDriveFileId = note.voiceDriveFileId,
                                            voiceDurationMs = note.voiceDurationMs,
                                            voiceSizeBytes = note.voiceSizeBytes
                                        )
                                    )
                                    container.syncManager.syncGroup(gid)
                                }
                            }
                        }) { Text("Save Edit") }
                    } else if (note.text.isNotBlank()) {
                        Text(note.text)
                    }

                    if (note.author == auth.username && gid != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { editingNoteText = note.text }) { Text("Edit") }
                            TextButton(onClick = {
                                expandedSharedNote = null
                                scope.launch {
                                    container.syncManager.queueDeleteItem(gid, note.id, note.voiceDriveFileId)
                                    container.syncManager.syncGroup(gid)
                                }
                            }) { Text("Delete") }
                        }
                    }

                    Text("Comments (${comments.size})", style = MaterialTheme.typography.labelLarge)
                    comments.forEach { c ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(c.author, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                                Text(c.text, style = MaterialTheme.typography.bodySmall)
                            }
                            if (c.author == auth.username && gid != null) {
                                IconButton(onClick = {
                                    scope.launch {
                                        container.syncManager.queueDeleteItem(gid, c.id)
                                        container.syncManager.syncGroup(gid)
                                    }
                                }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete comment")
                                }
                            }
                        }
                    }

                    if (gid != null && auth.isSignedIn) {
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { replyText = it },
                            label = { Text("Reply") },
                            singleLine = true
                        )
                        Button(enabled = replyText.isNotBlank(), onClick = {
                            val txt = replyText.trim()
                            replyText = ""
                            scope.launch {
                                val now = System.currentTimeMillis()
                                container.syncManager.queueUpsertItem(
                                    gid,
                                    SharedGroupItem(
                                        id = UUID.randomUUID().toString(),
                                        kind = "comment",
                                        parentItemId = note.id,
                                        author = auth.username,
                                        createdAt = now,
                                        updatedAt = now,
                                        text = txt
                                    )
                                )
                                container.syncManager.syncGroup(gid)
                            }
                        }) { Text("Send Reply") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expandedSharedNote = null }) { Text("Close") }
            }
        )
    }

    if (showTypographySheet) {
        ModalBottomSheet(onDismissRequest = { showTypographySheet = false }) {
            TypographySheetContent(
                docType = doc.type,
                prefs = prefs,
                onUpdate = { transform -> scope.launch { container.settings.updateReaderPreferences(transform) } }
            )
        }
    }

    if (showGroupSheet) {
        ModalBottomSheet(onDismissRequest = { showGroupSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeGroup == null) {
                    Text("No reading group linked to this document.", style = MaterialTheme.typography.titleMedium)
                    Text("Open Friends & Groups to create or join a group for this book.", style = MaterialTheme.typography.bodySmall)
                } else {
                    val members = remember(activeGroup.membersJson) {
                        runCatching { json.decodeFromString<List<GroupMemberInfo>>(activeGroup.membersJson) }.getOrDefault(emptyList())
                    }
                    val shareOn = groupShareMap[activeGroup.groupId] ?: false
                    Text("Group: ${activeGroup.title}", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto-share new text notes (starts off)", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = shareOn, onCheckedChange = {
                            scope.launch { container.settings.setGroupAutoShareNotes(activeGroup.groupId, it) }
                        })
                    }
                    Text("Member Progress", style = MaterialTheme.typography.labelLarge)
                    members.forEach { m ->
                        Text("${m.username}: ${(m.progress * 100).toInt()}% ${m.progressLabel}", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = {
                        scope.launch {
                            container.syncManager.syncGroup(activeGroup.groupId, position.progress, position.progressLabel)
                            snackbar.showSnackbar("Group synced")
                        }
                    }) {
                        Text("Sync Now")
                    }
                }
            }
        }
    }
}

@Composable
private fun TypographySheetContent(
    docType: DocumentType,
    prefs: ReaderPreferences,
    onUpdate: ((ReaderPreferences) -> ReaderPreferences) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Reader Appearance", style = MaterialTheme.typography.titleMedium)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ThemePreset.entries.forEach { preset ->
                FilterChip(
                    selected = prefs.themePreset == preset,
                    onClick = { onUpdate { it.copy(themePreset = preset) } },
                    label = { Text(preset.name.lowercase().replace('_', ' '), maxLines = 1, softWrap = false) }
                )
            }
        }
        // Only EPUB offers paginated vs scroll; MD forces scroll, PDF uses continuous vertical scroll
        if (docType == DocumentType.EPUB) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReadingMode.entries.forEach { mode ->
                    FilterChip(
                        selected = prefs.readingMode == mode,
                        onClick = { onUpdate { it.copy(readingMode = mode) } },
                        label = { Text(mode.name.lowercase(), maxLines = 1, softWrap = false) }
                    )
                }
            }
        }

        if (docType == DocumentType.PDF) {
            Text("PDF Fit & Filters", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PdfFitMode.entries.forEach { fit ->
                    FilterChip(
                        selected = prefs.pdfFitMode == fit,
                        onClick = { onUpdate { it.copy(pdfFitMode = fit) } },
                        label = { Text(fit.name.lowercase().replace('_', ' '), maxLines = 1, softWrap = false) }
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PdfColorFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = prefs.pdfColorFilter == filter,
                        onClick = { onUpdate { it.copy(pdfColorFilter = filter) } },
                        label = { Text(filter.name.lowercase().replace('_', ' '), maxLines = 1, softWrap = false) }
                    )
                }
            }
            Text("Margin Crop: ${(prefs.pdfMarginCrop * 100).toInt()}%")
            Slider(
                value = prefs.pdfMarginCrop,
                onValueChange = { v -> onUpdate { it.copy(pdfMarginCrop = v) } },
                valueRange = 0f..0.25f
            )
        } else {
            Text("Font Family", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "serif" to "Georgia",
                    "times" to "Times New Roman",
                    "garamond" to "Garamond",
                    "sans" to "Sans",
                    "arial" to "Arial",
                    "mono" to "Mono"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = prefs.fontFamily == key,
                        onClick = { onUpdate { it.copy(fontFamily = key) } },
                        label = { Text(label, maxLines = 1, softWrap = false) }
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextAlignment.entries.forEach { al ->
                    FilterChip(
                        selected = prefs.alignment == al,
                        onClick = { onUpdate { it.copy(alignment = al) } },
                        label = { Text(al.name.lowercase(), maxLines = 1, softWrap = false) }
                    )
                }
            }
            Text("Font Size: ${prefs.fontSizeSp.toInt()} sp")
            Slider(value = prefs.fontSizeSp, onValueChange = { v -> onUpdate { it.copy(fontSizeSp = v) } }, valueRange = 12f..32f)
            Text("Line Spacing: ${"%.2f".format(prefs.lineHeightMultiplier)}")
            Slider(value = prefs.lineHeightMultiplier, onValueChange = { v -> onUpdate { it.copy(lineHeightMultiplier = v) } }, valueRange = 1.1f..2.2f)
            Text("Paragraph Spacing: ${prefs.paragraphSpacingDp.toInt()} dp")
            Slider(value = prefs.paragraphSpacingDp, onValueChange = { v -> onUpdate { it.copy(paragraphSpacingDp = v) } }, valueRange = 4f..28f)
            Text("Margins: ${prefs.marginHorizontalDp.toInt()} dp")
            Slider(value = prefs.marginHorizontalDp, onValueChange = { v -> onUpdate { it.copy(marginHorizontalDp = v) } }, valueRange = 8f..48f)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun MarkdownReaderView(
    file: File,
    prefs: ReaderPreferences,
    initialScrollY: Int,
    jumpTarget: ReaderJumpTarget?,
    annotations: List<AnnotationItem>,
    sharedItems: List<SharedItemEntity>,
    initialSearchQuery: String?,
    onTocLoaded: (List<ReaderTocItem>) -> Unit,
    onTapSurface: () -> Unit,
    onProgressChanged: (Double, Int) -> Unit,
    onTextSelected: (String, ParsedMarkdown) -> Unit,
    onTapSharedDots: (String) -> Unit
) {
    val raw = remember(file.absolutePath) { if (file.exists()) file.readText() else "# Missing file" }
    val parsed = remember(raw) { MarkdownEngine.parse(raw) }
    val json = remember { Json { ignoreUnknownKeys = true } }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    // Track last loaded html & scrollY so WebView only reloads on actual html changes
    var lastLoadedHtml by remember { mutableStateOf("") }
    var pendingRestoreScrollY by remember(file.absolutePath) { mutableIntStateOf(initialScrollY) }
    var initialRestoreDone by remember(file.absolutePath) { mutableStateOf(false) }

    LaunchedEffect(parsed) {
        val len = parsed.plainText.length.coerceAtLeast(1)
        val items = parsed.headings.mapIndexed { idx, h ->
            ReaderTocItem(
                id = "md_${idx}_${h.charOffset}",
                title = h.title,
                level = (h.level - 1).coerceAtLeast(0),
                mdProgression = (h.charOffset.toDouble() / len.toDouble()).coerceIn(0.0, 1.0)
            )
        }
        onTocLoaded(items)
    }

    LaunchedEffect(jumpTarget?.nonce) {
        val prog = jumpTarget?.mdProgression ?: return@LaunchedEffect
        val wv = webViewRef ?: return@LaunchedEffect
        @Suppress("DEPRECATION")
        val contentH = (wv.contentHeight * wv.scale).toInt().coerceAtLeast(1)
        val maxScroll = (contentH - wv.height).coerceAtLeast(1)
        wv.scrollTo(0, (prog * maxScroll).toInt())
    }

    val sharedDots = remember(sharedItems) {
        val grouped = mutableMapOf<String, MutableSet<String>>()
        sharedItems.filter { !it.deleted && (it.kind == "note" || it.kind == "voice") }.forEach { item ->
            val anchor = item.anchorJson?.let { runCatching { json.decodeFromString(DocumentAnchor.serializer(), it) }.getOrNull() }
            val q = anchor?.quotedText?.trim().orEmpty()
            if (q.isNotEmpty()) {
                grouped.getOrPut(q) { mutableSetOf() }.add(item.author)
            }
        }
        grouped.mapValues { it.value.size }
    }

    val html = remember(parsed, prefs, annotations, sharedDots) {
        MarkdownEngine.buildStyledHtml(parsed, prefs, annotations, sharedDots)
    }

    var lastReportedSelection by remember { mutableStateOf("") }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            WebView(ctx).apply {
                webViewRef = this
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                settings.javaScriptEnabled = true
                settings.allowFileAccess = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        val restoreY = pendingRestoreScrollY
                        if (restoreY > 0) {
                            view?.postDelayed({
                                view.scrollTo(0, restoreY)
                                initialRestoreDone = true
                            }, 80L)
                        } else {
                            initialRestoreDone = true
                        }
                        if (!initialSearchQuery.isNullOrBlank()) {
                            view?.findAllAsync(initialSearchQuery)
                        }
                    }
                }
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun onSelectionChanged(text: String) {
                            val trimmed = text.trim()
                            if (trimmed.length >= 2 && trimmed != lastReportedSelection) {
                                lastReportedSelection = trimmed
                                post { onTextSelected(trimmed, parsed) }
                            }
                        }

                        @JavascriptInterface
                        fun onDotTap(quote: String) {
                            post { onTapSharedDots(quote) }
                        }

                        @JavascriptInterface
                        fun onSurfaceTap() {
                            post { onTapSurface() }
                        }
                    },
                    "PapyrusBridge"
                )
                setOnScrollChangeListener { v, _, scrollY, _, _ ->
                    if (!initialRestoreDone) return@setOnScrollChangeListener
                    @Suppress("DEPRECATION")
                    val contentH = (contentHeight * scale).toInt().coerceAtLeast(1)
                    val maxScroll = (contentH - v.height).coerceAtLeast(1)
                    val prog = (scrollY.toDouble() / maxScroll.toDouble()).coerceIn(0.0, 1.0)
                    onProgressChanged(prog, scrollY)
                }
            }
        },
        update = { webView ->
            if (html != lastLoadedHtml) {
                if (lastLoadedHtml.isNotEmpty()) {
                    pendingRestoreScrollY = webView.scrollY
                }
                lastLoadedHtml = html
                webView.loadDataWithBaseURL("file:///android_asset/", html, "text/html", "UTF-8", null)
            }
        }
    )
}

@Composable
private fun PdfReaderView(
    file: File,
    prefs: ReaderPreferences,
    initialPage: Int,
    jumpTarget: ReaderJumpTarget?,
    annotations: List<AnnotationItem>,
    sharedItems: List<SharedItemEntity>,
    onTocLoaded: (List<ReaderTocItem>) -> Unit,
    onTapSurface: () -> Unit,
    onPageChanged: (Int, Int) -> Unit,
    onSelectionAnchor: (DocumentAnchor) -> Unit,
    onTapSharedDots: (String) -> Unit
) {
    val density = LocalDensity.current
    val json = remember { Json { ignoreUnknownKeys = true } }
    val listState = rememberLazyListState()

    var totalPages by remember { mutableIntStateOf(1) }
    var initialScrollDone by remember(file.absolutePath) { mutableStateOf(false) }

    // Pinch & double-tap zoom applied across the continuous vertical page list
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var viewportWidthPx by remember { mutableIntStateOf(1080) }

    // LRU bitmap cache with safe eviction and disposal
    val renderedPages = remember(file.absolutePath) { mutableStateMapOf<Int, Bitmap>() }
    val bitmapCache = remember(file.absolutePath) {
        object : LruCache<Int, Bitmap>(8) {
            override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
                if (evicted && renderedPages[key] === oldValue) {
                    renderedPages.remove(key)
                }
            }
        }
    }
    val pageTexts = remember(file.absolutePath) { mutableStateMapOf<Int, PdfPageText>() }
    val pageAspectRatios = remember(file.absolutePath) { mutableStateMapOf<Int, Float>() }

    var selectionPage by remember { mutableIntStateOf(-1) }
    var selectionStartWord by remember { mutableStateOf<Int?>(null) }
    var selectionEndWord by remember { mutableStateOf<Int?>(null) }

    DisposableEffect(file.absolutePath) {
        onDispose {
            val snap = bitmapCache.snapshot().values.toList()
            bitmapCache.evictAll()
            renderedPages.clear()
            snap.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    LaunchedEffect(file.absolutePath) {
        if (!file.exists()) return@LaunchedEffect
        val count = PdfEngine.getPageCount(file).coerceAtLeast(1)
        totalPages = count
        val outline = PdfEngine.extractOutline(file)
        onTocLoaded(
            outline.mapIndexed { idx, entry ->
                ReaderTocItem(
                    id = "pdf_${idx}_${entry.pageIndex}",
                    title = "${entry.title} (p.${entry.pageIndex + 1})",
                    level = entry.level,
                    pdfPage = entry.pageIndex
                )
            }
        )
        val startPage = initialPage.coerceIn(0, count - 1)
        listState.scrollToItem(startPage)
        initialScrollDone = true
        onPageChanged(startPage, count)
    }

    LaunchedEffect(jumpTarget?.nonce) {
        val targetPage = jumpTarget?.pdfPage ?: return@LaunchedEffect
        val clamped = targetPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        listState.scrollToItem(clamped)
    }

    // Track most-visible page index cleanly
    val mostVisiblePage by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val visible = layout.visibleItemsInfo
            if (visible.isEmpty()) 0
            else {
                val vpStart = layout.viewportStartOffset
                val vpEnd = layout.viewportEndOffset
                visible.maxByOrNull { item ->
                    val s = maxOf(item.offset, vpStart)
                    val e = minOf(item.offset + item.size, vpEnd)
                    (e - s).coerceAtLeast(0)
                }?.index ?: listState.firstVisibleItemIndex
            }
        }
    }

    LaunchedEffect(mostVisiblePage, totalPages, initialScrollDone) {
        if (initialScrollDone) {
            onPageChanged(mostVisiblePage.coerceIn(0, (totalPages - 1).coerceAtLeast(0)), totalPages)
        }
    }

    val colorFilter = remember(prefs.pdfColorFilter) {
        when (prefs.pdfColorFilter) {
            PdfColorFilter.NONE -> null
            PdfColorFilter.SEPIA -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        0.95f, 0f, 0f, 0f, 10f,
                        0f, 0.88f, 0f, 0f, 5f,
                        0f, 0f, 0.72f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PdfColorFilter.INVERT_AMOLED -> ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
            PdfColorFilter.LOW_CONTRAST -> ColorFilter.colorMatrix(
                ColorMatrix().apply { setToSaturation(0.75f) }
            )
        }
    }

    val cropScale = 1f / (1f - prefs.pdfMarginCrop * 2f).coerceAtLeast(0.4f)
    val effectiveScale = zoom * cropScale

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportWidthPx = it.width.coerceAtLeast(720) }
            .pointerInput(Unit) {
                detectTransformGestures { _, panDelta, zoomDelta, _ ->
                    val nextZoom = (zoom * zoomDelta).coerceIn(1f, 4f)
                    zoom = nextZoom
                    val maxPanX = ((viewportWidthPx * (nextZoom * cropScale - 1f)) / 2f).coerceAtLeast(0f)
                    panX = if (nextZoom * cropScale > 1.02f) (panX + panDelta.x).coerceIn(-maxPanX, maxPanX) else 0f
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTapSurface() },
                    onDoubleTap = {
                        if (zoom > 1.2f) {
                            zoom = 1f
                            panX = 0f
                        } else {
                            zoom = 2.2f
                        }
                    }
                )
            }
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = effectiveScale,
                    scaleY = effectiveScale,
                    translationX = panX
                )
        ) {
            items(totalPages, key = { it }) { pageIdx ->
                val zoomMultiplier = if (zoom > 1.35f) zoom.coerceAtMost(2.2f) else 1.35f
                val targetRenderW = (viewportWidthPx * zoomMultiplier).toInt().coerceIn(1080, 2400)
                LaunchedEffect(pageIdx, targetRenderW) {
                    val existing = bitmapCache.get(pageIdx)
                    if ((existing == null || existing.isRecycled || existing.width < (targetRenderW * 0.85f).toInt()) && file.exists()) {
                        val bmp = PdfEngine.renderPageBitmap(file, pageIdx, targetWidthPx = targetRenderW)
                        bitmapCache.put(pageIdx, bmp)
                        renderedPages[pageIdx] = bmp
                        pageAspectRatios[pageIdx] = bmp.width.toFloat() / bmp.height.toFloat().coerceAtLeast(1f)
                    }
                    if (!pageTexts.containsKey(pageIdx) && file.exists()) {
                        pageTexts[pageIdx] = PdfEngine.extractPageWords(file, pageIdx)
                    }
                }

                val bmp = renderedPages[pageIdx]
                val aspect = pageAspectRatios[pageIdx] ?: 0.707f
                val pageAnns = remember(annotations, pageIdx) {
                    annotations.filter { !it.deleted && !it.isUnplaced && it.anchor.pdfPage == pageIdx }
                }
                val pageShared = remember(sharedItems, pageIdx) {
                    sharedItems.filter { !it.deleted && (it.kind == "note" || it.kind == "voice") }
                        .mapNotNull { item ->
                            val a = item.anchorJson?.let { runCatching { json.decodeFromString(DocumentAnchor.serializer(), it) }.getOrNull() }
                            if (a?.pdfPage == pageIdx) item to a else null
                        }
                }

                var pageBoxSize by remember { mutableStateOf(IntSize.Zero) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (prefs.pdfFitMode == PdfFitMode.FIT_PAGE) 16.dp else 0.dp)
                        .aspectRatio(aspect)
                        .background(Color.White)
                        .onSizeChanged { pageBoxSize = it }
                        .pointerInput(pageIdx) {
                            detectTapGestures(
                                onTap = { onTapSurface() },
                                onDoubleTap = {
                                    if (zoom > 1.2f) {
                                        zoom = 1f
                                        panX = 0f
                                    } else {
                                        zoom = 2.2f
                                    }
                                },
                                onLongPress = { offset ->
                                    val pt = pageTexts[pageIdx] ?: return@detectTapGestures
                                    val pw = pageBoxSize.width.toFloat().coerceAtLeast(1f)
                                    val ph = pageBoxSize.height.toFloat().coerceAtLeast(1f)
                                    val nx = (offset.x / pw).coerceIn(0f, 1f)
                                    val ny = (offset.y / ph).coerceIn(0f, 1f)
                                    val word = PdfEngine.findWordAt(pt.words, nx, ny)
                                    if (word != null) {
                                        if (selectionPage != pageIdx || selectionStartWord == null) {
                                            selectionPage = pageIdx
                                            selectionStartWord = word.wordIndex
                                            selectionEndWord = word.wordIndex
                                        } else {
                                            selectionEndWord = word.wordIndex
                                            val anchor = PdfEngine.buildSelectionAnchor(pt, selectionStartWord!!, word.wordIndex, totalPages)
                                            if (anchor != null) onSelectionAnchor(anchor)
                                        }
                                    }
                                }
                            )
                        }
                ) {
                    if (bmp != null && !bmp.isRecycled) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF Page ${pageIdx + 1}",
                            contentScale = ContentScale.FillBounds,
                            colorFilter = colorFilter,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        pageAnns.forEach { ann ->
                            val c = Color(ann.color.argb)
                            ann.anchor.pdfRects.forEach { r ->
                                drawRect(
                                    color = c,
                                    topLeft = Offset(r.left * size.width, r.top * size.height),
                                    size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                                )
                            }
                        }
                        if (selectionPage == pageIdx) {
                            val s = selectionStartWord
                            val e = selectionEndWord
                            val pt = pageTexts[pageIdx]
                            if (s != null && e != null && pt != null) {
                                val lo = minOf(s, e).coerceIn(0, pt.words.lastIndex)
                                val hi = maxOf(s, e).coerceIn(lo, pt.words.lastIndex)
                                PdfEngine.mergeLineRects(pt.words.subList(lo, hi + 1)).forEach { r ->
                                    drawRect(
                                        color = Color(0x553B82F6),
                                        topLeft = Offset(r.left * size.width, r.top * size.height),
                                        size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                                    )
                                }
                            }
                        }
                    }

                    val halfTargetPx = with(density) { 24.dp.toPx() }
                    val pw = pageBoxSize.width.toFloat()
                    val ph = pageBoxSize.height.toFloat()
                    if (pw > 0f && ph > 0f) {
                        val groupedByQuote = pageShared.groupBy { it.second.quotedText }
                        groupedByQuote.forEach { (quote, list) ->
                            val rect = list.first().second.pdfRects.firstOrNull() ?: return@forEach
                            val dotCount = list.map { it.first.author }.distinct().size.coerceIn(1, 3)
                            val px = (rect.left * pw - halfTargetPx / 2f).roundToInt().coerceAtLeast(0)
                            val py = (rect.top * ph - halfTargetPx).roundToInt().coerceAtLeast(0)
                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(px, py) }
                                    .size(48.dp)
                                    .clickable { onTapSharedDots(quote) },
                                contentAlignment = Alignment.Center
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    repeat(dotCount) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFF97316))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalReadiumApi::class)
@Composable
private fun EpubReaderView(
    container: AppContainer,
    file: File,
    prefs: ReaderPreferences,
    initialLocatorJson: String?,
    jumpTarget: ReaderJumpTarget?,
    annotations: List<AnnotationItem>,
    sharedItems: List<SharedItemEntity>,
    onTocLoaded: (List<ReaderTocItem>) -> Unit,
    onTapSurface: () -> Unit,
    onLocatorChanged: (Locator) -> Unit,
    onSelectionAnchor: (DocumentAnchor) -> Unit,
    onTapSharedItem: (SharedItemEntity) -> Unit
) {
    val context = LocalContext.current
    val json = remember { Json { ignoreUnknownKeys = true } }
    var publication by remember { mutableStateOf<Publication?>(null) }
    var openError by remember { mutableStateOf<String?>(null) }
    var navigatorFragment by remember { mutableStateOf<EpubNavigatorFragment?>(null) }
    var registeredForFrag by remember { mutableStateOf<EpubNavigatorFragment?>(null) }
    val fragmentContainerId = remember { ViewGroup.generateViewId() }
    var lastEmittedSelection by remember { mutableStateOf("") }
    var isTouching by remember { mutableStateOf(false) }

    LaunchedEffect(file.absolutePath) {
        openError = null
        if (!file.exists()) {
            openError = "EPUB file not found in local cache."
            return@LaunchedEffect
        }
        val res = container.readiumEngine.openPublication(file)
        res.onSuccess { pub ->
            publication = pub
            onTocLoaded(
                container.readiumEngine.extractToc(pub).mapIndexed { idx, entry ->
                    ReaderTocItem(
                        id = "epub_${idx}_${entry.link.href}",
                        title = entry.title,
                        level = entry.level,
                        epubLink = entry.link
                    )
                }
            )
        }.onFailure { openError = it.message ?: "Unable to open EPUB." }
    }

    LaunchedEffect(jumpTarget?.nonce, navigatorFragment) {
        val nav = navigatorFragment ?: return@LaunchedEffect
        val jt = jumpTarget ?: return@LaunchedEffect
        val pub = publication ?: return@LaunchedEffect
        when {
            jt.epubLink != null -> nav.go(jt.epubLink, animated = true)
            !jt.epubLocatorJson.isNullOrBlank() -> {
                container.readiumEngine.parseLocator(jt.epubLocatorJson)?.let { nav.go(it, animated = true) }
            }
            jt.epubProgression != null -> {
                container.readiumEngine.locateProgression(pub, jt.epubProgression)?.let { nav.go(it, animated = false) }
            }
        }
    }

    DisposableEffect(publication, fragmentContainerId) {
        val pub = publication
        onDispose {
            val activity = context as? FragmentActivity
            val fm = activity?.supportFragmentManager
            val existing = fm?.findFragmentById(fragmentContainerId)
            if (existing != null && fm != null && !fm.isStateSaved) {
                fm.beginTransaction().remove(existing).commitNowAllowingStateLoss()
            }
            navigatorFragment = null
            registeredForFrag = null
            pub?.close()
        }
    }

    LaunchedEffect(prefs, navigatorFragment) {
        navigatorFragment?.submitPreferences(container.readiumEngine.toReadiumPreferences(prefs))
    }

    LaunchedEffect(annotations, navigatorFragment) {
        val nav = navigatorFragment ?: return@LaunchedEffect
        val decos = annotations.filter { !it.deleted && !it.isUnplaced }.mapNotNull { ann ->
            val loc = container.readiumEngine.parseLocator(ann.anchor.epubLocatorJson) ?: return@mapNotNull null
            Decoration(
                id = ann.id,
                locator = loc,
                style = Decoration.Style.Highlight(tint = ann.color.argb.toInt(), isActive = false)
            )
        }
        nav.applyDecorations(decos, "highlights")
    }

    LaunchedEffect(sharedItems, navigatorFragment) {
        val nav = navigatorFragment ?: return@LaunchedEffect
        val sharedDecos = sharedItems.filter { !it.deleted && (it.kind == "note" || it.kind == "voice") }.mapNotNull { item ->
            val anchor = item.anchorJson?.let { runCatching { json.decodeFromString(DocumentAnchor.serializer(), it) }.getOrNull() }
                ?: return@mapNotNull null
            val loc = container.readiumEngine.parseLocator(anchor.epubLocatorJson) ?: return@mapNotNull null
            Decoration(
                id = "shared_${item.id}",
                locator = loc,
                style = Decoration.Style.Highlight(tint = 0x55F97316, isActive = false)
            )
        }
        nav.applyDecorations(sharedDecos, "shared_notes")
    }

    val pub = publication
    if (openError != null) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(openError!!, color = MaterialTheme.colorScheme.error)
        }
        return
    }
    if (pub == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Opening EPUB...")
        }
        return
    }

    var containerView by remember { mutableStateOf<FragmentContainerView?>(null) }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                FragmentContainerView(ctx).apply {
                    id = fragmentContainerId
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    containerView = this
                }
            }
        )

        LaunchedEffect(pub, containerView) {
            val view = containerView ?: return@LaunchedEffect
            val activity = context as? FragmentActivity ?: return@LaunchedEffect
            val fm = activity.supportFragmentManager
            val parsedLocator = container.readiumEngine.parseLocator(initialLocatorJson)?.takeIf { loc ->
                pub.readingOrder.any { it.href.toString() == loc.href.toString() }
            }
            val factory = EpubNavigatorFactory(pub).createFragmentFactory(
                initialLocator = parsedLocator,
                initialPreferences = container.readiumEngine.toReadiumPreferences(prefs)
            )
            fm.fragmentFactory = factory
            view.post {
                if (!view.isAttachedToWindow || fm.isDestroyed) return@post
                val existing = fm.findFragmentById(fragmentContainerId) as? EpubNavigatorFragment
                val frag = existing ?: (factory.instantiate(
                    activity.classLoader,
                    EpubNavigatorFragment::class.java.name
                ) as EpubNavigatorFragment).also {
                    fm.beginTransaction().replace(fragmentContainerId, it).commitNowAllowingStateLoss()
                }
                navigatorFragment = frag
            }
        }

        val currentMode by rememberUpdatedState(prefs.readingMode)
        val currentSharedItems by rememberUpdatedState(sharedItems)
        val currentOnTapSurface by rememberUpdatedState(onTapSurface)
        val currentOnTapSharedItem by rememberUpdatedState(onTapSharedItem)

        // Register listeners once per fragment instance and keep touch guard synced to readingMode
        DisposableEffect(navigatorFragment, prefs.readingMode) {
            val frag = navigatorFragment
            if (frag != null) {
                if (registeredForFrag !== frag) {
                    registeredForFrag = frag
                    val inputListener = object : InputListener {
                        override fun onTap(event: TapEvent): Boolean {
                            val vw = frag.view?.width?.toFloat()?.coerceAtLeast(1f) ?: 1000f
                            val xRatio = event.point.x / vw
                            Log.d(TAG_READER, "EPUB InputListener.onTap xRatio=$xRatio mode=$currentMode")
                            if (currentMode == ReadingMode.PAGINATED) {
                                if (xRatio < 0.20f) {
                                    frag.goBackward(animated = true)
                                    return true
                                }
                                if (xRatio > 0.80f) {
                                    frag.goForward(animated = true)
                                    return true
                                }
                            }
                            currentOnTapSurface()
                            return true
                        }
                    }
                    frag.addInputListener(inputListener)
                    frag.addDecorationListener("shared_notes", object : DecorableNavigator.Listener {
                        override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                            val id = event.decoration.id.removePrefix("shared_")
                            val item = currentSharedItems.firstOrNull { it.id == id } ?: return false
                            currentOnTapSharedItem(item)
                            return true
                        }
                    })
                }
                frag.view?.post {
                    applyEpubWebViewTouchGuard(
                        root = frag.view,
                        scrollModeOnly = currentMode == ReadingMode.SCROLL,
                        onTouchState = { touching -> isTouching = touching }
                    )
                }
            }
            onDispose { }
        }

        LaunchedEffect(navigatorFragment) {
            val frag = navigatorFragment ?: return@LaunchedEffect
            frag.currentLocator.collect { loc ->
                onLocatorChanged(loc)
                frag.view?.post {
                    applyEpubWebViewTouchGuard(
                        root = frag.view,
                        scrollModeOnly = currentMode == ReadingMode.SCROLL,
                        onTouchState = { touching -> isTouching = touching }
                    )
                }
            }
        }

        // Non-spamming selection check paused while touching/scrolling
        LaunchedEffect(navigatorFragment) {
            val frag = navigatorFragment ?: return@LaunchedEffect
            while (true) {
                delay(900)
                if (isTouching) continue
                val sel = runCatching { frag.currentSelection() }.getOrNull()
                val quote = sel?.locator?.text?.highlight?.trim().orEmpty()
                if (quote.length >= 2 && quote != lastEmittedSelection) {
                    lastEmittedSelection = quote
                    val loc = sel!!.locator
                    val anchor = DocumentAnchor(
                        docType = DocumentType.EPUB,
                        epubLocatorJson = loc.toJSON().toString(),
                        epubHref = loc.href.toString(),
                        epubProgression = loc.locations.totalProgression,
                        quotedText = quote,
                        prefixContext = loc.text.before.orEmpty(),
                        suffixContext = loc.text.after.orEmpty(),
                        progression = loc.locations.totalProgression ?: 0.0
                    )
                    onSelectionAnchor(anchor)
                } else if (quote.isEmpty()) {
                    lastEmittedSelection = ""
                }
            }
        }
    }
}

@Composable
private fun VoiceRecorderDialog(
    container: AppContainer,
    docId: String,
    canShareToGroup: Boolean,
    onDismiss: () -> Unit,
    onSave: (file: File, durationMs: Long, sizeBytes: Long, caption: String, confirmShare: Boolean) -> Unit
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    var isRecording by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var recorded by remember { mutableStateOf<com.papyrus.app.audio.RecordedVoiceResult?>(null) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var caption by remember { mutableStateOf("") }
    var wantShare by remember { mutableStateOf(false) }
    var confirmShareStep by remember { mutableStateOf(false) }

    val targetFile = remember(docId) {
        container.companionManager.localVoiceFileFor(docId, "voice_${UUID.randomUUID()}.m4a")
    }

    LaunchedEffect(isRecording, isPaused) {
        while (isRecording) {
            elapsedMs = container.voiceNoteManager.currentElapsedMs()
            delay(250)
        }
    }

    AlertDialog(
        onDismissRequest = {
            container.voiceNoteManager.release()
            onDismiss()
        },
        title = { Text("Voice Note (max 2 min / 500 KB)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!hasPermission) {
                    Text("Microphone permission is needed to record a voice note.")
                    Button(onClick = { permLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                        Text("Grant Microphone Permission")
                    }
                } else {
                    Text("Elapsed: ${elapsedMs / 1000}s / 120s", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isRecording && recorded == null) {
                            Button(onClick = {
                                container.voiceNoteManager.startRecording(targetFile)
                                isRecording = true
                                isPaused = false
                            }) {
                                Icon(Icons.Default.Mic, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Record")
                            }
                        } else if (isRecording) {
                            OutlinedButton(onClick = {
                                if (isPaused) {
                                    container.voiceNoteManager.resumeRecording()
                                    isPaused = false
                                } else {
                                    container.voiceNoteManager.pauseRecording()
                                    isPaused = true
                                }
                            }) {
                                Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = null)
                                Text(if (isPaused) "Resume" else "Pause")
                            }
                            Button(onClick = {
                                recorded = container.voiceNoteManager.stopRecording()
                                isRecording = false
                                isPaused = false
                            }) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Text("Stop")
                            }
                        } else if (recorded != null) {
                            OutlinedButton(onClick = {
                                container.voiceNoteManager.playFile(recorded!!.file)
                            }) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Text("Preview (${recorded!!.sizeBytes / 1024} KB)")
                            }
                            TextButton(onClick = {
                                container.voiceNoteManager.stopPlayback()
                                recorded?.file?.delete()
                                recorded = null
                                elapsedMs = 0L
                            }) { Text("Re-record") }
                        }
                    }

                    OutlinedTextField(value = caption, onValueChange = { caption = it }, label = { Text("Optional caption") })
                    if (canShareToGroup) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Share this voice note with group?", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                            Switch(checked = wantShare, onCheckedChange = { wantShare = it })
                        }
                    }
                    if (confirmShareStep) {
                        Text(
                            "Confirm: Voice notes are uploaded privately to the group's Drive folder so members can play them.",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = {
            val rec = recorded
            Button(
                enabled = rec != null,
                onClick = {
                    if (rec == null) return@Button
                    if (wantShare && !confirmShareStep) {
                        confirmShareStep = true
                    } else {
                        onSave(rec.file, rec.durationMs, rec.sizeBytes, caption.trim(), wantShare)
                    }
                }
            ) {
                Text(if (wantShare && !confirmShareStep) "Review & Share" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = {
                container.voiceNoteManager.release()
                targetFile.delete()
                onDismiss()
            }) { Text("Delete & Close", maxLines = 1, softWrap = false) }
        }
    )
}

private fun applyEpubWebViewTouchGuard(
    root: View?,
    scrollModeOnly: Boolean,
    onTouchState: (Boolean) -> Unit
) {
    if (root == null) return
    if (root is WebView) {
        root.setOnTouchListener { v, ev ->
            val touching = ev.actionMasked == MotionEvent.ACTION_DOWN || ev.actionMasked == MotionEvent.ACTION_MOVE
            onTouchState(touching)
            if (scrollModeOnly) {
                v.parent?.requestDisallowInterceptTouchEvent(true)
            }
            false
        }
        return
    }
    if (root is ViewGroup) {
        for (i in 0 until root.childCount) {
            applyEpubWebViewTouchGuard(root.getChildAt(i), scrollModeOnly, onTouchState)
        }
    }
}
