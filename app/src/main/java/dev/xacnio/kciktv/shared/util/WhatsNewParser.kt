package dev.xacnio.kciktv.shared.util

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan

object WhatsNewParser {
    enum class DialogSpanStyle {
        HEADING,
        BOLD,
        ITALIC,
        CODE
    }

    data class DialogSpanRange(
        val start: Int,
        val end: Int,
        val style: DialogSpanStyle
    )

    data class DialogFormattedText(
        val text: String,
        val spans: List<DialogSpanRange>
    )

    private const val ASSET_FILE_NAME = "whats_new.md"

    private val DEBUG_SUFFIX_REGEX = Regex("(?i)-debug$")
    private val GIT_HASH_SUFFIX_REGEX = Regex("(?i)-[0-9a-f]{7,40}$")
    private val SECTION_HEADER_REGEX = Regex("^##\\s+\\[([^\\]]+)\\](?:\\([^)]*\\))?(?:\\s*[-–—]\\s*.*)?\\s*$")

    private val HEADING_REGEX = Regex("^#{1,6}\\s*(.+)$", RegexOption.MULTILINE)
    private val BULLET_REGEX = Regex("^([ \\t]*)[-*+]\\s+", RegexOption.MULTILINE)
    private val BLOCK_HEADING_LINE_REGEX = Regex("^#{1,6}\\s+(.+)$")
    private val BLOCK_BULLET_LINE_REGEX = Regex("^([ \\t]*)[-*+]\\s+(.+)$")
    private val BLOCK_HR_LINE_REGEX = Regex("^([-*_])\\1{2,}$")
    private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)\\]\\((https?://[^\\s)]+)\\)")
    private val BOLD_ASTERISK_REGEX = Regex("\\*\\*(.+?)\\*\\*")
    private val BOLD_UNDERSCORE_REGEX = Regex("__(.+?)__")
    private val ITALIC_ASTERISK_REGEX = Regex("(?<!\\*)\\*([^*\\n]+?)\\*(?!\\*)")
    private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
    private val INLINE_TOKEN_REGEX = Regex(
        "`([^`]+)`|\\[([^\\]]+)\\]\\((https?://[^\\s)]+)\\)|\\*\\*(.+?)\\*\\*|__(.+?)__|(?<!\\*)\\*([^*\\n]+?)\\*(?!\\*)"
    )
    private val EXCESS_NEWLINES_REGEX = Regex("\n{3,}")

    @Volatile
    private var cachedSections: Map<String, String>? = null

    internal fun clearCacheForTesting() {
        cachedSections = null
    }

    fun normalizeVersion(raw: String): String {
        var normalized = raw.trim()
        if (normalized.startsWith("v", ignoreCase = true)) {
            normalized = normalized.substring(1).trim()
        }
        normalized = normalized.substringBefore('+').trim()
        normalized = normalized.replace(DEBUG_SUFFIX_REGEX, "").trim()
        normalized = normalized.replace(GIT_HASH_SUFFIX_REGEX, "").trim()
        return normalized
    }

    fun parseSections(markdown: String): Map<String, String> {
        if (markdown.isBlank()) return emptyMap()

        val result = LinkedHashMap<String, String>()
        var currentVersion: String? = null
        val bodyLines = ArrayList<String>()
        var inCodeFence = false

        fun flushCurrent() {
            val version = currentVersion ?: return
            val body = bodyLines.joinToString("\n").trim()
            if (version.isNotEmpty() && body.isNotEmpty() && !result.containsKey(version)) {
                result[version] = body
            }
            bodyLines.clear()
        }

        val normalizedMarkdown = markdown.replace("\r\n", "\n").replace("\r", "\n")
        for (line in normalizedMarkdown.split('\n')) {
            val trimmed = line.trim()
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence
                if (currentVersion != null) {
                    bodyLines.add(line)
                }
                continue
            }

            if (!inCodeFence) {
                val headerMatch = SECTION_HEADER_REGEX.matchEntire(trimmed)
                if (headerMatch != null) {
                    flushCurrent()
                    val parsedVersion = normalizeVersion(headerMatch.groupValues[1])
                    currentVersion = parsedVersion.takeIf {
                        it.isNotEmpty() && !it.equals("Unreleased", ignoreCase = true)
                    }
                    continue
                }
                if (trimmed.startsWith("## ") || trimmed == "##") {
                    flushCurrent()
                    currentVersion = null
                    continue
                }
            }

            if (currentVersion != null) {
                bodyLines.add(line)
            }
        }

        flushCurrent()
        return result
    }

    fun loadBundledSections(context: Context): Map<String, String> {
        cachedSections?.let { return it }
        val loaded = runCatching {
            val appContext = context.applicationContext ?: context
            appContext.assets.open(ASSET_FILE_NAME).bufferedReader(Charsets.UTF_8).use { reader ->
                parseSections(reader.readText())
            }
        }.getOrElse { emptyMap() }
        cachedSections = loaded
        return loaded
    }

    fun getBundledNotesForVersion(context: Context, versionOrTag: String): String? {
        val normalized = normalizeVersion(versionOrTag)
        if (normalized.isEmpty()) return null
        val sections = loadBundledSections(context)
        return sections[normalized]?.takeIf { it.isNotBlank() }
            ?: sections.entries.firstOrNull { it.key.equals(normalized, ignoreCase = true) }
                ?.value
                ?.takeIf { it.isNotBlank() }
    }

    fun formatForDialog(markdown: String): String {
        val trimmed = markdown.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (trimmed.isEmpty()) return ""
        return trimmed
            .replace(HEADING_REGEX, "$1")
            .replace(BULLET_REGEX, "$1• ")
            .replace(MARKDOWN_LINK_REGEX, "$1 ($2)")
            .replace(BOLD_ASTERISK_REGEX, "$1")
            .replace(BOLD_UNDERSCORE_REGEX, "$1")
            .replace(ITALIC_ASTERISK_REGEX, "$1")
            .replace(INLINE_CODE_REGEX, "$1")
            .replace(EXCESS_NEWLINES_REGEX, "\n\n")
            .trim()
    }

    /**
     * Pure-Kotlin Markdown-to-dialog-segments converter (unit-testable on the JVM without
     * Android framework Spannable stubs). Strips raw Markdown markers while preserving span
     * offsets for section headings, bold text, italics, and inline/block code.
     */
    fun buildDialogFormattedText(markdown: String): DialogFormattedText {
        val normalized = markdown.replace("\r\n", "\n").replace("\r", "\n").trim()
        if (normalized.isEmpty()) return DialogFormattedText("", emptyList())

        val sb = StringBuilder()
        val spans = ArrayList<DialogSpanRange>()
        var inCodeFence = false
        var pendingBlankLine = false
        var lastWasHeading = false

        fun ensureNewlineSeparation(doubleBreak: Boolean) {
            if (sb.isEmpty()) {
                pendingBlankLine = false
                return
            }
            if (doubleBreak && !lastWasHeading) {
                sb.append("\n\n")
            } else {
                sb.append('\n')
            }
            pendingBlankLine = false
        }

        for (rawLine in normalized.split('\n')) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("```")) {
                inCodeFence = !inCodeFence
                pendingBlankLine = sb.isNotEmpty()
                continue
            }

            if (inCodeFence) {
                ensureNewlineSeparation(pendingBlankLine)
                val start = sb.length
                sb.append(rawLine)
                val end = sb.length
                if (end > start) {
                    spans.add(DialogSpanRange(start, end, DialogSpanStyle.CODE))
                }
                lastWasHeading = false
                continue
            }

            if (trimmed.isEmpty() || BLOCK_HR_LINE_REGEX.matches(trimmed)) {
                if (sb.isNotEmpty() && !lastWasHeading) {
                    pendingBlankLine = true
                }
                continue
            }

            val headingMatch = BLOCK_HEADING_LINE_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                ensureNewlineSeparation(doubleBreak = sb.isNotEmpty())
                val start = sb.length
                appendInlineMarkdown(headingMatch.groupValues[1].trim(), sb, spans)
                val end = sb.length
                if (end > start) {
                    spans.add(DialogSpanRange(start, end, DialogSpanStyle.HEADING))
                }
                lastWasHeading = true
                continue
            }

            ensureNewlineSeparation(pendingBlankLine)
            lastWasHeading = false

            val bulletMatch = BLOCK_BULLET_LINE_REGEX.matchEntire(rawLine)
            if (bulletMatch != null) {
                sb.append(bulletMatch.groupValues[1]).append("• ")
                appendInlineMarkdown(bulletMatch.groupValues[2], sb, spans)
            } else if (trimmed.startsWith(">")) {
                appendInlineMarkdown(trimmed.removePrefix(">").trimStart(), sb, spans)
            } else {
                appendInlineMarkdown(rawLine, sb, spans)
            }
        }

        val finalText = sb.toString().trim()
        if (finalText.isEmpty()) return DialogFormattedText("", emptyList())
        val clippedSpans = spans.mapNotNull { range ->
            val s = range.start.coerceIn(0, finalText.length)
            val e = range.end.coerceIn(0, finalText.length)
            if (e > s) DialogSpanRange(s, e, range.style) else null
        }
        return DialogFormattedText(finalText, clippedSpans)
    }

    private fun appendInlineMarkdown(
        input: String,
        sb: StringBuilder,
        spans: MutableList<DialogSpanRange>
    ) {
        var cursor = 0
        for (match in INLINE_TOKEN_REGEX.findAll(input)) {
            if (match.range.first > cursor) {
                sb.append(input, cursor, match.range.first)
            }
            val codeText = match.groups[1]?.value
            val linkLabel = match.groups[2]?.value
            val linkUrl = match.groups[3]?.value
            val boldAst = match.groups[4]?.value
            val boldUnd = match.groups[5]?.value
            val italicAst = match.groups[6]?.value

            when {
                codeText != null -> {
                    val start = sb.length
                    sb.append(codeText)
                    val end = sb.length
                    if (end > start) spans.add(DialogSpanRange(start, end, DialogSpanStyle.CODE))
                }
                linkLabel != null && linkUrl != null -> {
                    appendInlineMarkdown(linkLabel, sb, spans)
                    sb.append(" (").append(linkUrl).append(')')
                }
                boldAst != null -> {
                    val start = sb.length
                    appendInlineMarkdown(boldAst, sb, spans)
                    val end = sb.length
                    if (end > start) spans.add(DialogSpanRange(start, end, DialogSpanStyle.BOLD))
                }
                boldUnd != null -> {
                    val start = sb.length
                    appendInlineMarkdown(boldUnd, sb, spans)
                    val end = sb.length
                    if (end > start) spans.add(DialogSpanRange(start, end, DialogSpanStyle.BOLD))
                }
                italicAst != null -> {
                    val start = sb.length
                    appendInlineMarkdown(italicAst, sb, spans)
                    val end = sb.length
                    if (end > start) spans.add(DialogSpanRange(start, end, DialogSpanStyle.ITALIC))
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < input.length) {
            sb.append(input, cursor, input.length)
        }
    }

    fun formatForDialogSpanned(
        markdown: String,
        headingColor: Int,
        boldColor: Int
    ): CharSequence {
        val formatted = buildDialogFormattedText(markdown)
        if (formatted.text.isEmpty()) return ""
        val ssb = SpannableStringBuilder(formatted.text)
        for (span in formatted.spans) {
            when (span.style) {
                DialogSpanStyle.HEADING -> {
                    ssb.setSpan(StyleSpan(Typeface.BOLD), span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    ssb.setSpan(ForegroundColorSpan(headingColor), span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    ssb.setSpan(RelativeSizeSpan(1.07f), span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                DialogSpanStyle.BOLD -> {
                    ssb.setSpan(StyleSpan(Typeface.BOLD), span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    ssb.setSpan(ForegroundColorSpan(boldColor), span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                DialogSpanStyle.ITALIC -> {
                    ssb.setSpan(StyleSpan(Typeface.ITALIC), span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                DialogSpanStyle.CODE -> {
                    ssb.setSpan(TypefaceSpan("monospace"), span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    ssb.setSpan(ForegroundColorSpan(boldColor), span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
        }
        return ssb
    }
}
