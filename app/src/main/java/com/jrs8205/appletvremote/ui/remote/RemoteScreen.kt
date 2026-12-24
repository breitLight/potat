package com.jrs8205.appletvremote.ui.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.nowplaying.NowPlayingLink
import com.jrs8205.appletvremote.protocol.companion.CompanionException
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.protocol.companion.PlayState
import com.jrs8205.appletvremote.protocol.companion.SystemStatus
import com.jrs8205.appletvremote.protocol.companion.TouchPhase
import com.jrs8205.appletvremote.protocol.pairing.PairingException
import com.jrs8205.appletvremote.remote.RemoteState
import com.jrs8205.appletvremote.ui.keyboard.TextInputSheet
import com.jrs8205.appletvremote.ui.theme.LocalRemotePalette
import com.jrs8205.appletvremote.ui.theme.remoteBody
import kotlinx.coroutines.delay

/** The Siri Remote layout, anchored to the bottom of the screen so every control sits under the thumb. */
@Composable
fun RemoteScreen(viewModel: RemoteViewModel, onOpenSettings: () -> Unit, onOpenApps: () -> Unit, onPair: () -> Unit, onVoice: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var showKeyboard by remember { mutableStateOf(false) }
    // The TV reports when a text field gains focus; open the sheet then, and close it when focus leaves.
    LaunchedEffect(state.keyboard != null) { showKeyboard = state.keyboard != null }
    LaunchedEffect(state.device?.credentials?.controller?.pairingId) { if (state.device != null) viewModel.connect() }

    val padActions = remember(viewModel) {
        object : ClickPadActions {
            override fun click(button: HidButton) = viewModel.press(button)
            override fun hold(button: HidButton) = viewModel.hold(button, BUTTON_HOLD_MS)
            override fun buttonDown(button: HidButton) = viewModel.buttonDown(button)
            override fun buttonUp(button: HidButton) = viewModel.buttonUp(button)
            override fun touch(phase: TouchPhase, x: Int, y: Int) = viewModel.touch(phase, x, y)
        }
    }
    val haptics = settings.hapticsEnabled
    val palette = LocalRemotePalette.current
    val quickApps by viewModel.quickApps.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val cover by viewModel.cover.collectAsStateWithLifecycle()
    var showPlaying by remember { mutableStateOf(false) }
    val playing = nowPlaying.playing

    Column(
        modifier = Modifier
            .fillMaxSize()
            .remoteBody(palette)
            .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 20.dp, top = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    state.device?.name ?: stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val live = state.connection == ConnectionState.Ready
                    Box(Modifier.size(7.dp).background(if (live) palette.accent else palette.muted, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        when {
                            state.wakingTv -> wakeLabel(state.wakeStartedAtMs)
                            live -> activityLabel(state)
                            else -> connectionLabel(state.connection)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted,
                    )
                }
                val failure = state.connection as? ConnectionState.Failed
                if (failure != null && !state.wakingTv) {
                    Text(failureLabel(failure.reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    if (failure.reason is PairingException.CredentialsRejected) {
                        TextButton(onClick = onPair, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.pair_again)) }
                    }
                }
            }
            RemoteButton(
                contentDescription = stringResource(R.string.cd_power),
                onTap = viewModel::togglePower,
                size = 48.dp,
                haptics = haptics,
            ) { ButtonIcon(Icons.Rounded.PowerSettingsNew, size = 22.dp) }
        }
        // Spreads out when there is room and scrolls when the window is shorter than the remote (landscape, split screen).
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val padSize = minOf(300.dp, maxWidth - 72.dp, maxOf(200.dp, maxHeight * 0.42f))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .navigationBarsPadding()
                    .padding(top = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Always takes its height, so nothing jumps under the thumb when the list arrives.
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { quickApps.forEach { app -> AppChip(app) { viewModel.launch(app) } } }
                val offered = (nowPlaying.link == NowPlayingLink.NOT_SET_UP || nowPlaying.link == NowPlayingLink.REJECTED) && !settings.nowPlayingOfferDismissed
                if (playing != null || (offered && state.connection == ConnectionState.Ready)) {
                    Spacer(Modifier.height(12.dp))
                    val place = Modifier.widthIn(max = 400.dp).padding(horizontal = 20.dp)
                    if (playing != null) NowPlayingCard(playing, cover, { showPlaying = true }, place) else NowPlayingOffer(viewModel::setUpNowPlaying, viewModel::dismissNowPlayingOffer, place)
                }
                Spacer(Modifier.height(16.dp))
                ClickPad(
                    mode = settings.navigationMode,
                    actions = padActions,
                    haptics = haptics,
                    contentDescription = stringResource(R.string.cd_click_pad),
                    size = padSize,
                )
                Spacer(Modifier.height(16.dp))
                Column(Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        RemoteButton(
                            contentDescription = stringResource(R.string.cd_back),
                            onTap = { viewModel.press(HidButton.MENU) },
                            onLongPress = { viewModel.press(HidButton.HOME) },
                            size = 60.dp,
                            haptics = haptics,
                        ) { ButtonIcon(Icons.AutoMirrored.Rounded.ArrowBack) }
                        SkipButton(
                            enabled = state.media.canSkipBackward,
                            seconds = settings.skipBackwardSeconds,
                            forward = false,
                            haptics = haptics,
                            onTap = viewModel::skipBackward,
                            onHoldStart = { viewModel.buttonDown(HidButton.LEFT) },
                            onHoldEnd = { viewModel.buttonUp(HidButton.LEFT) },
                        )
                        RemoteButton(
                            contentDescription = stringResource(R.string.cd_play_pause),
                            onTap = { viewModel.press(HidButton.PLAY_PAUSE) },
                            size = 76.dp,
                            haptics = haptics,
                            color = palette.accent,
                        ) {
                            when (state.media.playState) {
                                PlayState.PLAYING -> ButtonIcon(Icons.Rounded.Pause, size = 38.dp, tint = palette.onAccent)
                                PlayState.PAUSED -> ButtonIcon(Icons.Rounded.PlayArrow, size = 42.dp, tint = palette.onAccent)
                                else -> PlayPauseGlyph(palette.onAccent)
                            }
                        }
                        SkipButton(
                            enabled = state.media.canSkipForward,
                            seconds = settings.skipForwardSeconds,
                            forward = true,
                            haptics = haptics,
                            onTap = viewModel::skipForward,
                            onHoldStart = { viewModel.buttonDown(HidButton.RIGHT) },
                            onHoldEnd = { viewModel.buttonUp(HidButton.RIGHT) },
                        )
                        RemoteButton(
                            contentDescription = stringResource(R.string.cd_home),
                            onTap = { viewModel.press(HidButton.HOME) },
                            onLongPress = { viewModel.hold(HidButton.HOME, BUTTON_HOLD_MS) },
                            size = 60.dp,
                            haptics = haptics,
                        ) { ButtonIcon(Icons.Rounded.Tv, size = 26.dp) }
                    }
                    Spacer(Modifier.height(18.dp))
                    VolumeBar(
                        onUp = { viewModel.press(HidButton.VOLUME_UP) },
                        onDown = { viewModel.press(HidButton.VOLUME_DOWN) },
                        onMute = { viewModel.press(HidButton.MUTE) },
                        upDescription = stringResource(R.string.cd_volume_up),
                        downDescription = stringResource(R.string.cd_volume_down),
                        muteDescription = stringResource(R.string.cd_mute),
                        modifier = Modifier.fillMaxWidth(),
                        haptics = haptics,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth()) {
                        DockItem(Icons.Rounded.Mic, stringResource(R.string.dock_voice), onVoice)
                        DockItem(Icons.Rounded.Keyboard, stringResource(R.string.cd_keyboard)) { showKeyboard = true }
                        DockItem(Icons.Rounded.Apps, stringResource(R.string.apps_title), onOpenApps)
                        DockItem(Icons.Rounded.Settings, stringResource(R.string.cd_settings), onOpenSettings)
                    }
                }
            }
        }
    }
    if (showPlaying) {
        if (playing == null) showPlaying = false else NowPlayingSheet(playing, cover, viewModel::seek, onDismiss = { showPlaying = false })
    }
    if (showKeyboard) {
        TextInputSheet(
            keyboard = state.keyboard,
            onSend = viewModel::sendText,
            onPress = viewModel::press,
            onRefresh = viewModel::refreshKeyboard,
            onDismiss = { showKeyboard = false },
        )
    }
}

/** Taps skip by [seconds]; holding keeps the remote's left or right button down, which rewinds or fast-forwards. */
@Composable
private fun SkipButton(
    enabled: Boolean,
    seconds: Int,
    forward: Boolean,
    haptics: Boolean,
    onTap: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
) {
    val description = stringResource(if (forward) R.string.cd_skip_forward else R.string.cd_skip_backward, seconds)
    // Keeps its place while hidden, so the buttons beside it never move.
    Box(modifier = Modifier.width(52.dp), contentAlignment = Alignment.Center) {
        if (enabled) {
            RemoteButton(
                contentDescription = description,
                onTap = onTap,
                size = 52.dp,
                onLongPress = onHoldStart,
                onLongPressEnd = onHoldEnd,
                haptics = haptics,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ButtonIcon(if (forward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind, size = 20.dp)
                    Text("$seconds", color = LocalRemotePalette.current.onButtonMuted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AppChip(app: TvApp, onClick: () -> Unit) {
    val palette = LocalRemotePalette.current
    Text(
        app.name,
        style = MaterialTheme.typography.labelLarge,
        color = palette.onButton,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(palette.face())
            .border(1.dp, palette.edge, CircleShape)
            .clickable(onClickLabel = stringResource(R.string.cd_open_app, app.name), role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

@Composable
private fun RowScope.DockItem(icon: ImageVector, label: String, onClick: () -> Unit) {
    val palette = LocalRemotePalette.current
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = palette.text, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** What the TV is doing, as far as it tells. */
@Composable
private fun activityLabel(state: RemoteState): String = stringResource(
    when {
        state.systemStatus == SystemStatus.ASLEEP -> R.string.state_asleep
        state.media.playState == PlayState.PLAYING -> R.string.media_playing
        state.media.playState == PlayState.PAUSED -> R.string.media_paused
        state.systemStatus == SystemStatus.SCREENSAVER -> R.string.state_screensaver
        else -> R.string.state_connected
    },
)

@Composable
fun connectionLabel(state: ConnectionState): String = when (state) {
    ConnectionState.Disconnected -> stringResource(R.string.state_disconnected)
    ConnectionState.Connecting -> stringResource(R.string.state_connecting)
    ConnectionState.Ready -> stringResource(R.string.state_connected)
    is ConnectionState.Failed -> stringResource(R.string.state_failed)
}

/** What the wake-up waits for, with a running count of seconds: a TV that takes a minute to start must not look stuck. */
@Composable
fun wakeLabel(startedAt: Long?): String {
    val seconds by produceState(0, startedAt) {
        while (startedAt != null) {
            value = ((System.currentTimeMillis() - startedAt) / 1000).toInt().coerceAtLeast(0)
            delay(1_000)
        }
    }
    return if (startedAt == null) stringResource(R.string.state_waking_tv) else stringResource(R.string.state_waking_apple_tv, seconds)
}

/** One line on why the last connection failed, in words a viewer of the log screen would not need; the log keeps the technical reason. */
@Composable
fun failureLabel(reason: Throwable): String = when (reason) {
    is CompanionException.ConnectionClosed -> stringResource(R.string.failure_tv_unreachable)
    is PairingException.CredentialsRejected -> stringResource(R.string.failure_pairing_rejected)
    else -> stringResource(R.string.pairing_error_connect)
}

/** How long a held button stays down: enough for tvOS to open Control Center from the TV button and the app options from OK. */
private const val BUTTON_HOLD_MS = 1000L
