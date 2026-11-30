package ai.opencode.server.mgy

import ai.opencode.server.OpenCodeServer
import ai.opencode.server.model.OpenCodeTranscriptItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.*
import ai.opencode.server.OpenCodeServerEvent
import ai.opencode.server.model.OpenCodeDelivery
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in live check against a running Gravity gateway.
 *
 * Run with MGY_LIVE_URL and MGY_LIVE_TOKEN set; skipped otherwise so normal unit tests
 * stay offline. The token is read from the environment and never printed.
 */
class MgyLiveSmokeTest {
    @Test
    fun liveBridgeMapsAntigravitySessions() = runBlocking {
        val url = System.getenv("MGY_LIVE_URL").orEmpty()
        val token = System.getenv("MGY_LIVE_TOKEN").orEmpty()
        assumeTrue("MGY_LIVE_URL and MGY_LIVE_TOKEN are not set", url.isNotBlank() && token.isNotBlank())

        val server = OpenCodeServer(url = url, username = "mgy", password = token)
        val api = MgyApi(server)
        val status = api.status()
        assertEquals("connected", status.status)

        val hello = withTimeoutOrNull(10_000) { api.events().first { it.type == "hello" } }
        assertNotNull("Gravity event stream did not send hello", hello)

        val client = MgyOpenCodeClient.liveValue
        client.health(server)
        val home = client.homeSnapshot(server)
        assertTrue("live client produced no home sessions", home.sessions.isNotEmpty())
        val liveTranscript = client.transcript(server, home.sessions.first().id, 30)
        assertTrue("live client produced no transcript", liveTranscript.isNotEmpty())
        assertTrue("live client produced no models", client.modelCatalog(server, null).models.isNotEmpty())

        val trajectories = api.trajectories().trajectorySummaries
        assertTrue("Gravity returned no trajectories", trajectories.isNotEmpty())

        val projects = MgyMapping.projects(api.projects())
        val searchProject = projects.firstOrNull { it.directory.isNotBlank() }
        assertNotNull("No workspace available for file search", searchProject)
        assertTrue("Native skill catalog is empty", client.skills(server, searchProject!!.directory).isNotEmpty())
        client.serverCapabilities(server)
        val files = client.findFiles(server, searchProject.directory, "", 3)
        assertTrue("Workspace search returned no files", files.isNotEmpty())
        assertTrue("File search exceeds requested limit", files.size <= 3)
        assertTrue("Files must be absolute on Android", files.all { it.absolutePath.startsWith("/") })

        val sessions = MgyMapping.sessions(trajectories, projects)
        assertTrue("mapping produced no sessions", sessions.isNotEmpty())

        val root = sessions.firstOrNull { it.parentID == null } ?: sessions.first()
        val update = api.messages(root.id, limit = 30)
        val items = MgyMapping.transcript(update)
        assertTrue("mapping produced no transcript items", items.isNotEmpty())
        assertTrue("mapping produced no text", items.any { it is OpenCodeTranscriptItem.AssistantMarkdown || it is OpenCodeTranscriptItem.UserText })

        val catalog = MgyMapping.catalog(api.models())
        assertTrue("mapping produced no models", catalog.models.isNotEmpty())

        println(
            "Gravity live OK: projects=${projects.size} sessions=${sessions.size} " +
                "messages=${update.totalMessages} tools=${update.totalTools} items=${items.size} " +
                "toolRows=${items.count { it is OpenCodeTranscriptItem.Tool }} models=${catalog.models.size}",
        )
    }
    @Test
    fun liveConversationLifecycle() = runBlocking {
        assumeTrue(System.getenv("MGY_LIVE_WRITE") == "1")
        val server = OpenCodeServer(System.getenv("MGY_LIVE_URL").orEmpty(), "mgy", System.getenv("MGY_LIVE_TOKEN").orEmpty())
        val client = MgyOpenCodeClient.liveValue
        val session = client.createSession(server, "", java.util.UUID.randomUUID().toString())
        try {
            client.renameSession(server, session.id, "Native integration check")
            assertEquals("Native integration check", client.getSession(server, session.id).serverTitle)
            client.archiveSession(server, session.id)
            assertTrue(client.getSession(server, session.id).isArchived)
            client.unarchiveSession(server, session.id)
            assertTrue(!client.getSession(server, session.id).isArchived)
            client.homeSnapshot(server)
            client.transcript(server, session.id, 30)
            val changed = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeout(90_000) {
                    client.events(server).first { it == OpenCodeServerEvent.MessageInvalidated(session.id) }
                }
            }
            client.sendPrompt(server, session.id, "Reply with the single word OK. Do not use tools.", emptyList(), emptyList(), java.util.UUID.randomUUID().toString(), OpenCodeDelivery.Steer)
            changed.await()
            withTimeout(90_000) {
                while (client.transcript(server, session.id, 30).none { it is OpenCodeTranscriptItem.AssistantMarkdown && it.text.contains("OK", ignoreCase = true) }) delay(1_000)
            }
            client.waitForIdle(server, session.id)
            assertTrue(client.exportSession(server, session.id).isNotEmpty())
            println("Gravity lifecycle OK: create rename archive unarchive send live reply export")
        } finally {
            client.interrupt(server, session.id)
            client.deleteSession(server, session.id)
            assertTrue(session.id !in MgyApi(server).trajectories().trajectorySummaries)
        }
    }

    @Test
    fun liveQueueCancellationAndStop() = runBlocking {
        assumeTrue(System.getenv("MGY_LIVE_WRITE") == "1")
        val server = OpenCodeServer(System.getenv("MGY_LIVE_URL").orEmpty(), "mgy", System.getenv("MGY_LIVE_TOKEN").orEmpty())
        val client = MgyOpenCodeClient.liveValue
        val session = client.createSession(server, "", java.util.UUID.randomUUID().toString())
        try {
            client.sendPrompt(server, session.id, "Write an original fantasy story of at least 3000 words. Begin the story immediately. Do not use tools.", emptyList(), emptyList(), java.util.UUID.randomUUID().toString(), OpenCodeDelivery.Steer)
            // The native gateway reports RUNNING before model generation starts. Messages sent
            // during that admission window can join the initial turn instead of remaining queued.
            val api = MgyApi(server)
            withTimeout(30_000) {
                while (true) {
                    val update = api.messages(session.id, 8)
                    assertTrue(update.errorMessage.orEmpty(), !update.hasError)
                    if (MgyMapping.isRunning(update) && update.messages.any { it.type != "user" }) break
                    delay(200)
                }
            }
            val queuedID = java.util.UUID.randomUUID().toString()
            client.sendPrompt(server, session.id, "Reply only OK. Do not use tools.", emptyList(), emptyList(), queuedID, OpenCodeDelivery.Queue)
            withTimeout(15_000) { while (client.pendingInputs(server, session.id).none { it.id == queuedID }) delay(250) }
            client.cancelPendingInput(server, session.id, queuedID)
            withTimeout(15_000) { while (client.pendingInputs(server, session.id).any { it.id == queuedID }) delay(250) }
            assertTrue("The active response was not cancelled", client.interrupt(server, session.id))
            client.waitForIdle(server, session.id)
            assertTrue(!client.isSessionActive(server, session.id))
            println("Gravity lifecycle OK: queue correlation cancellation stop")
        } finally {
            client.interrupt(server, session.id)
            client.deleteSession(server, session.id)
        }
    }

    @Test
    fun liveAttachmentsHistoryAndFork() = runBlocking {
        assumeTrue(System.getenv("MGY_LIVE_WRITE") == "1")
        val server = OpenCodeServer(System.getenv("MGY_LIVE_URL").orEmpty(), "mgy", System.getenv("MGY_LIVE_TOKEN").orEmpty())
        val client = MgyOpenCodeClient.liveValue
        val session = client.createSession(server, "", java.util.UUID.randomUUID().toString())
        val file = java.io.File.createTempFile("native-attachment-", ".txt")
        var forkID: String? = null
        try {
            file.writeText("Antigravity Native attachment verification.")
            val uploaded = client.uploadFile(server, null, file, "native-check.txt").toList().last() as ai.opencode.server.model.OpenCodeUploadEvent.Finished
            assertEquals(file.readText(), java.io.File(uploaded.path).readText())
            val fileMessageID = java.util.UUID.randomUUID().toString()
            client.sendPrompt(server, session.id, "Reply only OK. Do not use tools.", emptyList(),
                listOf(ai.opencode.server.model.OpenCodeFileReference("native-check.txt", "text/plain", uploaded.path)), fileMessageID, OpenCodeDelivery.Steer)
            withTimeout(15_000) { while (runCatching { client.message(server, session.id, fileMessageID) }.isFailure) delay(250) }
            withTimeout(90_000) { while (client.assistantReply(server, session.id, fileMessageID).isNullOrBlank()) delay(500) }
            client.waitForIdle(server, session.id)
            val pixels = java.awt.image.BufferedImage(32, 32, java.awt.image.BufferedImage.TYPE_INT_RGB)
            val bytes = java.io.ByteArrayOutputStream().use { output ->
                javax.imageio.ImageIO.write(pixels, "png", output)
                output.toByteArray()
            }
            val imageMessageID = java.util.UUID.randomUUID().toString()
            client.sendPrompt(server, session.id, "Reply only OK. Do not use tools.",
                listOf(ai.opencode.server.model.OpenCodeOutgoingAttachment(data = bytes, mime = "image/png")), emptyList(), imageMessageID, OpenCodeDelivery.Steer)
            withTimeout(15_000) { while (runCatching { client.message(server, session.id, imageMessageID) }.isFailure) delay(250) }
            withTimeout(90_000) { while (client.assistantReply(server, session.id, imageMessageID).isNullOrBlank()) delay(500) }
            client.waitForIdle(server, session.id)
            assertTrue(client.transcript(server, session.id, 30).any { it is OpenCodeTranscriptItem.UserImages && it.images.any { image -> image.data.isNotEmpty() } })
            val api = MgyApi(server)
            val latest = api.messages(session.id, 1)
            assertTrue(latest.hasMore)
            val earlier = api.messages(session.id, 1, latest.nextOffset)
            assertTrue(latest.messages.map { it.id }.intersect(earlier.messages.map { it.id }.toSet()).isEmpty())
            val exported = kotlinx.serialization.json.Json.parseToJsonElement(client.exportSession(server, session.id).decodeToString())
            assertTrue(exported.toString().contains("\"messages\""))
            forkID = client.forkSession(server, session.id).id
            assertTrue(forkID != session.id)
            println("Gravity lifecycle OK: file upload image send image refresh history export fork")
        } finally {
            forkID?.let { client.deleteSession(server, it) }
            client.interrupt(server, session.id)
            client.deleteSession(server, session.id)
            file.delete()
        }
    }

}
