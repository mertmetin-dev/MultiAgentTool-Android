package com.multiagenttool.android.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.multiagenttool.android.state.BoardUiState
import com.multiagenttool.android.state.ConnectionStatus
import com.multiagenttool.android.state.NewSessionDraft
import com.multiagenttool.android.ui.theme.BoardPalette

/**
 * Starts an agent on a new card of a project. Unlike on the desktop, no folder or access can be
 * chosen here, so the agent gets what the list allows and no more.
 */
@Composable
fun NewSessionPage(
    state: BoardUiState,
    onChange: (NewSessionDraft) -> Unit,
    onStart: () -> Unit
) {
    val draft = state.newSession
    val lists = state.lists.filter { state.showHiddenLists || !it.isHidden || it.id == draft.listId }
    val isEditable = !state.commandInProgress
    val canStart = state.connection is ConnectionStatus.Connected && isEditable && draft.prompt.isNotBlank() &&
        state.agents.any { it.id == draft.agentId } && lists.any { it.id == draft.listId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = draft.prompt,
            onValueChange = { if (it.length <= 20_000) onChange(draft.copy(prompt = it)) },
            label = { Text("Görev") },
            placeholder = { Text("Ajan ne yapsın?") },
            minLines = 4,
            maxLines = 10,
            enabled = isEditable,
            modifier = Modifier.fillMaxWidth()
        )

        SectionLabel("Model")
        Column(modifier = Modifier.selectableGroup()) {
            for (agent in state.agents) {
                Choice(
                    isSelected = agent.id == draft.agentId,
                    enabled = isEditable,
                    dot = BoardPalette.parseHexColor(agent.color),
                    name = agent.name,
                    detail = agent.provider,
                    onSelect = { onChange(draft.copy(agentId = agent.id)) }
                )
            }
        }

        SectionLabel("Proje")
        Column(modifier = Modifier.selectableGroup()) {
            for (list in lists) {
                Choice(
                    isSelected = list.id == draft.listId,
                    enabled = isEditable,
                    dot = BoardPalette.listColor(list.color),
                    name = list.name,
                    detail = null,
                    onSelect = { onChange(draft.copy(listId = list.id)) }
                )
            }
        }

        Text(
            text = "Görev bu listede bir kart olur, ajan listenin klasörü ve izinleriyle çalışır. " +
                "Klasör seçmek ya da listesiz session açmak yalnızca bilgisayarda yapılır.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Button(onClick = onStart, enabled = canStart, modifier = Modifier.fillMaxWidth()) {
            Text("Başlat")
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun Choice(
    isSelected: Boolean,
    enabled: Boolean,
    dot: Color?,
    name: String,
    detail: String?,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = isSelected, onClick = null, enabled = enabled)
        Spacer(modifier = Modifier.width(8.dp))
        if (dot != null) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(text = name, style = MaterialTheme.typography.bodyMedium)
        if (detail != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
