package dev.xacnio.kciktv.shared.util

import dev.xacnio.kciktv.shared.util.WhatsNewParser.DialogSpanStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsNewParserTest {

    @Test
    fun normalizeVersion_stripsPrefixMetadataDebugAndGitSha() {
        assertEquals("2.6.8", WhatsNewParser.normalizeVersion("v2.6.8"))
        assertEquals("2.6.8", WhatsNewParser.normalizeVersion("V2.6.8+123"))
        assertEquals("2.6.8", WhatsNewParser.normalizeVersion("2.6.8-debug"))
        assertEquals("2.6.8", WhatsNewParser.normalizeVersion("2.6.8-bf6cb61-debug"))
        assertEquals("2.6.8-beta.1", WhatsNewParser.normalizeVersion("v2.6.8-beta.1"))
    }

    @Test
    fun parseSections_extractsVersionBodiesAndIgnoresCodeFences() {
        val md = """
            # Что нового в KCIKTV

            ## [2.6.8] - 2026-12-09
            ### Что нового
            - **Таймер сна:** Описание.
            ```markdown
            ## [9.9.9] - fake inside fence
            ```

            ## [Unreleased]
            Ignored non-version section

            ## [2.6.7] - 2026-12-07
            ### Исправления
            - **PiP:** Починили.
        """.trimIndent()

        val sections = WhatsNewParser.parseSections(md)
        assertEquals(2, sections.size)
        assertTrue(sections["2.6.8"]!!.contains("Таймер сна"))
        assertTrue(sections["2.6.8"]!!.contains("## [9.9.9]"))
        assertFalse(sections.containsKey("9.9.9"))
        assertFalse(sections.containsKey("Unreleased"))
        assertTrue(sections["2.6.7"]!!.contains("Починили"))
    }

    @Test
    fun formatForDialog_stripsMarkdownMarkers() {
        val md = """
            ### Что нового
            - **Таймер сна:** См. [подробнее](https://example.com/guide) и `SleepTimerPolicy`.
            - *Курсив* и __подчёркнутый жирный__.
        """.trimIndent()

        val plain = WhatsNewParser.formatForDialog(md)
        assertFalse(plain.contains("###"))
        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("__"))
        assertFalse(plain.contains("`"))
        assertTrue(plain.contains("Что нового"))
        assertTrue(plain.contains("• Таймер сна: См. подробнее (https://example.com/guide) и SleepTimerPolicy."))
        assertTrue(plain.contains("• Курсив и подчёркнутый жирный."))
    }

    @Test
    fun buildDialogFormattedText_emitsCleanTextAndExactSpanRanges() {
        val md = """
            ### Что нового
            - **Таймер сна:** Можно поставить таймер в **Настройки → Плеер**.
            - *Режим* и `PlayerStats` и [ссылка](https://kick.com).

            ### Улучшения
            - __Театральный режим:__ Без наложений.
        """.trimIndent()

        val formatted = WhatsNewParser.buildDialogFormattedText(md)
        val text = formatted.text

        assertFalse(text.contains("###"))
        assertFalse(text.contains("**"))
        assertFalse(text.contains("__"))
        assertFalse(text.contains("`"))
        assertTrue(text.contains("• Таймер сна:"))
        assertTrue(text.contains("ссылка (https://kick.com)"))

        fun substringsFor(style: DialogSpanStyle): List<String> =
            formatted.spans.filter { it.style == style }.map {
                assertTrue(it.start in 0 until it.end)
                assertTrue(it.end <= text.length)
                text.substring(it.start, it.end)
            }

        assertEquals(listOf("Что нового", "Улучшения"), substringsFor(DialogSpanStyle.HEADING))
        assertEquals(
            listOf("Таймер сна:", "Настройки → Плеер", "Театральный режим:"),
            substringsFor(DialogSpanStyle.BOLD)
        )
        assertEquals(listOf("Режим"), substringsFor(DialogSpanStyle.ITALIC))
        assertEquals(listOf("PlayerStats"), substringsFor(DialogSpanStyle.CODE))
    }
}
