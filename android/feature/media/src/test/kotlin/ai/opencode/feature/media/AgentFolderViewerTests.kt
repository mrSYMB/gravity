package ai.opencode.feature.media

import ai.opencode.server.model.AgentFileReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentFolderViewerTests {
    @Test
    fun decodeFolderListingParsesPathAndEntries() {
        val raw = """
            {
              "path": "/workspace/asr/docs/юристу",
              "entries": [
                {"name": "sub", "isDir": true},
                {"name": "offer.md", "isDir": false, "size": 2048}
              ]
            }
        """.trimIndent()
        val folder = AgentFileViewerModel.decodeFolderListing(raw, fallbackPath = "/fallback")
        assertEquals("/workspace/asr/docs/юристу", folder.path)
        assertEquals(2, folder.entries.size)
        assertTrue(folder.entries[0].isDir)
        assertEquals("sub", folder.entries[0].name)
        assertFalse(folder.entries[1].isDir)
        assertEquals("offer.md", folder.entries[1].name)
        assertEquals(2048L, folder.entries[1].size)
    }

    @Test
    fun folderReferenceUsesFolderLabelAndIcon() {
        val ref = AgentFileReference(path = "docs/юристу/")
        assertEquals("Folder", ref.typeLabel)
        assertEquals("folder", ref.symbolName)
    }
}
