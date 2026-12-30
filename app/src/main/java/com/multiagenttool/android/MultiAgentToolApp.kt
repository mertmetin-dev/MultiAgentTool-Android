package com.multiagenttool.android

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.multiagenttool.android.network.NsdDiscovery
import com.multiagenttool.android.notifications.ConnectionService
import com.multiagenttool.android.notifications.PermissionNotifier
import com.multiagenttool.android.security.PairingStore
import com.multiagenttool.android.state.BoardViewModel
import com.multiagenttool.android.state.pendingRequests
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Holds the one view model, so its connection goes on when the screen is closed while the
 * connection service runs.
 */
class MultiAgentToolApp : Application(), ViewModelStoreOwner {

    override val viewModelStore = ViewModelStore()

    val viewModel: BoardViewModel by lazy {
        val factory = BoardViewModel.Factory(PairingStore.create(this), NsdDiscovery(this))
        ViewModelProvider(this, factory)[BoardViewModel::class.java]
    }

    override fun onCreate() {
        super.onCreate()
        val notifier = PermissionNotifier(this)
        MainScope().launch(Dispatchers.Main) {
            viewModel.uiState
                .map { Triple(it.server != null, it.isLoaded, it.pendingRequests()) }
                .distinctUntilChanged()
                .collect { (isPaired, isLoaded, pending) ->
                    if (!isPaired) {
                        notifier.update(emptyList())
                        ConnectionService.stop(this@MultiAgentToolApp)
                    } else if (isLoaded) {
                        notifier.update(pending)
                    }
                }
        }
    }
}
