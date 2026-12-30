package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.Orchestration
import com.multiagenttool.android.protocol.PairedServer
import com.multiagenttool.android.protocol.ProviderQuota
import com.multiagenttool.android.protocol.RemoteAgent
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.RemoteEvent
import com.multiagenttool.android.protocol.RemoteHistory
import com.multiagenttool.android.protocol.RemoteList
import com.multiagenttool.android.protocol.RemoteProviderSkills
import com.multiagenttool.android.protocol.RemoteSnapshot
import com.multiagenttool.android.protocol.RemoteStep
import com.multiagenttool.android.protocol.SessionView

sealed interface ConnectionStatus {
    data object Unpaired : ConnectionStatus
    data object Connecting : ConnectionStatus
    data object Connected : ConnectionStatus
    data class Reconnecting(val detail: String?) : ConnectionStatus
}

data class CardSelection(
    val cardId: Long,
    val history: List<RemoteHistory>? = null,
    val isLoadingHistory: Boolean = true,
    val historyError: String? = null,
    val pendingSteps: List<RemoteStep> = emptyList()
)

/**
 * Texts of a card the user is editing. The base is what the card said when the field was last
 * untouched, so a change from elsewhere never replaces typed text.
 */
data class CardDraft(
    val baseTitle: String,
    val baseDescription: String,
    val title: String = baseTitle,
    val description: String = baseDescription
) {
    /** Untouched fields follow the card. */
    fun follow(card: RemoteCard): CardDraft = copy(
        baseTitle = if (title == baseTitle) card.title else baseTitle,
        title = if (title == baseTitle) card.title else title,
        baseDescription = if (description == baseDescription) card.description else baseDescription,
        description = if (description == baseDescription) card.description else description
    )

    /** Whether saving would replace a text that was changed elsewhere meanwhile. */
    fun conflictsWith(card: RemoteCard): Boolean =
        (card.title != baseTitle && card.title != title.trim()) ||
            (card.description != baseDescription && card.description != description.trim())
}

/** The entries of the menu, in the order of the desktop. */
enum class BoardTab(val title: String) {
    NEW_SESSION("Yeni session"),
    BOARD("Yapılacaklar"),
    AGENTS("Ajanlar"),
    SKILLS("Skiller")
}

/** What is filled in on the new session page. It stays while the user looks at another page. */
data class NewSessionDraft(
    val prompt: String = "",
    val agentId: String? = null,
    val listId: Long? = null
)

data class BoardUiState(
    val server: PairedServer? = null,
    val connection: ConnectionStatus = ConnectionStatus.Unpaired,
    val isLoaded: Boolean = false,
    val lists: List<RemoteList> = emptyList(),
    val agents: List<RemoteAgent> = emptyList(),
    val cards: Map<Long, RemoteCard> = emptyMap(),
    val order: Map<Long, List<Long>> = emptyMap(),
    val currentSteps: Map<Long, String> = emptyMap(),
    val orchestrations: List<Orchestration> = emptyList(),
    val quotas: Map<String, ProviderQuota> = emptyMap(),
    val quotasRefreshing: Boolean = false,
    val skills: List<RemoteProviderSkills>? = null,
    val isLoadingSkills: Boolean = false,
    val skillsError: String? = null,
    val selectedListId: Long? = null,
    val tab: BoardTab = BoardTab.BOARD,
    val newSession: NewSessionDraft = NewSessionDraft(),
    val showHiddenLists: Boolean = false,
    val selection: CardSelection? = null,
    // Unsaved edits by card. They stay while the user is elsewhere or the connection is lost.
    val drafts: Map<Long, CardDraft> = emptyMap(),
    val pairingInProgress: Boolean = false,
    val commandInProgress: Boolean = false,
    val commandError: String? = null,
    val bannerMessage: String? = null
)

/**
 * Pure state transitions mirroring the desktop renderer's boardState.ts.
 */
object BoardReducer {

    fun onSnapshotLoaded(state: BoardUiState, snapshot: RemoteSnapshot): BoardUiState {
        var next = state.copy(
            isLoaded = true,
            lists = snapshot.lists,
            agents = snapshot.agents,
            cards = emptyMap(),
            order = emptyMap(),
            orchestrations = snapshot.orchestrations
        )
        for (card in snapshot.cards) {
            next = placeCard(next, card)
        }
        val validSelected = next.selectedListId?.takeIf { id -> next.lists.any { it.id == id } }
        val defaultListId = validSelected
            ?: next.lists.firstOrNull { !it.isHidden }?.id
            ?: next.lists.firstOrNull()?.id

        val selection = next.selection?.takeIf { it.cardId in next.cards }
        return next.copy(selectedListId = defaultListId, selection = selection)
    }

    fun onEvent(state: BoardUiState, event: RemoteEvent): BoardUiState {
        if (!state.isLoaded) return state
        return when (event) {
            RemoteEvent.Ready,
            is RemoteEvent.Unknown -> state

            is RemoteEvent.Lists -> {
                val selected = state.selectedListId?.takeIf { id -> event.lists.any { it.id == id } }
                    ?: event.lists.firstOrNull { !it.isHidden }?.id
                    ?: event.lists.firstOrNull()?.id
                state.copy(lists = event.lists, selectedListId = selected)
            }

            is RemoteEvent.Card -> placeCard(state, event.card)

            is RemoteEvent.CardDeleted -> {
                val remainingCards = state.cards - event.cardId
                val remainingOrder = withoutCard(state.order, event.cardId)
                val selection = if (state.selection?.cardId == event.cardId) null else state.selection
                state.copy(
                    cards = remainingCards,
                    order = remainingOrder,
                    currentSteps = state.currentSteps - event.cardId,
                    drafts = state.drafts - event.cardId,
                    selection = selection
                )
            }

            is RemoteEvent.Decisions -> {
                val existing = state.cards[event.cardId] ?: return state
                val updated = existing.copy(
                    waitingDecisions = event.waitingDecisions,
                    decisions = event.decisions,
                    requests = event.requests
                )
                state.copy(cards = state.cards + (existing.id to updated))
            }

            is RemoteEvent.Orchestrations -> state.copy(orchestrations = event.orchestrations)

            is RemoteEvent.Session -> {
                val existing = state.cards[event.session.cardId] ?: return state
                val updatedCard = existing.copy(session = event.session)
                val nextCards = state.cards + (existing.id to updatedCard)
                val nextSelection = state.selection?.let { sel ->
                    if (sel.cardId == existing.id && sel.history != null) {
                        sel.copy(history = applySession(sel.history, event.session))
                    } else {
                        sel
                    }
                }
                val nextSteps = if (event.session.state != "running") {
                    state.currentSteps - existing.id
                } else {
                    state.currentSteps
                }
                state.copy(cards = nextCards, currentSteps = nextSteps, selection = nextSelection)
            }

            is RemoteEvent.Step -> {
                val step = event.step
                val nextCurrentSteps = if (step.kind == "user") {
                    state.currentSteps
                } else {
                    state.currentSteps + (step.cardId to BoardTexts.describeStep(step))
                }
                val sel = state.selection
                if (sel?.cardId != step.cardId) {
                    state.copy(currentSteps = nextCurrentSteps)
                } else {
                    val nextSelection = if (sel.history != null) {
                        sel.copy(history = applyStep(sel.history, step))
                    } else {
                        sel.copy(pendingSteps = sel.pendingSteps + step)
                    }
                    state.copy(currentSteps = nextCurrentSteps, selection = nextSelection)
                }
            }

            is RemoteEvent.Quota -> state.copy(
                quotas = state.quotas + (event.quota.provider to event.quota)
            )
        }
    }

    fun onCardSelected(state: BoardUiState, cardId: Long?): BoardUiState {
        if (cardId == null || cardId !in state.cards) {
            return state.copy(selection = null)
        }
        return state.copy(
            selection = CardSelection(
                cardId = cardId,
                history = null,
                isLoadingHistory = true,
                historyError = null,
                pendingSteps = emptyList()
            )
        )
    }

    fun onHistoryLoaded(
        state: BoardUiState,
        cardId: Long,
        history: List<RemoteHistory>
    ): BoardUiState {
        val sel = state.selection ?: return state
        if (sel.cardId != cardId) return state
        val latestSession = state.cards[cardId]?.session
        val withSession = if (latestSession != null) applySession(history, latestSession) else history
        val merged = sel.pendingSteps.fold(withSession) { acc, step -> applyStep(acc, step) }
        return state.copy(
            selection = sel.copy(
                history = merged,
                isLoadingHistory = false,
                historyError = null,
                pendingSteps = emptyList()
            )
        )
    }

    fun onHistoryError(state: BoardUiState, cardId: Long, error: String): BoardUiState {
        val sel = state.selection ?: return state
        if (sel.cardId != cardId) return state
        return state.copy(
            selection = sel.copy(
                isLoadingHistory = false,
                historyError = error
            )
        )
    }

    private fun placeCard(previous: BoardUiState, card: RemoteCard): BoardUiState {
        val draft = previous.drafts[card.id]
        val state = if (draft == null) previous else {
            previous.copy(drafts = previous.drafts + (card.id to draft.follow(card)))
        }
        val nextCards = state.cards + (card.id to card)
        val cleanedOrder = withoutCard(state.order, card.id)
        if (card.listId == null || card.archivedAt != null) {
            return state.copy(cards = nextCards, order = cleanedOrder)
        }
        val listIds = cleanedOrder[card.listId].orEmpty().toMutableList()
        val insertIndex = card.position.coerceIn(0, listIds.size)
        listIds.add(insertIndex, card.id)
        return state.copy(
            cards = nextCards,
            order = cleanedOrder + (card.listId to listIds)
        )
    }

    private fun withoutCard(order: Map<Long, List<Long>>, cardId: Long): Map<Long, List<Long>> =
        order.mapValues { (_, ids) -> ids.filterNot { it == cardId } }

    private fun applySession(
        history: List<RemoteHistory>,
        session: SessionView
    ): List<RemoteHistory> {
        val index = history.indexOfFirst { it.session.id == session.id }
        return if (index < 0) {
            history + RemoteHistory(session = session, steps = emptyList())
        } else {
            history.toMutableList().apply {
                this[index] = this[index].copy(session = session)
            }
        }
    }

    private fun applyStep(
        history: List<RemoteHistory>,
        step: RemoteStep
    ): List<RemoteHistory> = history.map { entry ->
        if (entry.session.id != step.sessionId) {
            entry
        } else {
            val stepIndex = entry.steps.indexOfFirst { it.key == step.key }
            val nextSteps = if (stepIndex < 0) {
                entry.steps + step
            } else {
                entry.steps.toMutableList().apply { this[stepIndex] = step }
            }
            entry.copy(steps = nextSteps)
        }
    }
}
