package ai.opencode.server.mgy

import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.OpenCodePairingLink
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.net.InetAddress
import ai.opencode.core.testing.TestIsolationRule
import org.junit.Rule
import ai.opencode.core.dependencies.UuidClient
import ai.opencode.core.dependencies.withDependenciesSuspending
import ai.opencode.core.sharing.SharedStore

class GravityPairingTest {
    @get:Rule val isolation = TestIsolationRule()
    private fun <T> pairingTest(block: suspend () -> T): T = runBlocking {
        withDependenciesSuspending({
            this[UuidClient] = UuidClient.incrementing()
            this[SharedStore] = SharedStore.testValue
        }) { block() }
    }

    @Test fun pairingIdentityIsStableAndPrivateToEachOrigin() = pairingTest {
        val origin = "http://100.100.10.20:58900"
        val key = GravityPairing.deviceKey(origin)
        assertTrue(key.length >= 16)
        assertEquals(key, GravityPairing.deviceKey(origin))
        assertNotEquals(key, GravityPairing.deviceKey("http://100.100.10.21:58900"))
    }
    @Test fun gravityLinksOpenAndPasteWithoutCredentials() = pairingTest {
        val uri = "gravity://pair?code=abc&url=http%3A%2F%2F100.100.10.20%3A58900&name=My%20Gravity"
        val link = OpenCodePairingLink.decode(uri)!!
        assertEquals("My Gravity", link.name)
        assertEquals(link.origin, OpenCodePairingLink.decodeCopied("Connect: $uri")?.origin)
        assertEquals(link, OpenCodePairingLink.decode(link.deepLinkURL))
        assertTrue(OpenCodePairingLink.shouldHandleOpenURL(uri))
        assertNull(OpenCodePairingLink.decode("$uri&token=secret"))
        assertNull(OpenCodePairingLink.decode(uri.replace("http%3A%2F%2F", "http%3A%2F%2Fuser%3Asecret%40")))
    }

    @Test fun redeemedDeviceTokenIsUsedForSubsequentRequests() = pairingTest {
        val gateway = MockWebServer()
        val token = "tok_" + "a".repeat(64)
        gateway.enqueue(MockResponse().setBody("""{"device_token":"$token"}"""))
        gateway.enqueue(MockResponse().setBody("""{"status":"connected","upstream":{"is_healthy":true}}"""))
        gateway.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val link = OpenCodePairingLink(gateway.url("/").toString().trimEnd('/'), "fixture-invitation", name = "Gravity PC")
            val server = MgyOpenCodeClient.liveValue.redeemPairing(link)
            assertEquals("Gravity PC", server.name)
            assertEquals("gravity", server.username)
            assertEquals(token, server.password)
            MgyOpenCodeClient.health(server)
            val pair = gateway.takeRequest()
            assertNull(pair.getHeader("Authorization"))
            assertEquals("POST", pair.method)
            assertEquals("/api/v1/auth/pair", pair.path)
            val payload = pair.body.readUtf8()
            assertTrue(payload.contains("fixture-invitation"))
            assertTrue(payload.contains("device_key"))
            assertEquals("Bearer $token", gateway.takeRequest().getHeader("Authorization"))
        } finally { gateway.shutdown() }
    }

    @Test fun expiredInvitationsAndRedirectsAreNotRetriedOrLeaked() = pairingTest {
        for (status in listOf(401, 302, 503)) {
            val gateway = MockWebServer()
            gateway.enqueue(MockResponse().setResponseCode(status).setHeader("Location", "http://127.0.0.1:1/leaked"))
            gateway.start(InetAddress.getByName("127.0.0.1"), 0)
            try {
                val link = OpenCodePairingLink(gateway.url("/").toString().trimEnd('/'), "fixture-private-code")
                val error = runCatching { GravityPairing.redeem(link) }.exceptionOrNull() as OpenCodeClientError
                assertEquals(status, error.statusCode)
                assertFalse(error.message.orEmpty().contains(link.code))
                assertEquals(1, gateway.requestCount)
            } finally { gateway.shutdown() }
        }
    }
}
