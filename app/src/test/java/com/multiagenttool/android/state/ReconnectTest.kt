package com.multiagenttool.android.state

import com.multiagenttool.android.network.EventStreamHandle
import com.multiagenttool.android.network.EventStreamListener
import com.multiagenttool.android.network.NetworkFailure
import com.multiagenttool.android.network.RemoteGateway
import com.multiagenttool.android.network.RemoteResult
import com.multiagenttool.android.network.ServiceDiscovery
import com.multiagenttool.android.protocol.DeviceInfo
import com.multiagenttool.android.protocol.ManualAddress
import com.multiagenttool.android.protocol.PairedServer
import com.multiagenttool.android.protocol.PairingPayload
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.RemoteEvent
import com.multiagenttool.android.protocol.RemoteHistory
import com.multiagenttool.android.protocol.RemoteProviderSkills
import com.multiagenttool.android.protocol.RemoteSnapshot
import com.multiagenttool.android.protocol.withPreferredHost
import com.multiagenttool.android.security.CryptoBox
import com.multiagenttool.android.security.KeyValueBackend
import com.multiagenttool.android.security.PairingStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ReconnectTest {

    private val dispatcher = StandardTestDispatcher()
    private val saved = PairedServer(listOf("192.168.1.10", "mac.local"), 47821, "f".repeat(43), "token", "Mac")
    private val gateway = FakeGateway()
    private val store = PairingStore(MemoryBackend(), PlainCrypto()).apply { save(saved) }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `board is loaded again when the stream is ready and events of that time stay`() = runTest(dispatcher) {
        val viewModel = BoardViewModel(store, gateway)
        runCurrent()
        val answer = CompletableDeferred<Unit>()
        gateway.gate = answer
        gateway.listeners.last().onEvent(RemoteEvent.Ready)
        runCurrent()
        // Arrives while the second load is still on its way, and is not in its answer.
        gateway.listeners.last().onEvent(RemoteEvent.Card(card(2)))
        runCurrent()
        answer.complete(Unit)
        runCurrent()

        assertEquals(ConnectionStatus.Connected, viewModel.uiState.value.connection)
        assertEquals(setOf(1L, 2L), viewModel.uiState.value.cards.keys)
        assertEquals(2, gateway.loadedHosts.size)
    }

    @Test
    fun `a stream that was given up does not disturb the next one`() = runTest(dispatcher) {
        val viewModel = BoardViewModel(store, gateway)
        connect()
        val old = gateway.listeners.single()
        viewModel.refreshNow()
        old.onClosed("canceled")
        connect()

        assertEquals(ConnectionStatus.Connected, viewModel.uiState.value.connection)
        assertEquals(2, gateway.listeners.size)
    }

    @Test
    fun `nothing runs in the background and the board is loaded again afterwards`() = runTest(dispatcher) {
        val viewModel = BoardViewModel(store, gateway)
        connect()
        viewModel.onBackground()
        gateway.listeners.last().onClosed("canceled")
        advanceTimeBy(120_000)
        runCurrent()
        val loads = gateway.loadedHosts.size
        assertEquals(1, gateway.cancelled)

        viewModel.onForeground()
        connect()
        assertEquals(loads + 2, gateway.loadedHosts.size)
        assertEquals(ConnectionStatus.Connected, viewModel.uiState.value.connection)
        assertEquals(emptyList<String>(), gateway.commands)
    }

    @Test
    fun `it stays connected in the background for the service, until the service stops`() = runTest(dispatcher) {
        val viewModel = BoardViewModel(store, gateway)
        connect()
        viewModel.onBackground(keepConnected = true)
        assertEquals(0, gateway.cancelled)
        assertEquals(ConnectionStatus.Connected, viewModel.uiState.value.connection)

        viewModel.onServiceStopped()
        assertEquals(1, gateway.cancelled)

        viewModel.onForeground()
        connect()
        assertEquals(ConnectionStatus.Connected, viewModel.uiState.value.connection)
        assertEquals(emptyList<String>(), gateway.commands)
    }

    @Test
    fun `a card of a notification is opened once the board is loaded`() = runTest(dispatcher) {
        val viewModel = BoardViewModel(store, gateway)
        viewModel.openCardWhenLoaded(1)
        connect()

        assertEquals(1L, viewModel.uiState.value.selection?.cardId)
        viewModel.onBackground()
    }

    @Test
    fun `a new address found in the network is kept once the computer answers there`() = runTest(dispatcher) {
        gateway.reachable = "192.168.1.55"
        BoardViewModel(store, gateway, ServiceDiscovery { listOf("192.168.1.66", "192.168.1.55") })
        runCurrent()

        assertEquals(listOf("192.168.1.55", "192.168.1.10", "mac.local"), store.load()?.hosts)
        assertEquals(1, gateway.listeners.size)
    }

    @Test
    fun `an address where the certificate does not match is not kept`() = runTest(dispatcher) {
        gateway.reachable = null
        gateway.failure = NetworkFailure.TLS_MISMATCH
        val viewModel = BoardViewModel(store, gateway, ServiceDiscovery { listOf("192.168.1.66") })
        runCurrent()
        viewModel.connectToAddress("192.168.1.77")
        runCurrent()

        assertEquals(saved.hosts, store.load()?.hosts)
        assertEquals(0, gateway.listeners.size)
        viewModel.onBackground()
    }

    @Test
    fun `a typed address has to be in the local network`() {
        assertEquals(ManualAddress("192.168.1.20", 47821), ManualAddress.parse(" 192.168.1.20 ", 47821))
        assertEquals(ManualAddress("10.0.0.2", 5000), ManualAddress.parse("10.0.0.2:5000", 47821))
        for (input in listOf("8.8.8.8", "example.com", "192.168.1.20:0", "192.168.1.20:x", "a:b:c", "")) {
            assertNull(input, ManualAddress.parse(input, 47821))
        }
    }

    @Test
    fun `old addresses are dropped before the local name`() {
        var server = saved
        for (i in 1..10) server = server.withPreferredHost("10.0.0.$i")

        assertEquals("10.0.0.10", server.hosts.first())
        assertEquals("mac.local", server.hosts.last())
        assertEquals(6, server.hosts.size)
    }

    private fun TestScope.connect() {
        runCurrent()
        gateway.listeners.last().onEvent(RemoteEvent.Ready)
        runCurrent()
    }

    private fun card(id: Long) = RemoteCard(id = id, listId = 1, title = "Card $id")

    private inner class FakeGateway : RemoteGateway {
        // Null when the computer is nowhere to be found.
        var reachable: String? = "192.168.1.10"
        var failure = NetworkFailure.UNREACHABLE
        var gate: CompletableDeferred<Unit>? = null
        var cancelled = 0
        val loadedHosts = mutableListOf<List<String>>()
        val listeners = mutableListOf<EventStreamListener>()
        val commands = mutableListOf<String>()

        override suspend fun load(server: PairedServer): RemoteResult<RemoteSnapshot> {
            loadedHosts.add(server.hosts)
            gate?.await()
            return if (reachable in server.hosts) {
                RemoteResult.Success(RemoteSnapshot(cards = listOf(card(1))))
            } else {
                RemoteResult.NetworkError(failure, "")
            }
        }

        override fun openEventStream(server: PairedServer, listener: EventStreamListener): EventStreamHandle {
            listeners.add(listener)
            return object : EventStreamHandle {
                override fun cancel() {
                    cancelled++
                }
            }
        }

        override suspend fun getSessions(server: PairedServer, cardId: Long): RemoteResult<List<RemoteHistory>> =
            RemoteResult.Success(emptyList())

        private fun command(name: String): RemoteResult<Unit> {
            commands.add(name)
            return RemoteResult.Success(Unit)
        }

        override suspend fun pair(payload: PairingPayload, device: DeviceInfo): RemoteResult<PairedServer> =
            RemoteResult.Success(saved)
        override suspend fun createCard(server: PairedServer, listId: Long, title: String) = command("create")
        override suspend fun moveCard(server: PairedServer, cardId: Long, listId: Long, index: Int) = command("move")
        override suspend fun setDone(server: PairedServer, cardId: Long, isDone: Boolean) = command("setDone")
        override suspend fun setArchived(server: PairedServer, cardId: Long, isArchived: Boolean) = command("setArchived")
        override suspend fun editText(server: PairedServer, cardId: Long, title: String?, description: String?) = command("editText")
        override suspend fun removeCard(server: PairedServer, cardId: Long) = command("remove")
        override suspend fun startAgent(server: PairedServer, cardId: Long, agentId: String, note: String) = command("start")
        override suspend fun handoff(server: PairedServer, cardId: Long, agentId: String, note: String) = command("handoff")
        override suspend fun orchestrateCard(server: PairedServer, cardId: Long, note: String) = command("orchestrate")
        override suspend fun reply(server: PairedServer, cardId: Long, text: String) = command("reply")
        override suspend fun stop(server: PairedServer, cardId: Long) = command("stop")
        override suspend fun startInList(server: PairedServer, listId: Long, agentId: String, prompt: String) =
            command("startInList")
        override suspend fun decide(server: PairedServer, decisionId: Long, isApproved: Boolean) = command("decide")
        override suspend fun allowAlways(server: PairedServer, decisionId: Long) = command("allowAlways")
        override suspend fun refreshQuotas(server: PairedServer) = command("refreshQuotas")
        override suspend fun getSkills(server: PairedServer): RemoteResult<List<RemoteProviderSkills>> =
            RemoteResult.Success(emptyList())
        override suspend fun getStepImage(server: PairedServer, cardId: Long, imageId: String): RemoteResult<String> =
            RemoteResult.Refused(null, "not found")
    }

    private class MemoryBackend : KeyValueBackend {
        private val values = mutableMapOf<String, String>()
        override fun read(key: String): String? = values[key]
        override fun write(key: String, value: String) {
            values[key] = value
        }
        override fun remove(key: String) {
            values.remove(key)
        }
    }

    private class PlainCrypto : CryptoBox {
        override fun encrypt(plaintext: ByteArray) = plaintext
        override fun decrypt(ciphertext: ByteArray) = ciphertext
        override fun deleteKey() = Unit
    }
}
