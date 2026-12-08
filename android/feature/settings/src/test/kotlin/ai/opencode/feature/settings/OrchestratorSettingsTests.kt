package ai.opencode.feature.settings

import ai.opencode.server.gravity.GravityOrchestratorModel
import org.junit.Assert.assertEquals
import org.junit.Test

class OrchestratorSettingsTests {

    @Test
    fun `groupOrchestratorModels groups by family and sorts reasoning tiers`() {
        val raw = listOf(
            GravityOrchestratorModel(id = "gemini-4-neon-xhigh", name = "Gemini 4 Neon (Extra High)"),
            GravityOrchestratorModel(id = "gemini-4-neon-low", name = "Gemini 4 Neon (Low)"),
            GravityOrchestratorModel(id = "gemini-4-neon-high", name = "Gemini 4 Neon (High)"),
            GravityOrchestratorModel(id = "gemini-4-neon-medium", name = "Gemini 4 Neon (Medium)"),
            GravityOrchestratorModel(id = "gemini-4-hydrogen-high", name = "Gemini 4 Hydrogen (High)"),
            GravityOrchestratorModel(id = "gemini-4-hydrogen-medium", name = "Gemini 4 Hydrogen (Medium)"),
        )

        val families = groupOrchestratorModels(raw)
        assertEquals(2, families.size)
        assertEquals("Gemini 4 Neon", families[0].baseName)
        assertEquals(listOf("low", "medium", "high", "xhigh"), families[0].variants.map { it.effort })
        assertEquals(listOf("Low", "Medium", "High", "XHigh"), families[0].variants.map { it.label })

        assertEquals("Gemini 4 Hydrogen", families[1].baseName)
        assertEquals(listOf("Medium", "High"), families[1].variants.map { it.label })
    }
}
