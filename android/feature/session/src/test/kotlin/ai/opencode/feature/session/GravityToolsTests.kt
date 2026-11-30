package ai.opencode.feature.session

import ai.opencode.core.dependencies.UuidClient
import ai.opencode.core.dependencies.TestClock
import ai.opencode.core.dependencies.Clock
import ai.opencode.feature.session.SessionTestSupport.sessionTest
import ai.opencode.feature.session.SessionTestSupport.testSession
import ai.opencode.server.gravity.*
import ai.opencode.server.OpenCodeServer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class GravityToolsTests {
    private val view=GravityBrowserView("view-own",GravityBrowserTab("tab-own","Fixture","https://example.invalid",960,600))
    @Test fun terminalDocumentHandlesSplitEscapesCarriageReturnAndBoundedHistory() {
        var document=GravityTerminalDocument().append("abc\rX\u001b[").append("K")
        assertEquals("X",document.text)
        document=document.append("\r\n"+"row\r\n".repeat(1000))
        assertTrue(document.lines.size<=600)
        assertFalse(document.text.contains('\u001b'))
    }
    @Test fun browserCoordinatesRespectLetterboxing() {
        assertNull(browserFramePoint(IntSize(100,100),200,100,Offset(50f,10f)))
        assertEquals(100 to 50,browserFramePoint(IntSize(100,100),200,100,Offset(50f,50f)))
    }
    @Test fun acknowledgementOfCtrlCDoesNotEraseAnUnsentDraft() = sessionTest {h ->
        val session=testSession()
        val initial=h.makeState(session=session)
        val panel=GravityToolsState(1,initial.server,session.id,GravityToolScreen.Terminal,resumed=true,terminalID="term-own",terminalConnected=true,terminalDraft="unsent command",pendingInput="\u0003",busy=true)
        val store=h.store(initial.copy(gravityTools=panel))
        store.exhaustive=false
        store.send(SessionFeature.Action.GravityTools(GravityToolsAction.InputResult(1,"term-own",Result.success(1L))))
        assertEquals("unsent command",store.state.gravityTools?.terminalDraft)
        assertNull(store.state.gravityTools?.pendingInput)
    }
    @Test fun gitNeedsConfirmationAndExplicitNonemptyPaths() = sessionTest {h ->
        val session=testSession();val initial=h.makeState(session=session)
        val snapshot=GravityGitSnapshot("main","origin/main",0,0,listOf(GravityGitFile("a.txt","MODIFIED")),listOf("main"),false)
        val calls=CompletableDeferred<GravityGitAction>()
        val store=h.store(initial.copy(gravityTools=GravityToolsState(1,initial.server,session.id,GravityToolScreen.Git,resumed=true,git=snapshot))) {
            this[GravityRemoteClient]=object:GravityRemoteClient {
                override suspend fun gitAction(server:OpenCodeServer,sessionID:String,action:GravityGitAction):GravityGitResult {calls.complete(action);return GravityGitResult("abcdef")}
                override suspend fun git(server:OpenCodeServer,sessionID:String)=snapshot
            }
        }
        store.exhaustive=false
        store.send(SessionFeature.Action.GravityTools(GravityToolsAction.AskGit(GravityGitAction.Commit("message",emptyList()))))
        assertNull(store.state.gravityTools?.confirmation)
        val command=GravityGitAction.Commit("message",listOf("a.txt"))
        store.send(SessionFeature.Action.GravityTools(GravityToolsAction.AskGit(command)))
        assertFalse(calls.isCompleted)
        store.send(SessionFeature.Action.GravityTools(GravityToolsAction.ConfirmGit))
        assertEquals(command,withTimeout(1000){calls.await()})
    }
    @Test fun closeDuringBrowserAcquisitionDisposesTheGrantedView() = sessionTest {h ->
        val session=testSession();val initial=h.makeState(session=session)
        val started=CompletableDeferred<Unit>();val grant=CompletableDeferred<Unit>();val closed=CompletableDeferred<Unit>()
        val store=h.store(initial.copy(gravityTools=GravityToolsState(1,initial.server,session.id,GravityToolScreen.Browser,resumed=true))) {
            this[GravityRemoteClient]=object:GravityRemoteClient {
                override suspend fun browserOpen(server:OpenCodeServer,sessionID:String,tabID:String):GravityBrowserView {started.complete(Unit);grant.await();return view}
                override suspend fun browserClose(server:OpenCodeServer,view:GravityBrowserView) {closed.complete(Unit)}
            }
        }
        store.exhaustive=false
        store.send(SessionFeature.Action.GravityTools(GravityToolsAction.SelectTab("tab-own")))
        withTimeout(1000){started.await()}
        store.send(SessionFeature.Action.GravityToolsClosed)
        grant.complete(Unit)
        withTimeout(1000){closed.await()}
        assertNull(store.state.gravityTools)
    }
    @Test fun resumedPanelRejectsAnEarlierBrowserEpoch() = sessionTest {h ->
        val session=testSession();val initial=h.makeState(session=session)
        val closed=CompletableDeferred<Unit>()
        val store=h.store(initial.copy(gravityTools=GravityToolsState(1,initial.server,session.id,GravityToolScreen.Browser,resumed=true,browserEpoch=2))) {
            this[GravityRemoteClient]=object:GravityRemoteClient {override suspend fun browserClose(server:OpenCodeServer,view:GravityBrowserView){closed.complete(Unit)}}
        }
        store.exhaustive=false
        store.send(SessionFeature.Action.GravityTools(GravityToolsAction.BrowserOpened(1,1,initial.server,Result.success(view))))
        withTimeout(1000){closed.await()}
        assertNull(store.state.gravityTools?.browserView)
    }
    @Test fun hangingReleaseDoesNotPreventClosingTheBrowserView() = sessionTest {h ->
        val session=testSession();val initial=h.makeState(session=session);val closed=CompletableDeferred<Unit>()
        val store=h.store(initial.copy(gravityTools=GravityToolsState(1,initial.server,session.id,GravityToolScreen.Browser,resumed=true,browserView=view,browserLease=GravityBrowserLease("fixture-token",100)))) {
            this[GravityRemoteClient]=object:GravityRemoteClient {
                override suspend fun browserRelease(server:OpenCodeServer,view:GravityBrowserView,lease:GravityBrowserLease){awaitCancellation()}
                override suspend fun browserClose(server:OpenCodeServer,view:GravityBrowserView){closed.complete(Unit)}
            }
        }
        store.exhaustive=false
        store.send(SessionFeature.Action.GravityTools(GravityToolsAction.Pause))
        withTimeout(6500){closed.await()}
        assertNull(store.state.gravityTools?.browserView)
    }
}
