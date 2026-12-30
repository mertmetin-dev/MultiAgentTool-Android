package com.multiagenttool.android.state

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.multiagenttool.android.BuildConfig
import com.multiagenttool.android.network.EventStreamHandle
import com.multiagenttool.android.network.EventStreamListener
import com.multiagenttool.android.network.RemoteClient
import com.multiagenttool.android.network.RemoteGateway
import com.multiagenttool.android.network.RemoteResult
import com.multiagenttool.android.network.ServiceDiscovery
import com.multiagenttool.android.protocol.DeviceInfo
import com.multiagenttool.android.protocol.ManualAddress
import com.multiagenttool.android.protocol.PairedServer
import com.multiagenttool.android.protocol.PairingPayload
import com.multiagenttool.android.protocol.RemoteEvent
import com.multiagenttool.android.protocol.RemoteSnapshot
import com.multiagenttool.android.protocol.withPreferredHost
import com.multiagenttool.android.security.PairingStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Base64

class BoardViewModel(
    private val pairingStore: PairingStore,
    private val remoteClient: RemoteGateway = RemoteClient(),
    private val discovery: ServiceDiscovery = ServiceDiscovery.None
) : ViewModel() {

    private val _uiState = MutableStateFlow(BoardUiState())
    val uiState: StateFlow<BoardUiState> = _uiState.asStateFlow()

    private var streamHandle: EventStreamHandle? = null
    private var reconnectJob: Job? = null
    private var historyJob: Job? = null
    private var skillsJob: Job? = null
    private var reconnectAttempt = 0
    private var resyncJob: Job? = null
    // Events that arrive while the board is loaded again. They are applied on top of what was loaded.
    private var resyncEvents: MutableList<RemoteEvent>? = null
    // Callbacks of a stream that was given up, also by cancelling it, must not touch the next one.
    private var generation = 0
    private var isInBackground = false
    // No screen of the app is visible. It can stay connected meanwhile.
    private var isHidden = false
    // A card to open once the board has been loaded.
    private var pendingCardId: Long? = null
    // Recently loaded images referenced in agent messages, keyed by "cardId:imageId".
    private val stepImageCache = object : LinkedHashMap<String, ByteArray?>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray?>?): Boolean = size > 40
    }

    init {
        val saved = pairingStore.load()
        if (saved != null) {
            _uiState.update { it.copy(server = saved, connection = ConnectionStatus.Connecting) }
            connectAndSync(saved)
        }
    }

    fun pairWithQr(rawQrText: String) {
        if (_uiState.value.pairingInProgress) return

        when (val parsed = PairingPayload.parse(rawQrText)) {
            is PairingPayload.ParseResult.Invalid -> {
                _uiState.update {
                    it.copy(bannerMessage = BoardTexts.describePairingParseError(parsed.reason))
                }
            }
            is PairingPayload.ParseResult.Success -> {
                performPairing(parsed.payload)
            }
        }
    }

    private fun performPairing(payload: PairingPayload) {
        _uiState.update { it.copy(pairingInProgress = true, bannerMessage = null) }
        viewModelScope.launch {
            val device = currentDeviceInfo()
            when (val result = remoteClient.pair(payload, device)) {
                is RemoteResult.Success -> {
                    pairingStore.save(result.value)
                    reconnectAttempt = 0
                    _uiState.update {
                        BoardUiState(
                            server = result.value,
                            connection = ConnectionStatus.Connecting
                        )
                    }
                    connectAndSync(result.value)
                }
                is RemoteResult.Refused -> {
                    _uiState.update {
                        it.copy(
                            pairingInProgress = false,
                            bannerMessage = BoardTexts.describeRemoteRefusal(result.code, result.message)
                        )
                    }
                }
                is RemoteResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            pairingInProgress = false,
                            bannerMessage = BoardTexts.describeNetworkError(result.reason)
                        )
                    }
                }
                RemoteResult.Unauthorized -> {
                    _uiState.update {
                        it.copy(
                            pairingInProgress = false,
                            bannerMessage = "Eşleştirme yetkisiz olarak reddedildi."
                        )
                    }
                }
            }
        }
    }

    fun selectList(listId: Long) {
        _uiState.update { it.copy(selectedListId = listId) }
    }

    fun selectTab(tab: BoardTab) {
        _uiState.update { it.copy(tab = tab) }
        if (tab == BoardTab.SKILLS && _uiState.value.skills == null && !_uiState.value.isLoadingSkills) {
            loadSkills()
        }
    }

    fun loadSkills() {
        val server = _uiState.value.server ?: return
        skillsJob?.cancel()
        _uiState.update { it.copy(isLoadingSkills = true, skillsError = null) }
        skillsJob = viewModelScope.launch {
            when (val result = remoteClient.getSkills(server)) {
                is RemoteResult.Success -> {
                    _uiState.update {
                        it.copy(skills = result.value, isLoadingSkills = false, skillsError = null)
                    }
                }
                RemoteResult.Unauthorized -> handleUnauthorized()
                is RemoteResult.Refused -> {
                    _uiState.update {
                        it.copy(
                            isLoadingSkills = false,
                            skillsError = BoardTexts.describeRemoteRefusal(result.code, result.message)
                        )
                    }
                }
                is RemoteResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            isLoadingSkills = false,
                            skillsError = BoardTexts.describeNetworkError(result.reason)
                        )
                    }
                }
            }
        }
    }

    fun refreshQuotas() {
        val state = _uiState.value
        val server = state.server ?: return
        if (state.quotasRefreshing) return
        if (state.connection !is ConnectionStatus.Connected) {
            _uiState.update { it.copy(commandError = BoardTexts.describeCommandDisconnected()) }
            return
        }
        _uiState.update { it.copy(quotasRefreshing = true) }
        viewModelScope.launch {
            when (val result = remoteClient.refreshQuotas(server)) {
                is RemoteResult.Success -> {
                    _uiState.update { it.copy(quotasRefreshing = false) }
                }
                RemoteResult.Unauthorized -> handleUnauthorized()
                is RemoteResult.Refused -> {
                    _uiState.update {
                        it.copy(
                            quotasRefreshing = false,
                            commandError = BoardTexts.describeRemoteRefusal(result.code, result.message)
                        )
                    }
                }
                is RemoteResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            quotasRefreshing = false,
                            commandError = BoardTexts.describeNetworkError(result.reason)
                        )
                    }
                }
            }
        }
    }

    fun changeNewSession(draft: NewSessionDraft) {
        _uiState.update { it.copy(newSession = draft) }
    }

    /** Only for a tap of the user. Like the other commands it is sent once, or not at all. */
    fun startNewSession() {
        val state = _uiState.value
        val draft = state.newSession
        val prompt = draft.prompt.trim()
        val agentId = draft.agentId?.takeIf { id -> state.agents.any { it.id == id } } ?: return
        val listId = draft.listId?.takeIf { id -> state.lists.any { it.id == id } } ?: return
        if (prompt.isEmpty()) return
        if (prompt.length > MAX_TEXT_LENGTH) {
            _uiState.update { it.copy(commandError = "Görev en fazla $MAX_TEXT_LENGTH karakter olabilir.") }
            return
        }
        runCommand(
            action = { server -> remoteClient.startInList(server, listId, agentId, prompt) },
            onSuccess = {
                _uiState.update {
                    // As on the desktop, the agent and the project stay for the next one.
                    val next = if (it.newSession.prompt == draft.prompt) it.newSession.copy(prompt = "") else it.newSession
                    it.copy(newSession = next, tab = BoardTab.AGENTS)
                }
            }
        )
    }

    fun toggleHiddenLists() {
        _uiState.update { it.copy(showHiddenLists = !it.showHiddenLists) }
    }

    fun openCard(cardId: Long) {
        val server = _uiState.value.server ?: return
        _uiState.update { BoardReducer.onCardSelected(it, cardId) }
        loadCardHistory(server, cardId)
    }

    /** For a tap on a notification, which can come before the board is there. */
    fun openCardWhenLoaded(cardId: Long) {
        if (cardId in _uiState.value.cards) {
            openCard(cardId)
        } else {
            pendingCardId = cardId
        }
    }

    fun closeCard() {
        historyJob?.cancel()
        _uiState.update { BoardReducer.onCardSelected(it, null) }
    }

    suspend fun loadStepImage(cardId: Long, imageId: String): ByteArray? {
        val key = "$cardId:$imageId"
        synchronized(stepImageCache) {
            if (key in stepImageCache) {
                return stepImageCache[key]
            }
        }

        val server = _uiState.value.server ?: return null
        return when (val result = remoteClient.getStepImage(server, cardId, imageId)) {
            is RemoteResult.Success -> {
                val bytes = withContext(Dispatchers.Default) { decodeImageDataUrl(result.value) }
                synchronized(stepImageCache) { stepImageCache[key] = bytes }
                bytes
            }
            RemoteResult.Unauthorized -> {
                handleUnauthorized()
                null
            }
            is RemoteResult.Refused -> {
                synchronized(stepImageCache) { stepImageCache[key] = null }
                null
            }
            is RemoteResult.NetworkError -> null
        }
    }

    fun refreshNow() {
        val server = _uiState.value.server ?: return
        reconnectAttempt = 0
        connectAndSync(server)
    }

    /**
     * Android may freeze the app and drop its sockets without a word, so nothing stays open in the
     * background, unless a foreground service keeps the app running. Commands already on their way
     * are neither cancelled nor sent again.
     */
    fun onBackground(keepConnected: Boolean = false) {
        isHidden = true
        if (keepConnected) return
        isInBackground = true
        if (_uiState.value.server == null) return
        stopConnection()
        _uiState.update { it.copy(connection = ConnectionStatus.Reconnecting(null)) }
    }

    /** The service that kept the app running has ended. */
    fun onServiceStopped() {
        if (isHidden) onBackground()
    }

    /** Also loads again after staying connected, because a connection can die without a word. */
    fun onForeground() {
        if (!isHidden) return
        isHidden = false
        isInBackground = false
        refreshNow()
    }

    /** Connects to an address the user typed in. It is only kept if the paired computer answers there. */
    fun connectToAddress(input: String) {
        val server = _uiState.value.server ?: return
        val address = ManualAddress.parse(input, server.port)
        if (address == null) {
            _uiState.update { it.copy(commandError = BoardTexts.describeInvalidAddress()) }
            return
        }

        stopConnection()
        _uiState.update {
            it.copy(connection = ConnectionStatus.Reconnecting(null), commandError = null)
        }
        reconnectJob = viewModelScope.launch {
            val candidate = server.copy(hosts = listOf(address.host), port = address.port)
            when (val result = remoteClient.load(candidate)) {
                is RemoteResult.Success -> {
                    reconnectAttempt = 0
                    val moved = server.withPreferredHost(address.host).copy(port = address.port)
                    saveServer(moved)
                    connectAndSync(moved)
                }
                RemoteResult.Unauthorized -> handleUnauthorized()
                is RemoteResult.Refused -> {
                    _uiState.update {
                        it.copy(commandError = BoardTexts.describeRemoteRefusal(result.code, result.message))
                    }
                    connectAndSync(server)
                }
                is RemoteResult.NetworkError -> {
                    _uiState.update {
                        it.copy(commandError = BoardTexts.describeNetworkError(result.reason))
                    }
                    connectAndSync(server)
                }
            }
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun dismissCommandError() {
        _uiState.update { it.copy(commandError = null) }
    }

    fun createCard(listId: Long, title: String, onSuccess: () -> Unit = {}) {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(commandError = "Kart başlığı boş olamaz.") }
            return
        }
        runCommand(
            action = { server -> remoteClient.createCard(server, listId, trimmed.take(MAX_TITLE_LENGTH)) },
            onSuccess = onSuccess
        )
    }

    fun startEditing(cardId: Long) {
        _uiState.update {
            val card = it.cards[cardId] ?: return@update it
            if (cardId in it.drafts) return@update it
            it.copy(drafts = it.drafts + (cardId to CardDraft(card.title, card.description)))
        }
    }

    fun changeDraft(cardId: Long, title: String, description: String) {
        _uiState.update {
            val draft = it.drafts[cardId] ?: return@update it
            it.copy(drafts = it.drafts + (cardId to draft.copy(title = title, description = description)))
        }
    }

    fun cancelEditing(cardId: Long) {
        _uiState.update { it.copy(drafts = it.drafts - cardId, commandError = null) }
    }

    /** Sends only the texts the user changed. The draft stays until the computer has saved it. */
    fun saveDraft(cardId: Long) {
        val draft = _uiState.value.drafts[cardId] ?: return
        // As on the desktop, a title has one line and both texts are trimmed.
        val title = draft.title.replace('\n', ' ').trim().takeIf { draft.title != draft.baseTitle }
        val description = draft.description.trim().takeIf { draft.description != draft.baseDescription }
        if (title == null && description == null) {
            cancelEditing(cardId)
            return
        }
        // Refused here rather than shortened, so nothing the user typed gets lost.
        val problem = when {
            title != null && title.isEmpty() -> "Kart başlığı boş olamaz."
            title != null && title.length > MAX_TITLE_LENGTH ->
                "Başlık en fazla $MAX_TITLE_LENGTH karakter olabilir."
            description != null && description.length > MAX_TEXT_LENGTH ->
                "Ayrıntılar en fazla $MAX_TEXT_LENGTH karakter olabilir."
            else -> null
        }
        if (problem != null) {
            _uiState.update { it.copy(commandError = problem) }
            return
        }
        runCommand(
            action = { server -> remoteClient.editText(server, cardId, title, description) },
            onSuccess = {
                _uiState.update {
                    val now = it.drafts[cardId]
                    // Text typed while the request was on its way is kept.
                    if (now?.title == draft.title && now.description == draft.description) {
                        it.copy(drafts = it.drafts - cardId)
                    } else {
                        it
                    }
                }
            }
        )
    }

    fun moveCard(cardId: Long, targetListId: Long, index: Int, onSuccess: () -> Unit = {}) {
        val safeIndex = index.coerceAtLeast(0)
        runCommand(
            action = { server -> remoteClient.moveCard(server, cardId, targetListId, safeIndex) },
            onSuccess = onSuccess
        )
    }

    fun setCardDone(cardId: Long, isDone: Boolean) {
        runCommand(
            action = { server -> remoteClient.setDone(server, cardId, isDone) }
        )
    }

    fun setCardArchived(cardId: Long, isArchived: Boolean) {
        runCommand(
            action = { server -> remoteClient.setArchived(server, cardId, isArchived) }
        )
    }

    /** Only for a tap of the user. Never queued or resent after a lost connection. */
    fun removeCard(cardId: Long) {
        runCommand(
            action = { server -> remoteClient.removeCard(server, cardId) },
            onSuccess = {
                if (_uiState.value.selection?.cardId == cardId) {
                    closeCard()
                }
            }
        )
    }

    fun startAgent(cardId: Long, agentId: String, note: String, onSuccess: () -> Unit = {}) {
        runCommand(
            action = { server -> remoteClient.startAgent(server, cardId, agentId, note.take(MAX_TEXT_LENGTH)) },
            onSuccess = onSuccess
        )
    }

    fun handoffCard(cardId: Long, agentId: String, note: String, onSuccess: () -> Unit = {}) {
        runCommand(
            action = { server -> remoteClient.handoff(server, cardId, agentId, note.take(MAX_TEXT_LENGTH)) },
            onSuccess = onSuccess
        )
    }

    fun orchestrateCard(cardId: Long, note: String, onSuccess: () -> Unit = {}) {
        runCommand(
            action = { server -> remoteClient.orchestrateCard(server, cardId, note.take(MAX_TEXT_LENGTH)) },
            onSuccess = onSuccess
        )
    }

    fun replyToCard(cardId: Long, text: String, onSuccess: () -> Unit = {}) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        runCommand(
            action = { server -> remoteClient.reply(server, cardId, text.take(MAX_TEXT_LENGTH)) },
            onSuccess = onSuccess
        )
    }

    fun stopCard(cardId: Long) {
        runCommand(
            action = { server -> remoteClient.stop(server, cardId) }
        )
    }

    fun decideNote(decisionId: Long, isApproved: Boolean) {
        runCommand(
            action = { server -> remoteClient.decide(server, decisionId, isApproved) }
        )
    }

    /** Only for a tap of the user. The computer refuses a request that was answered meanwhile. */
    fun answerRequest(requestId: Long, isApproved: Boolean) {
        runCommand(
            action = { server -> remoteClient.decide(server, requestId, isApproved) }
        )
    }

    fun allowRequestAlways(requestId: Long) {
        runCommand(
            action = { server -> remoteClient.allowAlways(server, requestId) }
        )
    }

    /**
     * Executes a single-shot user-initiated command.
     * Never queues commands while disconnected and never resends them after reconnection.
     */
    private fun runCommand(
        action: suspend (PairedServer) -> RemoteResult<Unit>,
        onSuccess: () -> Unit = {}
    ) {
        val current = _uiState.value
        val server = current.server ?: return
        if (current.commandInProgress) return
        if (current.connection !is ConnectionStatus.Connected) {
            _uiState.update { it.copy(commandError = BoardTexts.describeCommandDisconnected()) }
            return
        }

        _uiState.update { it.copy(commandInProgress = true, commandError = null) }
        viewModelScope.launch {
            when (val result = action(server)) {
                is RemoteResult.Success -> {
                    _uiState.update { it.copy(commandInProgress = false, commandError = null) }
                    onSuccess()
                }
                RemoteResult.Unauthorized -> handleUnauthorized()
                is RemoteResult.Refused -> {
                    _uiState.update {
                        it.copy(
                            commandInProgress = false,
                            commandError = BoardTexts.describeRemoteRefusal(result.code, result.message)
                        )
                    }
                }
                is RemoteResult.NetworkError -> {
                    _uiState.update {
                        it.copy(
                            commandInProgress = false,
                            commandError = BoardTexts.describeCommandNetworkError(result.reason)
                        )
                    }
                }
            }
        }
    }

    fun unpairLocally() {
        stopConnection()
        synchronized(stepImageCache) { stepImageCache.clear() }
        pairingStore.clear()
        _uiState.value = BoardUiState(
            connection = ConnectionStatus.Unpaired,
            bannerMessage = "Bu cihazdaki eşleşme kaldırıldı."
        )
    }

    private fun connectAndSync(server: PairedServer) {
        stopConnection()
        if (isInBackground) return
        _uiState.update {
            it.copy(
                connection = when {
                    // Keeps the reason, and with it the way to type an address, during a new attempt.
                    it.connection is ConnectionStatus.Reconnecting -> it.connection
                    it.isLoaded -> ConnectionStatus.Reconnecting(null)
                    else -> ConnectionStatus.Connecting
                }
            )
        }

        reconnectJob = viewModelScope.launch {
            var target = server
            var loadResult = remoteClient.load(server)
            if (loadResult is RemoteResult.NetworkError) {
                findMovedServer(server)?.let { (moved, result) ->
                    target = moved
                    loadResult = result
                }
            }

            when (val loadResult = loadResult) {
                is RemoteResult.Success -> {
                    reconnectAttempt = 0
                    _uiState.update { current ->
                        BoardReducer.onSnapshotLoaded(current, loadResult.value).copy(
                            bannerMessage = null
                        )
                    }
                    openPendingCard()
                    openStream(target)
                }
                RemoteResult.Unauthorized -> handleUnauthorized()
                is RemoteResult.Refused -> {
                    scheduleReconnect(target, BoardTexts.describeRemoteRefusal(loadResult.code, loadResult.message))
                }
                is RemoteResult.NetworkError -> {
                    scheduleReconnect(target, BoardTexts.describeNetworkError(loadResult.reason))
                }
            }
        }
    }

    private fun openPendingCard() {
        val cardId = pendingCardId ?: return
        pendingCardId = null
        if (cardId in _uiState.value.cards) openCard(cardId)
    }

    /**
     * Looks for the computer at a new address. Only an address that passes the certificate check of
     * the pairing answers with anything but a network error.
     */
    private suspend fun findMovedServer(
        server: PairedServer
    ): Pair<PairedServer, RemoteResult<RemoteSnapshot>>? {
        for (host in discovery.discover(server.port)) {
            if (host in server.hosts) continue
            val result = remoteClient.load(server.copy(hosts = listOf(host)))
            if (result is RemoteResult.NetworkError) continue

            if (result !is RemoteResult.Success) return server to result
            val moved = server.withPreferredHost(host)
            saveServer(moved)
            return moved to result
        }
        return null
    }

    private fun saveServer(server: PairedServer) {
        pairingStore.save(server)
        _uiState.update { it.copy(server = server) }
    }

    /**
     * Loads the board again once the stream runs, because what happened between the first load and
     * the stream is in neither of them.
     */
    private fun resync(server: PairedServer) {
        resyncJob?.cancel()
        val events = mutableListOf<RemoteEvent>()
        resyncEvents = events
        resyncJob = viewModelScope.launch {
            when (val loaded = remoteClient.load(server)) {
                is RemoteResult.Success -> {
                    val cardId = _uiState.value.selection?.cardId
                    val history = cardId?.let { remoteClient.getSessions(server, it) }
                    _uiState.update { current ->
                        var next = BoardReducer.onSnapshotLoaded(current, loaded.value)
                        if (cardId != null && history is RemoteResult.Success) {
                            next = BoardReducer.onHistoryLoaded(next, cardId, history.value)
                        }
                        events.fold(next, BoardReducer::onEvent)
                            .copy(connection = ConnectionStatus.Connected, bannerMessage = null)
                    }
                    resyncEvents = null
                    // Shows why the history of the open card could not be read.
                    if (cardId != null && history !is RemoteResult.Success) {
                        loadCardHistory(server, cardId)
                    }
                }
                RemoteResult.Unauthorized -> handleUnauthorized()
                is RemoteResult.Refused -> {
                    scheduleReconnect(server, BoardTexts.describeRemoteRefusal(loaded.code, loaded.message))
                }
                is RemoteResult.NetworkError -> {
                    scheduleReconnect(server, BoardTexts.describeNetworkError(loaded.reason))
                }
            }
        }
    }

    private fun openStream(server: PairedServer) {
        streamHandle?.cancel()
        val current = generation
        streamHandle = remoteClient.openEventStream(
            server = server,
            listener = object : EventStreamListener {
                override fun onEvent(event: RemoteEvent) {
                    viewModelScope.launch {
                        if (current != generation) return@launch
                        if (event is RemoteEvent.Ready) {
                            reconnectAttempt = 0
                            resync(server)
                        } else {
                            if (event is RemoteEvent.CardDeleted && _uiState.value.selection?.cardId == event.cardId) {
                                historyJob?.cancel()
                            }
                            resyncEvents?.add(event)
                            _uiState.update { BoardReducer.onEvent(it, event) }
                        }
                    }
                }

                override fun onUnauthorized() {
                    viewModelScope.launch {
                        if (current == generation) handleUnauthorized()
                    }
                }

                override fun onClosed(reason: String?) {
                    viewModelScope.launch {
                        if (current == generation && _uiState.value.server == server) {
                            scheduleReconnect(server, reason)
                        }
                    }
                }
            }
        )
    }

    private fun loadCardHistory(server: PairedServer, cardId: Long) {
        historyJob?.cancel()
        historyJob = viewModelScope.launch {
            when (val result = remoteClient.getSessions(server, cardId)) {
                is RemoteResult.Success -> {
                    _uiState.update { BoardReducer.onHistoryLoaded(it, cardId, result.value) }
                }
                RemoteResult.Unauthorized -> handleUnauthorized()
                is RemoteResult.Refused -> {
                    _uiState.update {
                        BoardReducer.onHistoryError(
                            it,
                            cardId,
                            BoardTexts.describeRemoteRefusal(result.code, result.message)
                        )
                    }
                }
                is RemoteResult.NetworkError -> {
                    _uiState.update {
                        BoardReducer.onHistoryError(
                            it,
                            cardId,
                            BoardTexts.describeNetworkError(result.reason)
                        )
                    }
                }
            }
        }
    }

    private fun scheduleReconnect(server: PairedServer, detail: String?) {
        closeStream()
        _uiState.update { it.copy(connection = ConnectionStatus.Reconnecting(detail)) }

        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            val delayMillis = (1_000L shl reconnectAttempt.coerceAtMost(4)).coerceAtMost(15_000L)
            reconnectAttempt++
            delay(delayMillis)
            if (_uiState.value.server == server) {
                connectAndSync(server)
            }
        }
    }

    private fun handleUnauthorized() {
        stopConnection()
        synchronized(stepImageCache) { stepImageCache.clear() }
        pairingStore.clear()
        _uiState.value = BoardUiState(
            connection = ConnectionStatus.Unpaired,
            bannerMessage = "Masaüstü uygulamasında eşleşme kaldırıldı. Tekrar bağlanmak için yeni QR kodu okut."
        )
    }

    private fun stopConnection() {
        reconnectJob?.cancel()
        reconnectJob = null
        historyJob?.cancel()
        historyJob = null
        skillsJob?.cancel()
        skillsJob = null
        closeStream()
    }

    private fun closeStream() {
        generation++
        resyncJob?.cancel()
        resyncJob = null
        resyncEvents = null
        streamHandle?.cancel()
        streamHandle = null
    }

    override fun onCleared() {
        stopConnection()
        super.onCleared()
    }

    private fun currentDeviceInfo(): DeviceInfo {
        val brand = Build.BRAND.orEmpty().ifBlank { "Android" }
        val model = Build.MODEL.orEmpty().ifBlank { "Device" }
        val name = if (model.startsWith(brand, ignoreCase = true)) model else "$brand $model"
        return DeviceInfo(
            name = name.take(100),
            brand = brand.take(100),
            model = model.take(100),
            androidVersion = Build.VERSION.RELEASE.orEmpty().ifBlank { Build.VERSION.SDK_INT.toString() },
            appVersion = BuildConfig.VERSION_NAME
        )
    }

    class Factory(
        private val pairingStore: PairingStore,
        private val discovery: ServiceDiscovery
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BoardViewModel(pairingStore = pairingStore, discovery = discovery) as T
        }
    }

    companion object {
        private const val MAX_TITLE_LENGTH = 500
        private const val MAX_TEXT_LENGTH = 20_000

        internal fun decodeImageDataUrl(dataUrl: String): ByteArray? {
            if (!dataUrl.startsWith("data:image/", ignoreCase = true)) return null
            val comma = dataUrl.indexOf(',')
            if (comma <= 0 || comma >= dataUrl.length - 1) return null
            val header = dataUrl.substring(0, comma)
            if (!header.endsWith(";base64", ignoreCase = true)) return null
            return try {
                Base64.getDecoder().decode(dataUrl.substring(comma + 1))
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}
