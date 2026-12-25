package com.jrs8205.appletvremote.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jrs8205.appletvremote.AppContainer
import com.jrs8205.appletvremote.data.AppButtons
import com.jrs8205.appletvremote.data.AppIcon
import com.jrs8205.appletvremote.data.ColorWay
import com.jrs8205.appletvremote.data.HapticStrength
import com.jrs8205.appletvremote.data.NavigationMode
import com.jrs8205.appletvremote.data.PairedDevice
import com.jrs8205.appletvremote.data.Settings
import com.jrs8205.appletvremote.nowplaying.NowPlayingState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val container: AppContainer) : ViewModel() {

    val settings: StateFlow<Settings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Settings())
    val device: StateFlow<PairedDevice?> = container.deviceRepository.device
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setNavigationMode(mode: NavigationMode) = viewModelScope.launch { container.settingsRepository.setNavigationMode(mode) }
    fun setHardwareVolume(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setUseHardwareVolumeButtons(enabled) }
    fun setSkipForward(seconds: Int) = viewModelScope.launch { container.settingsRepository.setSkipForwardSeconds(seconds) }
    fun setSkipBackward(seconds: Int) = viewModelScope.launch { container.settingsRepository.setSkipBackwardSeconds(seconds) }
    fun setHaptics(strength: HapticStrength) = viewModelScope.launch { container.settingsRepository.setHapticStrength(strength) }
    fun setAppButtons(which: AppButtons) = viewModelScope.launch { container.settingsRepository.setAppButtons(which) }
    fun setAnswerPrompt(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setAnswerPrompt(enabled) }
    fun setMediaNotification(enabled: Boolean) = viewModelScope.launch { container.settingsRepository.setMediaNotificationEnabled(enabled) }
    fun setReadyMinutes(minutes: Int) = viewModelScope.launch { container.settingsRepository.setReadyMinutes(minutes) }
    fun setColorWay(colorWay: ColorWay) = viewModelScope.launch { container.settingsRepository.setColorWay(colorWay) }
    fun setIcon(icon: AppIcon) = container.setIcon(icon)
    val nowPlaying: StateFlow<NowPlayingState> = container.nowPlaying.state
    fun setUpNowPlaying() = container.nowPlaying.startSetup()
    fun setCoverDownloads(allowed: Boolean) = viewModelScope.launch { container.settingsRepository.setCoverDownloads(allowed) }
    fun turnOffNowPlaying() = container.nowPlaying.turnOff()
    fun forgetDevice() = viewModelScope.launch { container.remoteController.forget() }
}
