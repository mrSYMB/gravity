package ai.opencode.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GravityStudioTests {

    @Test
    fun `chatBubbleStyle resolves known ids and falls back to classic`() {
        assertEquals(ChatBubbleStyle.Classic, ChatBubbleStyle.fromId("classic"))
        assertEquals(ChatBubbleStyle.OledHairline, ChatBubbleStyle.fromId("oled-hairline"))
        assertEquals(ChatBubbleStyle.TerminalMono, ChatBubbleStyle.fromId("terminal-mono"))
        assertEquals(ChatBubbleStyle.Classic, ChatBubbleStyle.fromId("unknown-style"))
    }

    @Test
    fun `connectionHeroMode resolves known ids and falls back to wave`() {
        assertEquals(ConnectionHeroMode.Wave, ConnectionHeroMode.fromId("wave"))
        assertEquals(ConnectionHeroMode.Compact, ConnectionHeroMode.fromId("compact"))
        assertEquals(ConnectionHeroMode.Hidden, ConnectionHeroMode.fromId("hidden"))
        assertEquals(ConnectionHeroMode.Wave, ConnectionHeroMode.fromId("unknown-mode"))
    }

    @Test
    fun `all gravity vibes keep Gravity default theme and unique ids`() {
        val ids = GravityVibes.all.map { it.id }
        assertEquals(ids.size, ids.distinct().size)
        assertTrue(GravityVibes.all.all { it.theme == AppTheme.OpenCode })
    }
}
