package com.multiagenttool.android.state

import com.multiagenttool.android.protocol.RemoteHistory
import com.multiagenttool.android.protocol.RemoteStep

/** One line of the history of a card. Every row is a list item of its own, so long histories stay lazy. */
sealed interface HistoryRow {
    val key: String

    data class Session(val entry: RemoteHistory, val isOpen: Boolean) : HistoryRow {
        override val key = "session_${entry.session.id}"
    }

    /** [isOpen] is null for a step that has nothing to fold. */
    data class Step(
        override val key: String,
        val step: RemoteStep,
        val depth: Int,
        val isOpen: Boolean?
    ) : HistoryRow

    /** Several steps folded into one line: tools that follow each other, or a turn of an orchestrator. */
    data class Fold(
        override val key: String,
        val summary: String,
        val depth: Int,
        val isOpen: Boolean,
        val isRunning: Boolean,
        val failed: Int,
        val denied: Int
    ) : HistoryRow
}

/**
 * Folds the history the way the desktop's Steps.tsx does. [choices] holds what the user opened or
 * closed by the key of a row, everything else has its default.
 */
object HistoryRows {

    // Steps that ask the user for something stay in sight.
    private val askingTools = listOf("request_permission", "propose_decision", "propose_connection")

    /** [getTitle] comes only with the card of an orchestrator, and finds the titles of its tasks. */
    fun build(
        history: List<RemoteHistory>,
        choices: Map<String, Boolean>,
        getTitle: ((cardId: Long) -> String?)? = null
    ): List<HistoryRow> {
        val rows = mutableListOf<HistoryRow>()
        for (entry in history) {
            val isOpen = choices["session_${entry.session.id}"] ?: true
            rows += HistoryRow.Session(entry, isOpen)
            if (isOpen) {
                SessionRows(entry, choices, rows).add(getTitle)
            }
        }
        return rows
    }

    private class SessionRows(
        private val entry: RemoteHistory,
        private val choices: Map<String, Boolean>,
        private val rows: MutableList<HistoryRow>
    ) {
        private val keys = entry.steps.mapTo(HashSet()) { it.key }

        // Steps of a sub-agent go below the step that started it.
        private val children = entry.steps.groupBy { step -> step.parentKey?.takeIf { it in keys } }

        fun add(getTitle: ((Long) -> String?)?) {
            val list = children[null].orEmpty()
            if (getTitle == null) addList(list, 0) else addTurns(list, getTitle)
        }

        // Each message to an orchestrator is folded with what it led to. Only the latest answer stays
        // in sight, because it can be a question to the user.
        private fun addTurns(list: List<RemoteStep>, getTitle: (Long) -> String?) {
            val turns = mutableListOf<MutableList<RemoteStep>>()
            for (step in list) {
                if (step.kind == "user" || turns.isEmpty()) {
                    turns += mutableListOf(step)
                } else {
                    turns.last() += step
                }
            }

            val answer = turns.lastOrNull()?.lastOrNull { it.kind == "text" }
            for (turn in turns) {
                val first = turn.first()
                val key = "turn_${entry.session.id}_${first.key}"
                val summary = if (first.kind == "user") {
                    BoardTexts.describeNews(first.body, getTitle)
                } else {
                    BoardTexts.describeStep(first)
                }
                val running = turn.lastOrNull { it.state == "running" && it !== answer }
                val isOpen = choices[key] ?: false
                rows += fold(key, summary, turn, running, 0, isOpen)
                if (isOpen) addList(turn.filter { it !== answer }, 1)
            }
            if (answer != null) addStep(answer, 0)
        }

        private fun addList(list: List<RemoteStep>, depth: Int) {
            for (group in groupSteps(list)) {
                if (group.size == 1) {
                    addStep(group.first(), depth)
                    continue
                }

                val key = "group_${entry.session.id}_${group.first().key}"
                // A step the user opened stays in sight when the next one puts it into a group.
                val isOpen = choices[key] ?: group.any { choices[stepKey(it)] == true }
                val running = group.lastOrNull { it.state == "running" }
                rows += fold(key, BoardTexts.describeStepGroup(group), group, running, depth, isOpen)
                if (isOpen) group.forEach { addStep(it, depth + 1) }
            }
        }

        private fun addStep(step: RemoteStep, depth: Int) {
            val key = stepKey(step)
            val nested = children[step.key].orEmpty()
            val canFold = step.kind != "user" && step.kind != "text" &&
                (step.body.isNotBlank() || nested.isNotEmpty())
            // The steps of a sub-agent are what this app is for, so show them right away.
            val isOpen = if (canFold) choices[key] ?: (step.kind == "agent") else null
            rows += HistoryRow.Step(key, step, depth, isOpen)
            if (isOpen == true) addList(nested, depth + 1)
        }

        // Puts tool and thinking steps that follow each other together. Every other step is alone.
        private fun groupSteps(list: List<RemoteStep>): List<List<RemoteStep>> {
            val groups = mutableListOf<MutableList<RemoteStep>>()
            for (step in list) {
                val last = groups.lastOrNull()
                if (last != null && isGroupable(last.first()) && isGroupable(step)) {
                    last += step
                } else {
                    groups += mutableListOf(step)
                }
            }
            return groups
        }

        private fun isGroupable(step: RemoteStep): Boolean =
            (step.kind == "thinking" || (step.kind == "tool" && askingTools.none { step.title.endsWith(it) })) &&
                step.key !in children

        private fun stepKey(step: RemoteStep): String = "step_${entry.session.id}_${step.key}"

        private fun fold(
            key: String,
            summary: String,
            steps: List<RemoteStep>,
            running: RemoteStep?,
            depth: Int,
            isOpen: Boolean
        ) = HistoryRow.Fold(
            key = key,
            summary = if (running != null) "${BoardTexts.describeStep(running)} — $summary" else summary,
            depth = depth,
            isOpen = isOpen,
            isRunning = running != null,
            failed = steps.count { it.state == "failed" },
            denied = steps.count { it.state == "denied" }
        )
    }
}
