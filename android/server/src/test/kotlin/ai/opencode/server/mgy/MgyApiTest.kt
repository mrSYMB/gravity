package ai.opencode.server.mgy

import ai.opencode.server.OpenCodeClientError
import ai.opencode.server.OpenCodeServer
import ai.opencode.server.model.OpenCodeQuote
import ai.opencode.server.model.OpenCodeTranscriptItem
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The connection form pastes the gateway token as text: a trailing newline or an accidental
 * `Bearer ` prefix must never leave the connection screen spinning, and must never reach the
 * wire as part of the header.
 */
class MgyApiTest {
    @Test
    fun invalidCredentialsAreNotCopiedIntoTheConnectionError() = runBlocking {
        val fakeSecret = "private-token-marker"
        for (server in listOf(
            OpenCodeServer(url = "http://127.0.0.1:1", username = "mgy", password = "$fakeSecret\ninvalid"),
            OpenCodeServer(url = "invalid-$fakeSecret", username = "mgy", password = "token"),
        )) {
            val failure = runCatching { MgyApi(server).status() }.exceptionOrNull()
            assertTrue(failure is OpenCodeClientError)
            assertEquals("Invalid Gravity address or token. Check the server URL and paste the token again.", failure?.message)
            assertTrue(failure?.message?.contains(fakeSecret) == false)
        }
    }
    @Test
    fun trimsPastedTokenBeforeAuthorizing() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(
            MockResponse().setBody("""{"status":"connected","upstream":{"is_healthy":true}}"""),
        )
        gateway.start()
        try {
            val server = OpenCodeServer(
                url = "  ${gateway.url("/")}  ",
                username = "mgy",
                password = "  Bearer token-from-the-phone\n",
            )
            val status = MgyApi(server).status()
            assertEquals("connected", status.status)
            assertEquals("Bearer token-from-the-phone", gateway.takeRequest().getHeader("Authorization"))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun sendsQuotesAsNativeTextBlocks() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            MgyApi(server).sendMessage(
                cascadeId = "cascade-1",
                text = "",
                quotes = listOf(OpenCodeQuote(text = "the quoted words", comment = "my comment")),
            )
            val body = gateway.takeRequest().body.readUtf8()
            assertTrue(
                body,
                body.contains(
                    """"textBlock":{"content":"the quoted words","label":"Quote"}""",
                ),
            )
            assertTrue(body, body.contains(""""text":"my comment\n\n""""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun sendsBricksAndQuoteMediaInExactOrder() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            val img1 = ai.opencode.server.model.OpenCodeOutgoingAttachment(
                id = "a1",
                data = byteArrayOf(1, 2, 3),
                mime = "image/jpeg",
                name = "screen1.jpg",
            )
            val doc2 = ai.opencode.server.model.OpenCodeOutgoingAttachment(
                id = "a2",
                data = byteArrayOf(4, 5, 6),
                mime = "text/plain",
                name = "notes.txt",
            )
            MgyApi(server).sendMessage(
                cascadeId = "cascade-1",
                text = "Main summary",
                quotes = listOf(
                    OpenCodeQuote(text = "", comment = "First screen issue", isBrick = true, attachments = listOf(img1)),
                    OpenCodeQuote(text = "old line", comment = "Check log", attachments = listOf(doc2)),
                ),
            )
            val body = gateway.takeRequest().body.readUtf8()
            assertTrue(body, body.contains("""[Brick 1 — Image #1 (screen1.jpg)]\nFirst screen issue"""))
            assertTrue(body, body.contains("""[Attached to quote: File #2 (notes.txt)]\nCheck log"""))
            assertTrue(body, body.contains(""""media":[{"inlineData":"AQID","mimeType":"image/jpeg"},{"inlineData":"BAUG","mimeType":"text/plain"}]"""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun sendsImageOnlyBrickAlongsideMainDraftAndTextBrick() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            val imgOnly = ai.opencode.server.model.OpenCodeOutgoingAttachment(
                id = "b-img",
                data = byteArrayOf(7, 8),
                mime = "image/jpeg",
                name = "only.jpg",
            )
            MgyApi(server).sendMessage(
                cascadeId = "cascade-1",
                text = "Final note",
                quotes = listOf(
                    OpenCodeQuote(text = "", comment = null, isBrick = true, attachments = listOf(imgOnly)),
                    OpenCodeQuote(text = "", comment = "Second text only", isBrick = true),
                ),
            )
            val body = gateway.takeRequest().body.readUtf8()
            assertTrue(body, body.contains("""[Brick 1 — Image #1 (only.jpg)]\n\n"""))
            assertTrue(body, body.contains("""[Brick 2]\nSecond text only\n\n"""))
            assertTrue(body, body.contains(""""text":"Final note""""))
            assertTrue(body, body.contains(""""media":[{"inlineData":"Bwg=","mimeType":"image/jpeg"}]"""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun transcriptKeepsNativeQuotes() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "message-1",
                    type = "user",
                    text = "my comment",
                    quotes = listOf(MgyQuote(text = "the quoted words")),
                ),
            ),
        )
        val item = MgyMapping.transcript(update).single() as OpenCodeTranscriptItem.UserText
        assertEquals("", item.text)
        assertEquals(listOf(OpenCodeQuote(text = "the quoted words", comment = "my comment")), item.quotes)
    }

    @Test
    fun sendsTheQueueStrategyWithTheClientMessageId() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            MgyApi(server).sendMessage(
                cascadeId = "cascade-1",
                text = "hello",
                model = "gemini-3.1-pro-high",
                clientMessageId = "message-1",
                deliveryStrategy = 2,
            )
            val request = gateway.takeRequest()
            assertEquals(
                "/api/exa.language_server_pb.LanguageServerService/SendUserCascadeMessage",
                request.path,
            )
            assertEquals("message-1", request.getHeader("X-Client-Message-Id"))
            val body = request.body.readUtf8()
            assertTrue(body, body.contains("\"deliveryStrategy\":2"))
            assertTrue(body, body.contains("\"cascadeId\":\"cascade-1\""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun createsARealCascadeForANewSession() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"cascadeId":"cascade-42","status":"ok"}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            val cascade = MgyApi(server).createCascade(
                workspaceUri = "file:///c:/Games",
                projectId = "project-1",
                model = "gemini-3.1-pro-high",
            )
            assertEquals("cascade-42", cascade)
            val body = gateway.takeRequest().body.readUtf8()
            assertTrue(body, body.contains("\"workspaceUri\":\"file:///c:/Games\""))
            assertTrue(body, body.contains("\"projectId\":\"project-1\""))
            assertTrue(body, body.contains("\"prompt\":\"\""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun anEmptyCreateResponseIsAnError() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"error","error":"antigravity_not_running"}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            val failure = runCatching {
                MgyApi(server).createCascade(workspaceUri = null, projectId = null, model = null)
            }.exceptionOrNull()
            assertTrue("$failure", failure is OpenCodeClientError)
            assertEquals("antigravity_not_running", failure?.message)
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun deletesTheRealCascade() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("{}"))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            MgyApi(server).deleteCascade("cascade-42")
            val request = gateway.takeRequest()
            assertEquals(
                "/api/exa.language_server_pb.LanguageServerService/DeleteCascadeTrajectory",
                request.path,
            )
            assertTrue(request.body.readUtf8().contains("\"cascadeId\":\"cascade-42\""))
        } finally {
            gateway.shutdown()
        }
    }
    @Test
    fun includesAttachmentBytesAndMimeWithoutChangingText() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("{}"))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            MgyApi(server).sendMessage("c", "hello", attachments = listOf(
                ai.opencode.server.model.OpenCodeOutgoingAttachment(data = byteArrayOf(1, 2, 3), mime = "image/png"),
            ))
            val body = kotlinx.serialization.json.Json.parseToJsonElement(gateway.takeRequest().body.readUtf8()).toString()
            assertTrue(body.contains("\"inlineData\":\"AQID\""))
            assertTrue(body.contains("\"mimeType\":\"image/png\""))
            assertTrue(body.contains("\"text\":\"hello\""))
        } finally { gateway.shutdown() }
    }

    @Test
    fun invalidatesTranscriptAfterARevisionUpdatesItsStamp() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("[]"))
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"c":{"stepCount":1},"d":{"stepCount":1}}}"""))
        gateway.enqueue(MockResponse().setBody("""{"cascadeId":"c","messages":[]}"""))
        gateway.enqueue(MockResponse().setBody("""{"cascadeId":"d","messages":[]}"""))
        gateway.enqueue(MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
            override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
                webSocket.send("""{"type":"hello","rev":2}""")
            }
            override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
            }
        }))
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"c":{"stepCount":2},"d":{"stepCount":1}}}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            val client = MgyOpenCodeClient.liveValue
            client.homeSnapshot(server)
            client.transcript(server, "c", 30)
            client.transcript(server, "d", 30) // A background prefetch must not steal c's updates.
            val event = kotlinx.coroutines.withTimeout(5_000) {
                client.events(server).first { it is ai.opencode.server.OpenCodeServerEvent.MessageInvalidated }
            }
            assertEquals(ai.opencode.server.OpenCodeServerEvent.MessageInvalidated("c"), event)
        } finally { gateway.shutdown() }
    }

    @Test
    fun queueOnlyRevisionInvalidatesInputsWhileTheSessionIsIdle() = runBlocking {
        val gateway = MockWebServer()
        val idle = """{"trajectorySummaries":{"c":{"stepCount":1,"status":"CASCADE_RUN_STATUS_IDLE"}}}"""
        gateway.enqueue(MockResponse().setBody("[]"))
        gateway.enqueue(MockResponse().setBody(idle))
        gateway.enqueue(MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
            override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
                webSocket.send("""{"type":"revision","rev":2}""")
            }
            override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
        }))
        gateway.enqueue(MockResponse().setBody(idle))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val client = MgyOpenCodeClient.liveValue
            client.homeSnapshot(server)
            val event = kotlinx.coroutines.withTimeout(5_000) {
                client.events(server).first { it is ai.opencode.server.OpenCodeServerEvent.InputQueueChanged }
            }
            assertEquals(ai.opencode.server.OpenCodeServerEvent.InputQueueChanged("c", null), event)
        } finally { gateway.shutdown() }
    }

    @Test
    fun sendingDoesNotConsumeTheExecutionStartedEvent() = runBlocking {
        val gateway = MockWebServer()
        val idle = """{"trajectorySummaries":{"c":{"stepCount":1,"status":"CASCADE_RUN_STATUS_IDLE"}}}"""
        gateway.enqueue(MockResponse().setBody("[]"))
        gateway.enqueue(MockResponse().setBody(idle))
        gateway.enqueue(MockResponse().setBody(idle))
        gateway.enqueue(MockResponse().setBody("{}"))
        gateway.enqueue(MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
            override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
                webSocket.send("""{"type":"hello","rev":2}""")
            }
            override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
        }))
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"c":{"stepCount":2,"status":"CASCADE_RUN_STATUS_RUNNING"}}}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val client = MgyOpenCodeClient.liveValue
            client.homeSnapshot(server)
            client.sendPrompt(server, "c", "hello", emptyList(), emptyList(), "sent-1", ai.opencode.server.model.OpenCodeDelivery.Steer)
            val event = kotlinx.coroutines.withTimeout(5_000) {
                client.events(server).first { it is ai.opencode.server.OpenCodeServerEvent.ExecutionStarted }
            }
            assertEquals(ai.opencode.server.OpenCodeServerEvent.ExecutionStarted("c"), event)
        } finally { gateway.shutdown() }
    }

    @Test
    fun homeRefreshCannotConsumeAStreamTransition() = runBlocking {
        val gateway = MockWebServer()
        val socket = kotlinx.coroutines.CompletableDeferred<okhttp3.WebSocket>()
        val firstRead = kotlinx.coroutines.CompletableDeferred<Unit>()
        gateway.enqueue(MockResponse().setBody("[]"))
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"c":{"stepCount":1}}}"""))
        gateway.enqueue(MockResponse().setBody("""{"cascadeId":"c","messages":[]}"""))
        gateway.enqueue(MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
            override fun onOpen(webSocket: okhttp3.WebSocket, response: okhttp3.Response) {
                socket.complete(webSocket)
                webSocket.send("""{"type":"hello","rev":2}""")
            }
            override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) { webSocket.close(code, reason) }
        }))
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"c":{"stepCount":2}}}"""))
        gateway.enqueue(MockResponse().setBody("[]"))
        val running = """{"trajectorySummaries":{"c":{"stepCount":3,"status":"CASCADE_RUN_STATUS_RUNNING"}}}"""
        gateway.enqueue(MockResponse().setBody(running))
        gateway.enqueue(MockResponse().setBody(running))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val client = MgyOpenCodeClient.liveValue
            client.homeSnapshot(server)
            client.transcript(server, "c", 30)
            kotlinx.coroutines.withTimeout(5_000) {
                val started = async {
                    client.events(server).onEach {
                        if (it is ai.opencode.server.OpenCodeServerEvent.MessageInvalidated) firstRead.complete(Unit)
                    }.first { it is ai.opencode.server.OpenCodeServerEvent.ExecutionStarted }
                }
                firstRead.await()
                client.homeSnapshot(server)
                kotlinx.coroutines.delay(900)
                socket.await().send("""{"type":"beat","rev":3,"unchanged":true}""")
                assertEquals(ai.opencode.server.OpenCodeServerEvent.ExecutionStarted("c"), started.await())
            }
        } finally { gateway.shutdown() }
    }

    @Test
    fun rejectsReplyToAReplacedInteraction() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"pendingInteraction":{"trajectoryId":"t","stepIndex":4,"type":"permission"}}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            val failure = runCatching { MgyApi(server).replyInteraction("c", "t:3:0:permission", emptyMap()) }.exceptionOrNull()
            assertTrue(failure is OpenCodeClientError)
            assertEquals(1, gateway.requestCount)
        } finally { gateway.shutdown() }
    }

    @Test
    fun mapsAnImageOnlyMessageAfterRefresh() {
        val update = MgyStreamUpdate(messages = listOf(MgyMessage(
            id = "server-id", clientMessageId = "client-id", type = "user", media = listOf("AQID"),
        )))
        val items = MgyMapping.transcript(update)
        val images = items.single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserImages
        assertEquals("client-id-images", images.id)
        assertTrue(images.images.single().data.contentEquals(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun deduplicatesInlineMediaWhenResolvedImagesArePresent() {
        val resolved = ai.opencode.server.model.OpenCodeImageAttachment(
            id = "client-id-image-0",
            data = byteArrayOf(9, 8, 7),
        )
        val update = MgyStreamUpdate(messages = listOf(MgyMessage(
            id = "server-id",
            clientMessageId = "client-id",
            type = "user",
            media = listOf("AQID"),
            resolvedImages = listOf(resolved),
        )))
        val images = MgyMapping.transcript(update).single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserImages
        assertEquals(1, images.images.size)
        assertTrue(images.images.single().data.contentEquals(byteArrayOf(9, 8, 7)))

        val fallbackUpdate = MgyStreamUpdate(messages = listOf(MgyMessage(
            id = "server-id",
            clientMessageId = "client-id",
            type = "user",
            media = listOf("AQID"),
            resolvedImages = listOf(ai.opencode.server.model.OpenCodeImageAttachment("client-id-image-0", isUnavailable = true)),
        )))
        val fallbackImages = MgyMapping.transcript(fallbackUpdate).single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserImages
        assertEquals(1, fallbackImages.images.size)
        assertTrue(fallbackImages.images.single().data.contentEquals(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun sendsTheExactPermissionOptionAndScope() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"pendingInteraction":{"trajectoryId":"t","stepIndex":4,"substepIndex":2,"type":"permission","target":"file.txt","options":[{"id":"allow_once","text":"Allow once","scope":1},{"id":"deny","text":"Deny","isDeny":true}]}}"""))
        gateway.enqueue(MockResponse().setBody("{}"))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            MgyApi(server).replyInteraction("c", "t:4:2:permission", mapOf("0" to ai.opencode.server.model.OpenCodeFormValue.Str("deny")))
            gateway.takeRequest()
            val request = gateway.takeRequest()
            assertEquals("/gateway/cascade/interaction", request.path)
            val body = request.body.readUtf8()
            assertTrue(body.contains("\"allow\":false"))
            assertTrue(body.contains("\"optionId\":\"deny\""))
            assertTrue(body.contains("\"substepIndex\":2"))
            assertTrue(body.contains("\"target\":\"file.txt\""))
        } finally { gateway.shutdown() }
    }

    @Test
    fun sendsSlashCommandsAsStructuredItems() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("{}"))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            MgyApi(server).sendMessage("c", "", commandName = "compact")
            val body = gateway.takeRequest().body.readUtf8()
            assertTrue(body.contains("\"slashCommand\":{\"info\":{\"name\":\"compact\"}}"))
        } finally { gateway.shutdown() }
    }

    @Test
    fun doesNotRetryAnAmbiguousCreateFailure() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setResponseCode(503))
        gateway.enqueue(MockResponse().setBody("""{"cascadeId":"duplicate"}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            assertTrue(runCatching { MgyApi(server).createCascade(null, null, null) }.exceptionOrNull() is OpenCodeClientError)
            assertEquals(1, gateway.requestCount)
        } finally { gateway.shutdown() }
    }

    @Test
    fun createsSessionsInTheSelectedDirectoryWithEscapedUris() = runBlocking {
        val gateway = MockWebServer()
        val cases = listOf(
            "C:\\" to "file:///C:/",
            "C:\\work\\demo#1 50%" to "file:///C:/work/demo%231%2050%25",
            "\\\\host\\share\\folder" to "file://host/share/folder",
        )
        for ((index, _) in cases.withIndex()) {
            gateway.enqueue(MockResponse().setBody("[]"))
            gateway.enqueue(MockResponse().setBody("""{"cascadeId":"created-$index"}"""))
        }
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            for ((index, entry) in cases.withIndex()) {
                val session = MgyOpenCodeClient.liveValue.createSession(server, entry.first, "request-$index")
                assertEquals(entry.first, session.directory)
                gateway.takeRequest()
                val payload = kotlinx.serialization.json.Json.parseToJsonElement(gateway.takeRequest().body.readUtf8()).jsonObject
                assertEquals(entry.second, payload["workspaceUri"]?.jsonPrimitive?.content)
            }
        } finally { gateway.shutdown() }
    }


    @Test
    fun fileUrisPreservePathCharactersAndUncHosts() {
        val cases = mapOf(
            "file:///C:/work/a+b%20%23%2520.txt" to "C:\\work\\a+b #%20.txt",
            "file://host/share/a+b%20c.txt" to "\\\\host\\share\\a+b c.txt",
            "file:////host/share/a.txt" to "\\\\host\\share\\a.txt",
            "FILE:///C:/work/a.txt" to "C:\\work\\a.txt",
            "file:///tmp/a+b%20c.txt" to "/tmp/a+b c.txt",
        )
        for ((uri, expected) in cases) assertEquals(uri, expected, MgyMapping.fileUriToPath(uri))
    }

    @Test
    fun findsWorkspaceFilesBeforeCreatingASession() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"ok":true,"results":[
          {"path":"\\c:\\work\\nested\\a+b.txt","relativePath":"a+b.txt","uri":"file:///c:/work/nested/a+b.txt"},
          {"uri":"file:///c:/work/folder","isDirectory":true},
          {"uri":"file:///c:/work/nested/a+b.txt"},
          {"uri":"file:///c:/work/other.txt"}
        ]}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val results = MgyOpenCodeClient.liveValue.findFiles(server, "C:\\work", "a+", 1)
            assertEquals(1, results.size)
            assertEquals("nested/a+b.txt", results.single().relativePath)
            assertEquals("/c:/work/nested/a+b.txt", results.single().absolutePath)
            val request = gateway.takeRequest()
            assertEquals("/gateway/search/files", request.path)
            val body = kotlinx.serialization.json.Json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals("file:///C:/work", body["workspaceUri"]?.jsonPrimitive?.content)
            assertEquals("a+", body["query"]?.jsonPrimitive?.content)
            assertEquals("1", body["maxResults"]?.jsonPrimitive?.content)
            assertEquals("false", body["includeDirectories"]?.jsonPrimitive?.content)
            assertTrue("A read must not create a session", gateway.requestCount == 1)
        } finally { gateway.shutdown() }
    }

    @Test
    fun promptMentionsAndImageRequestsUseDecodedServerPaths() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{}}"""))
        gateway.enqueue(MockResponse().setBody("{}"))
        gateway.enqueue(MockResponse().setBody("image-bytes"))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val mentions = ai.opencode.server.model.OpenCodeAutocompleteMentions(files = listOf(
                ai.opencode.server.model.OpenCodeFileMention(uri = "file:///C:/work/a+b%20%23.txt", name = "a+b #.txt"),
            ), skills = listOf(ai.opencode.server.model.OpenCodeSkillMention("C:/skills/review/SKILL.md")))
            ai.opencode.server.model.PromptContext.mentions.withValue(mentions) {
                MgyOpenCodeClient.liveValue.sendPrompt(server, "session", "Review @file", emptyList(), emptyList(), "mention-1", ai.opencode.server.model.OpenCodeDelivery.Steer)
            }
            gateway.takeRequest()
            val body = kotlinx.serialization.json.Json.parseToJsonElement(gateway.takeRequest().body.readUtf8()).jsonObject
            val text = body["items"]!!.toString()
            assertTrue(text, text.contains("a+b #.txt"))
            assertTrue(text, text.contains("C:"))
            assertTrue(text, text.contains("Use skill: `C:/skills/review/SKILL.md`"))
            assertTrue(text, !text.contains("%20") && !text.contains("file://"))
            MgyApi(server).imageBytes("file://host/share/a+b%20%23.png")
            assertEquals("\\\\host\\share\\a+b #.png", gateway.takeRequest().requestUrl?.queryParameter("uri"))
        } finally { gateway.shutdown() }
    }


    @Test
    fun loadsSkillsForTheSelectedWorkspaceAndMapsMcpStates() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"skills":[{"path":"C:/skills/review/SKILL.md","name":"review","description":"Review code"}]}"""))
        gateway.enqueue(MockResponse().setBody("""{"isLoading":true,"states":[
          {"spec":{"serverName":"ready"},"status":"MCP_SERVER_STATUS_READY"},
          {"spec":{"serverName":"off","disabled":true},"status":"MCP_SERVER_STATUS_READY"},
          {"spec":{"serverName":"failed"},"status":"MCP_SERVER_STATUS_ERROR","error":"Launch failed"},
          {"spec":{"serverName":"login"},"needsPluginSignIn":true},
          {"spec":{"serverName":"loading"}}
        ]}"""))
        gateway.enqueue(MockResponse().setBody("""{"skills":[]}"""))
        gateway.enqueue(MockResponse().setBody("""{"ok":true}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val client = MgyOpenCodeClient.liveValue
            assertEquals("C:/skills/review/SKILL.md", client.skills(server, "C:\\work").single().id)
            val skillsRequest = gateway.takeRequest()
            assertTrue(skillsRequest.path.orEmpty(), skillsRequest.path!!.endsWith("/GetAllSkills"))
            val skillsBody = kotlinx.serialization.json.Json.parseToJsonElement(skillsRequest.body.readUtf8()).jsonObject
            assertEquals("[\"file:///C:/work\"]", skillsBody["workspaceUris"].toString())
            val states = client.serverCapabilities(server).mcpServers.associate { it.name to it.status }
            assertEquals(ai.opencode.server.model.OpenCodeMCPServer.Status.Connected, states["ready"])
            assertEquals(ai.opencode.server.model.OpenCodeMCPServer.Status.Disabled, states["off"])
            assertEquals(ai.opencode.server.model.OpenCodeMCPServer.Status.Failed("Launch failed"), states["failed"])
            assertTrue((states["login"] as ai.opencode.server.model.OpenCodeMCPServer.Status.Failed).error.contains("Antigravity on the computer"))
            assertEquals(ai.opencode.server.model.OpenCodeMCPServer.Status.Pending, states["loading"])
            assertTrue(gateway.takeRequest().path!!.endsWith("/GetMcpServerStates"))
            gateway.takeRequest()
            client.setMCPConnected(server, "off", true)
            val toggle = gateway.takeRequest()
            assertEquals("/gateway/mcp/toggle", toggle.path)
            val toggleBody = kotlinx.serialization.json.Json.parseToJsonElement(toggle.body.readUtf8()).jsonObject
            assertEquals("off", toggleBody["serverName"]?.jsonPrimitive?.content)
            assertEquals("true", toggleBody["enabled"]?.jsonPrimitive?.content)
        } finally { gateway.shutdown() }
    }

    @Test fun activityGraphUsesRealAncestryAndRecordedOrderWithoutInventingSwarm() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"root":{"summary":"Root","status":"CASCADE_RUN_STATUS_RUNNING"},"child":{"summary":"Child","parentConversationId":"root","status":"CASCADE_RUN_STATUS_ACTION"},"other":{"summary":"Unrelated"}}}"""))
        gateway.enqueue(MockResponse().setBody("""{"messages":[{"id":"duplicate","type":"user","text":"Task"},{"id":"duplicate","type":"assistant","text":"Progress","toolNames":["read_file"]}]}"""))
        gateway.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":"no active swarm"}"""))
        gateway.start()
        try {
            val graph = MgyApi(OpenCodeServer(gateway.url("/").toString(), "unused", "token")).activityGraph("root")
            assertEquals(false, graph.hasSwarm)
            assertEquals("running", graph.nodes.first().status)
            val child = graph.nodes.first { it.id == "child" }
            assertEquals("root", child.parentID)
            assertEquals("waiting", child.status)
            assertTrue(graph.nodes.none { it.id == "other" })
            val events = graph.nodes.filter { it.kind == "event" }
            assertEquals(2, events.size)
            assertTrue(events[0].id != events[1].id)
            assertEquals(events[0].id, events[1].parentID)
            assertEquals("recorded", events[1].status)
            repeat(3) { assertEquals("Bearer token", gateway.takeRequest().getHeader("Authorization")) }
        } finally { gateway.shutdown() }
    }

    @Test fun activityGraphRejectsAuthFailureInsteadOfClaimingNoSwarm() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"root":{"summary":"Root"}}}"""))
        gateway.enqueue(MockResponse().setBody("""{"messages":[]}"""))
        gateway.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))
        gateway.start()
        try {
            val failure = runCatching { MgyApi(OpenCodeServer(gateway.url("/").toString(), "unused", "token")).activityGraph("root") }.exceptionOrNull()
            assertEquals(401, (failure as OpenCodeClientError).statusCode)
        } finally { gateway.shutdown() }
    }

    @Test fun activityGraphCapsMalformedTreesAndPreservesKnownSwarmStates() {
        val summary = MgyTrajectorySummary(summary = "Root")
        val graph = buildActivityGraph("root", mapOf("root" to summary), emptyList(),
            MgySwarmGraph(coordinatorId = "root", members = listOf(MgySwarmGraphMember(name = "Worker", conversationId = "worker", status = "working"))), "now")
        assertEquals(true, graph.hasSwarm)
        assertEquals("root", graph.nodes.last().parentID)
        assertEquals("running", graph.nodes.last().status)
        val many = (1..500).associate { "child$it" to MgyTrajectorySummary(parentConversationId = "root") }
        val bounded = buildActivityGraph("root", many + ("root" to summary), emptyList(), null, "now")
        assertTrue(bounded.nodes.size <= 40)
    }

    @Test fun workerGraphKeepsItsRealCoordinatorAboveIt() {
        val graph = buildActivityGraph("worker", mapOf("worker" to MgyTrajectorySummary(summary = "Worker")), emptyList(),
            MgySwarmGraph("coord", listOf(MgySwarmGraphMember("Coordinator", "coord", status = "working"), MgySwarmGraphMember("Worker", "worker", status = "working"), MgySwarmGraphMember("Sibling", "sibling", status = "waiting"))), "now")
        assertEquals(null, graph.nodes.first { it.id == "coord" }.parentID)
        assertEquals("coord", graph.nodes.first { it.id == "worker" }.parentID)
        assertEquals("coord", graph.nodes.first { it.id == "sibling" }.parentID)
        assertEquals("coord", graph.nodes.first().id)
    }

    @Test fun runningJobsIncludeGrandchildrenOfAnIdleChildAndIgnoreOtherTrees() {
        val jobs = MgyOpenCodeClient.descendantJobs(mapOf(
            "root" to MgyTrajectorySummary(),
            "child" to MgyTrajectorySummary(parentConversationId = "root"),
            "grandchild" to MgyTrajectorySummary(parentConversationId = "child", status = "CASCADE_RUN_STATUS_RUNNING"),
            "other" to MgyTrajectorySummary(parentConversationId = "unrelated", status = "CASCADE_RUN_STATUS_RUNNING"),
        ), "root")
        assertEquals(listOf("gravity:cascade:grandchild"), jobs.map { it.id })
        assertEquals("child", jobs.single().sessionID)
    }

    @Test fun cancelBackgroundJobUsesSubagentTreeStop() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        gateway.start()
        try {
            MgyOpenCodeClient.liveValue.cancelJob(OpenCodeServer(gateway.url("/").toString(), "unused", "token"), "gravity:cascade:child")
            val request = gateway.takeRequest()
            assertEquals("/gateway/subagent/stop", request.path)
            assertTrue(request.body.readUtf8().contains("\"conversationId\":\"child\""))
        } finally { gateway.shutdown() }
    }

    @Test fun backgroundTasksMapToShellsAndTheirOutputStaysOnAbsoluteCursors() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"tasks":[
          {"conversationId":"cascade-1","taskId":"cascade-1/task-7470","stepIndex":7470,
           "toolName":"run_command","commandLine":"python analyze.py","startTime":"2026-12-06T12:00:00Z",
           "logUri":"file:///C:/work/.system_generated/tasks/7470.log"}
        ]}"""))
        gateway.enqueue(MockResponse().setBody("""{"taskId":"cascade-1/task-7470","content":"0123456789","truncated":true,"sizeBytes":100}"""))
        gateway.enqueue(MockResponse().setBody("""{"success":true}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "unused", "token")
            val client = MgyOpenCodeClient.liveValue
            val shell = client.runningShells(server, "C:\\work").single()
            assertEquals("gravity:cascade-1:cascade-1/task-7470", shell.id)
            assertEquals("cascade-1", shell.sessionID)
            assertEquals("python analyze.py", shell.command)
            assertEquals(ai.opencode.server.model.OpenCodeShell.Status.Running, shell.status)
            assertEquals(java.time.Instant.parse("2026-12-06T12:00:00Z"), shell.startedAt)
            assertEquals("/gateway/tasks/background", gateway.takeRequest().path)

            val page = client.shellOutput(server, "C:\\work", shell.id, 95, 64)
            assertEquals("56789", page.output)
            assertEquals(100, page.cursor)
            assertEquals(100, page.size)
            val log = gateway.takeRequest()
            assertEquals("/gateway/tasks/background/log", log.path)
            assertTrue(log.body.readUtf8().contains("\"taskId\":\"cascade-1/task-7470\""))

            val probe = MgyMapping.shellOutputPage(MgyBackgroundTaskLog(content = "0123456789", sizeBytes = 100), Int.MAX_VALUE, 1)
            assertEquals("", probe.output)
            assertEquals(100, probe.cursor)

            client.stopShell(server, "C:\\work", shell.id)
            val stop = gateway.takeRequest()
            assertEquals("/gateway/cascade/task/stop", stop.path)
            val body = kotlinx.serialization.json.Json.parseToJsonElement(stop.body.readUtf8()).jsonObject
            assertEquals("cascade-1", body["cascadeId"]?.jsonPrimitive?.content)
            assertEquals("cascade-1/task-7470", body["taskId"]?.jsonPrimitive?.content)
        } finally { gateway.shutdown() }
    }

    @Test fun cancelledGatewayReadDoesNotWaitForTheSocketTimeout() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"connected"}""").setBodyDelay(5, java.util.concurrent.TimeUnit.SECONDS))
        gateway.start()
        try {
            val pending = async(kotlinx.coroutines.Dispatchers.Default) { MgyApi(OpenCodeServer(gateway.url("/").toString(), "unused", "token")).status() }
            assertTrue(gateway.takeRequest(2, java.util.concurrent.TimeUnit.SECONDS) != null)
            val start = System.nanoTime()
            pending.cancel()
            pending.join()
            assertTrue("Cancellation must release the coroutine immediately", (System.nanoTime() - start) / 1_000_000 < 1000)
        } finally { gateway.shutdown() }
    }

    @Test fun graphRefreshesReuseTheirCredentialScopedConnectionPool() = runBlocking {
        val gateway = MockWebServer()
        repeat(2) {
            gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"root":{"summary":"Root"}}}"""))
            gateway.enqueue(MockResponse().setBody("""{"messages":[]}"""))
            gateway.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        }
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "unused", "token")
            repeat(2) { ai.opencode.server.gravity.GravityActivityClient.liveValue.read(server, "root") }
            val sequence = (0 until 6).map { gateway.takeRequest().sequenceNumber }
            assertEquals((0 until 6).toList(), sequence)
        } finally { gateway.shutdown() }
    }


    @Test fun nativeTerminalAcceptsNestedCreateAndAcknowledgedUnicodeInput() = runBlocking {
        val gateway=MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"terminal":{"terminalId":"terminal-own","title":"Shell"}}"""))
        gateway.enqueue(MockResponse().setBody("""{"ackedOffset":"4"}"""))
        gateway.start(java.net.InetAddress.getByName("127.0.0.1"),0)
        try {
            val server=OpenCodeServer(url=gateway.url("/").toString(),username="",password="fixture-token")
            assertEquals("terminal-own",MgyRemoteClient.createTerminal(server,"cascade-own").id)
            assertEquals(4L,MgyRemoteClient.terminalInput(server,"terminal-own","stream-own",0,"я\r\n"))
            gateway.takeRequest()
            val request=gateway.takeRequest()
            val body=kotlinx.serialization.json.Json.parseToJsonElement(request.body.readUtf8()).jsonObject
            assertEquals("stream-own",body["inputStreamId"]?.jsonPrimitive?.content)
            assertEquals("0",body["inputOffset"]?.jsonPrimitive?.content)
            assertEquals("я\r\n",body["input"]?.jsonPrimitive?.content)
            assertEquals("Bearer fixture-token",request.getHeader("Authorization"))
        } finally {gateway.shutdown()}
    }
    @Test fun nativeGitCommitIsNotRetriedAfterAnUncertainServerFailure() = runBlocking {
        val gateway=MockWebServer()
        gateway.enqueue(MockResponse().setResponseCode(503).setBody("{}"))
        gateway.enqueue(MockResponse().setBody("""{"committed":true}"""))
        gateway.start(java.net.InetAddress.getByName("127.0.0.1"),0)
        try {
            val server=OpenCodeServer(url=gateway.url("/").toString(),username="",password="fixture-token")
            val failed=runCatching {MgyRemoteClient.gitAction(server,"cascade-own",ai.opencode.server.gravity.GravityGitAction.Commit("One commit",listOf("a[1].txt")))}
            assertTrue(failed.isFailure)
            assertEquals(1,gateway.requestCount)
        } finally {gateway.shutdown()}
    }
    @Test fun nativeTerminalDecoderPreservesMultibyteCharactersAcrossFrames() {
        val decoder=TerminalUtf8Decoder()
        val bytes="я🛰".toByteArray()
        val text=bytes.map {decoder.decode(byteArrayOf(it))}.joinToString("")
        assertEquals("я🛰",text)
    }
    @Test fun nativeBrowserTapUsesOneLeaseAndOrderedPointerPair() = runBlocking {
        val gateway=MockWebServer();gateway.enqueue(MockResponse().setBody("{}"));gateway.start(java.net.InetAddress.getByName("127.0.0.1"),0)
        try {
            val server=OpenCodeServer(url=gateway.url("/").toString(),username="",password="fixture-token")
            val view=ai.opencode.server.gravity.GravityBrowserView("view-own",ai.opencode.server.gravity.GravityBrowserTab("tab-own","Fixture","https://example.invalid"))
            MgyRemoteClient.browserControl(server,view,ai.opencode.server.gravity.GravityBrowserLease("owned-lease",100),ai.opencode.server.gravity.GravityBrowserAction.Tap(111,222))
            val body=kotlinx.serialization.json.Json.parseToJsonElement(gateway.takeRequest().body.readUtf8()).jsonObject
            assertEquals("owned-lease",body["controlToken"]?.jsonPrimitive?.content)
            val events=body["inputEvents"] as kotlinx.serialization.json.JsonArray
            assertEquals("POINTER_DOWN",events[0].jsonObject["kind"]?.jsonPrimitive?.content)
            assertEquals("POINTER_UP",events[1].jsonObject["kind"]?.jsonPrimitive?.content)
            assertEquals("111",events[0].jsonObject["xPx"]?.jsonPrimitive?.content)
        } finally {gateway.shutdown()}
    }
    @Test fun nativeBrowserRejectsInvalidImageDimensionsAndActiveSchemes() = runBlocking {
        val gateway=MockWebServer();gateway.enqueue(MockResponse().setBody("""{"imageData":"AA==","widthPx":9000,"heightPx":10}"""));gateway.start(java.net.InetAddress.getByName("127.0.0.1"),0)
        try {
            val server=OpenCodeServer(url=gateway.url("/").toString(),username="",password="fixture-token")
            val view=ai.opencode.server.gravity.GravityBrowserView("view-own",ai.opencode.server.gravity.GravityBrowserTab("tab-own","Fixture",""))
            assertTrue(runCatching {MgyRemoteClient.browserFrame(server,view)}.isFailure)
            assertTrue(runCatching {MgyRemoteClient.browserControl(server,view,ai.opencode.server.gravity.GravityBrowserLease("owned-lease",100),ai.opencode.server.gravity.GravityBrowserAction.Navigate("javascript:alert(1)"))}.isFailure)
            assertEquals(1,gateway.requestCount)
        } finally {gateway.shutdown()}
    }

    @Test fun nativeGitWorkspaceSessionIsNotForcedOutsideItsProject() = runBlocking {
        val gateway=MockWebServer();gateway.enqueue(MockResponse().setBody("""{"cascadeId":"own-check"}"""));gateway.start(java.net.InetAddress.getByName("127.0.0.1"),0)
        try {
            val server=OpenCodeServer(url=gateway.url("/").toString(),username="",password="fixture-token")
            MgyApi(server).createCascade("file:///C:/own-repo",null,null)
            val body=kotlinx.serialization.json.Json.parseToJsonElement(gateway.takeRequest().body.readUtf8()).jsonObject
            assertEquals("file:///C:/own-repo",body["workspaceUri"]?.jsonPrimitive?.content)
            assertTrue("A real workspace must not be mapped to outside-of-project",body["projectId"]==null)
        } finally {gateway.shutdown()}
    }
    @Test
    fun rejectedEventSocketNeverPretendsConnectedAndPreserves401() = runBlocking {
        val gateway=MockWebServer()
        gateway.enqueue(MockResponse().setResponseCode(401).setBody("Unauthorized"))
        gateway.start()
        try {
            val server=OpenCodeServer(gateway.url("/").toString(),"", "test-token")
            val failure=runCatching { kotlinx.coroutines.withTimeout(5000) {MgyOpenCodeClient.liveValue.events(server).first()} }.exceptionOrNull()
            assertTrue("A refused socket must not report Connected",failure is OpenCodeClientError)
            assertEquals(401,(failure as OpenCodeClientError).statusCode)
        } finally {gateway.shutdown()}
    }

    @Test
    fun terminalDecoderKeepsUtf8AcrossOutputFrames() {
        val decoder=TerminalUtf8Decoder()
        val bytes="Привет 🛰".toByteArray(Charsets.UTF_8)
        val actual=bytes.joinToString("") { decoder.decode(byteArrayOf(it)) }
        assertEquals("Привет 🛰",actual)
    }

    @Test fun idleGatewayHeartbeatCountsAsLiveStreamActivity() = runBlocking {
        val gateway=MockWebServer()
        gateway.enqueue(MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
            override fun onOpen(webSocket:okhttp3.WebSocket,response:okhttp3.Response) { webSocket.send("""{"type":"beat","unchanged":true}""") }
            override fun onClosing(webSocket:okhttp3.WebSocket,code:Int,reason:String) { webSocket.close(code,reason) }
        }))
        gateway.start()
        var heard=0;var ended=0
        try {
            val server=OpenCodeServer(gateway.url("/").toString(),"mgy","token")
            ai.opencode.core.dependencies.withDependenciesSuspending({
                this[ai.opencode.server.ServerLinkClient]=ai.opencode.server.ServerLinkClient.testValue.copy(noteStreamActivity={heard++},noteStreamEnded={ended++})
            }) {
                val event=kotlinx.coroutines.withTimeout(5000) { MgyOpenCodeClient.liveValue.events(server).first() }
                assertEquals(ai.opencode.server.OpenCodeServerEvent.Connected,event)
            }
            assertEquals(1,heard)
            assertEquals(1,ended)
        } finally {gateway.shutdown()}
    }

    @Test
    fun groupsModelsByEffortAndResolvesRawIds() {
        val response = MgyModelsResponse(
            models = listOf(
                MgyModel(id = "gemini-4-neon-xhigh", name = "Gemini 4 Neon (XHigh)", supportsImages = true, maxTokens = 1_000_000),
                MgyModel(id = "gemini-4-neon-high", name = "Gemini 4 Neon (High)", supportsImages = true, maxTokens = 1_000_000),
                MgyModel(id = "gemini-4-neon-medium", name = "Gemini 4 Neon (Medium)", supportsImages = false, maxTokens = 500_000),
                MgyModel(id = "orch-neon-medium", name = "Orchestrator (Neon) (Medium)", maxTokens = 200_000),
                MgyModel(id = "orch-neon-high", name = "Orchestrator (Neon) (High)", maxTokens = 200_000),
                MgyModel(id = "claude-opus-thinking", name = "Claude Opus 4.6 (Thinking)"),
                MgyModel(id = "single-low", name = "Solo Model (Low)"),
            ),
            defaults = mapOf("gemini" to "gemini-4-neon-high"),
        )

        val indexed = MgyMapping.catalogWithIndex(response)
        val models = indexed.catalog.models
        assertEquals(4, models.size)

        val gemini = models[0]
        assertEquals("group:gemini-4-neon", gemini.modelID)
        assertEquals("Gemini 4 Neon", gemini.name)
        assertEquals(listOf("medium", "high", "xhigh"), gemini.variants)
        assertEquals(setOf("image"), gemini.inputs)
        assertEquals(1_000_000, gemini.contextLimit)
        assertEquals("google", gemini.canonicalProviderID)

        val orchestrator = models[1]
        assertEquals("group:orchestrator-neon", orchestrator.modelID)
        assertEquals("Orchestrator (Neon)", orchestrator.name)
        assertEquals(listOf("medium", "high"), orchestrator.variants)
        assertEquals(null, orchestrator.canonicalProviderID)

        val claude = models[2]
        assertEquals("claude-opus-thinking", claude.modelID)
        assertEquals("Claude Opus 4.6 (Thinking)", claude.name)
        assertTrue(claude.variants.isEmpty())
        assertEquals("anthropic", claude.canonicalProviderID)

        val solo = models[3]
        assertEquals("single-low", solo.modelID)
        assertEquals("Solo Model (Low)", solo.name)
        assertTrue(solo.variants.isEmpty())

        assertEquals(gemini.modelID, indexed.catalog.defaultModel?.modelID)
        assertEquals("orch-neon-medium", indexed.resolveRawModelID(orchestrator.ref("medium")))
        assertEquals("orch-neon-high", indexed.resolveRawModelID(orchestrator.ref(null)))
        assertEquals("gemini-4-neon-xhigh", indexed.resolveRawModelID(gemini.ref("xhigh")))
        assertEquals(orchestrator.ref("medium"), indexed.toGroupedRef("orch-neon-medium"))
    }

    @Test
    fun stageRevertPaginatesAndRejectsUnsafeTrailingDigitsInUuid() = runBlocking {
        val gateway = MockWebServer()
        // Page 1 has no match and advertises hasMore=true, nextOffset=120.
        gateway.enqueue(MockResponse().setBody("""{"messages":[{"id":"step-9","type":"agent","stepIndex":9}],"hasMore":true,"nextOffset":120}"""))
        // Page 2 has the target user message on stepIndex=2.
        gateway.enqueue(MockResponse().setBody("""{"messages":[{"id":"step-2","type":"user","clientMessageId":"client-abc-999","stepIndex":2}],"hasMore":false,"nextOffset":0}"""))
        gateway.enqueue(MockResponse().setBody("""{"status":"ok","cascadeId":"ses-1","targetStepIndex":1}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "unused", "token")
            val client = MgyOpenCodeClient.liveValue
            assertTrue(client.commitsRevertImmediately)
            client.stageRevert(server, "ses-1", "client-abc-999")
            assertEquals("/gateway/cascade/messages?cascadeId=ses-1&limit=120", gateway.takeRequest().path)
            assertEquals("/gateway/cascade/messages?cascadeId=ses-1&limit=120&offset=120", gateway.takeRequest().path)
            val revertReq = gateway.takeRequest()
            assertEquals("/gateway/cascade/revert/execute", revertReq.path)
            val body = kotlinx.serialization.json.Json.parseToJsonElement(revertReq.body.readUtf8()).jsonObject
            assertEquals(2, body["stepIndex"]?.jsonPrimitive?.content?.toInt())
        } finally {
            gateway.shutdown()
        }

        val badIdGateway = MockWebServer()
        badIdGateway.enqueue(MockResponse().setBody("""{"messages":[],"hasMore":false,"nextOffset":0}"""))
        badIdGateway.start()
        try {
            val server = OpenCodeServer(badIdGateway.url("/").toString(), "unused", "token")
            var threw = false
            try {
                MgyOpenCodeClient.liveValue.stageRevert(server, "ses-1", "550e8400-e29b-41d4-a716-446655440000")
            } catch (_: OpenCodeClientError) {
                threw = true
            }
            assertTrue("Must not parse trailing digits of a UUID as stepIndex", threw)
        } finally {
            badIdGateway.shutdown()
        }
    }

    @Test
    fun setPendingInputDeliveryAliasesReplacementIdInTranscript() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"queuedMessages":[{"id":"queue-1","clientMessageId":"orig-queued-id","text":"Queued text"}]}"""))
        gateway.enqueue(MockResponse().setBody("""{}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "unused", "token")
            val client = MgyOpenCodeClient.liveValue
            client.setPendingInputDelivery(server, "ses-1", "orig-queued-id", ai.opencode.server.model.OpenCodeDelivery.Steer)

            gateway.takeRequest() // messages(1)
            val sendReq = gateway.takeRequest()
            val replacementId = sendReq.getHeader("X-Client-Message-Id")!!
            assertTrue(replacementId.isNotBlank() && replacementId != "orig-queued-id")
            assertEquals("orig-queued-id", sendReq.getHeader("X-Supersedes-Client-Message-Id"))

            gateway.enqueue(MockResponse().setBody("""{"messages":[{"id":"step-4","type":"user","text":"Queued text","clientMessageId":"$replacementId","stepIndex":4}],"status":"CASCADE_RUN_STATUS_IDLE"}"""))
            val items = client.transcript(server, "ses-1", 50)
            val userText = items.single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserText
            assertEquals("orig-queued-id", userText.id)
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun transcriptSplitsQuoteCommentFromTrailingBricks() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "step-1",
                    type = "user",
                    quotes = listOf(MgyQuote("Taildrop: sent to test-device:")),
                    text = "@[Quote]Большое спасибо, уже установил)\n\n[Brick 1]\nПроверка пустого брика",
                ),
            ),
        )
        val items = MgyMapping.transcript(update)
        val userText = items.single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserText
        assertEquals(1, userText.quotes.size)
        assertEquals("Taildrop: sent to test-device:", userText.quotes.single().text)
        assertEquals("Большое спасибо, уже установил)", userText.quotes.single().comment)
        assertEquals("[Brick 1]\nПроверка пустого брика", userText.text)
    }

    @Test
    fun transcriptSplitsMultipleQuoteCommentsAndTrailingMainText() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "step-1",
                    type = "user",
                    quotes = listOf(
                        MgyQuote("1) навёл порядок в git"),
                        MgyQuote("2) провёл один главный тест"),
                    ),
                    text = "@[Quote]Порядок надо навести это 100%\n\n@[Quote]Это попозже, думаю\n\n1. Сейчас решим.\n2. Мультиязычность.",
                ),
            ),
        )
        val items = MgyMapping.transcript(update)
        val userText = items.single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserText
        assertEquals(2, userText.quotes.size)
        assertEquals("Порядок надо навести это 100%", userText.quotes[0].comment)
        assertEquals("Это попозже, думаю", userText.quotes[1].comment)
        assertEquals("1. Сейчас решим.\n2. Мультиязычность.", userText.text)
    }

    @Test
    fun transcriptPreservesTrailingTextForUncommentedQuote() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "step-1",
                    type = "user",
                    quotes = listOf(MgyQuote("Quoted snippet")),
                    text = "@[Quote]\n\nMain message body",
                ),
            ),
        )
        val items = MgyMapping.transcript(update)
        val userText = items.single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserText
        assertEquals(1, userText.quotes.size)
        assertEquals(null, userText.quotes.single().comment)
        assertEquals("Main message body", userText.text)
    }

    @Test
    fun transcriptSplitsInterleavedQuotesAndBricks() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "step-1",
                    type = "user",
                    quotes = listOf(
                        MgyQuote("Target 1"),
                        MgyQuote("Target 2"),
                    ),
                    text = "@[Quote]Цитата 1\n\n[Brick 1]\nСвой брик 1\n\n@[Quote]Цитата 2\n\n[Brick 2]\nСвой брик 2\n\n1.\n2.\n3.",
                ),
            ),
        )
        val items = MgyMapping.transcript(update)
        val userText = items.single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserText
        assertEquals(2, userText.quotes.size)
        assertEquals("Цитата 1", userText.quotes[0].comment)
        assertEquals("Цитата 2", userText.quotes[1].comment)
        assertEquals("[Brick 1]\nСвой брик 1\n\n[Brick 2]\nСвой брик 2\n\n1.\n2.\n3.", userText.text)
    }

    @Test
    fun permissionsGetAndSetRoundTrip() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"ok":true,"mode":"auto","preset":"auto","enableTerminalSandbox":true}"""))
        gateway.enqueue(MockResponse().setBody("""{"ok":true,"mode":"turbo","preset":"auto","enableTerminalSandbox":false}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "unused", "token")
            val current = MgyRemoteClient.permissions(server)
            assertEquals(ai.opencode.server.gravity.GravityPermissionMode.Auto, current.mode)
            assertTrue(current.enableTerminalSandbox)
            assertEquals("/gateway/permissions", gateway.takeRequest().path)

            val updated = MgyRemoteClient.setPermissionMode(server, ai.opencode.server.gravity.GravityPermissionMode.Turbo)
            assertEquals(ai.opencode.server.gravity.GravityPermissionMode.Turbo, updated.mode)
            assertEquals(false, updated.enableTerminalSandbox)
            val postReq = gateway.takeRequest()
            assertEquals("/gateway/permissions", postReq.path)
            val body = kotlinx.serialization.json.Json.parseToJsonElement(postReq.body.readUtf8()).jsonObject
            assertEquals("turbo", body["mode"]?.jsonPrimitive?.content)
            assertEquals("auto", body["preset"]?.jsonPrimitive?.content)
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun sendsQuotesAsInlineBlocksWhenDeliveryStrategyPresent() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"ok"}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            MgyApi(server).sendMessage(
                cascadeId = "cascade-1",
                text = "Да",
                deliveryStrategy = 1,
                quotes = listOf(
                    OpenCodeQuote(text = "Line 1\nLine 2", comment = "Comment 1"),
                    OpenCodeQuote(text = "Quoted 2", comment = null),
                ),
            )
            val body = gateway.takeRequest().body.readUtf8()
            assertTrue(body, !body.contains(""""textBlock""""))
            assertTrue(body, body.contains("""[Quote]\n> Line 1\n> Line 2\n[/Quote]\nComment 1\n\n"""))
            assertTrue(body, body.contains("""[Quote]\n> Quoted 2\n[/Quote]\n\n"""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun transcriptAndPendingInputRoundTripInlineQuoteBlocks() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "step-1",
                    type = "user",
                    quotes = emptyList(),
                    text = "[Quote]\n> Line 1\n> Line 2\n[/Quote]\nComment 1\n\n[Quote]\n> Quoted 2\n[/Quote]\n\n[Brick 1]\nMy brick\n\nДа",
                ),
            ),
        )
        val items = MgyMapping.transcript(update)
        val userText = items.single() as ai.opencode.server.model.OpenCodeTranscriptItem.UserText
        assertEquals(2, userText.quotes.size)
        assertEquals("Line 1\nLine 2", userText.quotes[0].text)
        assertEquals("Comment 1", userText.quotes[0].comment)
        assertEquals("Quoted 2", userText.quotes[1].text)
        assertEquals(null, userText.quotes[1].comment)
        assertEquals("[Brick 1]\nMy brick\n\nДа", userText.text)

        val pending = MgyMapping.pendingInput(
            MgyQueuedMessage(
                id = "q-1",
                clientMessageId = "msg-1",
                text = "[Quote]\n> Alpha\n[/Quote]\nComment A\n\nTrailing",
            ),
        )
        assertEquals("msg-1", pending.id)
        assertEquals(1, pending.quotes.size)
        assertEquals("Alpha", pending.quotes.single().text)
        assertEquals("Comment A", pending.quotes.single().comment)
        assertEquals("Trailing", pending.text)
    }

    @Test
    fun mapsErrorsToRunErrorPreservingFullDetails() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "err-1",
                    type = "error",
                    errorKind = "context_overflow",
                    text = "Agent execution terminated due to error.\nPrompt too long for window",
                ),
            ),
        )
        val item = MgyMapping.transcript(update).single() as OpenCodeTranscriptItem.RunError
        assertEquals("err-1", item.id)
        assertEquals("provider.invalid-request", item.error.type)
        assertTrue(item.error.details.contains("Agent execution terminated due to error."))
        assertTrue(item.error.details.contains("Prompt too long for window"))
    }

    @Test
    fun rewritesMultilineAgentEmbedsOutsideCodeFences() {
        val raw = """
            Before
            <agent-embed
              src="file:///C:/Users/test/icon_concepts.html"></agent-embed>
            ```html
            <agent-embed src="file:///C:/ignored/example.html"></agent-embed>
            ```
            After
        """.trimIndent()
        val rewritten = MgyMapping.rewriteAgentEmbeds(raw)
        assertTrue(rewritten.contains("[icon_concepts.html](file:///C:/Users/test/icon_concepts.html)"))
        assertTrue(rewritten.contains("""<agent-embed src="file:///C:/ignored/example.html"></agent-embed>"""))
    }

    @Test
    fun promotingQueuedMessageToSteerPreservesMedia() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"queuedMessages":[{"id":"q-99","clientMessageId":"orig-q-99","text":"Check this","media":["data:image/jpeg;base64,/9j/AA=="]}]}"""))
        gateway.enqueue(MockResponse().setBody("""{}"""))
        gateway.enqueue(MockResponse().setBody("""{}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            MgyOpenCodeClient.liveValue.setPendingInputDelivery(
                server,
                "ses-media",
                "orig-q-99",
                ai.opencode.server.model.OpenCodeDelivery.Steer,
            )
            gateway.takeRequest() // messages?limit=1
            val sendReq = gateway.takeRequest()
            assertEquals("/api/exa.language_server_pb.LanguageServerService/SendUserCascadeMessage", sendReq.path)
            val body = sendReq.body.readUtf8()
            assertTrue(body, body.contains(""""inlineData":"/9j/AA==""""))
            assertTrue(body, body.contains(""""mimeType":"image/jpeg""""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun formatsWindowsReadBasenameAndSmartShellSubtitle() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "tools-1",
                    type = "tools",
                    toolDetails = listOf(
                        MgyToolDetail(
                            name = "read_file",
                            kind = "read",
                            status = "done",
                            fileUri = "file:///C:/Users/Hellmire/.gemini/antigravity/brain/71e/walkthrough.md",
                        ),
                        MgyToolDetail(
                            name = "run_command",
                            kind = "terminal",
                            status = "done",
                            title = "Inspect FXR light nodes",
                            command = "@'\nimport json\nprint('ok')\n'@ | python -",
                        ),
                        MgyToolDetail(
                            name = "run_command",
                            kind = "terminal",
                            status = "done",
                            command = "@'\n# comment\npython check_fxr.py\n'@ | python -",
                        ),
                        MgyToolDetail(
                            name = "run_command",
                            kind = "terminal",
                            status = "done",
                            title = "Check git status",
                            command = "git status",
                        ),
                    ),
                ),
            ),
        )
        val tools = MgyMapping.transcript(update).filterIsInstance<OpenCodeTranscriptItem.Tool>().map { it.call }
        assertEquals("walkthrough.md", tools[0].subtitle)
        assertEquals("Inspect FXR light nodes", tools[1].subtitle)
        assertEquals("python check_fxr.py", tools[2].subtitle)
        assertEquals("git status", tools[3].subtitle)
    }

    @Test
    fun propagatesGravityDesktopToolAndThinkingMetadata() {
        val update = MgyStreamUpdate(
            messages = listOf(
                MgyMessage(
                    id = "tools-desktop",
                    type = "tools",
                    focusText = "Auditing Stage 3B-3 weapons, behaviors, and world loot placement",
                    thinkingDuration = "4s",
                    thinking = "Need to verify obtainability and bullet chains.",
                    startedAt = "2026-12-28T10:00:00Z",
                    timestamp = "2026-12-28T10:09:09Z",
                    toolDetails = listOf(
                        MgyToolDetail(
                            name = "read_file",
                            kind = "read",
                            prefix = "Analyzed",
                            status = "done",
                            fileUri = "file:///C:/Games/DECISIONS.md",
                            fileName = "DECISIONS.md",
                            startLine = 1,
                            endLine = 120,
                            summary = "DECISIONS.md#L1-120",
                        ),
                        MgyToolDetail(
                            name = "run_command",
                            kind = "terminal",
                            prefix = "Ran",
                            status = "done",
                            title = "audit all 38 BB weapons obtainability",
                            command = "python audit_bb.py",
                            exitCode = 1,
                        ),
                        MgyToolDetail(
                            name = "run_command",
                            kind = "terminal",
                            prefix = "",
                            status = "done",
                            title = "Ran weapon check",
                            command = "python check.py",
                            exitCode = 0,
                        ),
                    ),
                ),
                MgyMessage(
                    id = "tools-thinking-only",
                    type = "tools",
                    focusText = "Reviewing results",
                    thinkingBlocks = listOf(
                        MgyThinkingBlock(stepIndex = 42, text = "Comparing rows...", duration = "2s", status = "running"),
                    ),
                    timestamp = "2026-12-28T10:10:00Z",
                ),
            ),
            status = "running",
        )
        val tools = MgyMapping.transcript(update).filterIsInstance<OpenCodeTranscriptItem.Tool>().map { it.call }
        assertEquals(4, tools.size)

        val readCall = tools[0]
        assertEquals("Analyzed", readCall.metadata["mgyPrefix"]?.string)
        assertEquals("DECISIONS.md", readCall.metadata["mgyFileName"]?.string)
        assertEquals(1.0, (readCall.metadata["mgyStartLine"] as? ai.opencode.server.model.OpenCodeJSONValue.Number)?.value)
        assertEquals(120.0, (readCall.metadata["mgyEndLine"] as? ai.opencode.server.model.OpenCodeJSONValue.Number)?.value)
        assertEquals(null, readCall.metadata["mgyFocusText"])

        val cmdCall = tools[1]
        assertEquals("Ran", cmdCall.metadata["mgyPrefix"]?.string)
        assertEquals("audit all 38 BB weapons obtainability", cmdCall.metadata["mgyTitle"]?.string)
        assertEquals(1.0, (cmdCall.metadata["exitCode"] as? ai.opencode.server.model.OpenCodeJSONValue.Number)?.value)

        val lastBatchCall = tools[2]
        assertEquals("", lastBatchCall.metadata["mgyPrefix"]?.string)
        assertEquals("Auditing Stage 3B-3 weapons, behaviors, and world loot placement", lastBatchCall.metadata["mgyFocusText"]?.string)
        assertEquals("4s", lastBatchCall.metadata["mgyThinkingDuration"]?.string)
        assertEquals("Need to verify obtainability and bullet chains.", lastBatchCall.metadata["mgyThinkingText"]?.string)
        assertEquals(false, (lastBatchCall.metadata["mgyThinkingActive"] as? ai.opencode.server.model.OpenCodeJSONValue.Bool)?.value)

        val thinkingOnly = tools[3]
        assertEquals("thinking", thinkingOnly.metadata["mgyKind"]?.string)
        assertEquals("Reviewing results", thinkingOnly.metadata["mgyFocusText"]?.string)
        assertEquals("2s", thinkingOnly.metadata["mgyThinkingDuration"]?.string)
        assertEquals("Comparing rows...", thinkingOnly.metadata["mgyThinkingText"]?.string)
        assertEquals(true, (thinkingOnly.metadata["mgyThinkingActive"] as? ai.opencode.server.model.OpenCodeJSONValue.Bool)?.value)
    }

    @Test
    fun resolvedSendModelLoadsCatalogForGroupIdAndPrefersPromptContextModel() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(
            MockResponse().setBody(
                """{"models":[
                    {"id":"gemini-pro-orchestrator-neon-high","name":"Orchestrator (Neon) (High)","provider":"orchestrator"},
                    {"id":"gemini-pro-orchestrator-neon-medium","name":"Orchestrator (Neon) (Medium)","provider":"orchestrator"},
                    {"id":"gemini-4-neon-high","name":"Gemini Neon (High)","provider":"gemini"}
                ],"defaults":{"gemini":"gemini-4-neon-high"}}""",
            ),
        )
        gateway.start()
        try {
            val server = OpenCodeServer(url = gateway.url("/").toString(), username = "mgy", password = "token")
            MgyOpenCodeClient.invalidateCatalog(server)
            val resolved = ai.opencode.server.model.PromptContext.model.withValue(
                ai.opencode.server.model.OpenCodeModelRef(
                    id = "group:orchestrator-neon",
                    providerID = "antigravity",
                    variant = "high",
                ),
            ) {
                MgyOpenCodeClient.resolvedSendModel(server, "cascade-cold-start")
            }
            assertEquals("gemini-pro-orchestrator-neon-high", resolved)
            assertEquals("/gateway/models", gateway.takeRequest().path)
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun queuedSendWithImagePreservesOriginalBytesOnSteerEvenWhenServerOmitsMedia() = runBlocking {
        val gateway = MockWebServer()
        // runningNow check inside sendPrompt
        gateway.enqueue(MockResponse().setBody("""{"trajectorySummaries":{"ses-cache":{"status":"CASCADE_RUN_STATUS_RUNNING"}}}"""))
        // SendUserCascadeMessage (Queue)
        gateway.enqueue(MockResponse().setBody("""{}"""))
        // messages?limit=1 inside setPendingInputDelivery (server omits media & imageUrls!)
        gateway.enqueue(MockResponse().setBody("""{"queuedMessages":[{"id":"q-cache-1","clientMessageId":"orig-cache-1","text":"Analyze screenshot"}]}"""))
        // SendUserCascadeMessage (Steer replacement)
        gateway.enqueue(MockResponse().setBody("""{}"""))
        // DeleteAgentMessage
        gateway.enqueue(MockResponse().setBody("""{}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val jpegBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
            val expectedB64 = java.util.Base64.getEncoder().encodeToString(jpegBytes)
            MgyOpenCodeClient.liveValue.sendPrompt(
                server,
                "ses-cache",
                "Analyze screenshot",
                listOf(ai.opencode.server.model.OpenCodeOutgoingAttachment(data = jpegBytes, mime = "image/jpeg")),
                emptyList(),
                "orig-cache-1",
                ai.opencode.server.model.OpenCodeDelivery.Queue,
            )
            MgyOpenCodeClient.liveValue.setPendingInputDelivery(
                server,
                "ses-cache",
                "orig-cache-1",
                ai.opencode.server.model.OpenCodeDelivery.Steer,
            )
            gateway.takeRequest() // GetAllCascadeTrajectories
            gateway.takeRequest() // initial queued SendUserCascadeMessage
            gateway.takeRequest() // messages?limit=1
            val steerReq = gateway.takeRequest()
            assertEquals("/api/exa.language_server_pb.LanguageServerService/SendUserCascadeMessage", steerReq.path)
            val body = steerReq.body.readUtf8()
            assertTrue(body, body.contains(""""inlineData":"$expectedB64""""))
            assertTrue(body, body.contains(""""mimeType":"image/jpeg""""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun promotingServerQueuedMessageWithImageUrlsFetchesFullResBytes() = runBlocking {
        val gateway = MockWebServer()
        val fullResPng = byteArrayOf(
            0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(),
            0x0D, 0x0A, 0x1A, 0x0A, 42, 43, 44,
        )
        val thumbBytes = byteArrayOf(1, 2, 3)
        val thumbB64 = java.util.Base64.getEncoder().encodeToString(thumbBytes)
        val fullResB64 = java.util.Base64.getEncoder().encodeToString(fullResPng)
        gateway.enqueue(
            MockResponse().setBody(
                """{"queuedMessages":[{"id":"q-full-1","clientMessageId":"orig-full-1","text":"See full res","media":["data:image/png;base64,$thumbB64"],"imageUrls":["C:/Users/test/.user_uploaded/full.png"]}]}""",
            ),
        )
        gateway.enqueue(MockResponse().setBody(okio.Buffer().write(fullResPng)))
        gateway.enqueue(MockResponse().setBody("""{}"""))
        gateway.enqueue(MockResponse().setBody("""{}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            MgyOpenCodeClient.liveValue.setPendingInputDelivery(
                server,
                "ses-full",
                "orig-full-1",
                ai.opencode.server.model.OpenCodeDelivery.Steer,
            )
            gateway.takeRequest() // messages?limit=1
            val rawReq = gateway.takeRequest()
            assertTrue(rawReq.path.orEmpty(), rawReq.path.orEmpty().startsWith("/api/v1/files/raw"))
            val steerReq = gateway.takeRequest()
            assertEquals("/api/exa.language_server_pb.LanguageServerService/SendUserCascadeMessage", steerReq.path)
            val body = steerReq.body.readUtf8()
            assertTrue(body, body.contains(""""inlineData":"$fullResB64""""))
            assertTrue(body, body.contains(""""mimeType":"image/png""""))
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun silentEventSocketTimesOutViaWatchdog() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(
            MockResponse().withWebSocketUpgrade(object : okhttp3.WebSocketListener() {
                override fun onClosing(webSocket: okhttp3.WebSocket, code: Int, reason: String) {
                    webSocket.close(code, reason)
                }
            }),
        )
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val failure = runCatching {
                kotlinx.coroutines.withTimeout(2_000) {
                    MgyApi(server).events(silenceTimeoutMs = 250).first()
                }
            }.exceptionOrNull()
            assertTrue("Expected OpenCodeClientError from silence watchdog, got $failure", failure is OpenCodeClientError)
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun statusRetriesAfterBrokenSocket() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setSocketPolicy(okhttp3.mockwebserver.SocketPolicy.DISCONNECT_AT_START))
        gateway.enqueue(MockResponse().setBody("""{"status":"connected","upstream":{"is_healthy":true}}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val status = MgyApi(server).status()
            assertEquals("connected", status.status)
            assertEquals(2, gateway.requestCount)
        } finally {
            gateway.shutdown()
        }
    }

    @Test
    fun resetConnectionsAllowsFreshRequests() = runBlocking {
        val gateway = MockWebServer()
        gateway.enqueue(MockResponse().setBody("""{"status":"connected","upstream":{"is_healthy":true}}"""))
        gateway.enqueue(MockResponse().setBody("""{"status":"ok","upstream":{"is_healthy":true}}"""))
        gateway.start()
        try {
            val server = OpenCodeServer(gateway.url("/").toString(), "mgy", "token")
            val api = MgyOpenCodeClient.remoteApi(server)
            assertEquals("connected", api.status().status)
            MgyOpenCodeClient.resetConnections()
            assertEquals("ok", api.status().status)
        } finally {
            gateway.shutdown()
        }
    }

}
