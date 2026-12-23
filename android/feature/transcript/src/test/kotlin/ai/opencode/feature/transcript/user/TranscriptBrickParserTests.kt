package ai.opencode.feature.transcript.user

import ai.opencode.server.model.OpenCodeOutgoingAttachment
import ai.opencode.server.model.OpenCodeQuote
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
            [Brick 1 — Image #1 (1000112553.jpg), Image #2 (1000110731.jpg), File #3 (Project Spec - Architecture Notes and Benchmarks (1).pdf)]
            Проверка блока.

            [Brick 2]
            Тестовый блок без медиа

            📎 附件（已上传到本机，可直接读取）：
            - C:/tmp/uploads/uploaded_media_2_1796766120183.pdf (pdf, 2.3 MB)
        """.trimIndent()
        val parsed = parseTranscriptBricks(raw)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(2, parsed.bricks.size)
        assertEquals(
            listOf("Project Spec - Architecture Notes and Benchmarks (1).pdf"),
            parsed.bricks[0].fileLabels,
        )
        assertEquals(listOf("2.3 MB"), parsed.bricks[0].fileSizes)
        assertEquals(listOf("C:/tmp/uploads/uploaded_media_2_1796766120183.pdf"), parsed.bricks[0].filePaths)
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

            [Brick 2 — File #2 (ROADMAP_Sample_Project_2026-10-31.md)]
            Test

            📎 附件（已上传到本机，可直接读取）：
            - C:/tmp/uploads/uploaded_media_1_1796767387907.md (md, 32 KB)
        """.trimIndent()
        val parsed = parseTranscriptBricks(raw)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(2, parsed.bricks.size)
        assertEquals("Test1", parsed.bricks[0].body)
        assertEquals(listOf("ROADMAP_Sample_Project_2026-10-31.md"), parsed.bricks[1].fileLabels)
        assertEquals(listOf("32 KB"), parsed.bricks[1].fileSizes)
        assertEquals(listOf("C:/tmp/uploads/uploaded_media_1_1796767387907.md"), parsed.bricks[1].filePaths)
        assertEquals("Test", parsed.bricks[1].body)
        assertEquals("", parsed.trailingText)
    }

    @Test
    fun `resolves image indices accurately when files precede images`() {
        val rawSingle = """
            [Brick 1 — File #1 (Сравнение шрифтов — Образец.pdf), Image #2 (1000112974.jpg)]
            Текст блока 1
        """.trimIndent()
        val parsedSingle = parseTranscriptBricks(rawSingle)
        assertNotNull(parsedSingle)
        requireNotNull(parsedSingle)
        assertEquals(listOf(0), parsedSingle.resolvedImageIndices(parsedSingle.bricks[0]))
        assertEquals(setOf(0), parsedSingle.claimedImageIndices())

        val rawMulti = """
            [Brick 1 — File #1 (a.pdf), Image #2 (img1.jpg)]
            First

            [Brick 2 — File #3 (b.md), Image #4 (img2.png)]
            Second
        """.trimIndent()
        val parsedMulti = parseTranscriptBricks(rawMulti)
        assertNotNull(parsedMulti)
        requireNotNull(parsedMulti)
        assertEquals(listOf(0), parsedMulti.resolvedImageIndices(parsedMulti.bricks[0]))
        assertEquals(listOf(1), parsedMulti.resolvedImageIndices(parsedMulti.bricks[1]))
        assertEquals(setOf(0, 1), parsedMulti.claimedImageIndices())
    }

    @Test
    fun `parses attached image header inside quote brick and claims image index`() {
        val quotes = listOf(
            OpenCodeQuote(
                text = "3. Подчистить экран «Темы»",
                comment = "[Attached to quote: Image #1 (1000114564.png)]\nУбирай лишнее.",
            ),
        )
        val media = parseQuoteBrickMedia(quotes, rawText = "", messageID = "msg-q1")
        assertEquals(1, media.size)
        assertEquals("Убирай лишнее.", media[0].cleanedComment)
        assertEquals(listOf(0), media[0].imageIndices)
        assertEquals(setOf(0), claimedBrickImageIndices(null, media))
    }

    @Test
    fun `resolves mixed file and image inside quote brick using gateway footer`() {
        val quotes = listOf(
            OpenCodeQuote(
                text = "Quoted block",
                comment = "@[Quote] [Attached to quote: File #1 (log.txt), Image #2 (shot.png)]\nCheck both",
            ),
        )
        val raw = """
            📎 附件（已上传到本机，可直接读取）：
            - C:/tmp/log.txt (txt, 14 KB)
        """.trimIndent()
        val media = parseQuoteBrickMedia(quotes, rawText = raw, messageID = "msg-q2")
        assertEquals(1, media.size)
        assertEquals("Check both", media[0].cleanedComment)
        assertEquals(listOf("log.txt"), media[0].fileLabels)
        assertEquals(listOf("14 KB"), media[0].fileSizes)
        assertEquals(listOf("C:/tmp/log.txt"), media[0].filePaths)
        assertEquals(listOf(0), resolvedAttachmentImageIndices(media[0].imageIndices, media[0].fileIndices.toSet()))
        assertEquals(setOf(0), claimedBrickImageIndices(null, media))
    }

    @Test
    fun `builds pending quote brick images and file labels from attachments`() {
        val quotes = listOf(
            OpenCodeQuote(
                text = "Quoted text",
                comment = "Pending comment",
                attachments = listOf(
                    OpenCodeOutgoingAttachment(data = byteArrayOf(1, 2, 3), mime = "image/png", name = "shot.png"),
                    OpenCodeOutgoingAttachment(data = byteArrayOf(4, 5), mime = "text/plain", name = "notes.txt"),
                ),
            ),
        )
        val media = parseQuoteBrickMedia(quotes, rawText = "", messageID = "pending-1")
        assertEquals(1, media.size)
        assertEquals("Pending comment", media[0].cleanedComment)
        assertEquals(1, media[0].pendingImages.size)
        assertEquals("shot.png", media[0].pendingImages[0].name)
        assertEquals(listOf("notes.txt"), media[0].fileLabels)
    }
}
