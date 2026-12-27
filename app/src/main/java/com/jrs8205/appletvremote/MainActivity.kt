package com.jrs8205.appletvremote

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.share.SharedTitleBar
import com.jrs8205.appletvremote.ui.RootViewModel
import com.jrs8205.appletvremote.ui.Screen
import com.jrs8205.appletvremote.ui.WakeDialog
import com.jrs8205.appletvremote.ui.WithHaptics
import com.jrs8205.appletvremote.ui.apps.AppsScreen
import com.jrs8205.appletvremote.ui.apps.AppsViewModel
import com.jrs8205.appletvremote.ui.onboarding.OnboardingScreen
import com.jrs8205.appletvremote.ui.pairing.PairingScreen
import com.jrs8205.appletvremote.ui.pairing.PairingViewModel
import com.jrs8205.appletvremote.ui.remote.CoverQuestionDialog
import com.jrs8205.appletvremote.ui.remote.NowPlayingSetupDialog
import com.jrs8205.appletvremote.ui.remote.RemoteScreen
import com.jrs8205.appletvremote.ui.remote.RemoteViewModel
import com.jrs8205.appletvremote.ui.settings.HidProbeScreen
import com.jrs8205.appletvremote.ui.settings.LogScreen
import com.jrs8205.appletvremote.ui.settings.SettingsScreen
import com.jrs8205.appletvremote.ui.settings.SettingsViewModel
import com.jrs8205.appletvremote.ui.settings.TextScreen
import com.jrs8205.appletvremote.ui.theme.AppTheme
import com.jrs8205.appletvremote.voice.VoiceActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val factory = object : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
            val container = appContainer
            return when (modelClass) {
                RootViewModel::class.java -> RootViewModel(container)
                PairingViewModel::class.java -> PairingViewModel(container)
                RemoteViewModel::class.java -> RemoteViewModel(container)
                SettingsViewModel::class.java -> SettingsViewModel(container)
                AppsViewModel::class.java -> AppsViewModel(container)
                else -> throw IllegalArgumentException("unknown view model $modelClass")
            } as T
        }
    }

    private val rootViewModel: RootViewModel by viewModels { factory }
    private val pairingViewModel: PairingViewModel by viewModels { factory }
    private val remoteViewModel: RemoteViewModel by viewModels { factory }
    private val settingsViewModel: SettingsViewModel by viewModels { factory }
    private val appsViewModel: AppsViewModel by viewModels { factory }
    /** The media controls and the connection notice show without this too, only less visibly; the answer needs no handling. */
    private val askForNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    @Volatile private var volumeKeysControlTv = false
    @Volatile private var remoteVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openRequestedScreen(intent)
        lifecycleScope.launch {
            appContainer.settingsRepository.settings.collect { volumeKeysControlTv = it.useHardwareVolumeButtons }
        }
        setContent {
            val settings by settingsViewModel.settings.collectAsStateWithLifecycle()
            AppTheme(settings.colorWay) {
                val screen by rootViewModel.screen.collectAsStateWithLifecycle()
                remoteVisible = screen == Screen.REMOTE
                LaunchedEffect(screen == Screen.REMOTE) { if (screen == Screen.REMOTE) askForNotificationsOnce() }
                val setup by appContainer.nowPlaying.setup.collectAsStateWithLifecycle()
                NowPlayingSetupDialog(setup, onPin = appContainer.nowPlaying::submitPin, onRetry = appContainer.nowPlaying::startSetup, onClose = appContainer.nowPlaying::endSetup)
                val coverServer by appContainer.nowPlaying.coverQuestion.collectAsStateWithLifecycle()
                // Closing the question without an answer leaves it for the next time the app is opened.
                var coversLater by rememberSaveable { mutableStateOf(false) }
                coverServer?.takeIf { !coversLater && screen == Screen.REMOTE }?.let { CoverQuestionDialog(it, onAnswer = settingsViewModel::setCoverDownloads, onLater = { coversLater = true }) }
                val canGoBack by rootViewModel.canGoBack.collectAsStateWithLifecycle()
                // Leaving in the middle of a pairing gives it up, so the next visit starts with a fresh search.
                val goBack: () -> Unit = {
                    if (screen == Screen.PAIRING) pairingViewModel.cancel()
                    rootViewModel.back()
                }
                BackHandler(enabled = canGoBack, onBack = goBack)
                val wake by appContainer.wakeQuestion.collectAsStateWithLifecycle()
                wake?.let { question -> WakeDialog(question.readiness, onConfirm = { appContainer.wakeAndOpen(question.id) }, onDismiss = appContainer::dismissWake) }
                val shared by appContainer.sharedTitle.collectAsStateWithLifecycle()
                WithHaptics(settings.hapticStrength) { Surface(modifier = Modifier.fillMaxSize()) {
                    when (screen) {
                        Screen.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                        Screen.ONBOARDING -> OnboardingScreen(settingsRepository = appContainer.settingsRepository)
                        Screen.PAIRING -> PairingScreen(viewModel = pairingViewModel, onPaired = { rootViewModel.clearOverlays() }, onBack = goBack.takeIf { canGoBack })
                        Screen.REMOTE -> RemoteScreen(
                            viewModel = remoteViewModel,
                            onOpenSettings = rootViewModel::openSettings,
                            onOpenApps = rootViewModel::openApps,
                            onPair = rootViewModel::openPairing,
                            onVoice = { startActivity(Intent(this@MainActivity, VoiceActivity::class.java)) },
                        )
                        Screen.APPS -> AppsScreen(viewModel = appsViewModel, onBack = { rootViewModel.back() })
                        Screen.SETTINGS -> SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = { rootViewModel.back() },
                            onOpenLogs = rootViewModel::openLogs,
                            onOpenPrivacy = rootViewModel::openPrivacy,
                            onOpenAbout = rootViewModel::openAbout,
                            onOpenHistory = rootViewModel::openHistory,
                            onPairAnother = rootViewModel::openPairing,
                            onOpenHidProbe = rootViewModel::openHidProbe,
                        )
                        Screen.LOGS -> LogScreen(log = appContainer.connectionLog, onBack = { rootViewModel.back() }, onShare = ::shareLog)
                        Screen.PRIVACY -> TextScreen(R.string.settings_privacy, listOf(R.raw.privacy), onBack = { rootViewModel.back() })
                        Screen.ABOUT -> TextScreen(R.string.settings_about, listOf(R.raw.about, R.raw.license), onBack = { rootViewModel.back() })
                        Screen.HISTORY -> TextScreen(R.string.settings_history, listOf(R.raw.history), onBack = { rootViewModel.back() })
                        Screen.HID_PROBE -> HidProbeScreen(onPress = remoteViewModel::press, onBack = { rootViewModel.back() })
                    }
                    shared?.takeIf { screen == Screen.REMOTE }?.let { SharedTitleBar(appContainer, it) }
                } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openRequestedScreen(intent)
    }

    private fun openRequestedScreen(intent: Intent) {
        when (intent.getStringExtra(EXTRA_SCREEN)) {
            SCREEN_REMOTE -> rootViewModel.clearOverlays()
            SCREEN_PLAYING -> {
                rootViewModel.clearOverlays()
                remoteViewModel.openPlaying()
            }
            SCREEN_APPS -> rootViewModel.openApps()
            SCREEN_SETTINGS -> rootViewModel.openSettings()
            SCREEN_PRIVACY -> rootViewModel.openPrivacy()
            SCREEN_ABOUT -> rootViewModel.openAbout()
        }
    }

    private suspend fun askForNotificationsOnce() {
        val settings = appContainer.settingsRepository
        if (settings.settings.first().notificationsAsked) return
        settings.setNotificationsAsked()
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /** Offers a copy of the log files (current and previous) to any app that takes text files. */
    private fun shareLog() {
        lifecycleScope.launch(Dispatchers.IO) {
            // A copy, not the live files: the share sheet itself logs lines, and one of them could rotate the file being read.
            val uris = appContainer.logSink.snapshot().map { FileProvider.getUriForFile(this@MainActivity, "$packageName.logs", it) }
            if (uris.isEmpty()) return@launch
            val send = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
            send.type = "text/plain"
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            withContext(Dispatchers.Main) { startActivity(Intent.createChooser(send, getString(R.string.share_log))) }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!volumeKeysControlTv || !remoteVisible) return super.onKeyDown(keyCode, event)
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> { remoteViewModel.press(HidButton.VOLUME_UP); true }
            KeyEvent.KEYCODE_VOLUME_DOWN -> { remoteViewModel.press(HidButton.VOLUME_DOWN); true }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (volumeKeysControlTv && remoteVisible && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)) return true
        return super.onKeyUp(keyCode, event)
    }

    companion object {
        const val EXTRA_SCREEN = "com.jrs8205.appletvremote.extra.SCREEN"
        private const val SCREEN_REMOTE = "remote"
        const val SCREEN_PLAYING = "playing"
        const val SCREEN_APPS = "apps"
        const val SCREEN_SETTINGS = "settings"
        const val SCREEN_PRIVACY = "privacy"
        const val SCREEN_ABOUT = "about"

        /** Brings the remote itself to the front, whatever screen was open. */
        fun remote(context: Context): Intent = Intent(context, MainActivity::class.java).putExtra(EXTRA_SCREEN, SCREEN_REMOTE)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
