package com.multiagenttool.android

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.multiagenttool.android.notifications.ConnectionService
import com.multiagenttool.android.state.BoardTab
import com.multiagenttool.android.ui.board.BoardScreen
import com.multiagenttool.android.ui.board.CardDetailScreen
import com.multiagenttool.android.ui.pairing.PairingScreen
import com.multiagenttool.android.ui.theme.MultiAgentToolTheme

class MainActivity : ComponentActivity() {

    private val viewModel get() = (application as MultiAgentToolApp).viewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Taps through a window of another app do not count, so nothing is approved by accident.
        window.decorView.filterTouchesWhenObscured = true
        if (savedInstanceState == null) openFromNotification(intent)

        setContent {
            MultiAgentToolTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val isPaired = state.server != null
                var notificationsEnabled by remember { mutableStateOf(areNotificationsEnabled()) }
                var hasAsked by rememberSaveable { mutableStateOf(false) }
                val askForNotifications = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) {
                    notificationsEnabled = areNotificationsEnabled()
                    if (isPaired) ConnectionService.start(this)
                }

                LaunchedEffect(isPaired) {
                    if (!isPaired) return@LaunchedEffect
                    if (!hasAsked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        hasAsked = true
                        askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        ConnectionService.start(this@MainActivity)
                    }
                }

                LifecycleStartEffect(viewModel) {
                    // The user may come back from the settings of the phone.
                    notificationsEnabled = areNotificationsEnabled()
                    if (viewModel.uiState.value.server != null) ConnectionService.start(this@MainActivity)
                    viewModel.onForeground()
                    onStopOrDispose { viewModel.onBackground(keepConnected = ConnectionService.isRunning) }
                }

                if (!isPaired) {
                    PairingScreen(
                        isPairing = state.pairingInProgress,
                        bannerMessage = state.bannerMessage,
                        onQrScanned = viewModel::pairWithQr,
                        onDismissBanner = viewModel::dismissBanner
                    )
                } else {
                    val selection = state.selection
                    val selectedCard = selection?.let { state.cards[it.cardId] }

                    if (selection != null && selectedCard != null) {
                        BackHandler(onBack = viewModel::closeCard)
                        CardDetailScreen(
                            card = selectedCard,
                            lists = state.lists,
                            cards = state.cards,
                            order = state.order,
                            agents = state.agents,
                            quotas = state.quotas,
                            selection = selection,
                            orchestrations = state.orchestrations,
                            connection = state.connection,
                            commandInProgress = state.commandInProgress,
                            commandError = state.commandError,
                            onBack = viewModel::closeCard,
                            onOpenCard = viewModel::openCard,
                            onRefreshQuotas = viewModel::refreshQuotas,
                            onDismissCommandError = viewModel::dismissCommandError,
                            onMoveCard = viewModel::moveCard,
                            onSetDone = viewModel::setCardDone,
                            onSetArchived = viewModel::setCardArchived,
                            onRemoveCard = viewModel::removeCard,
                            draft = state.drafts[selectedCard.id],
                            onStartEditing = viewModel::startEditing,
                            onChangeDraft = viewModel::changeDraft,
                            onCancelEditing = viewModel::cancelEditing,
                            onSaveDraft = viewModel::saveDraft,
                            onStartAgent = viewModel::startAgent,
                            onHandoff = viewModel::handoffCard,
                            onOrchestrateCard = viewModel::orchestrateCard,
                            onReply = viewModel::replyToCard,
                            onStop = viewModel::stopCard,
                            onDecideNote = viewModel::decideNote,
                            onAnswerRequest = viewModel::answerRequest,
                            onAllowAlways = viewModel::allowRequestAlways,
                            onLoadStepImage = viewModel::loadStepImage,
                            getCardTitle = { state.cards[it]?.title }
                        )
                    } else {
                        // Back leads to the board before it leaves the app.
                        BackHandler(enabled = state.tab != BoardTab.BOARD) { viewModel.selectTab(BoardTab.BOARD) }
                        BoardScreen(
                            state = state,
                            notificationsBlocked = !notificationsEnabled,
                            onOpenNotificationSettings = ::openNotificationSettings,
                            onSelectList = viewModel::selectList,
                            onToggleHiddenLists = viewModel::toggleHiddenLists,
                            onOpenCard = viewModel::openCard,
                            onCreateCard = viewModel::createCard,
                            onDismissCommandError = viewModel::dismissCommandError,
                            onRefresh = viewModel::refreshNow,
                            onConnectToAddress = viewModel::connectToAddress,
                            onUnpair = viewModel::unpairLocally,
                            onSelectTab = viewModel::selectTab,
                            onChangeNewSession = viewModel::changeNewSession,
                            onStartNewSession = viewModel::startNewSession,
                            onRefreshSkills = viewModel::loadSkills,
                            onRefreshQuotas = viewModel::refreshQuotas
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFromNotification(intent)
    }

    private fun openFromNotification(intent: Intent) {
        val cardId = intent.getLongExtra(EXTRA_CARD_ID, 0)
        if (cardId > 0) viewModel.openCardWhenLoaded(cardId)
    }

    private fun areNotificationsEnabled(): Boolean =
        getSystemService(NotificationManager::class.java).areNotificationsEnabled()

    private fun openNotificationSettings() {
        startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        )
    }

    companion object {
        /** The card a notification is about. */
        const val EXTRA_CARD_ID = "cardId"
    }
}
