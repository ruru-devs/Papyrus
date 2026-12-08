package com.papyrus.app.engine.markdown

import com.papyrus.app.engine.common.Anchoring
import com.papyrus.app.model.AnnotationItem
import com.papyrus.app.model.DocumentAnchor
import com.papyrus.app.model.DocumentType
import com.papyrus.app.model.ReaderPreferences
import com.papyrus.app.model.TextAlignment
import com.papyrus.app.model.ThemePreset
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Code
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.Text
import org.commonmark.parser.Parser
import org.commonmark.renderer.html.HtmlRenderer

data class MarkdownHeading(
    val level: Int,
    val title: String,
    val charOffset: Int
)

data class ParsedMarkdown(
    val rawMarkdown: String,
    val htmlBody: String,
    val plainText: String,
    val headings: List<MarkdownHeading>,
    val wordCount: Int
)

object MarkdownEngine {

    private val extensions = listOf(
        TablesExtension.create(),
        StrikethroughExtension.create()
    )

    private val parser: Parser = Parser.builder()
        .extensions(extensions)
        .build()

    private val renderer: HtmlRenderer = HtmlRenderer.builder()
        .extensions(extensions)
        .escapeHtml(true)
        .build()

    fun parse(markdown: String): ParsedMarkdown {
        val (protectedMarkdown, mathPlaceholders) = protectMathSegments(markdown)
        val document = parser.parse(protectedMarkdown)
        var htmlBody = renderer.render(document)

        val plainBuilder = StringBuilder()
        val headings = mutableListOf<MarkdownHeading>()
        var currentHeadingText: StringBuilder? = null
        var currentHeadingLevel = 0
        var currentHeadingStart = 0

        document.accept(object : AbstractVisitor() {
            override fun visit(heading: Heading) {
                currentHeadingLevel = heading.level
                currentHeadingStart = plainBuilder.length
                currentHeadingText = StringBuilder()
                visitChildren(heading)
                val title = restorePlaceholders(currentHeadingText?.toString().orEmpty(), mathPlaceholders).trim()
                if (title.isNotEmpty()) {
                    headings.add(MarkdownHeading(currentHeadingLevel, title, currentHeadingStart))
                }
                currentHeadingText = null
                plainBuilder.append('\n')
            }

            override fun visit(paragraph: Paragraph) {
                visitChildren(paragraph)
                plainBuilder.append('\n')
            }

            override fun visit(text: Text) {
                plainBuilder.append(text.literal)
                currentHeadingText?.append(text.literal)
            }

            override fun visit(code: Code) {
                plainBuilder.append(code.literal)
                currentHeadingText?.append(code.literal)
            }

            override fun visit(fencedCodeBlock: FencedCodeBlock) {
                plainBuilder.append(fencedCodeBlock.literal).append('\n')
            }

            override fun visit(softLineBreak: SoftLineBreak) {
                plainBuilder.append(' ')
            }

            override fun visit(hardLineBreak: HardLineBreak) {
                plainBuilder.append('\n')
            }
        })

        // Restore protected math delimiters/underscores/backslashes before KaTeX runs
        mathPlaceholders.forEach { (token, rawMath) ->
            htmlBody = htmlBody.replace(token, escapeHtml(rawMath))
        }
        val plain = restorePlaceholders(plainBuilder.toString(), mathPlaceholders).trimEnd()
        val words = if (plain.isBlank()) 0 else plain.trim().split(Regex("\\s+")).size
        return ParsedMarkdown(
            rawMarkdown = markdown,
            htmlBody = htmlBody,
            plainText = plain,
            headings = headings,
            wordCount = words
        )
    }

    private fun restorePlaceholders(text: String, placeholders: List<Pair<String, String>>): String {
        if (placeholders.isEmpty()) return text
        var out = text
        placeholders.forEach { (token, raw) -> out = out.replace(token, raw) }
        return out
    }

    // Preserves TeX math outside code spans/blocks from CommonMark underscore/backslash mangling
    private fun protectMathSegments(markdown: String): Pair<String, List<Pair<String, String>>> {
        val out = StringBuilder(markdown.length)
        val placeholders = mutableListOf<Pair<String, String>>()
        var i = 0
        val n = markdown.length

        fun addMath(raw: String) {
            val token = "PAPYRUSMATH${placeholders.size}END"
            placeholders.add(token to raw)
            out.append(token)
        }

        while (i < n) {
            val atLineStart = i == 0 || markdown[i - 1] == '\n'
            // Fenced code blocks (``` or ~~~)
            if (atLineStart && (markdown.startsWith("```", i) || markdown.startsWith("~~~", i))) {
                val fenceChar = markdown[i]
                var fenceLen = 0
                while (i + fenceLen < n && markdown[i + fenceLen] == fenceChar) fenceLen++
                val fence = fenceChar.toString().repeat(fenceLen)
                val lineEnd = markdown.indexOf('\n', i).let { if (it < 0) n else it + 1 }
                val closeIdx = markdown.indexOf("\n$fence", lineEnd)
                val endIdx = if (closeIdx >= 0) {
                    val afterClose = markdown.indexOf('\n', closeIdx + 1)
                    if (afterClose < 0) n else afterClose + 1
                } else n
                out.append(markdown, i, endIdx)
                i = endIdx
                continue
            }
            // Inline code spans
            if (markdown[i] == '`') {
                var ticks = 0
                while (i + ticks < n && markdown[i + ticks] == '`') ticks++
                val closer = "`".repeat(ticks)
                val closeIdx = markdown.indexOf(closer, i + ticks)
                if (closeIdx >= 0) {
                    var endIdx = closeIdx + ticks
                    while (endIdx < n && markdown[endIdx] == '`') endIdx++
                    if (endIdx - closeIdx == ticks) {
                        out.append(markdown, i, endIdx)
                        i = endIdx
                        continue
                    }
                }
                out.append(markdown, i, i + ticks)
                i += ticks
                continue
            }
            val escaped = i > 0 && markdown[i - 1] == '\\' && (i < 2 || markdown[i - 2] != '\\')
            // Display $$...$$
            if (!escaped && markdown.startsWith("$$", i)) {
                val close = findClosingMarker(markdown, i + 2, "$$")
                if (close > i + 2) {
                    addMath(markdown.substring(i, close + 2))
                    i = close + 2
                    continue
                }
            }
            // Display \[...\]
            if (!escaped && markdown.startsWith("\\[", i)) {
                val close = markdown.indexOf("\\]", i + 2)
                if (close > i + 2) {
                    addMath(markdown.substring(i, close + 2))
                    i = close + 2
                    continue
                }
            }
            // Inline \(...\)
            if (!escaped && markdown.startsWith("\\(", i)) {
                val close = markdown.indexOf("\\)", i + 2)
                if (close > i + 2 && !markdown.substring(i + 2, close).contains("\n\n")) {
                    addMath(markdown.substring(i, close + 2))
                    i = close + 2
                    continue
                }
            }
            // Inline $...$
            if (!escaped && markdown[i] == '$' && (i + 1 >= n || markdown[i + 1] != '$') &&
                i + 1 < n && !markdown[i + 1].isWhitespace()
            ) {
                val close = findInlineDollarClose(markdown, i + 1)
                if (close > i + 1) {
                    addMath(markdown.substring(i, close + 1))
                    i = close + 1
                    continue
                }
            }
            out.append(markdown[i])
            i++
        }
        return out.toString() to placeholders
    }

    private fun findClosingMarker(text: String, start: Int, marker: String): Int {
        var idx = start
        while (idx < text.length) {
            val found = text.indexOf(marker, idx)
            if (found < 0) return -1
            if (found == 0 || text[found - 1] != '\\') return found
            idx = found + 1
        }
        return -1
    }

    private fun findInlineDollarClose(text: String, start: Int): Int {
        var idx = start
        while (idx < text.length) {
            val ch = text[idx]
            if (ch == '`') return -1
            if (ch == '\n' && idx + 1 < text.length && text[idx + 1] == '\n') return -1
            if (ch == '$' && text[idx - 1] != '\\' && !text[idx - 1].isWhitespace()) {
                val followedByDigit = idx + 1 < text.length && text[idx + 1].isDigit()
                if (!followedByDigit) return idx
            }
            idx++
        }
        return -1
    }

    fun createAnchor(parsed: ParsedMarkdown, startOffset: Int, endOffset: Int): DocumentAnchor {
        val safeStart = startOffset.coerceIn(0, parsed.plainText.length)
        val safeEnd = endOffset.coerceIn(safeStart, parsed.plainText.length)
        val quoted = parsed.plainText.substring(safeStart, safeEnd)
        val (prefix, suffix) = Anchoring.extractContext(parsed.plainText, safeStart, safeEnd)
        val heading = parsed.headings.lastOrNull { it.charOffset <= safeStart }?.title ?: ""
        val progression = if (parsed.plainText.isEmpty()) 0.0 else safeStart.toDouble() / parsed.plainText.length

        return DocumentAnchor(
            docType = DocumentType.MD,
            mdHeadingPath = heading,
            mdStartOffset = safeStart,
            mdEndOffset = safeEnd,
            quotedText = quoted,
            prefixContext = prefix,
            suffixContext = suffix,
            progression = progression.coerceIn(0.0, 1.0)
        )
    }

    fun resolveAnchor(parsed: ParsedMarkdown, anchor: DocumentAnchor): IntRange? {
        return Anchoring.resolveTextRange(parsed.plainText, anchor)
    }

    fun buildStyledHtml(
        parsed: ParsedMarkdown,
        prefs: ReaderPreferences,
        annotations: List<AnnotationItem> = emptyList(),
        sharedDots: Map<String, Int> = emptyMap()
    ): String {
        val (bgHex, fgHex, accentHex) = when (prefs.themePreset) {
            ThemePreset.PAPER_WHITE -> Triple("#FBF9F5", "#1E2328", "#C26D27")
            ThemePreset.SEPIA -> Triple("#F4ECD8", "#3D2F20", "#A65B2A")
            ThemePreset.AMOLED -> Triple("#000000", "#E5E7EB", "#F59E0B")
            ThemePreset.CUSTOM -> Triple(
                "#%06X".format(0xFFFFFF and prefs.customBackgroundHex.toInt()),
                "#%06X".format(0xFFFFFF and prefs.customTextHex.toInt()),
                "#C26D27"
            )
        }
        val fontCss = when (prefs.fontFamily) {
            "times" -> "'Times New Roman', Times, serif"
            "garamond" -> "'EB Garamond', 'Garamond', Georgia, serif"
            "sans" -> "-apple-system, BlinkMacSystemFont, 'Roboto', sans-serif"
            "arial" -> "'Arial', 'Helvetica Neue', Helvetica, sans-serif"
            "mono" -> "'Courier New', monospace"
            else -> "'Georgia', 'Noto Serif', serif"
        }
        val alignCss = if (prefs.alignment == TextAlignment.JUSTIFY) "justify" else "left"

        var body = parsed.htmlBody
        val pendingJsHighlights = mutableListOf<Pair<String, String>>()

        annotations.filter { !it.deleted && !it.isUnplaced }.forEach { ann ->
            val q = ann.anchor.quotedText.trim()
            if (q.length >= 3) {
                val colorCss = when (ann.color.name) {
                    "SAGE" -> "rgba(16,185,129,0.32)"
                    "SKY" -> "rgba(59,130,246,0.32)"
                    "ROSE" -> "rgba(244,63,94,0.32)"
                    "LAVENDER" -> "rgba(139,92,246,0.32)"
                    else -> "rgba(245,158,11,0.34)"
                }
                val escaped = Regex.escape(escapeHtml(q))
                val updated = body.replaceFirst(
                    Regex(escaped),
                    "<mark data-ann-id=\"${ann.id}\" style=\"background:$colorCss;color:inherit;border-radius:3px;padding:0 2px;\">${Regex.escapeReplacement("$")}0</mark>"
                )
                if (updated == body) {
                    pendingJsHighlights.add(q to colorCss)
                }
                body = updated
            }
        }

        sharedDots.forEach { (quoteText, userCount) ->
            val q = quoteText.trim()
            if (q.length >= 3) {
                val dotCount = userCount.coerceIn(1, 3)
                val dots = "•".repeat(dotCount)
                val escaped = Regex.escape(escapeHtml(q))
                val marker = "<span class=\"papyrus-dot-wrap\" onclick=\"PapyrusBridge.onDotTap('${escapeJs(q)}')\">" +
                    "<sup class=\"papyrus-dots\">$dots</sup></span>"
                body = body.replaceFirst(Regex(escaped), Regex.escapeReplacement(marker) + "$0")
            }
        }

        val postMathHighlightsJson = pendingJsHighlights.joinToString(",", "[", "]") { (q, col) ->
            "{\"q\":\"${escapeJs(q)}\",\"c\":\"$col\"}"
        }

        return """
            <!doctype html>
            <html>
            <head>
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'self' 'unsafe-inline' file:; script-src 'self' 'unsafe-inline' file:; font-src 'self' file: data:; img-src data:;">
            <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no"/>
            <link rel="stylesheet" href="file:///android_asset/katex/katex.min.css">
            <script src="file:///android_asset/katex/katex.min.js"></script>
            <script src="file:///android_asset/katex/auto-render.min.js"></script>
            <style>
              html, body {
                background: $bgHex;
                color: $fgHex;
                font-family: $fontCss;
                font-size: ${prefs.fontSizeSp}px;
                line-height: ${prefs.lineHeightMultiplier};
                margin: 0;
                padding: 16px ${prefs.marginHorizontalDp}px 96px ${prefs.marginHorizontalDp}px;
                text-align: $alignCss;
                word-wrap: break-word;
                touch-action: pan-y;
              }
              p, li, blockquote { margin-bottom: ${prefs.paragraphSpacingDp}px; }
              h1, h2, h3, h4 { line-height: 1.25; margin-top: 1.3em; margin-bottom: 0.5em; }
              blockquote {
                border-left: 3px solid $accentHex;
                padding-left: 12px;
                opacity: 0.88;
                margin-left: 0;
              }
              pre, code {
                font-family: monospace;
                background: rgba(128,128,128,0.14);
                border-radius: 4px;
              }
              pre { padding: 10px; overflow-x: auto; }
              code { padding: 1px 4px; }
              table { border-collapse: collapse; width: 100%; margin: 12px 0; }
              th, td { border: 1px solid rgba(128,128,128,0.3); padding: 6px 8px; }
              .katex-display { overflow-x: auto; overflow-y: hidden; padding: 6px 0; }
              .papyrus-dot-wrap {
                display: inline-block;
                min-width: 48px;
                min-height: 48px;
                vertical-align: top;
                margin-top: -12px;
                margin-right: -32px;
                cursor: pointer;
              }
              .papyrus-dots {
                color: #F97316;
                font-size: 14px;
                letter-spacing: 1px;
                font-weight: bold;
              }
            </style>
            </head>
            <body>
            $body
            <script>
              (function() {
                function applyPostMathHighlights() {
                  var items = $postMathHighlightsJson;
                  if (!items || !items.length) return;
                  var walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT, null, false);
                  var nodes = [];
                  var n;
                  while ((n = walker.nextNode())) nodes.push(n);
                  items.forEach(function(it) {
                    for (var i = 0; i < nodes.length; i++) {
                      var node = nodes[i];
                      if (!node.parentNode || node.parentNode.tagName === 'MARK') continue;
                      var idx = node.nodeValue.indexOf(it.q);
                      if (idx >= 0) {
                        var range = document.createRange();
                        range.setStart(node, idx);
                        range.setEnd(node, idx + it.q.length);
                        var mark = document.createElement('mark');
                        mark.style.background = it.c;
                        mark.style.color = 'inherit';
                        mark.style.borderRadius = '3px';
                        mark.style.padding = '0 2px';
                        try { range.surroundContents(mark); } catch (e) {}
                        break;
                      }
                    }
                  });
                }
                if (typeof renderMathInElement === 'function') {
                  try {
                    renderMathInElement(document.body, {
                      delimiters: [
                        { left: '$$', right: '$$', display: true },
                        { left: '$', right: '$', display: false },
                        { left: '\\(', right: '\\)', display: false },
                        { left: '\\[', right: '\\]', display: true }
                      ],
                      ignoredTags: ['script', 'noscript', 'style', 'textarea', 'pre', 'code'],
                      throwOnError: false
                    });
                  } catch (e) {}
                }
                applyPostMathHighlights();
              })();

              var selTimer = null;
              document.addEventListener('selectionchange', function() {
                if (selTimer) clearTimeout(selTimer);
                selTimer = setTimeout(function() {
                  var sel = window.getSelection();
                  if (sel && !sel.isCollapsed && sel.toString().trim().length > 1 && window.PapyrusBridge) {
                    window.PapyrusBridge.onSelectionChanged(sel.toString());
                  }
                }, 250);
              });

              var touchStartX = 0, touchStartY = 0, touchMoved = false, lastTapTs = 0;
              function fireTapIfValid(target) {
                if (target && target.closest && target.closest('.papyrus-dot-wrap')) return;
                var sel = window.getSelection();
                if (sel && !sel.isCollapsed && sel.toString().trim().length > 0) return;
                var now = Date.now();
                if (now - lastTapTs < 350) return;
                lastTapTs = now;
                if (window.PapyrusBridge) window.PapyrusBridge.onSurfaceTap();
              }
              document.addEventListener('touchstart', function(e) {
                if (e.touches && e.touches.length === 1) {
                  touchStartX = e.touches[0].clientX;
                  touchStartY = e.touches[0].clientY;
                  touchMoved = false;
                } else {
                  touchMoved = true;
                }
              }, { passive: true });
              document.addEventListener('touchmove', function(e) {
                if (e.touches && e.touches.length === 1) {
                  if (Math.abs(e.touches[0].clientX - touchStartX) > 12 || Math.abs(e.touches[0].clientY - touchStartY) > 12) {
                    touchMoved = true;
                  }
                }
              }, { passive: true });
              document.addEventListener('touchend', function(e) {
                if (!touchMoved) fireTapIfValid(e.target);
              }, { passive: true });
              document.addEventListener('click', function(e) {
                fireTapIfValid(e.target);
              });
            </script>
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeHtml(input: String): String =
        input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    private fun escapeJs(input: String): String =
        input.replace("\\", "\\\\")
            .replace("'", "\\'")
            .replace("\"", "\\\"")
            .replace("\n", " ")
}
