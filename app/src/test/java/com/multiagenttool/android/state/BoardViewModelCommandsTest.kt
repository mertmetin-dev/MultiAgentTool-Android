package com.multiagenttool.android.state

import com.multiagenttool.android.network.EventStreamHandle
import com.multiagenttool.android.network.EventStreamListener
import com.multiagenttool.android.network.NetworkFailure
import com.multiagenttool.android.network.RemoteGateway
import com.multiagenttool.android.network.RemoteResult
import com.multiagenttool.android.protocol.DeviceInfo
import com.multiagenttool.android.protocol.PairedServer
import com.multiagenttool.android.protocol.PairingPayload
import com.multiagenttool.android.protocol.RemoteAgent
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.RemoteEvent
import com.multiagenttool.android.protocol.RemoteHistory
import com.multiagenttool.android.protocol.RemoteList
import com.multiagenttool.android.protocol.RemoteProviderSkills
import com.multiagenttool.android.protocol.RemoteSkill
import com.multiagenttool.android.protocol.RemoteSnapshot
import com.multiagenttool.android.security.CryptoBox
import com.multiagenttool.android.security.KeyValueBackend
import com.multiagenttool.android.security.PairingStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModelCommandsTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    private class MemoryBackend : KeyValueBackend {
        private val map = mutableMapOf<String, String>()
        override fun read(key: String): String? = map[key]
        override fun write(key: String, value: String) {
            map[key] = value
        }
        override fun remove(key: String) {
            map.remove(key)
        }
    }

    private class IdentityCryptoBox : CryptoBox {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext
        override fun deleteKey() = Unit
    }

    private class FakeRemoteGateway : RemoteGateway {
        val calls = mutableListOf<String>()
        var nextMutationResult: RemoteResult<Unit> = RemoteResult.Success(Unit)
        var nextSkillsResult: RemoteResult<List<RemoteProviderSkills>> = RemoteResult.Success(emptyList())
        var lastListener: EventStreamListener? = null

        override suspend fun pair(payload: PairingPayload, device: DeviceInfo): RemoteResult<PairedServer> =
            error("Not used")

        override suspend fun load(server: PairedServer): RemoteResult<RemoteSnapshot> =
            RemoteResult.Success(
                RemoteSnapshot(
                    lists = listOf(RemoteList(id = 1L, name = "Android", canOrchestrate = true)),
                    agents = listOf(RemoteAgent(id = "gemini", name = "Gemini", provider = "Google", color = "#4285F4")),
                    cards = listOf(RemoteCard(id = 10L, listId = 1L, position = 0, title = "Task"))
                )
            )

        override suspend fun getSessions(server: PairedServer, cardId: Long): RemoteResult<List<RemoteHistory>> =
            RemoteResult.Success(emptyList())

        override fun openEventStream(server: PairedServer, listener: EventStreamListener): EventStreamHandle {
            lastListener = listener
            return object : EventStreamHandle {
                override fun cancel() = Unit
            }
        }

        override suspend fun createCard(server: PairedServer, listId: Long, title: String): RemoteResult<Unit> {
            calls += "create:$listId:$title"
            return nextMutationResult
        }

        override suspend fun moveCard(server: PairedServer, cardId: Long, listId: Long, index: Int): RemoteResult<Unit> {
            calls += "move:$cardId:$listId:$index"
            return nextMutationResult
        }

        override suspend fun setDone(server: PairedServer, cardId: Long, isDone: Boolean): RemoteResult<Unit> {
            calls += "setDone:$cardId:$isDone"
            return nextMutationResult
        }

        override suspend fun setArchived(server: PairedServer, cardId: Long, isArchived: Boolean): RemoteResult<Unit> {
            calls += "setArchived:$cardId:$isArchived"
            return nextMutationResult
        }

        override suspend fun editText(server: PairedServer, cardId: Long, title: String?, description: String?): RemoteResult<Unit> {
            calls += "editText:$cardId:$title:$description"
            return nextMutationResult
        }

        override suspend fun removeCard(server: PairedServer, cardId: Long): RemoteResult<Unit> {
            calls += "remove:$cardId"
            return nextMutationResult
        }

        override suspend fun startAgent(server: PairedServer, cardId: Long, agentId: String, note: String): RemoteResult<Unit> {
            calls += "start:$cardId:$agentId:$note"
            return nextMutationResult
        }

        override suspend fun handoff(server: PairedServer, cardId: Long, agentId: String, note: String): RemoteResult<Unit> {
            calls += "handoff:$cardId:$agentId:$note"
            return nextMutationResult
        }

        override suspend fun orchestrateCard(server: PairedServer, cardId: Long, note: String): RemoteResult<Unit> {
            calls += "orchestrate:$cardId:$note"
            return nextMutationResult
        }

        override suspend fun reply(server: PairedServer, cardId: Long, text: String): RemoteResult<Unit> {
            calls += "reply:$cardId:$text"
            return nextMutationResult
        }

        override suspend fun stop(server: PairedServer, cardId: Long): RemoteResult<Unit> {
            calls += "stop:$cardId"
            return nextMutationResult
        }

        override suspend fun startInList(server: PairedServer, listId: Long, agentId: String, prompt: String): RemoteResult<Unit> {
            calls += "startInList:$listId:$agentId:$prompt"
            return nextMutationResult
        }

        override suspend fun decide(server: PairedServer, decisionId: Long, isApproved: Boolean): RemoteResult<Unit> {
            calls += "decide:$decisionId:$isApproved"
            return nextMutationResult
        }

        override suspend fun allowAlways(server: PairedServer, decisionId: Long): RemoteResult<Unit> {
            calls += "allowAlways:$decisionId"
            return nextMutationResult
        }

        override suspend fun refreshQuotas(server: PairedServer): RemoteResult<Unit> {
            calls += "refreshQuotas"
            return nextMutationResult
        }

        override suspend fun getSkills(server: PairedServer): RemoteResult<List<RemoteProviderSkills>> {
            calls += "getSkills"
            return nextSkillsResult
        }

        override suspend fun getStepImage(server: PairedServer, cardId: Long, imageId: String): RemoteResult<String> {
            calls += "getStepImage:$cardId:$imageId"
            return RemoteResult.Refused(null, "not found")
        }
    }

    private fun createStoreWithServer(): PairingStore {
        val store = PairingStore(MemoryBackend(), IdentityCryptoBox())
        store.save(
            PairedServer(
                hosts = listOf("192.168.1.5"),
                port = 47821,
                fingerprint = "A".repeat(43),
                token = "B".repeat(43),
                computerName = "Mac"
            )
        )
        return store
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun dispatchesAllStage4CommandsWhenConnected() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        assertEquals(ConnectionStatus.Connected, viewModel.uiState.value.connection)

        var created = false
        viewModel.createCard(1L, "  New card  ") { created = true }
        assertTrue(created)

        viewModel.moveCard(10L, 2L, 0)
        viewModel.setCardDone(10L, true)
        viewModel.setCardArchived(10L, true)
        viewModel.startAgent(10L, "gemini", "Extra note")
        viewModel.orchestrateCard(10L, "Plan it")
        viewModel.replyToCard(10L, "Continue")
        viewModel.stopCard(10L)
        viewModel.decideNote(99L, true)

        assertEquals(
            listOf(
                "create:1:New card",
                "move:10:2:0",
                "setDone:10:true",
                "setArchived:10:true",
                "start:10:gemini:Extra note",
                "orchestrate:10:Plan it",
                "reply:10:Continue",
                "stop:10",
                "decide:99:true"
            ),
            gateway.calls
        )
        assertNull(viewModel.uiState.value.commandError)
    }

    @Test
    fun answersPermissionRequestsOnlyWhileConnected() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        viewModel.answerRequest(5L, true)
        viewModel.allowRequestAlways(5L)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        // Nothing was kept for later.
        assertEquals(emptyList<String>(), gateway.calls)

        viewModel.answerRequest(5L, false)
        viewModel.allowRequestAlways(6L)
        assertEquals(listOf("decide:5:false", "allowAlways:6"), gateway.calls)
    }

    @Test
    fun neverQueuesOrResendsStartAndReplyAfterDisconnect() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        // Stream not ready yet (Connecting) -> commands must be rejected, not queued.
        var startSucceeded = false
        var replySucceeded = false
        viewModel.startAgent(10L, "gemini", "note") { startSucceeded = true }
        viewModel.replyToCard(10L, "hello") { replySucceeded = true }

        assertFalse(startSucceeded)
        assertFalse(replySucceeded)
        assertTrue(gateway.calls.isEmpty())
        assertNotNull(viewModel.uiState.value.commandError)

        // When connection becomes ready later, nothing is automatically sent.
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        assertTrue(gateway.calls.isEmpty())
    }

    @Test
    fun failedNetworkStartAndReplyAreNotRetriedOnReconnect() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)

        gateway.nextMutationResult = RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, "reset")
        var replySucceeded = false
        viewModel.replyToCard(10L, "keep this text") { replySucceeded = true }

        assertFalse(replySucceeded)
        assertEquals(listOf("reply:10:keep this text"), gateway.calls)
        assertTrue(viewModel.uiState.value.commandError!!.contains("otomatik"))

        // Simulate disconnect and reconnect: the failed reply must NOT be resent.
        gateway.nextMutationResult = RemoteResult.Success(Unit)
        gateway.lastListener!!.onClosed("socket closed")
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)

        assertEquals(listOf("reply:10:keep this text"), gateway.calls)
    }

    @Test
    fun savesOnlyChangedTextsAndClosesTheDraft() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)

        viewModel.startEditing(10L)
        viewModel.changeDraft(10L, "  New title ", "")
        viewModel.saveDraft(10L)

        assertEquals(listOf("editText:10:New title:null"), gateway.calls)
        assertTrue(viewModel.uiState.value.drafts.isEmpty())

        // Nothing changed, so nothing is sent.
        viewModel.startEditing(10L)
        viewModel.saveDraft(10L)
        assertEquals(1, gateway.calls.size)
        assertTrue(viewModel.uiState.value.drafts.isEmpty())
    }

    @Test
    fun keepsTypedTextWhenSavingFails() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        viewModel.startEditing(10L)
        viewModel.changeDraft(10L, "Typed", "Details")

        // Not connected yet.
        viewModel.saveDraft(10L)
        assertTrue(gateway.calls.isEmpty())
        assertNotNull(viewModel.uiState.value.commandError)

        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        gateway.nextMutationResult = RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, "reset")
        viewModel.saveDraft(10L)
        gateway.nextMutationResult = RemoteResult.Success(Unit)
        gateway.lastListener!!.onClosed("socket closed")
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)

        // Not sent again by itself.
        assertEquals(listOf("editText:10:Typed:Details"), gateway.calls)
        assertEquals("Typed", viewModel.uiState.value.drafts.getValue(10L).title)
        assertEquals("Details", viewModel.uiState.value.drafts.getValue(10L).description)

        gateway.nextMutationResult = RemoteResult.Refused("cardRunning", "cardRunning")
        viewModel.saveDraft(10L)
        assertEquals("Typed", viewModel.uiState.value.drafts.getValue(10L).title)
    }

    @Test
    fun boardUpdatesNeverReplaceTypedText() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        viewModel.startEditing(10L)
        viewModel.changeDraft(10L, "Typed", "")

        val changed = RemoteCard(id = 10L, listId = 1L, title = "Desktop", description = "From desktop")
        gateway.lastListener!!.onEvent(RemoteEvent.Card(changed))

        val draft = viewModel.uiState.value.drafts.getValue(10L)
        assertEquals("Typed", draft.title)
        // An untouched field follows the card.
        assertEquals("From desktop", draft.description)
        assertTrue(draft.conflictsWith(changed))

        // Loading the board again keeps it too.
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        assertEquals("Typed", viewModel.uiState.value.drafts.getValue(10L).title)

        gateway.lastListener!!.onEvent(RemoteEvent.CardDeleted(10L))
        assertTrue(viewModel.uiState.value.drafts.isEmpty())
    }

    @Test
    fun refusesEmptyAndTooLongTextsWithoutShorteningThem() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        viewModel.startEditing(10L)

        for ((title, description) in listOf("  " to "", "x".repeat(501) to "", "Task" to "x".repeat(20_001))) {
            viewModel.changeDraft(10L, title, description)
            viewModel.saveDraft(10L)
            assertNotNull(viewModel.uiState.value.commandError)
            assertEquals(description, viewModel.uiState.value.drafts.getValue(10L).description)
            viewModel.dismissCommandError()
        }

        assertTrue(gateway.calls.isEmpty())
    }

    @Test
    fun startsANewSessionOnceAndOnlyByTap() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        viewModel.selectTab(BoardTab.NEW_SESSION)
        val draft = NewSessionDraft(prompt = " Do it ", agentId = "gemini", listId = 1L)
        viewModel.changeNewSession(draft)

        // Not connected yet: refused and not kept for later.
        viewModel.startNewSession()
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        assertTrue(gateway.calls.isEmpty())

        // A lost request is not sent again, and what was typed stays.
        gateway.nextMutationResult = RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, "reset")
        viewModel.startNewSession()
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        assertEquals(listOf("startInList:1:gemini:Do it"), gateway.calls)
        assertEquals(draft, viewModel.uiState.value.newSession)
        assertEquals(BoardTab.NEW_SESSION, viewModel.uiState.value.tab)

        gateway.nextMutationResult = RemoteResult.Success(Unit)
        viewModel.startNewSession()
        assertEquals(2, gateway.calls.size)
        assertEquals(draft.copy(prompt = ""), viewModel.uiState.value.newSession)
        assertEquals(BoardTab.AGENTS, viewModel.uiState.value.tab)
    }

    @Test
    fun startsNoSessionWithoutAPromptAnAgentAndAList() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)

        for (draft in listOf(
            NewSessionDraft(prompt = "  ", agentId = "gemini", listId = 1L),
            NewSessionDraft(prompt = "Task", listId = 1L),
            NewSessionDraft(prompt = "Task", agentId = "gone", listId = 1L),
            NewSessionDraft(prompt = "Task", agentId = "gemini"),
            NewSessionDraft(prompt = "Task", agentId = "gemini", listId = 9L),
            NewSessionDraft(prompt = "x".repeat(20_001), agentId = "gemini", listId = 1L)
        )) {
            viewModel.changeNewSession(draft)
            viewModel.startNewSession()
        }

        assertTrue(gateway.calls.isEmpty())
    }

    @Test
    fun surfacesRefusedErrorAndDoesNotInvokeSuccess() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)

        gateway.nextMutationResult = RemoteResult.Refused("cardRunning", "cardRunning")
        var succeeded = false
        viewModel.startAgent(10L, "gemini", "") { succeeded = true }

        assertFalse(succeeded)
        assertEquals(
            "Ajan bu kartta çalışıyor. Önce durdur ya da bitmesini bekle.",
            viewModel.uiState.value.commandError
        )
    }

    @Test
    fun removesCardAndClosesOpenDetailCleanly() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        viewModel.openCard(10L)
        assertEquals(10L, viewModel.uiState.value.selection?.cardId)

        viewModel.removeCard(10L)

        assertEquals(listOf("remove:10"), gateway.calls)
        assertNull(viewModel.uiState.value.selection)
        assertNull(viewModel.uiState.value.commandError)
    }

    @Test
    fun neverQueuesOrResendsRemoveAfterDisconnectOrNetworkFailure() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        viewModel.openCard(10L)

        // Disconnected: rejected immediately and not queued.
        viewModel.removeCard(10L)
        assertTrue(gateway.calls.isEmpty())
        assertNotNull(viewModel.uiState.value.commandError)
        assertEquals(10L, viewModel.uiState.value.selection?.cardId)

        // Becoming connected does not send the earlier delete.
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        assertTrue(gateway.calls.isEmpty())

        // Network failure mid-flight: not retried on reconnect.
        gateway.nextMutationResult = RemoteResult.NetworkError(NetworkFailure.UNREACHABLE, "reset")
        viewModel.removeCard(10L)
        assertEquals(listOf("remove:10"), gateway.calls)
        assertTrue(viewModel.uiState.value.commandError!!.contains("otomatik"))
        assertEquals(10L, viewModel.uiState.value.selection?.cardId)

        gateway.nextMutationResult = RemoteResult.Success(Unit)
        gateway.lastListener!!.onClosed("socket closed")
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        assertEquals(listOf("remove:10"), gateway.calls)
    }

    @Test
    fun removeRefusalKeepsCardOpenAndShowsUnderstandableError() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        viewModel.openCard(10L)

        gateway.nextMutationResult = RemoteResult.Refused(null, "remove is not available remotely")
        viewModel.removeCard(10L)

        assertEquals(10L, viewModel.uiState.value.selection?.cardId)
        assertEquals(
            "Bilgisayardaki uygulama bu işlemi desteklemiyor. Uygulamayı güncelleyip yeniden başlat.",
            viewModel.uiState.value.commandError
        )
    }

    @Test
    fun handoffSendsOnceWhenConnectedAndRefusesWhenDisconnected() = runTest {
        val gateway = FakeRemoteGateway()
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)

        // Disconnected before Ready: refused and not queued.
        viewModel.handoffCard(10L, "gemini", "continue")
        assertTrue(gateway.calls.isEmpty())
        assertNotNull(viewModel.uiState.value.commandError)

        gateway.lastListener!!.onEvent(RemoteEvent.Ready)
        var succeeded = false
        viewModel.handoffCard(10L, "gemini", "continue") { succeeded = true }

        assertTrue(succeeded)
        assertEquals(listOf("handoff:10:gemini:continue"), gateway.calls)
        assertNull(viewModel.uiState.value.commandError)
    }

    @Test
    fun selectingSkillsTabLoadsSkillsAndRefreshQuotasCallsGateway() = runTest {
        val gateway = FakeRemoteGateway()
        gateway.nextSkillsResult = RemoteResult.Success(
            listOf(
                RemoteProviderSkills(
                    provider = "Claude",
                    color = "#d97706",
                    skills = listOf(RemoteSkill(name = "deploy", description = "Deploy app", scope = "global"))
                )
            )
        )
        val viewModel = BoardViewModel(createStoreWithServer(), gateway)
        gateway.lastListener!!.onEvent(RemoteEvent.Ready)

        viewModel.selectTab(BoardTab.SKILLS)
        assertEquals(listOf("getSkills"), gateway.calls)
        assertEquals(1, viewModel.uiState.value.skills?.size)
        assertFalse(viewModel.uiState.value.isLoadingSkills)

        viewModel.refreshQuotas()
        assertEquals(listOf("getSkills", "refreshQuotas"), gateway.calls)
        assertFalse(viewModel.uiState.value.quotasRefreshing)
    }
}
