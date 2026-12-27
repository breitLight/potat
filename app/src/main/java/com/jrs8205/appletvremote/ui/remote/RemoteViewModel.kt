package com.jrs8205.appletvremote.ui.remote

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jrs8205.appletvremote.AppContainer
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.data.AppButtons
import com.jrs8205.appletvremote.data.Settings
import com.jrs8205.appletvremote.nowplaying.NowPlayingState
import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.protocol.companion.MediaCommand
import com.jrs8205.appletvremote.protocol.companion.TouchPhase
import com.jrs8205.appletvremote.remote.RemoteState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RemoteViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<RemoteState> = container.remoteController.state
    val settings: StateFlow<Settings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Settings())

    val quickApps: StateFlow<List<TvApp>> = combine(container.appsRepository.library, container.settingsRepository.settings) { library, settings ->
        when (settings.appButtons) {
            AppButtons.SUGGESTED -> library.quickPicks(QUICK_APPS)
            AppButtons.STARRED -> library.favorites
            AppButtons.OFF -> emptyList()
        }
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val nowPlaying: StateFlow<NowPlayingState> = container.nowPlaying.state
    val cover: StateFlow<Bitmap?> = container.cover

    fun seek(seconds: Double) = container.nowPlaying.seek(seconds)
    fun setUpNowPlaying() = container.nowPlaying.startSetup()
    fun dismissNowPlayingOffer() {
        viewModelScope.launch { container.settingsRepository.setNowPlayingOfferDismissed() }
    }
    fun padCenterUsed() {
        if (!settings.value.padCenterUsed) viewModelScope.launch { container.settingsRepository.setPadCenterUsed() }
    }
    fun launch(app: TvApp) = container.open(app.id)
    fun press(button: HidButton) = container.remoteController.press(button)
    fun hold(button: HidButton, holdMs: Long) = container.remoteController.press(button, holdMs)
    fun buttonDown(button: HidButton) = container.remoteController.buttonDown(button)
    fun buttonUp(button: HidButton) = container.remoteController.buttonUp(button)
    fun togglePower() = container.remoteController.togglePower()
    fun media(command: MediaCommand) = container.remoteController.media(command)
    /** Set while the now playing view is asked for from outside, until it opens or nothing turns out to play. */
    val playingWanted = MutableStateFlow(false)
    fun openPlaying() { playingWanted.value = true }
    fun skipForward() = container.remoteController.skip(settings.value.skipForwardSeconds.toDouble())
    fun skipBackward() = container.remoteController.skip(-settings.value.skipBackwardSeconds.toDouble())
    fun touch(phase: TouchPhase, x: Int, y: Int) = container.remoteController.touch(phase, x, y)
    fun connect() = container.remoteController.connect()
    fun sendText(text: String) = container.remoteController.sendText(text)
    fun refreshKeyboard() = container.remoteController.refreshKeyboard()

    private companion object {
        const val QUICK_APPS = 6
    }
}
