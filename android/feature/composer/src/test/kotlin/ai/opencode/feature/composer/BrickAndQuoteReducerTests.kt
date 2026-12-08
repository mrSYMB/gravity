package ai.opencode.feature.composer

import ai.opencode.core.store.TestStore
import ai.opencode.server.model.OpenCodeOutgoingAttachment
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrickAndQuoteReducerTests {

    private fun fakeImage(id: String, name: String) = OpenCodeOutgoingAttachment(
        id = id,
        data = byteArrayOf(1, 2, 3),
        mime = "image/jpeg",
        name = name,
    )

    @Test
    fun `empty brick keeps attachment when media added without text`() = runTest {
        val store = TestStore(
            ComposerAttachmentsFeature.State(),
            ComposerAttachmentsFeature(),
            this,
        )
        val img = fakeImage("img-1", "screen.jpg")

        store.send(ComposerAttachmentsFeature.Action.BrickCreated("brick-1")) {
            it.copy(pendingQuotes = listOf(ComposerQuote(id = "brick-1", text = "", isBrick = true)))
        }
        store.send(ComposerAttachmentsFeature.Action.QuoteAttachmentAdded("brick-1", img)) {
            it.copy(
                pendingQuotes = listOf(
                    ComposerQuote(id = "brick-1", text = "", isBrick = true, attachments = listOf(img)),
                ),
            )
        }
        assertTrue(store.state.pendingQuotes.single().hasBody)
        assertTrue(store.state.hasContent)
        store.finish()
    }

    @Test
    fun `brick keeps comment when attachments are added or removed and caps at 4`() = runTest {
        val store = TestStore(
            ComposerAttachmentsFeature.State(),
            ComposerAttachmentsFeature(),
            this,
        )
        val a1 = fakeImage("a1", "1.jpg")
        val a2 = fakeImage("a2", "2.jpg")
        val a3 = fakeImage("a3", "3.jpg")
        val a4 = fakeImage("a4", "4.jpg")
        val a5 = fakeImage("a5", "5.jpg")

        store.send(ComposerAttachmentsFeature.Action.BrickCreated("brick-1")) {
            it.copy(pendingQuotes = listOf(ComposerQuote(id = "brick-1", text = "", isBrick = true)))
        }
        store.send(ComposerAttachmentsFeature.Action.QuoteCommented("brick-1", "Describe screenshot")) {
            it.copy(
                pendingQuotes = listOf(
                    ComposerQuote(id = "brick-1", text = "", comment = "Describe screenshot", isBrick = true),
                ),
            )
        }
        store.send(ComposerAttachmentsFeature.Action.QuoteAttachmentAdded("brick-1", a1)) {
            it.copy(
                pendingQuotes = listOf(
                    ComposerQuote(id = "brick-1", text = "", comment = "Describe screenshot", isBrick = true, attachments = listOf(a1)),
                ),
            )
        }
        store.send(ComposerAttachmentsFeature.Action.QuoteAttachmentAdded("brick-1", a2)) {
            it.copy(
                pendingQuotes = listOf(
                    ComposerQuote(id = "brick-1", text = "", comment = "Describe screenshot", isBrick = true, attachments = listOf(a1, a2)),
                ),
            )
        }
        store.send(ComposerAttachmentsFeature.Action.QuoteAttachmentAdded("brick-1", a3)) {
            it.copy(
                pendingQuotes = listOf(
                    ComposerQuote(id = "brick-1", text = "", comment = "Describe screenshot", isBrick = true, attachments = listOf(a1, a2, a3)),
                ),
            )
        }
        store.send(ComposerAttachmentsFeature.Action.QuoteAttachmentAdded("brick-1", a4)) {
            it.copy(
                pendingQuotes = listOf(
                    ComposerQuote(id = "brick-1", text = "", comment = "Describe screenshot", isBrick = true, attachments = listOf(a1, a2, a3, a4)),
                ),
            )
        }
        // 5th attachment is ignored cleanly without dropping text or existing media.
        store.send(ComposerAttachmentsFeature.Action.QuoteAttachmentAdded("brick-1", a5))
        store.send(ComposerAttachmentsFeature.Action.QuoteAttachmentRemoved("brick-1", "a2")) {
            it.copy(
                pendingQuotes = listOf(
                    ComposerQuote(id = "brick-1", text = "", comment = "Describe screenshot", isBrick = true, attachments = listOf(a1, a3, a4)),
                ),
            )
        }
        assertEquals("Describe screenshot", store.state.pendingQuotes.single().comment)
        assertEquals(listOf("a1", "a3", "a4"), store.state.pendingQuotes.single().attachments.map { it.id })
        store.finish()
    }

    @Test
    fun `empty brick without text or media reports hasBody false`() {
        val empty = ComposerQuote(id = "b1", text = "", isBrick = true)
        assertFalse(empty.hasBody)
    }
}
