package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.RemoteDecision
import com.multiagenttool.android.protocol.RemoteEvent
import com.multiagenttool.android.protocol.RemoteHistory
import com.multiagenttool.android.protocol.RemoteList
import com.multiagenttool.android.protocol.RemoteSnapshot
import com.multiagenttool.android.protocol.RemoteStep
import com.multiagenttool.android.protocol.SessionView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardReducerTest {

    private fun sampleSnapshot(): RemoteSnapshot = RemoteSnapshot(
        lists = listOf(
            RemoteList(id = 1L, name = "Android", color = "blue"),
            RemoteList(id = 2L, name = "Hidden", isHidden = true)
        ),
        cards = listOf(
            RemoteCard(id = 10L, listId = 1L, position = 0, title = "First"),
            RemoteCard(id = 11L, listId = 1L, position = 1, title = "Second")
        )
    )

    @Test
    fun loadsSnapshotAndOrdersCardsByPosition() {
        val state = BoardReducer.onSnapshotLoaded(BoardUiState(), sampleSnapshot())
        assertEquals(1L, state.selectedListId)
        assertEquals(listOf(10L, 11L), state.order[1L])
    }

    @Test
    fun appliesDecisionsEventToCard() {
        var state = BoardReducer.onSnapshotLoaded(BoardUiState(), sampleSnapshot())
        state = BoardReducer.onEvent(
            state,
            RemoteEvent.Decisions(
                cardId = 10L,
                waitingDecisions = 2,
                decisions = listOf(RemoteDecision(1L, "Keep read-only"))
            )
        )
        val card = state.cards[10L]!!
        assertEquals(2, card.waitingDecisions)
        assertEquals(1, card.decisions.size)
        assertEquals("Keep read-only", card.decisions.first().text)
    }

    @Test
    fun buffersStepsWhileHistoryLoadsAndMergesOnLoad() {
        val session = SessionView(
            id = 5L,
            cardId = 10L,
            agentId = "gemini",
            agentName = "Gemini",
            state = "running",
            startedAt = "2026-12-29T20:00:00Z"
        )
        var state = BoardReducer.onSnapshotLoaded(BoardUiState(), sampleSnapshot())
        state = BoardReducer.onCardSelected(state, 10L)

        val liveStep = RemoteStep(
            cardId = 10L,
            sessionId = 5L,
            key = "s2",
            kind = "text",
            state = "running",
            body = "Live update"
        )
        state = BoardReducer.onEvent(state, RemoteEvent.Step(liveStep))
        assertEquals(1, state.selection!!.pendingSteps.size)

        val initialStep = RemoteStep(
            cardId = 10L,
            sessionId = 5L,
            key = "s1",
            kind = "user",
            state = "done",
            body = "Hello"
        )
        state = BoardReducer.onHistoryLoaded(
            state,
            10L,
            listOf(RemoteHistory(session = session, steps = listOf(initialStep)))
        )

        val steps = state.selection!!.history!!.first().steps
        assertEquals(listOf("s1", "s2"), steps.map { it.key })
        assertEquals(0, state.selection!!.pendingSteps.size)
    }

    @Test
    fun cardDeletedRemovesCardAndClearsSelection() {
        var state = BoardReducer.onSnapshotLoaded(BoardUiState(), sampleSnapshot())
        state = BoardReducer.onCardSelected(state, 10L)
        state = BoardReducer.onEvent(state, RemoteEvent.CardDeleted(10L))

        assertNull(state.cards[10L])
        assertNull(state.selection)
        assertEquals(listOf(11L), state.order[1L])
    }
}
