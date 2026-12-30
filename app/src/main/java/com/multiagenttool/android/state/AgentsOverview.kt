package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.RemoteCard

/** A card on the agents page, with the agent that has it. No color when there is no such agent. */
data class AgentEntry(
    val card: RemoteCard,
    val agentName: String,
    val agentColor: String?
)

/** An orchestrator with the cards of its tasks. */
data class OrchestrationGroup(
    val orchestrator: AgentEntry?,
    val tasks: List<AgentEntry>
)

/** What the agents page shows, mirroring AgentsPage.tsx of the desktop. */
data class AgentsOverview(
    val orchestrations: List<OrchestrationGroup>,
    val single: List<AgentEntry>,
    // Ended sessions of cards that are in no list, which only have this page.
    val previous: List<AgentEntry>,
    // The number in the menu.
    val activeCount: Int
)

/** Whether an agent works on the card, or waits for an answer on it. */
private fun BoardUiState.isActive(card: RemoteCard): Boolean =
    card.session?.state == "running" || card.waitingDecisions > 0 || orchestrations.any { it.cardId == card.id }

fun BoardUiState.agentsOverview(): AgentsOverview {
    val active = cards.values.filter { isActive(it) }.sortedBy { it.id }
    // Shown with their orchestrator.
    val grouped = orchestrations.flatMap { group -> listOf(group.cardId) + group.tasks.map { it.cardId } }.toSet()

    return AgentsOverview(
        orchestrations = orchestrations.map { group ->
            OrchestrationGroup(
                orchestrator = cards[group.cardId]?.let(::toEntry),
                tasks = group.tasks.mapNotNull { task -> cards[task.cardId]?.let(::toEntry) }
            )
        },
        single = active.filterNot { it.id in grouped }.map(::toEntry),
        previous = cards.values
            .filter { it.listId == null && it.session != null && !isActive(it) }
            .sortedByDescending { it.id }
            .map(::toEntry),
        activeCount = active.size
    )
}

/** A task shows the agent it was given to, also before that one starts. */
private fun BoardUiState.toEntry(card: RemoteCard): AgentEntry {
    val task = BoardTexts.findTask(orchestrations, card.id)
    if (task != null && BoardTexts.isOnlyDelegated(orchestrations, task)) {
        return AgentEntry(card, "Başka projeye devredildi", null)
    }

    val agentId = if (task != null) task.agentId else card.session?.agentId
    val agent = agents.firstOrNull { it.id == agentId }
    if (agent != null) {
        return AgentEntry(card, agent.name, agent.color)
    }

    val name = if (task != null) null else card.session?.agentName
    return AgentEntry(card, name ?: "Ajan seçilmedi", null)
}
