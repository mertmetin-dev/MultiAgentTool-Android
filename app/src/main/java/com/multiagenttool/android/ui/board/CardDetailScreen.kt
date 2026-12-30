package com.multiagenttool.android.ui.board

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.multiagenttool.android.protocol.Orchestration
import com.multiagenttool.android.protocol.ProviderQuota
import com.multiagenttool.android.protocol.RemoteAgent
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.RemoteHistory
import com.multiagenttool.android.protocol.RemoteList
import com.multiagenttool.android.protocol.RemoteRequest
import com.multiagenttool.android.protocol.RemoteStepImage
import com.multiagenttool.android.state.BoardTexts
import com.multiagenttool.android.state.CardDraft
import com.multiagenttool.android.state.CardSelection
import com.multiagenttool.android.state.ConnectionStatus
import com.multiagenttool.android.state.HistoryRow
import com.multiagenttool.android.state.HistoryRows
import com.multiagenttool.android.state.RequestTexts
import com.multiagenttool.android.ui.theme.BoardPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CardDetailScreen(
    card: RemoteCard,
    lists: List<RemoteList>,
    cards: Map<Long, RemoteCard>,
    order: Map<Long, List<Long>>,
    agents: List<RemoteAgent>,
    quotas: Map<String, ProviderQuota>,
    selection: CardSelection,
    orchestrations: List<Orchestration>,
    connection: ConnectionStatus,
    commandInProgress: Boolean,
    commandError: String?,
    onBack: () -> Unit,
    onOpenCard: (Long) -> Unit,
    onRefreshQuotas: () -> Unit,
    onDismissCommandError: () -> Unit,
    onMoveCard: (cardId: Long, targetListId: Long, index: Int, onSuccess: () -> Unit) -> Unit,
    onSetDone: (cardId: Long, isDone: Boolean) -> Unit,
    onSetArchived: (cardId: Long, isArchived: Boolean) -> Unit,
    onRemoveCard: (cardId: Long) -> Unit,
    draft: CardDraft?,
    onStartEditing: (cardId: Long) -> Unit,
    onChangeDraft: (cardId: Long, title: String, description: String) -> Unit,
    onCancelEditing: (cardId: Long) -> Unit,
    onSaveDraft: (cardId: Long) -> Unit,
    onStartAgent: (cardId: Long, agentId: String, note: String, onSuccess: () -> Unit) -> Unit,
    onHandoff: (cardId: Long, agentId: String, note: String, onSuccess: () -> Unit) -> Unit,
    onOrchestrateCard: (cardId: Long, note: String, onSuccess: () -> Unit) -> Unit,
    onReply: (cardId: Long, text: String, onSuccess: () -> Unit) -> Unit,
    onStop: (cardId: Long) -> Unit,
    onDecideNote: (decisionId: Long, isApproved: Boolean) -> Unit,
    onAnswerRequest: (requestId: Long, isApproved: Boolean) -> Unit,
    onAllowAlways: (requestId: Long) -> Unit,
    onLoadStepImage: suspend (cardId: Long, imageId: String) -> ByteArray?,
    getCardTitle: (cardId: Long) -> String?
) {
    val currentList = lists.firstOrNull { it.id == card.listId }
    val status = BoardTexts.getStatus(card, orchestrations)

    val isConnected = connection is ConnectionStatus.Connected
    val canSendCommand = isConnected && !commandInProgress
    val isRunning = card.session?.state == "running"
    val ownOrchestration = orchestrations.firstOrNull { it.cardId == card.id }
    val taskView = BoardTexts.findTask(orchestrations, card.id)
    val isQueued = taskView?.state == "new" || taskView?.state == "waiting"
    val isLocked = isRunning || isQueued || ownOrchestration != null
    val isArchived = card.archivedAt != null
    val isOrchestrator = card.orchestrates != null
    val canStartOrOrchestrate = !isLocked && !isArchived && card.listId != null && !isOrchestrator
    val canHandoff = card.session != null && !isArchived && !isQueued && agents.isNotEmpty()
    val canReply = !isRunning && !isQueued && !isArchived &&
        ownOrchestration?.isBusy != true &&
        (card.session?.canContinue == true || (isOrchestrator && card.session != null))
    val delegatedFrom = taskView?.delegatedFrom
    val delegatedTo = ownOrchestration?.delegations ?: BoardTexts.findDelegationsFrom(orchestrations, card.id)
    fun listName(listId: Long) = lists.firstOrNull { it.id == listId }?.name ?: "#$listId"

    var showMoveDialog by remember(card.id) { mutableStateOf(false) }
    var showStartAgentDialog by remember(card.id) { mutableStateOf(false) }
    var showHandoffDialog by remember(card.id) { mutableStateOf(false) }
    var showOrchestrateDialog by remember(card.id) { mutableStateOf(false) }
    var previewImage by remember(card.id) { mutableStateOf<Pair<String, ImageBitmap>?>(null) }
    var confirmingDelete by remember(card.id) { mutableStateOf(false) }
    if (confirmingDelete && (isLocked || draft != null || !isConnected)) {
        confirmingDelete = false
    }
    var replyText by remember(card.id) { mutableStateOf("") }
    // What the user opened or closed in the history. Saved, so turning the phone keeps it.
    var foldChoices by rememberSaveable(card.id) { mutableStateOf(HashMap<String, Boolean>()) }
    val toggleRow: (String, Boolean) -> Unit = { key, isOpen ->
        foldChoices = HashMap(foldChoices).apply { put(key, !isOpen) }
    }
    val historyRows = HistoryRows.build(
        history = selection.history.orEmpty(),
        choices = foldChoices,
        getTitle = if (card.orchestrates == null) null else getCardTitle
    )

    if (showMoveDialog && card.listId != null) {
        MoveCardDialog(
            card = card,
            lists = lists,
            cards = cards,
            order = order,
            orchestrations = orchestrations,
            enabled = canSendCommand,
            onDismiss = { showMoveDialog = false },
            onConfirm = { targetListId, index ->
                onMoveCard(card.id, targetListId, index) {
                    showMoveDialog = false
                }
            }
        )
    }

    if (showStartAgentDialog) {
        StartAgentDialog(
            cardTitle = card.title,
            agents = agents,
            enabled = canSendCommand,
            onDismiss = { showStartAgentDialog = false },
            onConfirm = { agentId, note ->
                onStartAgent(card.id, agentId, note) {
                    showStartAgentDialog = false
                }
            }
        )
    }

    if (showOrchestrateDialog) {
        OrchestrateCardDialog(
            cardTitle = card.title,
            enabled = canSendCommand,
            onDismiss = { showOrchestrateDialog = false },
            onConfirm = { note ->
                onOrchestrateCard(card.id, note) {
                    showOrchestrateDialog = false
                }
            }
        )
    }

    if (showHandoffDialog && canHandoff) {
        HandoffDialog(
            agents = agents,
            quotas = quotas,
            currentAgentId = card.session?.agentId,
            isOrchestrator = isOrchestrator,
            isRunning = isRunning,
            enabled = canSendCommand,
            onDismiss = { showHandoffDialog = false },
            onConfirm = { agentId, note ->
                onHandoff(card.id, agentId, note) {
                    showHandoffDialog = false
                }
            }
        )
    }

    previewImage?.let { (name, bitmap) ->
        ImagePreviewDialog(
            name = name,
            bitmap = bitmap,
            onDismiss = { previewImage = null }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Geri"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = card.title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentList != null) {
                            Text(
                                text = currentList.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (isLocked) {
                val stopLabel = when {
                    ownOrchestration != null -> "Orchestrator'ü ve alt ajanlarını durdur"
                    isQueued -> "Kartı orchestrator'den geri al"
                    else -> "Ajanı durdur"
                }
                Surface(
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onStop(card.id) },
                            enabled = canSendCommand,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stopLabel)
                        }
                        if ((isRunning || ownOrchestration != null) && canHandoff) {
                            FilledTonalButton(
                                onClick = {
                                    showHandoffDialog = true
                                    onRefreshQuotas()
                                },
                                enabled = canSendCommand,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (isRunning) "Durdur ve devret" else "Başka ajana devret")
                            }
                        }
                    }
                }
            } else if (canReply && draft == null) {
                Surface(
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = replyText,
                            onValueChange = { if (it.length <= 20_000) replyText = it },
                            placeholder = {
                                Text(
                                    text = if (card.orchestrates == null) {
                                        "Ajana yaz, aynı oturum devam etsin"
                                    } else {
                                        "Orchestrator'e yaz, aynı oturum devam etsin"
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            maxLines = 4,
                            enabled = canSendCommand,
                            modifier = Modifier.weight(1f)
                        )
                        FilledIconButton(
                            onClick = {
                                val textToSend = replyText
                                onReply(card.id, textToSend) {
                                    replyText = ""
                                }
                            },
                            enabled = canSendCommand && replyText.isNotBlank()
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Gönder"
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // While editing, the error is shown next to the save button instead.
            if (commandError != null && draft == null) {
                item(key = "command_error") {
                    CommandErrorBanner(
                        message = commandError,
                        onDismiss = onDismissCommandError
                    )
                }
            }

            if (delegatedFrom != null || delegatedTo.isNotEmpty()) {
                item(key = "delegations") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (delegatedFrom != null) {
                            FilledTonalButton(
                                onClick = { onOpenCard(delegatedFrom.cardId) },
                                enabled = delegatedFrom.cardId in cards,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = BoardTexts.describeDelegatedFrom(
                                        listName(delegatedFrom.listId),
                                        cards[delegatedFrom.cardId]?.title ?: "#${delegatedFrom.cardId}"
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        for (delegation in delegatedTo) {
                            FilledTonalButton(
                                onClick = { onOpenCard(delegation.cardId) },
                                enabled = delegation.cardId in cards,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = BoardTexts.describeDelegatedTo(
                                        listName(delegation.listId),
                                        cards[delegation.cardId]?.title ?: "#${delegation.cardId}",
                                        delegation.state
                                    ),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            item(key = "header") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (status != null) {
                                BadgePill(
                                    text = status.label,
                                    color = BoardPalette.statusColor(status.look)
                                )
                            }
                            if (card.doneAt != null) {
                                BadgePill(text = "Bitti", color = Color(0xFF16A34A))
                            }
                            if (isArchived) {
                                BadgePill(text = "Arşivde", color = Color(0xFF64748B))
                            }
                        }

                        if (draft != null) {
                            CardEditor(
                                card = card,
                                draft = draft,
                                isLocked = isLocked,
                                canSave = canSendCommand && !isLocked && !isArchived,
                                isSaving = commandInProgress,
                                error = commandError,
                                onChange = { title, description -> onChangeDraft(card.id, title, description) },
                                onSave = { onSaveDraft(card.id) },
                                onCancel = { onCancelEditing(card.id) }
                            )
                        } else {
                            Text(
                                text = card.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )

                            if (card.description.isNotBlank()) {
                                Text(
                                    text = card.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // The buttons below act on the saved card, so they wait until editing ends.
                        if (!isLocked && draft == null) {
                            HorizontalDivider()
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!isArchived) {
                                    OutlinedButton(onClick = { onStartEditing(card.id) }) {
                                        Text("Düzenle")
                                    }
                                }
                                if (!isArchived && card.listId != null) {
                                    OutlinedButton(
                                        onClick = { onSetDone(card.id, card.doneAt == null) },
                                        enabled = canSendCommand
                                    ) {
                                        Text(if (card.doneAt == null) "Yapıldı" else "Yapılmadı")
                                    }
                                    OutlinedButton(
                                        onClick = { showMoveDialog = true },
                                        enabled = canSendCommand && lists.isNotEmpty()
                                    ) {
                                        Text("Taşı")
                                    }
                                }
                                if (card.doneAt != null || isArchived) {
                                    OutlinedButton(
                                        onClick = { onSetArchived(card.id, !isArchived) },
                                        enabled = canSendCommand
                                    ) {
                                        Text(if (isArchived) "Arşivden çıkar" else "Arşivle")
                                    }
                                }
                                if (canHandoff) {
                                    if (card.session?.state == "failed") {
                                        Button(
                                            onClick = {
                                                showHandoffDialog = true
                                                onRefreshQuotas()
                                            },
                                            enabled = canSendCommand
                                        ) {
                                            Text("Başka ajana devret")
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = {
                                                showHandoffDialog = true
                                                onRefreshQuotas()
                                            },
                                            enabled = canSendCommand
                                        ) {
                                            Text("Başka ajana devret")
                                        }
                                    }
                                }
                                if (confirmingDelete) {
                                    TextButton(
                                        onClick = {
                                            confirmingDelete = false
                                            onRemoveCard(card.id)
                                        },
                                        enabled = canSendCommand,
                                        colors = ButtonDefaults.textButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error
                                        )
                                    ) {
                                        Text("Kartı ve geçmişini sil")
                                    }
                                    TextButton(
                                        onClick = { confirmingDelete = false },
                                        enabled = !commandInProgress
                                    ) {
                                        Text("Vazgeç")
                                    }
                                } else {
                                    TextButton(
                                        onClick = { confirmingDelete = true },
                                        enabled = canSendCommand
                                    ) {
                                        Text("Sil")
                                    }
                                }
                            }
                        }

                        if (canStartOrOrchestrate && draft == null) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { showStartAgentDialog = true },
                                    enabled = canSendCommand && agents.isNotEmpty()
                                ) {
                                    Text("Ajana ver")
                                }
                                FilledTonalButton(
                                    onClick = { showOrchestrateDialog = true },
                                    enabled = canSendCommand && currentList?.canOrchestrate == true
                                ) {
                                    Text("Orchestrator'e ver")
                                }
                            }
                            if (currentList != null && !currentList.canOrchestrate) {
                                Text(
                                    text = "Bu listenin proje klasörü olmadığı için orchestrator kullanılamaz.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            items(card.requests, key = { "request_${it.id}" }) { request ->
                PermissionRequestCard(
                    request = request,
                    // As on the desktop, only a card with a list can be allowed for good.
                    hasList = card.listId != null || card.orchestrates != null,
                    enabled = canSendCommand,
                    onAnswer = onAnswerRequest,
                    onAllowAlways = onAllowAlways
                )
            }

            if (card.waitingDecisions > card.requests.size || card.decisions.isNotEmpty()) {
                item(key = "decisions") {
                    DecisionsSection(
                        card = card,
                        enabled = canSendCommand,
                        onDecide = onDecideNote
                    )
                }
            }

            item(key = "sessions_title") {
                Text(
                    text = "Oturumlar ve adımlar",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (selection.isLoadingHistory) {
                item(key = "loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else if (selection.historyError != null) {
                item(key = "history_error") {
                    Text(
                        text = selection.historyError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            } else {
                val history = selection.history.orEmpty()
                if (history.isEmpty()) {
                    item(key = "no_sessions") {
                        Text(
                            text = "Bu kart için henüz bir ajan oturumu yok.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    // Every row is an item of its own, so a long history is only drawn where it is visible.
                    items(historyRows, key = { it.key }) { row ->
                        when (row) {
                            is HistoryRow.Session -> SessionCard(
                                entry = row.entry,
                                isOpen = row.isOpen,
                                onToggle = { toggleRow(row.key, row.isOpen) }
                            )
                            is HistoryRow.Fold -> FoldRow(row = row, onToggle = { toggleRow(row.key, row.isOpen) })
                            is HistoryRow.Step -> StepRow(
                                row = row,
                                onToggle = { row.isOpen?.let { toggleRow(row.key, it) } },
                                onLoadStepImage = onLoadStepImage,
                                onPreviewImage = { name, bitmap -> previewImage = name to bitmap }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CardEditor(
    card: RemoteCard,
    draft: CardDraft,
    isLocked: Boolean,
    canSave: Boolean,
    isSaving: Boolean,
    error: String?,
    onChange: (title: String, description: String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The fields stay open for typing without a connection, only saving waits for it.
        OutlinedTextField(
            value = draft.title,
            onValueChange = { onChange(it.replace('\n', ' '), draft.description) },
            label = { Text("Başlık") },
            enabled = !isSaving,
            modifier = Modifier.fillMaxWidth()
        )
        // As on the desktop, only a card of a list has details.
        if (card.listId != null) {
            OutlinedTextField(
                value = draft.description,
                onValueChange = { onChange(draft.title, it) },
                label = { Text("Görev") },
                placeholder = { Text("Ajana gidecek ayrıntılar") },
                minLines = 3,
                maxLines = 12,
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (draft.conflictsWith(card)) {
            Text(
                text = "Bu kart sen düzenlerken değişti. Kaydedersen değiştirdiğin alanlara senin yazdığın geçer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (isLocked || card.archivedAt != null) {
            Text(
                text = if (isLocked) {
                    "Kart bir ajanda ya da orchestrator'deyken kaydedilemez. Yazdıkların duruyor."
                } else {
                    "Kart arşivde. Kaydetmek için önce arşivden çıkar."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSave, enabled = canSave) {
                Text("Kaydet")
            }
            TextButton(onClick = onCancel, enabled = !isSaving) {
                Text("Vazgeç")
            }
        }
    }
}

@Composable
private fun MoveCardDialog(
    card: RemoteCard,
    lists: List<RemoteList>,
    cards: Map<Long, RemoteCard>,
    order: Map<Long, List<Long>>,
    orchestrations: List<Orchestration>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (targetListId: Long, index: Int) -> Unit
) {
    var selectedListId by remember(card.id) { mutableStateOf(card.listId ?: lists.first().id) }
    var placeAtTop by remember(card.id) { mutableStateOf(false) }

    val targetIds = order[selectedListId].orEmpty()
    val sameList = selectedListId == card.listId
    val storedCards = remember(targetIds, cards) { targetIds.mapNotNull { cards[it] } }
    val displayedCards = remember(storedCards, orchestrations) {
        BoardTexts.sortCardsByStatus(storedCards, orchestrations)
    }
    val displayedIndex = displayedCards.indexOfFirst { it.id == card.id }
    val cardRank = BoardTexts.statusSortRank(BoardTexts.getStatus(card, orchestrations))
    val firstInGroup = displayedCards.indexOfFirst {
        BoardTexts.statusSortRank(BoardTexts.getStatus(it, orchestrations)) == cardRank
    }
    val lastInGroup = displayedCards.indexOfLast {
        BoardTexts.statusSortRank(BoardTexts.getStatus(it, orchestrations)) == cardRank
    }
    val endIndex = if (sameList) (targetIds.size - 1).coerceAtLeast(0) else targetIds.size

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kartı taşı") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Hedef liste",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                for (list in lists) {
                    val dotColor = BoardPalette.listColor(list.color)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled) { selectedListId = list.id }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedListId == list.id,
                            onClick = { selectedListId = list.id },
                            enabled = enabled
                        )
                        if (dotColor != null) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = list.name,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                Text(
                    text = "Konum",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) { placeAtTop = true }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = placeAtTop,
                        onClick = { placeAtTop = true },
                        enabled = enabled
                    )
                    Text("Listenin başına", style = MaterialTheme.typography.bodyMedium)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) { placeAtTop = false }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = !placeAtTop,
                        onClick = { placeAtTop = false },
                        enabled = enabled
                    )
                    Text("Listenin sonuna", style = MaterialTheme.typography.bodyMedium)
                }

                if (sameList && displayedIndex >= 0 && displayedCards.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val target = BoardTexts.mapDropIndex(
                                    storedCards = storedCards,
                                    displayedCards = displayedCards,
                                    movedCard = card,
                                    dropIndex = displayedIndex - 1,
                                    orchestrations = orchestrations
                                )
                                onConfirm(selectedListId, target)
                            },
                            enabled = enabled && displayedIndex > firstInGroup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Bir yukarı")
                        }
                        OutlinedButton(
                            onClick = {
                                val target = BoardTexts.mapDropIndex(
                                    storedCards = storedCards,
                                    displayedCards = displayedCards,
                                    movedCard = card,
                                    dropIndex = displayedIndex + 1,
                                    orchestrations = orchestrations
                                )
                                onConfirm(selectedListId, target)
                            },
                            enabled = enabled && displayedIndex < lastInGroup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Bir aşağı")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val targetIndex = if (placeAtTop) 0 else endIndex
                    onConfirm(selectedListId, targetIndex)
                },
                enabled = enabled
            ) {
                Text("Taşı")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç")
            }
        }
    )
}

@Composable
private fun StartAgentDialog(
    cardTitle: String,
    agents: List<RemoteAgent>,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (agentId: String, note: String) -> Unit
) {
    var selectedAgentId by remember(agents) { mutableStateOf(agents.firstOrNull()?.id.orEmpty()) }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ajana ver") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = cardTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = "Ajan seç",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                for (agent in agents) {
                    val dotColor = BoardPalette.parseHexColor(agent.color)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled) { selectedAgentId = agent.id }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedAgentId == agent.id,
                            onClick = { selectedAgentId = agent.id },
                            enabled = enabled
                        )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = agent.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = agent.provider,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 20_000) note = it },
                    label = { Text("Ek bilgi (isteğe bağlı)") },
                    placeholder = { Text("Bu notla ilgili ajana ek bilgi") },
                    maxLines = 4,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedAgentId, note) },
                enabled = enabled && selectedAgentId.isNotBlank()
            ) {
                Text("Başlat")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç")
            }
        }
    )
}

@Composable
private fun OrchestrateCardDialog(
    cardTitle: String,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (note: String) -> Unit
) {
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Orchestrator'e ver") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = cardTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 20_000) note = it },
                    label = { Text("Ek bilgi (isteğe bağlı)") },
                    placeholder = { Text("Orchestrator'e iletilecek ek not") },
                    maxLines = 4,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(note) },
                enabled = enabled
            ) {
                Text("Gönder")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç")
            }
        }
    )
}

@Composable
private fun HandoffDialog(
    agents: List<RemoteAgent>,
    quotas: Map<String, ProviderQuota>,
    currentAgentId: String?,
    isOrchestrator: Boolean,
    isRunning: Boolean,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (agentId: String, note: String) -> Unit
) {
    var selectedAgentId by remember(agents, currentAgentId) {
        mutableStateOf(BoardTexts.pickDefaultHandoffAgent(agents, quotas, currentAgentId))
    }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isRunning) "Çalışan ajanı durdur ve devret" else "Başka ajana devret") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isOrchestrator) {
                        "Projenin orchestrator modeli seçtiğin modele geçer. Önceki oturumun özeti aktarılır ve çalışan alt ajanlar korunur."
                    } else {
                        "Önceki oturumun özeti ve mevcut çalışma klasörü yeni ajana aktarılır."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                for (agent in agents) {
                    val dotColor = BoardPalette.parseHexColor(agent.color)
                    val left = BoardTexts.getAgentQuotaLeft(agent, quotas)
                    val label = agent.quotaGroup?.let { BoardTexts.quotaGroupName(it) } ?: agent.provider
                    val isCurrent = agent.id == currentAgentId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = enabled) { selectedAgentId = agent.id }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedAgentId == agent.id,
                            onClick = { selectedAgentId = agent.id },
                            enabled = enabled
                        )
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isCurrent) "${agent.name} (mevcut)" else agent.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (left != null) {
                            Text(
                                text = "%$left kaldı",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (left <= 15) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { if (it.length <= 20_000) note = it },
                    label = { Text("Devir notu") },
                    placeholder = { Text("Devir notu (isteğe bağlı)") },
                    maxLines = 4,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedAgentId, note) },
                enabled = enabled && selectedAgentId.isNotBlank()
            ) {
                Text(if (isRunning) "Durdur ve devret" else "Devret")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Vazgeç")
            }
        }
    )
}

@Composable
private fun DecisionsSection(
    card: RemoteCard,
    enabled: Boolean,
    onDecide: (decisionId: Long, isApproved: Boolean) -> Unit
) {
    val desktopOnlyCount = (card.waitingDecisions - card.decisions.size - card.requests.size).coerceAtLeast(0)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFD97706).copy(alpha = 0.10f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Bekleyen kararlar (${card.waitingDecisions - card.requests.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFB45309)
            )

            for (decision in card.decisions) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Proje hafızasına yazılsın mı?",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = decision.text,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onDecide(decision.id, true) },
                                enabled = enabled
                            ) {
                                Text("Onayla")
                            }
                            OutlinedButton(
                                onClick = { onDecide(decision.id, false) },
                                enabled = enabled
                            ) {
                                Text("Reddet")
                            }
                        }
                    }
                }
            }

            if (desktopOnlyCount > 0) {
                Text(
                    text = "$desktopOnlyCount ek onay (MCP bağlantısı gibi) yalnızca bilgisayardan görüntülenip yanıtlanabilir.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PermissionRequestCard(
    request: RemoteRequest,
    hasList: Boolean,
    enabled: Boolean,
    onAnswer: (requestId: Long, isApproved: Boolean) -> Unit,
    onAllowAlways: (requestId: Long) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFFD97706).copy(alpha = 0.10f)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = RequestTexts.question(request.action),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFB45309)
            )
            // Never shortened: the user approves exactly this.
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                SelectionContainer {
                    Text(
                        text = RequestTexts.visibleTarget(request.target),
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
            if (request.reason.isNotBlank()) {
                Text(text = request.reason, style = MaterialTheme.typography.bodyMedium)
            }
            if (request.isPrefix) {
                Text(
                    text = RequestTexts.PREFIX_WARNING,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Text(
                text = RequestTexts.scope(request.action),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = { onAnswer(request.id, true) }, enabled = enabled) {
                    Text("İzin ver")
                }
                if (hasList && request.canAllowAlways) {
                    FilledTonalButton(onClick = { onAllowAlways(request.id) }, enabled = enabled) {
                        Text("Bu listede hep izin ver")
                    }
                }
                OutlinedButton(onClick = { onAnswer(request.id, false) }, enabled = enabled) {
                    Text("Reddet")
                }
            }
        }
    }
}

@Composable
private fun SessionCard(entry: RemoteHistory, isOpen: Boolean, onToggle: () -> Unit) {
    val session = entry.session
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FoldChevron(isOpen = isOpen)
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = session.agentName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${BoardTexts.formatTime(session.startedAt)} · ${BoardTexts.formatDetails(session)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = BoardTexts.describeStatus(session),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (!session.error.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Text(
                        text = session.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FoldChevron(isOpen: Boolean) {
    Icon(
        imageVector = if (isOpen) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = if (isOpen) "Katla" else "Aç",
        modifier = Modifier.size(18.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun FoldRow(row: HistoryRow.Fold, onToggle: () -> Unit) {
    Surface(
        onClick = onToggle,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp * row.depth),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FoldChevron(isOpen = row.isOpen)
            Text(
                text = row.summary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (row.isRunning) {
                StepStateLabel(BoardTexts.describeStepState("running"))
            }
            if (row.failed > 0) {
                StepStateLabel("${row.failed} başarısız")
            }
            if (row.denied > 0) {
                StepStateLabel("${row.denied} izin yok")
            }
        }
    }
}

@Composable
private fun StepStateLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun StepRow(
    row: HistoryRow.Step,
    onToggle: () -> Unit,
    onLoadStepImage: suspend (cardId: Long, imageId: String) -> ByteArray?,
    onPreviewImage: (name: String, bitmap: ImageBitmap) -> Unit
) {
    val step = row.step
    val containerColor = when (step.kind) {
        "user" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        "connection" -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
        "tool", "thinking", "agent" -> MaterialTheme.colorScheme.surfaceVariant
        else -> Color.Transparent
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp * row.depth),
        shape = RoundedCornerShape(10.dp),
        color = containerColor
    ) {
        Column(
            modifier = Modifier
                .clickable(enabled = row.isOpen != null, onClick = onToggle)
                .padding(
                    horizontal = if (containerColor == Color.Transparent) 2.dp else 10.dp,
                    vertical = if (containerColor == Color.Transparent) 4.dp else 8.dp
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            when (step.kind) {
                "user" -> {
                    Text(
                        text = "Kullanıcı",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (step.body.isNotBlank()) {
                        Text(
                            text = step.body,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                "text" -> {
                    if (step.body.isNotBlank()) {
                        Text(
                            text = step.body,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    if (step.images.isNotEmpty()) {
                        StepImagesSection(
                            cardId = step.cardId,
                            images = step.images,
                            onLoadStepImage = onLoadStepImage,
                            onPreviewImage = onPreviewImage
                        )
                    }
                }
                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.isOpen?.let { FoldChevron(isOpen = it) }
                        Text(
                            text = BoardTexts.describeStep(step),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (step.state != "done") {
                            StepStateLabel(BoardTexts.describeStepState(step.state))
                        }
                    }
                    if (row.isOpen == true && step.body.isNotBlank()) {
                        Text(
                            text = step.body,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = if (step.kind == "tool") FontFamily.Monospace else null,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StepImagesSection(
    cardId: Long,
    images: List<RemoteStepImage>,
    onLoadStepImage: suspend (cardId: Long, imageId: String) -> ByteArray?,
    onPreviewImage: (name: String, bitmap: ImageBitmap) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (image in images) {
            StepImageCard(
                cardId = cardId,
                image = image,
                onLoadStepImage = onLoadStepImage,
                onPreviewImage = onPreviewImage
            )
        }
    }
}

@Composable
private fun StepImageCard(
    cardId: Long,
    image: RemoteStepImage,
    onLoadStepImage: suspend (cardId: Long, imageId: String) -> ByteArray?,
    onPreviewImage: (name: String, bitmap: ImageBitmap) -> Unit
) {
    var bitmap by remember(cardId, image.id) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(cardId, image.id) { mutableStateOf(true) }

    LaunchedEffect(cardId, image.id) {
        isLoading = true
        val bytes = onLoadStepImage(cardId, image.id)
        bitmap = if (bytes != null) {
            withContext(Dispatchers.Default) {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }
        } else {
            null
        }
        isLoading = false
    }

    if (!isLoading && bitmap == null) {
        return
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = bitmap != null) {
                bitmap?.let { onPreviewImage(image.name, it) }
            },
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val loaded = bitmap
            if (loaded != null) {
                Image(
                    bitmap = loaded,
                    contentDescription = image.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surface)
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
            Text(
                text = image.name,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ImagePreviewDialog(
    name: String,
    bitmap: ImageBitmap,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.88f)),
            color = Color.Black.copy(alpha = 0.88f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Önizlemeyi kapat",
                            tint = Color.White
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
