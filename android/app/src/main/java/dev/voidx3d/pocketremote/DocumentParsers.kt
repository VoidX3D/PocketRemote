package dev.voidx3d.pocketremote

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

internal data class DocSection(val title: String?, val lines: List<String>)

internal sealed interface ParsedDocument {
    data class Html(val html: String, val markdown: Boolean = false) : ParsedDocument
    data class Paged(val kind: PagedKind, val sections: List<DocSection>) : ParsedDocument
    data class Raster(val bitmap: Bitmap) : ParsedDocument
    data class Pdf(val pages: Int) : ParsedDocument
    data class Unsupported(val detail: String? = null) : ParsedDocument
}

internal enum class PagedKind { SLIDES, DOCUMENT }

/** Lightweight, dependency-free readers for common documents using Android APIs and ZIP/XML. */
internal object DocumentParsers {
    private const val MAX_TEXT_BYTES = 4 * 1024 * 1024
    private const val MAX_ARCHIVE_BYTES = 32 * 1024 * 1024

    private val textExtensions = setOf(
        "txt", "text", "log", "csv", "tsv", "json", "xml", "yaml", "yml", "toml", "ini",
        "cfg", "conf", "properties", "sh", "bash", "zsh", "fish", "bat", "ps1", "sql",
        "kt", "kts", "java", "py", "rb", "go", "rs", "c", "h", "cpp", "hpp", "cs", "js",
        "jsx", "ts", "tsx", "css", "scss", "html", "htm", "vue", "svelte", "php", "swift",
        "gradle", "dockerfile", "makefile", "gitignore", "env",
    )

    private fun extensionOf(name: String, uri: Uri): String {
        val raw = name.substringBeforeLast('?').substringAfterLast('/')
        val fromName = raw.substringAfterLast('.', "")
        if (fromName.isNotBlank() && fromName.length <= 12) return fromName.lowercase(Locale.US)
        val fallback = uri.lastPathSegment?.substringAfterLast('.', "") ?: ""
        return fallback.lowercase(Locale.US)
    }

    private fun readAll(input: InputStream, limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > limit) throw IllegalArgumentException("File is too large to preview")
            output.write(buffer, 0, read)
        }
        return output.toByteArray()
    }

    private fun String.unescapeXml(): String = this
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")
        .replace("&#39;", "'")

    private fun String.stripTags(): String =
        Regex("<[^>]+>", RegexOption.DOT_MATCHES_ALL).replace(this, " ").unescapeXml()

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun cleanLines(paragraphs: List<String>): List<String> =
        paragraphs.map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }

    fun parse(context: Context, uri: Uri, name: String, mime: String?): ParsedDocument {
        val ext = extensionOf(name, uri)
        val normalizedMime = (mime ?: context.contentResolver.getType(uri) ?: "").lowercase(Locale.US)
        return try {
            when {
                ext == "pdf" || normalizedMime == "application/pdf" -> {
                    // Page count is read by the activity through PdfRenderer.
                    ParsedDocument.Pdf(0)
                }
                normalizedMime.startsWith("image/") && normalizedMime != "image/svg+xml" -> {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { readAll(it, MAX_ARCHIVE_BYTES) }
                        ?: return ParsedDocument.Unsupported("The file could not be opened.")
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bitmap == null) ParsedDocument.Unsupported("This image format could not be decoded.")
                    else ParsedDocument.Raster(bitmap)
                }
                ext == "md" || ext == "markdown" || ext == "mdown" || normalizedMime == "text/markdown" -> {
                    val text = readText(context, uri)
                    ParsedDocument.Html(markdownToHtml(text), markdown = true)
                }
                ext == "html" || ext == "htm" || normalizedMime == "text/html" -> {
                    val text = readText(context, uri)
                    ParsedDocument.Html(htmlDocument(displayName(name), text))
                }
                ext == "docx" || normalizedMime == "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> {
                    parseDocx(context, uri)
                }
                ext == "pptx" || normalizedMime == "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> {
                    parsePptx(context, uri)
                }
                ext == "odp" || normalizedMime == "application/vnd.oasis.opendocument.presentation" -> {
                    parseOdp(context, uri)
                }
                ext == "odt" || normalizedMime == "application/vnd.oasis.opendocument.text" -> {
                    parseOdt(context, uri)
                }
                ext == "xlsx" || normalizedMime == "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> {
                    parseXlsx(context, uri)
                }
                ext == "epub" || normalizedMime == "application/epub+zip" -> {
                    parseEpub(context, uri)
                }
                ext in textExtensions || normalizedMime.startsWith("text/") ||
                    normalizedMime in setOf("application/json", "application/xml", "application/javascript", "application/x-yaml") -> {
                    val text = readText(context, uri)
                    ParsedDocument.Html(htmlDocument(displayName(name), "<pre>${escapeHtml(text)}</pre>"))
                }
                else -> ParsedDocument.Unsupported("This file type is not supported by the built-in viewer yet.")
            }
        } catch (error: Exception) {
            ParsedDocument.Unsupported(error.message ?: "The document could not be read.")
        }
    }

    private fun displayName(name: String): String = name.substringAfterLast('/').ifBlank { name }

    private fun readText(context: Context, uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { readAll(it, MAX_TEXT_BYTES) }
            ?: throw IllegalStateException("The file could not be opened.")
        return bytes.toString(Charsets.UTF_8)
    }

    /** Entry name -> bytes for a ZIP-based document, bounded to avoid decompression bombs. */
    private fun readZip(context: Context, uri: Uri, wanted: (String) -> Boolean): Map<String, ByteArray> {
        val result = linkedMapOf<String, ByteArray>()
        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw.buffered()).use { zip ->
                var total = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (!entry.isDirectory && wanted(entry.name)) {
                        val data = readAll(zip, MAX_ARCHIVE_BYTES - total)
                        total += data.size
                        if (total > MAX_ARCHIVE_BYTES) throw IllegalArgumentException("Document archive is too large")
                        result[entry.name] = data
                    }
                    zip.closeEntry()
                }
            }
        } ?: throw IllegalStateException("The file could not be opened.")
        return result
    }

    private fun parseDocx(context: Context, uri: Uri): ParsedDocument {
        val xml = readZip(context, uri) { it == "word/document.xml" }["word/document.xml"]
            ?.toString(Charsets.UTF_8) ?: return ParsedDocument.Unsupported("The Word document is missing its body.")
        val paragraphRegex = Regex("<w:p[ >].*?</w:p>", RegexOption.DOT_MATCHES_ALL)
        val textRegex = Regex("<w:t[^>]*>(.*?)</w:t>", RegexOption.DOT_MATCHES_ALL)
        val styleRegex = Regex("<w:pStyle[^>]*w:val=\"([^\"]+)\"")
        val sections = mutableListOf<DocSection>()
        var currentTitle: String? = null
        var currentLines = mutableListOf<String>()
        fun flush() {
            if (currentTitle != null || currentLines.isNotEmpty()) {
                sections += DocSection(currentTitle, currentLines.toList())
            }
            currentLines = mutableListOf()
        }
        paragraphRegex.findAll(xml).forEach { paragraph ->
            val block = paragraph.value
            val text = textRegex.findAll(block).map { it.groupValues[1].unescapeXml() }.joinToString("").trim()
            val style = styleRegex.find(block)?.groupValues?.getOrNull(1) ?: ""
            if (text.isEmpty()) return@forEach
            if (style.startsWith("Heading", ignoreCase = true) || style == "Title") {
                flush()
                currentTitle = text
            } else {
                currentLines += text
            }
        }
        flush()
        if (sections.isEmpty()) return ParsedDocument.Unsupported("No readable text was found in this document.")
        return ParsedDocument.Paged(PagedKind.DOCUMENT, sections.ifEmpty { listOf(DocSection(null, listOf("Empty document"))) })
    }

    private fun parsePptx(context: Context, uri: Uri): ParsedDocument {
        val entries = readZip(context, uri) { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
        if (entries.isEmpty()) return ParsedDocument.Unsupported("No slides were found in this presentation.")
        val textRegex = Regex("<a:t[^>]*>(.*?)</a:t>", RegexOption.DOT_MATCHES_ALL)
        val sections = entries.entries
            .sortedBy { Regex("slide(\\d+)\\.xml").find(it.key)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0 }
            .map { (_, bytes) ->
                val xml = bytes.toString(Charsets.UTF_8)
                val lines = cleanLines(textRegex.findAll(xml).map { it.groupValues[1].unescapeXml() }.toList())
                DocSection(lines.firstOrNull(), lines.drop(1))
            }
        return ParsedDocument.Paged(PagedKind.SLIDES, sections)
    }

    private fun parseOdp(context: Context, uri: Uri): ParsedDocument {
        val xml = readZip(context, uri) { it == "content.xml" }["content.xml"]?.toString(Charsets.UTF_8)
            ?: return ParsedDocument.Unsupported("The presentation is missing its content.")
        val pageRegex = Regex("<draw:page[ >].*?</draw:page>", RegexOption.DOT_MATCHES_ALL)
        val paragraphRegex = Regex("<text:(?:p|h)[^>]*>(.*?)</text:(?:p|h)>", RegexOption.DOT_MATCHES_ALL)
        val pages = pageRegex.findAll(xml).map { page ->
            val lines = cleanLines(paragraphRegex.findAll(page.value).map { it.groupValues[1].stripTags() }.toList())
            DocSection(lines.firstOrNull(), lines.drop(1))
        }.toList()
        if (pages.isEmpty()) return parseOdtXml(xml)
        return ParsedDocument.Paged(PagedKind.SLIDES, pages)
    }

    private fun parseOdt(context: Context, uri: Uri): ParsedDocument {
        val xml = readZip(context, uri) { it == "content.xml" }["content.xml"]?.toString(Charsets.UTF_8)
            ?: return ParsedDocument.Unsupported("The document is missing its content.")
        return parseOdtXml(xml)
    }

    private fun parseOdtXml(xml: String): ParsedDocument {
        val paragraphRegex = Regex("<text:(?:p|h)[^>]*>(.*?)</text:(?:p|h)>", RegexOption.DOT_MATCHES_ALL)
        val lines = cleanLines(paragraphRegex.findAll(xml).map { it.groupValues[1].stripTags() }.toList())
        if (lines.isEmpty()) return ParsedDocument.Unsupported("No readable text was found in this document.")
        return ParsedDocument.Paged(PagedKind.DOCUMENT, listOf(DocSection(null, lines)))
    }

    private fun parseXlsx(context: Context, uri: Uri): ParsedDocument {
        val entries = readZip(context, uri) {
            it == "xl/sharedStrings.xml" || it.matches(Regex("xl/worksheets/sheet\\d+\\.xml"))
        }
        val sharedXml = entries["xl/sharedStrings.xml"]?.toString(Charsets.UTF_8) ?: ""
        val shared = Regex("<si>.*?</si>", RegexOption.DOT_MATCHES_ALL).findAll(sharedXml).map { match ->
            Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(match.value)
                .joinToString("") { it.groupValues[1].unescapeXml() }
        }.toList()
        val sheets = entries.filterKeys { it.startsWith("xl/worksheets/sheet") }
            .toSortedMap(compareBy { Regex("sheet(\\d+)").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0 })
        if (sheets.isEmpty()) return ParsedDocument.Unsupported("No worksheets were found in this workbook.")
        val sections = mutableListOf<DocSection>()
        var sheetIndex = 0
        for ((_, bytes) in sheets) {
            val xml = bytes.toString(Charsets.UTF_8)
            val rowRegex = Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
            val cellRegex = Regex("<c([^>]*)>(.*?)</c>", RegexOption.DOT_MATCHES_ALL)
            val rows = rowRegex.findAll(xml).map { row ->
                cellRegex.findAll(row.groupValues[1]).joinToString("\t") { cell ->
                    val attrs = cell.groupValues[1]
                    val content = cell.groupValues[2]
                    val value = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL).find(content)?.groupValues?.getOrNull(1)
                    val inline = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).find(content)?.groupValues?.getOrNull(1)
                    when {
                        attrs.contains("t=\"s\"") -> value?.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                        attrs.contains("t=\"inlineStr\"") -> inline?.unescapeXml() ?: ""
                        else -> value?.unescapeXml() ?: inline?.unescapeXml() ?: ""
                    }
                }
            }.filter { it.isNotBlank() }.toList()
            // Keep sheets readable as pages of up to 30 rows.
            rows.chunked(30).forEachIndexed { chunkIndex, chunk ->
                val title = "Sheet ${sheetIndex + 1}" + if (rows.size > 30) " · ${chunkIndex + 1}" else ""
                sections += DocSection(title, chunk)
            }
            sheetIndex++
        }
        if (sections.isEmpty()) return ParsedDocument.Unsupported("The workbook has no visible rows.")
        return ParsedDocument.Paged(PagedKind.DOCUMENT, sections)
    }

    private fun parseEpub(context: Context, uri: Uri): ParsedDocument {
        val entries = readZip(context, uri) {
            val lower = it.lowercase(Locale.US)
            lower.endsWith(".xhtml") || lower.endsWith(".html") || lower.endsWith(".htm")
        }
        if (entries.isEmpty()) return ParsedDocument.Unsupported("No chapters were found in this book.")
        val sections = entries.entries.sortedBy { it.key }.map { (entryName, bytes) ->
            val html = bytes.toString(Charsets.UTF_8)
            val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(html)?.groupValues?.getOrNull(1)?.stripTags()?.trim()?.takeIf { it.isNotEmpty() }
                ?: entryName.substringAfterLast('/')
            val body = Regex("<body[^>]*>(.*?)</body>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(html)?.groupValues?.getOrNull(1) ?: html
            val cleaned = body
                .replace(Regex("<(script|style)[^>]*>.*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
                .replace(Regex("</(p|div|h[1-6]|li|tr|section|blockquote)>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                .stripTags()
            val lines = cleaned.lines().map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
            DocSection(title, lines)
        }.filter { it.lines.isNotEmpty() }
        if (sections.isEmpty()) return ParsedDocument.Unsupported("No readable chapters were found in this book.")
        return ParsedDocument.Paged(PagedKind.DOCUMENT, sections)
    }

    // ---------- HTML rendering ----------

    private fun htmlDocument(title: String, body: String): String = """
        <!doctype html>
        <html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=4">
        <style>
        :root { color-scheme: dark; }
        body { margin: 0; padding: 18px 16px 40px; background: #101116; color: #F0EFF7;
          font-family: -apple-system, BlinkMacSystemFont, "Roboto", "Noto Sans", sans-serif;
          font-size: 16px; line-height: 1.65; word-wrap: break-word; }
        h1 { font-size: 28px; line-height: 1.2; letter-spacing: -0.7px; margin: 8px 0 14px; color: #E8E2FF; }
        h2 { font-size: 22px; line-height: 1.25; margin: 26px 0 10px; color: #E8E2FF; }
        h3 { font-size: 18px; line-height: 1.35; margin: 20px 0 8px; color: #E8E2FF; }
        p { margin: 0 0 12px; }
        ul, ol { padding-left: 22px; margin: 0 0 14px; }
        li { margin: 4px 0; }
        code { background: #292A33; color: #B6E4D8; padding: 2px 5px; border-radius: 6px; font-size: 0.9em; }
        pre { background: #17181E; border: 1px solid #30313A; border-radius: 14px; padding: 14px;
          overflow-x: auto; white-space: pre; color: #D9E8E4; font-size: 13px; line-height: 1.55; }
        blockquote { border-left: 3px solid #C7C0FF; margin: 12px 0; padding: 2px 0 2px 14px; color: #B8B7C5; }
        a { color: #C7C0FF; }
        table { border-collapse: collapse; width: 100%; margin: 12px 0; font-size: 14px; }
        th, td { border: 1px solid #30313A; padding: 7px 9px; text-align: left; vertical-align: top; }
        th { background: #292A33; }
        hr { border: 0; border-top: 1px solid #30313A; margin: 22px 0; }
        .doc-title { font-size: 13px; letter-spacing: 1.2px; text-transform: uppercase; color: #C7C0FF; margin-bottom: 14px; }
        </style></head><body>
        <div class="doc-title">${escapeHtml(title)}</div>
        $body
        </body></html>
    """.trimIndent()

    private fun inlineMarkdown(text: String): String {
        val escaped = escapeHtml(text)
        var value = escaped
        value = value.replace(Regex("`([^`]+)`")) { "<code>${it.groupValues[1]}</code>" }
        value = value.replace(Regex("\\*\\*([^*]+)\\*\\*")) { "<strong>${it.groupValues[1]}</strong>" }
        value = value.replace(Regex("__([^_]+)__")) { "<strong>${it.groupValues[1]}</strong>" }
        value = value.replace(Regex("\\*([^*]+)\\*")) { "<em>${it.groupValues[1]}</em>" }
        value = value.replace(Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)")) {
            "<a href=\"${it.groupValues[2]}\">${it.groupValues[1]}</a>"
        }
        return value
    }

    fun markdownToHtml(markdown: String): String {
        val out = StringBuilder()
        var inCode = false
        var inUl = false
        var inOl = false
        fun closeLists() {
            if (inUl) { out.append("</ul>\n"); inUl = false }
            if (inOl) { out.append("</ol>\n"); inOl = false }
        }
        markdown.replace("\r\n", "\n").split("\n").forEach { raw ->
            val line = raw.trimEnd()
            if (line.trim().startsWith("```")) {
                closeLists()
                if (inCode) { out.append("</code></pre>\n"); inCode = false }
                else { out.append("<pre><code>"); inCode = true }
                return@forEach
            }
            if (inCode) {
                out.append(escapeHtml(line)).append('\n')
                return@forEach
            }
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                closeLists()
                return@forEach
            }
            val heading = Regex("^(#{1,6})\\s+(.*)$").find(trimmed)
            if (heading != null) {
                closeLists()
                val level = heading.groupValues[1].length.coerceIn(1, 6)
                out.append("<h$level>${inlineMarkdown(heading.groupValues[2])}</h$level>\n")
                return@forEach
            }
            if (trimmed == "---" || trimmed == "***") {
                closeLists(); out.append("<hr>\n"); return@forEach
            }
            val quote = Regex("^>\\s?(.*)$").find(trimmed)
            if (quote != null) {
                closeLists(); out.append("<blockquote>${inlineMarkdown(quote.groupValues[1])}</blockquote>\n"); return@forEach
            }
            val bullet = Regex("^[-*+]\\s+(.*)$").find(trimmed)
            if (bullet != null) {
                if (inOl) { out.append("</ol>\n"); inOl = false }
                if (!inUl) { out.append("<ul>\n"); inUl = true }
                out.append("<li>${inlineMarkdown(bullet.groupValues[1])}</li>\n")
                return@forEach
            }
            val numbered = Regex("^\\d+[.)]\\s+(.*)$").find(trimmed)
            if (numbered != null) {
                if (inUl) { out.append("</ul>\n"); inUl = false }
                if (!inOl) { out.append("<ol>\n"); inOl = true }
                out.append("<li>${inlineMarkdown(numbered.groupValues[1])}</li>\n")
                return@forEach
            }
            closeLists()
            out.append("<p>${inlineMarkdown(trimmed)}</p>\n")
        }
        if (inCode) out.append("</code></pre>\n")
        closeLists()
        return htmlDocument("Markdown", out.toString())
    }
}
