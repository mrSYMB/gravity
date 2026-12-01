package ai.opencode.server.mgy

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The last compatibility report the gateway gave for each paired server. It is written by the
 * status probes (health and the connection card) and read by Home, so an Antigravity update can
 * surface as "unsupported" instead of a generic connection failure.
 */
object MgyCompatibilityStore {
    private val values = MutableStateFlow<Map<String, MgyCompat>>(emptyMap())

    fun update(server: String, compat: MgyCompat?) {
        val current = values.value
        val next = if (compat == null) current - server else current + (server to compat)
        if (next != current) values.value = next
    }

    fun flow(server: String): Flow<MgyCompat?> =
        values.map { it[server] }.distinctUntilChanged()
}
