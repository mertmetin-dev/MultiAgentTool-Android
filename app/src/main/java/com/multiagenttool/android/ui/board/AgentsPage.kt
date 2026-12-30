package com.multiagenttool.android.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.multiagenttool.android.state.AgentEntry
import com.multiagenttool.android.state.BoardTexts
import com.multiagenttool.android.state.BoardUiState
import com.multiagenttool.android.state.agentsOverview
import com.multiagenttool.android.ui.theme.BoardPalette

@Composable
fun AgentsPage(state: BoardUiState, onOpenCard: (Long) -> Unit) {
    val overview = state.agentsOverview()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        for ((index, group) in overview.orchestrations.withIndex()) {
            agentItems("orchestrator_$index", listOfNotNull(group.orchestrator), state, onOpenCard)
            // Set back, so it is clear whose tasks they are.
            agentItems("task_$index", group.tasks, state, onOpenCard, indent = true)
        }
        agentItems("single", overview.single, state, onOpenCard)

        if (overview.single.isEmpty() && overview.orchestrations.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = "Şu an çalışan ajan yok. Yeni session aç ya da Yapılacaklar sayfasında bir kartı açıp bir ajana ver.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (overview.previous.isNotEmpty()) {
            item(key = "previous_title") {
                Text(
                    text = "Önceki session'lar",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
            agentItems("previous", overview.previous, state, onOpenCard)
        }
    }
}

private fun LazyListScope.agentItems(
    group: String,
    entries: List<AgentEntry>,
    state: BoardUiState,
    onOpenCard: (Long) -> Unit,
    indent: Boolean = false
) {
    items(entries, key = { "${group}_${it.card.id}" }) { entry ->
        val card = entry.card
        val listName = state.lists.firstOrNull { it.id == (card.listId ?: card.orchestrates) }?.name

        Column(
            modifier = Modifier.padding(start = if (indent) 16.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            entry.agentColor?.let { BoardPalette.parseHexColor(it) }
                                ?: MaterialTheme.colorScheme.outlineVariant
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = listOfNotNull(entry.agentName, listName).joinToString(" · "),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BoardCardItem(
                card = card,
                status = BoardTexts.getStatus(card, state.orchestrations),
                liveStep = state.currentSteps[card.id],
                orchestrations = state.orchestrations,
                lists = state.lists,
                cards = state.cards,
                onClick = { onOpenCard(card.id) }
            )
        }
    }
}
