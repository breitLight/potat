package com.jrs8205.appletvremote.quick

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.control.RemoteAction
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.PlayState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Quick Settings tile that plays or pauses the Apple TV without opening anything. */
class PlayPauseTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var updates: Job? = null

    override fun onStartListening() {
        updates?.cancel()
        updates = scope.launch {
            appContainer.remoteController.state.collect { state ->
                val tile = qsTile ?: return@collect
                val playing = state.connection == ConnectionState.Ready && state.media.playState == PlayState.PLAYING
                tile.state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.subtitle = when {
                    state.device == null -> getString(R.string.tile_not_paired)
                    state.connection == ConnectionState.Connecting -> getString(R.string.state_connecting)
                    state.connection == ConnectionState.Ready && state.media.playState == PlayState.PAUSED -> getString(R.string.media_paused)
                    playing -> getString(R.string.media_playing)
                    else -> state.device.name
                }
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        updates?.cancel()
        updates = null
    }

    override fun onClick() = QuickControl.start(this, RemoteAction.PLAY_PAUSE)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
