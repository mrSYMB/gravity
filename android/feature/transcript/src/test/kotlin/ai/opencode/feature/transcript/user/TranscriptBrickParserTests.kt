package ai.opencode.feature.transcript.user

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TranscriptBrickParserTests {

    @Test
    fun `plain message without bricks returns null`() {
        assertNull(parseTranscriptBricks("Just a regular user message"))
    }

    @Test
    fun `parses multiple bricks with image indices and trailing summary`() {
        val raw = """
            [Brick 1 — Image #1 (1000112973.jpg)]
            Проверка скриншота

            [Brick 2 — Image #2 (1000112954.jpg)]
            Тестовый блок со скрином

            Расскажи как видишь эти блоки
        """.trimIndent()

        val parsed = parseTranscriptBricks(raw)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(2, parsed.bricks.size)
        assertEquals(1, parsed.bricks[0].number)
        assertEquals(listOf(0), parsed.bricks[0].imageIndices)
        assertEquals("Проверка скриншота", parsed.bricks[0].body)

        assertEquals(2, parsed.bricks[1].number)
        assertEquals(listOf(1), parsed.bricks[1].imageIndices)
        assertEquals("Тестовый блок со скрином", parsed.bricks[1].body)
        assertEquals("Расскажи как видишь эти блоки", parsed.trailingText)
    }

    @Test
    fun `parses image-only brick and file label without trailing text`() {
        val raw = "[Brick 1 — Image #1 (a.jpg), File #2 (notes.txt)]\n\n"
        val parsed = parseTranscriptBricks(raw)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(1, parsed.bricks.size)
        assertEquals(listOf(0), parsed.bricks[0].imageIndices)
        assertEquals(listOf(1), parsed.bricks[0].fileIndices)
        assertEquals(listOf("notes.txt"), parsed.bricks[0].fileLabels)
        assertEquals("", parsed.bricks[0].body)
        assertEquals("", parsed.trailingText)
    }

    @Test
    fun `parses combo brick with multiple images files and dictated text`() {
        val raw = """
            [Brick 1 — Image #1 (s1.png), Image #2 (s2.png), File #3 (theme.json), File #4 (crash.log)]
            Продиктовал голосом описание бага
        """.trimIndent()
        val parsed = parseTranscriptBricks(raw)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(1, parsed.bricks.size)
        assertEquals(listOf(0, 1), parsed.bricks[0].imageIndices)
        assertEquals(listOf(2, 3), parsed.bricks[0].fileIndices)
        assertEquals(listOf("theme.json", "crash.log"), parsed.bricks[0].fileLabels)
        assertEquals("Продиктовал голосом описание бага", parsed.bricks[0].body)
    }

    @Test
    fun `formats brick summary badge across single multi and mixed attachments`() {
        assertEquals("IMG", brickSummaryBadge(1, 0))
        assertEquals("2 IMG", brickSummaryBadge(2, 0))
        assertEquals("FILE", brickSummaryBadge(0, 1))
        assertEquals("IMG + FILE", brickSummaryBadge(1, 1))
        assertEquals("3 IMG · 2 FILE", brickSummaryBadge(3, 2))
        assertEquals("TEXT", brickSummaryBadge(0, 0))
    }

    @Test
    fun `strips gateway attachment footer extracts file size and preserves nested parens`() {
        val raw = """
            [Brick 1 — Image #1 (1000112553.jpg), Image #2 (1000110731.jpg), File #3 (Bloodborne project - The Beast Presence at Dark Souls 3 Nexus - Mods and Community (1).pdf)]
            Проверка блока.

            [Brick 2]
            Тестовый блок без медиа

            📎 附件（已上传到本机，可直接读取）：
            - C:/Users/Vladislav/.gemini/antigravity/brain/196aa4eb/uploaded_media_2_1796766120183.pdf (pdf, 2.3 MB)
        """.trimIndent()
        val parsed = parseTranscriptBricks(raw)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(2, parsed.bricks.size)
        assertEquals(
            listOf("Bloodborne project - The Beast Presence at Dark Souls 3 Nexus - Mods and Community (1).pdf"),
            parsed.bricks[0].fileLabels,
        )
        assertEquals(listOf("2.3 MB"), parsed.bricks[0].fileSizes)
        assertEquals("Тестовый блок без медиа", parsed.bricks[1].body)
        assertEquals("", parsed.trailingText)
    }

    @Test
    fun `preserves user trailing text while stripping gateway attachment footer`() {
        val raw = """
            [Brick 1 — File #1 (report (final).pdf)]
            Описание

            Проверь PDF и оба фото

            📎 附件（已上传到本机，可直接读取）：
            - C:/tmp/report.pdf (pdf, 2.3 MB)
        """.trimIndent()
        val parsed = parseTranscriptBricks(raw)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(1, parsed.bricks.size)
        assertEquals(listOf("report (final).pdf"), parsed.bricks[0].fileLabels)
        assertEquals(listOf("2.3 MB"), parsed.bricks[0].fileSizes)
        assertEquals("Проверь PDF и оба фото", parsed.trailingText)
    }

    @Test
    fun `strips full-width gateway footer for markdown file and extracts 32 KB size`() {
        val raw = """
            [Brick 1 — Image #1 (1000112971.jpg)]
            Test1

            [Brick 2 — File #2 (ROADMAP_The_Beast_Presence_2026-10-31.md)]
            Test

            📎 附件（已上传到本机，可直接读取）：
            - C:/Users/Vladislav/.gemini/antigravity/brain/196aa4eb/uploaded_media_1_1796767387907.md (md, 32 KB)
        """.trimIndent()
        val parsed = parseTranscriptBricks(raw)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(2, parsed.bricks.size)
        assertEquals("Test1", parsed.bricks[0].body)
        assertEquals(listOf("ROADMAP_The_Beast_Presence_2026-10-31.md"), parsed.bricks[1].fileLabels)
        assertEquals(listOf("32 KB"), parsed.bricks[1].fileSizes)
        assertEquals("Test", parsed.bricks[1].body)
        assertEquals("", parsed.trailingText)
    }
}
