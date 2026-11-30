package ai.opencode.server

import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * `DependencyValues.live` caches `OpenCodeClient.Key.liveValue` once per process. If that
 * initialization sees a half-built mgy client, every later lookup returns null and the
 * connection screen dies with an NPE on `homeSnapshot`.
 */
class OpenCodeClientLiveValueTest {
    @Test
    fun liveValueIsResolved() {
        assertNotNull(OpenCodeClient.Key.liveValue)
    }
}
