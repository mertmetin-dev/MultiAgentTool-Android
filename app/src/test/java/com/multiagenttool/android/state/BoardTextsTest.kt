package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.DelegatedTaskView
import com.multiagenttool.android.protocol.Orchestration
import com.multiagenttool.android.protocol.ProviderQuota
import com.multiagenttool.android.protocol.QuotaWindow
import com.multiagenttool.android.protocol.RemoteAgent
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.SessionView
import com.multiagenttool.android.protocol.TaskView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardTextsTest {

    private fun session(cardId: Long, state: String) = SessionView(
        id = cardId,
        cardId = cardId,
        agentId = "opus",
        agentName = "Opus",
        state = state,
        startedAt = "2026-12-30T10:00:00Z"
    )

    @Test
    fun statusSortRankOrdersRunningWaitingQueuedFailedStoppedFinishedThenNoStatus() {
        assertEquals(0, BoardTexts.statusSortRank(CardStatusUi("Çalışıyor", StatusLook.RUNNING, true)))
        assertEquals(0, BoardTexts.statusSortRank(CardStatusUi("Alt ajanlar çalışıyor", StatusLook.RUNNING, false)))
        assertEquals(0, BoardTexts.statusSortRank(CardStatusUi("Başka projeyi bekliyor", StatusLook.RUNNING, false)))
        assertEquals(1, BoardTexts.statusSortRank(CardStatusUi("Cevap bekliyor", StatusLook.WAITING, false)))
        assertEquals(2, BoardTexts.statusSortRank(CardStatusUi("Sırada", StatusLook.QUEUED, false)))
        assertEquals(2, BoardTexts.statusSortRank(CardStatusUi("Orchestrator'de", StatusLook.QUEUED, false)))
        assertEquals(2, BoardTexts.statusSortRank(CardStatusUi("Devredildi", StatusLook.QUEUED, false)))
        assertEquals(3, BoardTexts.statusSortRank(CardStatusUi("Hata", StatusLook.FAILED, false)))
        assertEquals(3, BoardTexts.statusSortRank(CardStatusUi("Durduruldu", StatusLook.STOPPED, false)))
        assertEquals(4, BoardTexts.statusSortRank(CardStatusUi("Cevap hazır", StatusLook.FINISHED, false)))
        assertEquals(4, BoardTexts.statusSortRank(CardStatusUi("Devredilen iş bitti", StatusLook.FINISHED, false)))
        assertEquals(5, BoardTexts.statusSortRank(null))
    }

    @Test
    fun sortsByStatusPriorityKeepingOrderWithinEachGroup() {
        val cards = listOf(
            RemoteCard(id = 1, listId = 1, position = 0, title = "No status A"),
            RemoteCard(id = 2, listId = 1, position = 1, title = "Failed", session = session(2, "failed")),
            RemoteCard(id = 3, listId = 1, position = 2, title = "Finished A", session = session(3, "finished")),
            RemoteCard(id = 4, listId = 1, position = 3, title = "Running A", session = session(4, "running")),
            RemoteCard(id = 5, listId = 1, position = 4, title = "Stopped", session = session(5, "stopped")),
            RemoteCard(id = 6, listId = 1, position = 5, title = "Waiting A", waitingDecisions = 1),
            RemoteCard(id = 7, listId = 1, position = 6, title = "Finished B", session = session(7, "finished")),
            RemoteCard(id = 8, listId = 1, position = 7, title = "Running with decision", session = session(8, "running"), waitingDecisions = 1),
            RemoteCard(id = 9, listId = 1, position = 8, title = "Finished with decision", session = session(9, "finished"), waitingDecisions = 1),
            RemoteCard(id = 10, listId = 1, position = 9, title = "Queued task"),
            RemoteCard(id = 11, listId = 1, position = 10, title = "Delegated done"),
            RemoteCard(id = 12, listId = 1, position = 11, title = "No status B")
        )
        val orchestrations = listOf(
            Orchestration(
                listId = 1,
                cardId = 99,
                isBusy = false,
                tasks = listOf(
                    TaskView(cardId = 10, state = "waiting", agentId = "opus"),
                    TaskView(cardId = 11, state = "done", agentId = null)
                ),
                delegations = listOf(
                    DelegatedTaskView(cardId = 200, listId = 2, fromCardId = 11, state = "done")
                )
            )
        )

        val sorted = BoardTexts.sortCardsByStatus(cards, orchestrations)

        assertEquals(
            listOf(
                // Running: active sessions (4, 8 — running takes precedence over pending decisions).
                4L, 8L,
                // Waiting: non-running cards with pending decisions (6, 9).
                6L, 9L,
                // Queued: task in queue (10).
                10L,
                // Failed and stopped (2, 5), preserving relative order.
                2L, 5L,
                // Finished: ready sessions (3, 7) and delegated done task (11).
                3L, 7L, 11L,
                // No status: idle cards (1, 12).
                1L, 12L
            ),
            sorted.map { it.id }
        )
    }

    @Test
    fun usesOrchestrationStatusWhenSorting() {
        val orchestrations = listOf(
            Orchestration(
                listId = 1,
                cardId = 3,
                isBusy = false,
                tasks = listOf(
                    TaskView(cardId = 2, state = "running", agentId = "opus"),
                    TaskView(cardId = 4, state = "waiting", agentId = "opus"),
                    TaskView(cardId = 5, state = "done", agentId = null),
                    TaskView(cardId = 6, state = "new", agentId = null),
                    TaskView(cardId = 7, state = "new", agentId = null)
                ),
                delegations = listOf(
                    DelegatedTaskView(cardId = 99, listId = 2, fromCardId = 5, state = "done"),
                    DelegatedTaskView(cardId = 100, listId = 2, fromCardId = 7, state = "waiting")
                )
            ),
            Orchestration(
                listId = 1,
                cardId = 8,
                isBusy = false,
                delegations = listOf(
                    DelegatedTaskView(cardId = 101, listId = 2, fromCardId = 8, state = "running")
                )
            ),
            Orchestration(
                listId = 1,
                cardId = 9,
                isBusy = false
            )
        )
        val cards = listOf(
            RemoteCard(id = 1, listId = 1, position = 0, title = "Idle"),
            RemoteCard(id = 5, listId = 1, position = 1, title = "Delegated done"),
            RemoteCard(id = 4, listId = 1, position = 2, title = "Queued task"),
            RemoteCard(id = 6, listId = 1, position = 3, title = "With orchestrator"),
            RemoteCard(id = 7, listId = 1, position = 4, title = "Delegated task"),
            RemoteCard(id = 9, listId = 1, position = 5, title = "Idle orchestrator"),
            RemoteCard(id = 3, listId = 1, position = 6, title = "Orchestrator with running task"),
            RemoteCard(id = 8, listId = 1, position = 7, title = "Orchestrator waiting for another project")
        )

        val sorted = BoardTexts.sortCardsByStatus(cards, orchestrations)

        // Running: 3 ("Alt ajanlar çalışıyor"), 8 ("Başka projeyi bekliyor")
        // Waiting: 9 ("Cevap bekliyor")
        // Queued: 4 ("Sırada"), 6 ("Orchestrator'de"), 7 ("Devredildi")
        // Finished: 5 ("Devredilen iş bitti")
        // No status: 1
        assertEquals(listOf(3L, 8L, 9L, 4L, 6L, 7L, 5L, 1L), sorted.map { it.id })
    }

    @Test
    fun mapDropIndexMapsDisplayedPositionsBackToStoredOrder() {
        val a = RemoteCard(id = 1, listId = 1, position = 0, title = "A")
        val b = RemoteCard(id = 2, listId = 1, position = 1, title = "B")
        val c = RemoteCard(id = 3, listId = 1, position = 2, title = "C", session = session(3, "running"))
        val d = RemoteCard(id = 4, listId = 1, position = 3, title = "D")
        val e = RemoteCard(id = 5, listId = 1, position = 4, title = "E", waitingDecisions = 1)
        val stored = listOf(a, b, c, d, e)
        val displayed = BoardTexts.sortCardsByStatus(stored, emptyList())
        // Displayed order: [c (running), e (waiting), a (idle), b (idle), d (idle)]
        assertEquals(listOf(3L, 5L, 1L, 2L, 4L), displayed.map { it.id })

        // Move idle card d between a and b (displayedOthers = [c, e, a, b], dropIndex = 3 -> before b at stored index 1).
        assertEquals(1, BoardTexts.mapDropIndex(stored, displayed, d, 3, emptyList()))
        // Move idle card d above running card c (dropIndex = 0 -> top of idle group, before a at stored index 0).
        assertEquals(0, BoardTexts.mapDropIndex(stored, displayed, d, 0, emptyList()))
        // Move idle card a to the very end (displayedOthers = [c, e, b, d], dropIndex = 4 -> after d at stored index 3).
        assertEquals(3, BoardTexts.mapDropIndex(stored, displayed, a, 4, emptyList()))
    }

    @Test
    fun mapDropIndexKeepsHigherPriorityGroupReorderingAccurate() {
        val a = RemoteCard(id = 1, listId = 1, position = 0, title = "A")
        val e1 = RemoteCard(id = 2, listId = 1, position = 1, title = "E1", waitingDecisions = 1)
        val b = RemoteCard(id = 3, listId = 1, position = 2, title = "B")
        val e2 = RemoteCard(id = 4, listId = 1, position = 3, title = "E2", waitingDecisions = 1)
        val stored = listOf(a, e1, b, e2)
        val displayed = BoardTexts.sortCardsByStatus(stored, emptyList())
        // Displayed order: [e1, e2, a, b]

        // Move e1 below idle card a (displayedOthers = [e2, a, b], dropIndex = 2 -> after e2 at stored index 3).
        assertEquals(3, BoardTexts.mapDropIndex(stored, displayed, e1, 2, emptyList()))
        // Move e2 above e1 (displayedOthers = [e1, a, b], dropIndex = 0 -> before e1 at stored index 1).
        assertEquals(1, BoardTexts.mapDropIndex(stored, displayed, e2, 0, emptyList()))
    }

    @Test
    fun mapDropIndexHandlesCardFromAnotherListAndEmptyList() {
        val a = RemoteCard(id = 1, listId = 1, position = 0, title = "A")
        val b = RemoteCard(id = 2, listId = 1, position = 1, title = "B", session = session(2, "running"))
        val stored = listOf(a, b)
        val displayed = BoardTexts.sortCardsByStatus(stored, emptyList())
        val fromOtherList = RemoteCard(id = 9, listId = 2, position = 0, title = "Other", session = session(9, "finished"))

        assertEquals(1, BoardTexts.mapDropIndex(stored, displayed, fromOtherList, 0, emptyList()))
        assertEquals(0, BoardTexts.mapDropIndex(stored, displayed, fromOtherList, 1, emptyList()))
        assertEquals(2, BoardTexts.mapDropIndex(stored, displayed, fromOtherList, 2, emptyList()))
        assertEquals(0, BoardTexts.mapDropIndex(emptyList(), emptyList(), fromOtherList, 0, emptyList()))
    }

    @Test
    fun sortsEmptyList() {
        assertEquals(emptyList<RemoteCard>(), BoardTexts.sortCardsByStatus(emptyList(), emptyList()))
    }

    @Test
    fun failedOrchestratorSessionShowsFailedStatus() {
        val orchestrations = listOf(Orchestration(listId = 1, cardId = 9, isBusy = false))
        val card = RemoteCard(id = 9, orchestrates = 1, title = "Orch", session = session(9, "failed"))

        val status = BoardTexts.getStatus(card, orchestrations)

        assertEquals(CardStatusUi("Hata", StatusLook.FAILED, false), status)
    }

    @Test
    fun describesDelegationsAndSkillSources() {
        assertEquals("Şuradan geldi: App · Kart A", BoardTexts.describeDelegatedFrom("App", "Kart A"))
        assertEquals("Şuraya verildi: Api · Kart B (Çalışıyor)", BoardTexts.describeDelegatedTo("Api", "Kart B", "running"))
        assertEquals("Genel", BoardTexts.describeSkillSource("global", ""))
        assertEquals("Notlar · Universal", BoardTexts.describeSkillSource("notes", "Universal"))
        assertEquals("Proje · Android", BoardTexts.describeSkillSource("project", "Android"))
    }

    @Test
    fun picksDefaultHandoffAgentFromAnotherQuotaBucketWithMostQuotaLeft() {
        val agents = listOf(
            RemoteAgent(id = "opus", name = "Opus", provider = "Claude", color = "#d97706"),
            RemoteAgent(id = "sonnet", name = "Sonnet", provider = "Claude", color = "#d97706"),
            RemoteAgent(id = "gemini-pro", name = "Gemini Pro", provider = "Gemini", color = "#2563eb"),
            RemoteAgent(id = "gemini-claude", name = "Claude (Gemini)", provider = "Gemini", color = "#2563eb", quotaGroup = "claude")
        )
        val quotas = mapOf(
            "Claude" to ProviderQuota("Claude", listOf(QuotaWindow("five_hour", 0.95))),
            "Gemini" to ProviderQuota(
                "Gemini",
                listOf(
                    QuotaWindow("five_hour", 0.40),
                    QuotaWindow("five_hour", 0.10, group = "claude")
                )
            )
        )

        assertEquals(5, BoardTexts.getAgentQuotaLeft(agents[0], quotas))
        assertEquals(60, BoardTexts.getAgentQuotaLeft(agents[2], quotas))
        assertEquals(90, BoardTexts.getAgentQuotaLeft(agents[3], quotas))
        assertEquals("gemini-claude", BoardTexts.pickDefaultHandoffAgent(agents, quotas, "opus"))
        assertEquals("Claude 5.5 (Gemini)", BoardTexts.quotaGroupName("claude"))
        assertTrue(BoardTexts.describeReset("2026-12-30T12:00:00Z", 1798624800000L).contains("sonra"))
    }
}
