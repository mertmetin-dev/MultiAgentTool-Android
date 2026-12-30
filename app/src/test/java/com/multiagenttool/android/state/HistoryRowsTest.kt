package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.RemoteHistory
import com.multiagenttool.android.protocol.RemoteStep
import com.multiagenttool.android.protocol.SessionView
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryRowsTest {

    @Test
    fun toolsThatFollowEachOtherAreFolded() {
        val history = history(step("u", "user"), step("a", "tool"), step("b", "thinking"), step("t", "text"))

        val rows = HistoryRows.build(history, emptyMap())

        assertEquals(listOf("session_1", "step_1_u", "group_1_a", "step_1_t"), rows.map { it.key })
    }

    @Test
    fun aClosedSessionHidesItsSteps() {
        val rows = HistoryRows.build(history(step("t", "text")), mapOf("session_1" to false))

        assertEquals(listOf("session_1"), rows.map { it.key })
    }

    @Test
    fun anOpenedStepStaysInSightWhenItJoinsAGroup() {
        val choices = mapOf("step_1_a" to true)

        val rows = HistoryRows.build(history(step("a", "tool"), step("b", "tool")), choices)

        assertEquals(listOf("session_1", "group_1_a", "step_1_a", "step_1_b"), rows.map { it.key })
        val closed = HistoryRows.build(
            history(step("a", "tool"), step("b", "tool")),
            choices + ("group_1_a" to false)
        )
        assertEquals(listOf("session_1", "group_1_a"), closed.map { it.key })
    }

    @Test
    fun theStepsOfASubAgentAreOpenFromTheStart() {
        val rows = HistoryRows.build(history(step("s", "agent"), step("a", "tool", parentKey = "s")), emptyMap())

        assertEquals(listOf("session_1", "step_1_s", "step_1_a"), rows.map { it.key })
    }

    @Test
    fun anOrchestratorShowsOnlyFoldedTurnsAndTheLatestAnswer() {
        val history = history(
            step("u1", "user", body = "New task: #7."),
            step("t1", "text"),
            step("u2", "user", body = "Task #7 has ended (done)."),
            step("a", "tool", state = "failed"),
            step("t2", "text")
        )

        val rows = HistoryRows.build(history, emptyMap()) { "Card $it" }

        assertEquals(listOf("session_1", "turn_1_u1", "turn_1_u2", "step_1_t2"), rows.map { it.key })
        val turn = rows[2] as HistoryRow.Fold
        assertEquals("Bitti: Card 7", turn.summary)
        assertEquals(1, turn.failed)
    }

    private fun history(vararg steps: RemoteStep) = listOf(
        RemoteHistory(
            session = SessionView(
                id = 1,
                cardId = 1,
                agentId = "agent",
                agentName = "Agent",
                state = "finished",
                startedAt = "2026-12-30T10:00:00Z"
            ),
            steps = steps.toList()
        )
    )

    private fun step(
        key: String,
        kind: String,
        state: String = "done",
        body: String = "body",
        parentKey: String? = null
    ) = RemoteStep(
        cardId = 1,
        sessionId = 1,
        key = key,
        parentKey = parentKey,
        kind = kind,
        state = state,
        title = "Read",
        body = body
    )
}
