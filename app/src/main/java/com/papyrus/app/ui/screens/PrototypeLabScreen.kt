package com.papyrus.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.papyrus.app.engine.markdown.MarkdownEngine
import com.papyrus.app.engine.pdf.PdfEngine
import com.papyrus.app.engine.pdf.PdfPageText
import com.papyrus.app.engine.pdf.PdfWordBox
import com.papyrus.app.model.NormalizedRect
import com.papyrus.app.network.AppsScriptClient
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Phase 0 Prototype Lab: verifies PDF word hit-testing/highlighting, Markdown anchoring,
 * Apps Script round-trip, and ephemeral chat relay between two phones.
 */
@Composable
fun PrototypeLabScreen(
    appsScriptClient: AppsScriptClient,
    initialServerUrl: String,
    authToken: String?,
    onSaveServerUrl: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var serverUrl by remember(initialServerUrl) { mutableStateOf(initialServerUrl) }
    var pingLog by remember { mutableStateOf("Not tested yet.") }

    // Markdown anchoring prototype state
    var mdSample by remember {
        mutableStateOf(
            "# Chapter One\nPapyrus keeps private marginalia offline on your device.\n\n## Section\nShared reading lets friends leave quiet dots."
        )
    }
    var mdAnchorStatus by remember { mutableStateOf("Tap 'Anchor Quote' then edit text above to test fallback.") }
    var savedMdAnchor by remember { mutableStateOf<com.papyrus.app.model.DocumentAnchor?>(null) }

    // PDF normalized rect highlight prototype state
    val sampleWords = remember {
        listOf(
            PdfWordBox("Papyrus", 0, NormalizedRect(0.08f, 0.20f, 0.28f, 0.36f), 0),
            PdfWordBox("draws", 0, NormalizedRect(0.31f, 0.20f, 0.46f, 0.36f), 1),
            PdfWordBox("custom", 0, NormalizedRect(0.49f, 0.20f, 0.67f, 0.36f), 2),
            PdfWordBox("PDF", 0, NormalizedRect(0.70f, 0.20f, 0.81f, 0.36f), 3),
            PdfWordBox("highlights.", 0, NormalizedRect(0.08f, 0.50f, 0.36f, 0.66f), 4)
        )
    }
    var selectedIndices by remember { mutableStateOf(setOf<Int>()) }
    var pdfHighlightRects by remember { mutableStateOf<List<NormalizedRect>>(emptyList()) }

    // Chat relay prototype state
    var chatPeer by remember { mutableStateOf("") }
    var chatText by remember { mutableStateOf("") }
    var chatLog by remember { mutableStateOf("Configure server URL & sign in to test 2-phone chat relay.") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Phase 0 Prototype Lab", style = MaterialTheme.typography.headlineSmall)
        Text(
            "androidx.pdf native extensions supported on this device: ${PdfEngine.isAndroidXPdfNativeSupported()} (PdfRenderer + PdfBox fallback active for API 28+)",
            style = MaterialTheme.typography.bodySmall
        )

        // 1. PDF highlight geometry prototype
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. PDF Selection & Highlight Overlay", style = MaterialTheme.typography.titleMedium)
                Text("Tap words in the canvas box to select and merge line rects.", style = MaterialTheme.typography.bodySmall)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .pointerInput(Unit) {
                            detectTapGestures { offset ->
                                val nx = offset.x / size.width.toFloat()
                                val ny = offset.y / size.height.toFloat()
                                val hit = PdfEngine.findWordAt(sampleWords, nx, ny)
                                if (hit != null) {
                                    selectedIndices = if (hit.wordIndex in selectedIndices) {
                                        selectedIndices - hit.wordIndex
                                    } else {
                                        selectedIndices + hit.wordIndex
                                    }
                                    val chosen = sampleWords.filter { it.wordIndex in selectedIndices }
                                    pdfHighlightRects = PdfEngine.mergeLineRects(chosen)
                                }
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(color = Color(0xFFFBF9F5))
                        sampleWords.forEach { w ->
                            drawRect(
                                color = Color(0x22000000),
                                topLeft = Offset(w.rect.left * size.width, w.rect.top * size.height),
                                size = Size((w.rect.right - w.rect.left) * size.width, (w.rect.bottom - w.rect.top) * size.height)
                            )
                        }
                        pdfHighlightRects.forEach { r ->
                            drawRect(
                                color = Color(0x66F59E0B),
                                topLeft = Offset(r.left * size.width, r.top * size.height),
                                size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                            )
                        }
                    }
                }
                Text("Selected words: ${selectedIndices.sorted()} -> ${pdfHighlightRects.size} merged line rect(s)", style = MaterialTheme.typography.bodySmall)
            }
        }

        // 2. Markdown anchoring prototype
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("2. Markdown Anchoring & Fallback", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = mdSample,
                    onValueChange = { mdSample = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Markdown source") }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val parsed = MarkdownEngine.parse(mdSample)
                        val target = "leave quiet dots"
                        val idx = parsed.plainText.indexOf(target)
                        if (idx >= 0) {
                            savedMdAnchor = MarkdownEngine.createAnchor(parsed, idx, idx + target.length)
                            mdAnchorStatus = "Anchored '$target' under heading '${savedMdAnchor?.mdHeadingPath}' at $idx"
                        } else {
                            mdAnchorStatus = "Quote '$target' not found in current text."
                        }
                    }) {
                        Text("Anchor Quote")
                    }
                    OutlinedButton(onClick = {
                        val anchor = savedMdAnchor
                        if (anchor == null) {
                            mdAnchorStatus = "Anchor a quote first."
                        } else {
                            val reparsed = MarkdownEngine.parse(mdSample)
                            val range = MarkdownEngine.resolveAnchor(reparsed, anchor)
                            mdAnchorStatus = if (range != null) {
                                "Re-anchored at ${range.first}..${range.last}: '${reparsed.plainText.substring(range)}'"
                            } else {
                                "Unplaced (listed safely without deletion)."
                            }
                        }
                    }) {
                        Text("Verify Re-Anchor")
                    }
                }
                Text(mdAnchorStatus, style = MaterialTheme.typography.bodySmall)
            }
        }

        // 3. Apps Script round-trip
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("3. Apps Script Round-Trip", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Web App URL (https://script.google.com/.../exec)") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        onSaveServerUrl(serverUrl)
                        scope.launch {
                            pingLog = "Pinging..."
                            val res = appsScriptClient.ping(serverUrl)
                            pingLog = if (res.ok) "OK: ${res.data}" else "Error (${res.errorCode}): ${res.message}"
                        }
                    }) {
                        Text("Save & Ping")
                    }
                }
                Text(pingLog, style = MaterialTheme.typography.bodySmall)
            }
        }

        // 4. Chat relay prototype
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("4. Relayed Chat Probe", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = chatPeer,
                    onValueChange = { chatPeer = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Friend username") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = chatText,
                    onValueChange = { chatText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Message") },
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !authToken.isNullOrBlank(), onClick = {
                        scope.launch {
                            val token = authToken ?: return@launch
                            val res = appsScriptClient.chatSend(serverUrl, token, chatPeer.trim(), UUID.randomUUID().toString(), chatText)
                            chatLog = if (res.ok) "Relayed: ${res.data}" else "${res.errorCode}: ${res.message}"
                        }
                    }) {
                        Text("Send")
                    }
                    OutlinedButton(enabled = !authToken.isNullOrBlank(), onClick = {
                        scope.launch {
                            val token = authToken ?: return@launch
                            val res = appsScriptClient.chatPoll(serverUrl, token)
                            chatLog = "Poll: ${res.data ?: res.message}"
                        }
                    }) {
                        Text("Poll")
                    }
                }
                Text(chatLog, style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}
