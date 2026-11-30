package ai.opencode.server

import ai.opencode.server.mgy.MgyOpenCodeClient
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * On device the mgy client is built first (the address race probes health), and building it
 * constructs [OpenCodeClient]. If that construction also initializes the companion's eager
 * `liveValue`, it reads `MgyOpenCodeClient.liveValue` while it is still null and caches the
 * null for the rest of the process.
 */
class OpenCodeClientLiveValueOrderTest {
    @Test
    fun mgyBuiltFirstStillLeavesAKeyedClient() {
        assertNotNull(MgyOpenCodeClient.liveValue)
        assertNotNull(OpenCodeClient.Key.liveValue)
    }
}
