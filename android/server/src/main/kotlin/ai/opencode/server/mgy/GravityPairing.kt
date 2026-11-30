package ai.opencode.server.mgy

import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.OpenCodePairingLink
import ai.opencode.server.OpenCodeServer
import ai.opencode.core.dependencies.UuidClient
import ai.opencode.core.dependencies.dependency
import ai.opencode.core.sharing.SharedKey
import ai.opencode.core.sharing.shared

/** Redeem only at invitation origins; never follow server-supplied relays or redirects. */
internal object GravityPairing {
    private val deviceKeys = SharedKey.keychain<Map<String, String>>("gravity-pairing-device-keys", emptyMap())

    /** A private per-computer identity lets re-pairing rotate, rather than accumulate, credentials. */
    internal fun deviceKey(origin: String): String {
        val keys = shared(deviceKeys)
        keys.update { saved ->
            if (saved.containsKey(origin)) saved else saved + (origin to dependency(UuidClient).next().toString())
        }
        return keys.value.getValue(origin)
    }

    suspend fun redeem(link: OpenCodePairingLink): OpenCodeServer {
        var failure: OpenCodeClientError? = null
        for (origin in link.redeemOrigins) {
            try {
                val server = OpenCodeServer(url = origin, username = "gravity", password = "", name = link.name)
                val token = MgyApi(server).redeemPairing(link.code, deviceKey(origin))
                return server.copy(password = token, alternateURLs = link.redeemOrigins.filter { it != origin })
            } catch (error: OpenCodeClientError) {
                if (error.statusCode == 401) throw OpenCodeClientError(
                    "This Gravity invitation has expired or was already used. Create a new QR code on the computer.", statusCode = 401,
                )
                failure = error
            }
        }
        throw failure ?: OpenCodeClientError("Couldn’t reach Gravity. Check Tailscale on both devices.")
    }
}
