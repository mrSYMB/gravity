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
}
