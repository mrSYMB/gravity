package ai.opencode.feature.transcript.user

import org.junit.Assert.assertEquals
import org.junit.Test

class AntigravityTokensTests {
    @Test fun quoteMentionsAreRemoved() {
        assertEquals("T", AntigravityTokens.clean("@[Quote] T"))
    }

    @Test fun multipleQuoteMentionsAreRemoved() {
        assertEquals("first second", AntigravityTokens.clean("@[Quote] first @[Quote] second"))
    }

    @Test fun plainTextIsUnchanged() {
        assertEquals("explain this", AntigravityTokens.clean("explain this"))
    }
}
