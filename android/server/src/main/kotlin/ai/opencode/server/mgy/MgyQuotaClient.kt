package ai.opencode.server.mgy

import ai.opencode.server.OpenCodeServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The last quota report per paired server. The header shows it and refreshes it on a foreground
 * home; a 60-second guard keeps repeated home tasks from hammering the language server.
 */
object MgyQuotaClient {
    private const val refreshAfterMillis = 60_000L
    private val values = MutableStateFlow<Map<String, MgyQuota>>(emptyMap())
    private val lastRefresh = HashMap<String, Long>()
    private val refreshLock = Mutex()

    fun flow(server: String): Flow<MgyQuota?> =
        values.map { it[server] }.distinctUntilChanged()

    suspend fun refresh(server: OpenCodeServer, force: Boolean = false) {
        val key = server.persistenceID
        val now = System.currentTimeMillis()
        synchronized(lastRefresh) {
            if (!force && now - (lastRefresh[key] ?: 0L) < refreshAfterMillis) return
        }
        refreshLock.withLock {
            val checkedAt = System.currentTimeMillis()
            synchronized(lastRefresh) {
                if (!force && checkedAt - (lastRefresh[key] ?: 0L) < refreshAfterMillis) return@withLock
            }
            val quota = runCatching { MgyApi(server).quota() }.getOrNull() ?: return@withLock
            values.value = values.value + (key to quota)
            synchronized(lastRefresh) { lastRefresh[key] = checkedAt }
        }
    }
}
