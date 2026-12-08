package com.papyrus.app.engine.markdown

import com.papyrus.app.engine.common.Anchoring
import com.papyrus.app.model.AnnotationItem
import com.papyrus.app.model.DocumentAnchor
import com.papyrus.app.model.DocumentType
import com.papyrus.app.model.ReaderPreferences
import com.papyrus.app.model.SharedGroupItem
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
        val document = parser.parse(markdown)
        val htmlBody = renderer.render(document)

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
                val title = currentHeadingText?.toString()?.trim().orEmpty()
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

        val plain = plainBuilder.toString().trimEnd()
        val words = if (plain.isBlank()) 0 else plain.trim().split(Regex("\\s+")).size
        return ParsedMarkdown(
            rawMarkdown = markdown,
            htmlBody = htmlBody,
            plainText = plain,
            headings = headings,
            wordCount = words
        )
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

        // Inject lightweight highlight spans into rendered HTML for visible quotes
        var body = parsed.htmlBody
        annotations.filter { !it.deleted && !it.isUnplaced }.forEach { ann ->
            val q = ann.anchor.quotedText.trim()
            if (q.length >= 3) {
                val escaped = Regex.escape(escapeHtml(q))
                val colorCss = when (ann.color.name) {
                    "SAGE" -> "rgba(16,185,129,0.32)"
                    "SKY" -> "rgba(59,130,246,0.32)"
                    "ROSE" -> "rgba(244,63,94,0.32)"
                    "LAVENDER" -> "rgba(139,92,246,0.32)"
                    else -> "rgba(245,158,11,0.34)"
                }
                body = body.replaceFirst(
                    Regex(escaped),
                    "<mark data-ann-id=\"${ann.id}\" style=\"background:$colorCss;color:inherit;border-radius:3px;padding:0 2px;\">${Regex.escapeReplacement("$")}0</mark>"
                )
            }
        }

        // Inject orange shared-note dot markers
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

        return """
            <!doctype html>
            <html>
            <head>
            <meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data:;">
            <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no"/>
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
              document.addEventListener('selectionchange', function() {
                var sel = window.getSelection();
                if (sel && sel.toString().trim().length > 0 && window.PapyrusBridge) {
                  window.PapyrusBridge.onSelectionChanged(sel.toString());
                }
              });
              document.addEventListener('click', function(e) {
                if (e.target && e.target.closest && e.target.closest('.papyrus-dot-wrap')) return;
                var sel = window.getSelection();
                if (sel && sel.toString().trim().length > 0) return;
                if (window.PapyrusBridge) window.PapyrusBridge.onSurfaceTap();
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
            .replace("\n", " ")
}
