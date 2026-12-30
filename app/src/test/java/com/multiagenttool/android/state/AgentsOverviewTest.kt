package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.DelegatedTaskView
import com.multiagenttool.android.protocol.Orchestration
import com.multiagenttool.android.protocol.RemoteAgent
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.SessionView
import com.multiagenttool.android.protocol.TaskView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AgentsOverviewTest {

    private fun session(cardId: Long, state: String, agentId: String = "opus") = SessionView(
        id = cardId, cardId = cardId, agentId = agentId, agentName = "Old name", state = state,
        startedAt = "2026-12-30T10:00:00Z"
    )

    private fun stateOf(vararg cards: RemoteCard, orchestrations: List<Orchestration> = emptyList()) = BoardUiState(
        agents = listOf(RemoteAgent("opus", "Opus", "claude", "#112233")),
        cards = cards.associateBy { it.id },
        orchestrations = orchestrations
    )

    @Test
    fun showsRunningAndWaitingCardsAndEndedSessionsWithoutAList() {
        val overview = stateOf(
            RemoteCard(id = 1, listId = 5, title = "Running", session = session(1, "running")),
            RemoteCard(id = 2, listId = 5, title = "Waiting", waitingDecisions = 1),
            RemoteCard(id = 3, listId = 5, title = "Done in a list", session = session(3, "finished")),
            RemoteCard(id = 4, title = "Older orchestrator", orchestrates = 5, session = session(4, "finished")),
            RemoteCard(id = 6, title = "Newer orchestrator", orchestrates = 5, session = session(6, "stopped", "gone"))
        ).agentsOverview()

        assertEquals(listOf(1L, 2L), overview.single.map { it.card.id })
        assertEquals("Opus", overview.single[0].agentName)
        assertEquals("Ajan seçilmedi", overview.single[1].agentName)
        assertEquals(listOf(6L, 4L), overview.previous.map { it.card.id })
        // An agent that is no longer in the settings keeps the name of the session.
        assertEquals("Old name", overview.previous[0].agentName)
        assertNull(overview.previous[0].agentColor)
        assertEquals(2, overview.activeCount)
    }

    @Test
    fun groupsTheTasksOfAnOrchestrator() {
        val orchestration = Orchestration(
            listId = 5, cardId = 1,
            tasks = listOf(
                TaskView(cardId = 2, state = "running", agentId = "opus"),
                TaskView(cardId = 3, state = "waiting"),
                TaskView(cardId = 4, state = "done")
            ),
            delegations = listOf(DelegatedTaskView(cardId = 9, listId = 6, fromCardId = 4, state = "done"))
        )
        val overview = stateOf(
            RemoteCard(id = 1, title = "Orchestrator", orchestrates = 5),
            RemoteCard(id = 2, listId = 5, title = "Running", session = session(2, "running")),
            RemoteCard(id = 3, listId = 5, title = "Queued"),
            RemoteCard(id = 4, listId = 5, title = "Delegated"),
            orchestrations = listOf(orchestration)
        ).agentsOverview()

        val group = overview.orchestrations.single()
        assertEquals(1L, group.orchestrator?.card?.id)
        assertEquals(listOf("Opus", "Ajan seçilmedi", "Başka projeye devredildi"), group.tasks.map { it.agentName })
        assertEquals(emptyList<AgentEntry>(), overview.single)
        assertEquals(2, overview.activeCount)
    }
}
