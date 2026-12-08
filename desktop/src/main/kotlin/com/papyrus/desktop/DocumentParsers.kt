package com.papyrus.desktop

import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Heading
import org.commonmark.parser.Parser
import org.w3c.dom.Element
import java.io.File
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

data class EpubChapter(
    val index: Int,
    val title: String,
    val text: String
)

data class ParsedEpub(
    val title: String,
    val chapters: List<EpubChapter>
)

object DesktopEpubParser {
    fun parse(file: File): ParsedEpub {
        ZipFile(file).use { zip ->
            val containerXml = zip.getEntry("META-INF/container.xml")?.let {
                zip.getInputStream(it).bufferedReader().readText()
            } ?: return ParsedEpub(file.nameWithoutExtension, listOf(EpubChapter(0, "Document", "Empty EPUB")))

            val opfPath = Regex("""full-path=["']([^"']+)["']""").find(containerXml)?.groupValues?.getOrNull(1)
                ?: return ParsedEpub(file.nameWithoutExtension, listOf(EpubChapter(0, "Document", "Missing OPF")))

            val opfBase = opfPath.substringBeforeLast('/', "")
            val opfEntry = zip.getEntry(opfPath) ?: return ParsedEpub(file.nameWithoutExtension, emptyList())
            val factory = DocumentBuilderFactory.newInstance().apply {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }
            val opfDoc = factory.newDocumentBuilder().parse(zip.getInputStream(opfEntry))
            val title = opfDoc.getElementsByTagName("dc:title").let { list ->
                if (list.length > 0) list.item(0).textContent.trim() else file.nameWithoutExtension
            }.ifBlank { file.nameWithoutExtension }

            val manifest = mutableMapOf<String, String>()
            val items = opfDoc.getElementsByTagName("item")
            for (i in 0 until items.length) {
                val el = items.item(i) as? Element ?: continue
                val id = el.getAttribute("id")
                val href = el.getAttribute("href")
                if (id.isNotBlank() && href.isNotBlank()) manifest[id] = href
            }

            val spineRefs = mutableListOf<String>()
            val itemrefs = opfDoc.getElementsByTagName("itemref")
            for (i in 0 until itemrefs.length) {
                val el = itemrefs.item(i) as? Element ?: continue
                val idref = el.getAttribute("idref")
                if (idref.isNotBlank()) spineRefs.add(idref)
            }

            val chapters = spineRefs.mapIndexedNotNull { idx, idref ->
                val relHref = manifest[idref] ?: return@mapIndexedNotNull null
                val fullHref = if (opfBase.isBlank()) relHref else "$opfBase/$relHref"
                val entry = zip.getEntry(fullHref) ?: return@mapIndexedNotNull null
                val html = zip.getInputStream(entry).bufferedReader().readText()
                val chapterTitle = Regex("""<title[^>]*>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL)
                    .find(html)?.groupValues?.getOrNull(1)?.trim()
                    ?.ifBlank { "Chapter ${idx + 1}" } ?: "Chapter ${idx + 1}"
                val cleanText = html
                    .replace(Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("""<(p|div|h[1-6]|li|br)[^>]*>""", RegexOption.IGNORE_CASE), "\n")
                    .replace(Regex("""<[^>]+>"""), "")
                    .replace("&nbsp;", " ")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace(Regex("""\n{3,}"""), "\n\n")
                    .trim()
                EpubChapter(idx, chapterTitle, cleanText)
            }

            return ParsedEpub(
                title = title,
                chapters = chapters.ifEmpty { listOf(EpubChapter(0, "Chapter 1", "No readable chapters found.")) }
            )
        }
    }
}

data class MdHeading(val level: Int, val title: String, val lineIndex: Int)

object DesktopMarkdownParser {
    private val parser = Parser.builder()
        .extensions(listOf(TablesExtension.create(), StrikethroughExtension.create()))
        .build()

    fun extractHeadings(markdown: String): List<MdHeading> {
        val doc = parser.parse(markdown)
        val headings = mutableListOf<MdHeading>()
        doc.accept(object : AbstractVisitor() {
            override fun visit(heading: Heading) {
                val title = heading.firstChild?.let {
                    (it as? org.commonmark.node.Text)?.literal
                }?.trim().orEmpty()
                if (title.isNotBlank()) {
                    headings.add(MdHeading(heading.level, title, headings.size))
                }
            }
        })
        return headings
    }
}
