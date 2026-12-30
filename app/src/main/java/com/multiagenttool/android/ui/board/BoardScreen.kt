package com.multiagenttool.android.ui.board

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.ViewKanban
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.multiagenttool.android.protocol.Orchestration
import com.multiagenttool.android.protocol.RemoteCard
import com.multiagenttool.android.protocol.RemoteList
import com.multiagenttool.android.state.BoardTab
import com.multiagenttool.android.state.BoardTexts
import com.multiagenttool.android.state.BoardUiState
import com.multiagenttool.android.state.CardStatusUi
import com.multiagenttool.android.state.ConnectionStatus
import com.multiagenttool.android.state.NewSessionDraft
import com.multiagenttool.android.state.agentsOverview
import com.multiagenttool.android.state.pendingRequests
import com.multiagenttool.android.ui.theme.BoardPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BoardScreen(
    state: BoardUiState,
    notificationsBlocked: Boolean,
    onOpenNotificationSettings: () -> Unit,
    onSelectList: (Long) -> Unit,
    onToggleHiddenLists: () -> Unit,
    onOpenCard: (Long) -> Unit,
    onCreateCard: (listId: Long, title: String, onSuccess: () -> Unit) -> Unit,
    onDismissCommandError: () -> Unit,
    onRefresh: () -> Unit,
    onConnectToAddress: (String) -> Unit,
    onUnpair: () -> Unit,
    onSelectTab: (BoardTab) -> Unit,
    onChangeNewSession: (NewSessionDraft) -> Unit,
    onStartNewSession: () -> Unit,
    onRefreshSkills: () -> Unit,
    onRefreshQuotas: () -> Unit
) {
    var showUnpairDialog by remember { mutableStateOf(false) }
    var showAddressDialog by remember { mutableStateOf(false) }
    var showUsageDialog by remember { mutableStateOf(false) }
    var address by remember { mutableStateOf("") }
    var showAddCardDialog by remember { mutableStateOf(false) }
    var newCardTitle by remember { mutableStateOf("") }

    val visibleLists = remember(state.lists, state.showHiddenLists) {
        if (state.showHiddenLists) state.lists else state.lists.filterNot { it.isHidden }
    }
    val hasHiddenLists = remember(state.lists) { state.lists.any { it.isHidden } }

    val activeListId = state.selectedListId?.takeIf { id -> visibleLists.any { it.id == id } }
        ?: visibleLists.firstOrNull()?.id
    val activeList = remember(visibleLists, activeListId) {
        visibleLists.firstOrNull { it.id == activeListId }
    }

    val activeCards = remember(state.order, state.cards, state.orchestrations, activeListId) {
        val ids = activeListId?.let { state.order[it] }.orEmpty()
        BoardTexts.sortCardsByStatus(ids.mapNotNull { state.cards[it] }, state.orchestrations)
    }
    val archivedCards = remember(state.cards, activeListId) {
        if (activeListId == null) {
            emptyList()
        } else {
            state.cards.values
                .filter { it.listId == activeListId && it.archivedAt != null }
                .sortedByDescending { it.archivedAt }
        }
    }
    var showArchived by remember(activeListId) { mutableStateOf(false) }
    val isConnected = state.connection is ConnectionStatus.Connected

    if (showAddCardDialog && activeListId != null) {
        AlertDialog(
            onDismissRequest = {
                if (!state.commandInProgress) {
                    showAddCardDialog = false
                }
            },
            title = { Text("Yeni kart · ${activeList?.name.orEmpty()}") },
            text = {
                OutlinedTextField(
                    value = newCardTitle,
                    onValueChange = { if (it.length <= 500) newCardTitle = it },
                    label = { Text("Kart başlığı") },
                    singleLine = false,
                    maxLines = 4,
                    enabled = !state.commandInProgress,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateCard(activeListId, newCardTitle) {
                            newCardTitle = ""
                            showAddCardDialog = false
                        }
                    },
                    enabled = isConnected && !state.commandInProgress && newCardTitle.isNotBlank()
                ) {
                    Text("Ekle")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showAddCardDialog = false },
                    enabled = !state.commandInProgress
                ) {
                    Text("Vazgeç")
                }
            }
        )
    }

    if (showAddressDialog) {
        AlertDialog(
            onDismissRequest = { showAddressDialog = false },
            title = { Text("Adresi elle gir") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Masaüstünde Ayarlar > Android uygulaması ekranında görünen adresi yaz. Yalnızca eşleştiğin bilgisayara bağlanılır.")
                    OutlinedTextField(
                        value = address,
                        onValueChange = { if (it.length <= 80) address = it },
                        label = { Text("IP adresi") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAddressDialog = false
                        onConnectToAddress(address)
                    },
                    enabled = address.isNotBlank()
                ) {
                    Text("Bağlan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddressDialog = false }) {
                    Text("Vazgeç")
                }
            }
        )
    }

    if (showUsageDialog) {
        UsageDialog(
            agents = state.agents,
            quotas = state.quotas,
            isRefreshing = state.quotasRefreshing,
            canRefresh = isConnected,
            onRefresh = onRefreshQuotas,
            onDismiss = { showUsageDialog = false }
        )
    }

    if (showUnpairDialog) {
        AlertDialog(
            onDismissRequest = { showUnpairDialog = false },
            title = { Text("Eşleşmeyi kaldır") },
            text = {
                Text("Bu telefondaki bağlantı bilgileri ve anahtar silinecek. Tekrar bağlanmak için masaüstünden yeni QR kod okutman gerekir.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnpairDialog = false
                        onUnpair()
                    }
                ) {
                    Text("Kaldır", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnpairDialog = false }) {
                    Text("Vazgeç")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = state.server?.computerName ?: "MultiAgentTool",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        ConnectionStatusRow(status = state.connection)
                    }
                },
                actions = {
                    if (hasHiddenLists && state.tab == BoardTab.BOARD) {
                        IconButton(onClick = onToggleHiddenLists) {
                            Icon(
                                imageVector = if (state.showHiddenLists) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = "Gizli listeler"
                            )
                        }
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Yenile"
                        )
                    }
                    IconButton(onClick = { showUnpairDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.LinkOff,
                            contentDescription = "Eşleşmeyi kaldır"
                        )
                    }
                }
            )
        },
        bottomBar = { BoardMenu(state = state, onSelectTab = onSelectTab) },
        floatingActionButton = {
            if (state.tab == BoardTab.BOARD && state.isLoaded && activeListId != null && isConnected) {
                FloatingActionButton(
                    onClick = {
                        if (!state.commandInProgress) {
                            showAddCardDialog = true
                        }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Yeni kart ekle"
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
        ) {
            if (state.connection is ConnectionStatus.Reconnecting && !state.connection.detail.isNullOrBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text(
                            text = state.connection.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        TextButton(
                            onClick = { showAddressDialog = true },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Text("Adresi elle gir")
                        }
                    }
                }
            }

            if (state.commandError != null) {
                CommandErrorBanner(
                    message = state.commandError,
                    onDismiss = onDismissCommandError
                )
            }

            if (notificationsBlocked) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Bildirimler kapalı, izin istekleri haber verilmez.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenNotificationSettings) {
                        Text("Aç")
                    }
                }
            }

            // Also the way to the cards that are in no list, such as an orchestrator.
            for (pending in state.pendingRequests()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenCard(pending.cardId) },
                    color = Color(0xFFD97706).copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "İzin bekliyor: ${pending.cardTitle}",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }

            if (state.tab == BoardTab.BOARD && (state.quotas.isNotEmpty() || state.agents.isNotEmpty())) {
                UsageStrip(
                    agents = state.agents,
                    quotas = state.quotas,
                    onOpenDetails = { showUsageDialog = true }
                )
            }

            if (!state.isLoaded) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Pano yükleniyor...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                return@Column
            }

            when (state.tab) {
                BoardTab.NEW_SESSION -> {
                    NewSessionPage(state = state, onChange = onChangeNewSession, onStart = onStartNewSession)
                    return@Column
                }
                BoardTab.AGENTS -> {
                    AgentsPage(state = state, onOpenCard = onOpenCard)
                    return@Column
                }
                BoardTab.SKILLS -> {
                    SkillsPage(state = state, onRefresh = onRefreshSkills)
                    return@Column
                }
                BoardTab.BOARD -> Unit
            }

            if (visibleLists.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleLists, key = { it.id }) { list ->
                        val count = state.order[list.id]?.size ?: 0
                        val dotColor = BoardPalette.listColor(list.color)
                        FilterChip(
                            selected = list.id == activeListId,
                            onClick = { onSelectList(list.id) },
                            label = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (dotColor != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(dotColor)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text("${list.name} ($count)")
                                }
                            }
                        )
                    }
                }
            }

            if (activeCards.isEmpty() && archivedCards.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (visibleLists.isEmpty()) "Henüz liste yok." else "Bu listede kart yok.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activeCards.isEmpty()) {
                        item(key = "empty_active") {
                            Text(
                                text = "Bu listede aktif kart yok.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    } else {
                        items(activeCards, key = { it.id }) { card ->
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

                    if (archivedCards.isNotEmpty()) {
                        item(key = "archived_toggle") {
                            TextButton(onClick = { showArchived = !showArchived }) {
                                Text(
                                    text = if (showArchived) {
                                        "Arşivdeki kartları gizle (${archivedCards.size})"
                                    } else {
                                        "Arşivdeki kartları göster (${archivedCards.size})"
                                    }
                                )
                            }
                        }
                        if (showArchived) {
                            items(archivedCards, key = { "archived_${it.id}" }) { card ->
                                BoardCardItem(
                                    card = card,
                                    status = BoardTexts.getStatus(card, state.orchestrations),
                                    liveStep = null,
                                    orchestrations = state.orchestrations,
                                    lists = state.lists,
                                    cards = state.cards,
                                    onClick = { onOpenCard(card.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardMenu(state: BoardUiState, onSelectTab: (BoardTab) -> Unit) {
    val activeCount = state.agentsOverview().activeCount

    NavigationBar {
        for (tab in BoardTab.entries) {
            val icon = when (tab) {
                BoardTab.NEW_SESSION -> Icons.Default.Edit
                BoardTab.BOARD -> Icons.Default.ViewKanban
                BoardTab.AGENTS -> Icons.Default.SmartToy
                BoardTab.SKILLS -> Icons.Default.AutoAwesome
            }
            NavigationBarItem(
                selected = tab == state.tab,
                onClick = { onSelectTab(tab) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (tab == BoardTab.AGENTS && activeCount > 0) {
                                Badge { Text("$activeCount") }
                            }
                        }
                    ) {
                        Icon(imageVector = icon, contentDescription = null)
                    }
                },
                label = { Text(tab.title) }
            )
        }
    }
}

@Composable
fun CommandErrorBanner(
    message: String,
    onDismiss: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onDismiss) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Kapat",
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

@Composable
private fun ConnectionStatusRow(status: ConnectionStatus) {
    val (label, dotColor) = when (status) {
        ConnectionStatus.Connected -> "Bağlı" to Color(0xFF16A34A)
        ConnectionStatus.Connecting -> "Bağlanıyor..." to Color(0xFFD97706)
        is ConnectionStatus.Reconnecting -> "Yeniden bağlanıyor..." to Color(0xFFD97706)
        ConnectionStatus.Unpaired -> "Bağlı değil" to Color(0xFF64748B)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun BoardCardItem(
    card: RemoteCard,
    status: CardStatusUi?,
    liveStep: String?,
    orchestrations: List<Orchestration>,
    lists: List<RemoteList> = emptyList(),
    cards: Map<Long, RemoteCard> = emptyMap(),
    onClick: () -> Unit
) {
    val ownOrchestration = orchestrations.firstOrNull { it.cardId == card.id }
    val isOrchestrator = ownOrchestration != null
    val task = BoardTexts.findTask(orchestrations, card.id)
    val waitsFor = task?.waitsFor.orEmpty().mapNotNull { cards[it]?.title }
    val delegatedFrom = task?.delegatedFrom
    val delegatedTo = ownOrchestration?.delegations ?: BoardTexts.findDelegationsFrom(orchestrations, card.id)
    fun listName(listId: Long) = lists.firstOrNull { it.id == listId }?.name ?: "#$listId"

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (card.archivedAt != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    BadgePill(
                        text = "Arşivde",
                        color = Color(0xFF64748B)
                    )
                } else if (card.doneAt != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    BadgePill(
                        text = "Bitti",
                        color = Color(0xFF16A34A)
                    )
                }
            }

            if (card.description.isNotBlank()) {
                Text(
                    text = card.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (delegatedFrom != null) {
                Text(
                    text = BoardTexts.describeDelegatedFrom(
                        listName(delegatedFrom.listId),
                        cards[delegatedFrom.cardId]?.title ?: "#${delegatedFrom.cardId}"
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            for (delegation in delegatedTo) {
                Text(
                    text = BoardTexts.describeDelegatedTo(
                        listName(delegation.listId),
                        cards[delegation.cardId]?.title ?: "#${delegation.cardId}",
                        delegation.state
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (waitsFor.isNotEmpty()) {
                Text(
                    text = "Önce bitmesi gereken: ${waitsFor.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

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
                if (isOrchestrator) {
                    BadgePill(
                        text = "Orchestrator",
                        color = Color(0xFF7C3AED)
                    )
                }
                if (card.session != null) {
                    Text(
                        text = card.session.agentName,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (card.waitingDecisions > 0) {
                Text(
                    text = BoardTexts.describeWaitingDecisions(card.waitingDecisions),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFD97706)
                )
            }

            if (!liveStep.isNullOrBlank() && status?.isRunning == true) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = liveStep,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun BadgePill(
    text: String,
    color: Color
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
