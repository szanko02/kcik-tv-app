package dev.xacnio.kciktv.shared.util

import android.content.Context

object WhatsNewParser {
    private const val ASSET_FILE_NAME = "whats_new.md"

    private val DEBUG_SUFFIX_REGEX = Regex("(?i)-debug$")
    private val GIT_HASH_SUFFIX_REGEX = Regex("(?i)-[0-9a-f]{7,40}$")
    private val SECTION_HEADER_REGEX = Regex("^##\\s+\\[([^\\]]+)\\](?:\\([^)]*\\))?(?:\\s*[-–—]\\s*.*)?\\s*$")

    private val HEADING_REGEX = Regex("^#{1,6}\\s*(.+)$", RegexOption.MULTILINE)
    private val BULLET_REGEX = Regex("^([ \\t]*)[-*+]\\s+", RegexOption.MULTILINE)
    private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)\\]\\((https?://[^\\s)]+)\\)")
    private val BOLD_ASTERISK_REGEX = Regex("\\*\\*(.+?)\\*\\*")
    private val BOLD_UNDERSCORE_REGEX = Regex("__(.+?)__")
    private val ITALIC_ASTERISK_REGEX = Regex("(?<!\\*)\\*([^*\\n]+?)\\*(?!\\*)")
    private val INLINE_CODE_REGEX = Regex("`([^`]+)`")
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
                    currentVersion = parsedVersion.takeIf { it.isNotEmpty() }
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
}
