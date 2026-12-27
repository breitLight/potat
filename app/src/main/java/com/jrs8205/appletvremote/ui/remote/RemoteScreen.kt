package com.jrs8205.appletvremote.ui.remote

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.data.AppButtons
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
    // Not for a search the app is typing itself: the pad is what is needed next.
    LaunchedEffect(state.keyboard != null) { showKeyboard = state.keyboard != null && !state.searching }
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
    var showPlaying by rememberSaveable { mutableStateOf(false) }
    val playing = nowPlaying.playing
    val playingWanted by viewModel.playingWanted.collectAsStateWithLifecycle()
    LaunchedEffect(playingWanted, playing != null) {
        if (!playingWanted) return@LaunchedEffect
        // The connection may still be on its way.
        if (playing != null) showPlaying = true else delay(PLAYING_WAIT_MS)
        viewModel.playingWanted.value = false
    }

    BoxWithConstraints(Modifier.fillMaxSize().remoteBody(palette).statusBarsPadding()) {
        // Worked out from the window alone and measured from the bottom, so that nothing above it moves the pad under a
        // resting thumb: not a title that starts to play, and not a message in the header.
        val padSize = minOf(300.dp, maxWidth - 72.dp, maxOf(240.dp, maxHeight - WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() - AROUND_PAD)).coerceAtLeast(200.dp)
        // Narrow phones get smaller buttons rather than smaller gaps.
        val narrow = maxWidth < 400.dp
        val upright = maxHeight >= 560.dp
        val tiny = maxWidth < 350.dp
        val side = if (narrow) 16.dp else 28.dp
        val edgeButton = if (tiny) 48.dp else if (narrow) 56.dp else 60.dp
        val skipButton = if (tiny) 44.dp else if (narrow) 48.dp else 52.dp
        val playButton = if (tiny) 64.dp else if (narrow) 72.dp else 76.dp
        Column(Modifier.fillMaxSize()) {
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
                        StatusDot(StatusLight.of(state))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                state.wakingTv -> wakeLabel(state.wakeStartedAtMs)
                                live -> activityLabel(state)
                                else -> connectionLabel(state.connection)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                            // The count while the TV wakes up would be read out every second.
                            modifier = if (state.wakingTv) Modifier else Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    val failure = state.connection as? ConnectionState.Failed
                    if (failure != null && !state.wakingTv) {
                        Text(failureLabel(failure.reason), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // Upright, what does not fit goes off the top, so the pad stays put there too. Sideways the pad comes first.
                        .verticalScroll(rememberScrollState(), reverseScrolling = upright)
                        .heightIn(min = maxHeight)
                        .navigationBarsPadding()
                        .padding(top = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // All the room there is to spare goes between these two parts.
                    Column {
                        if (settings.appButtons != AppButtons.OFF) {
                            val chipScroll = rememberScrollState()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithContent {
                                        drawContent()
                                        val fadePx = 24.dp.toPx()
                                        if (chipScroll.canScrollBackward) {
                                            drawRect(
                                                brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = fadePx),
                                                size = Size(fadePx, size.height),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        }
                                        if (chipScroll.canScrollForward) {
                                            drawRect(
                                                brush = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - fadePx, endX = size.width),
                                                topLeft = Offset(size.width - fadePx, 0f),
                                                size = Size(fadePx, size.height),
                                                blendMode = BlendMode.DstIn,
                                            )
                                        }
                                    }
                                    .horizontalScroll(chipScroll)
                                    .padding(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) { quickApps.forEach { app -> AppChip(app) { viewModel.launch(app) } } }
                        }
                        val offered = (nowPlaying.link == NowPlayingLink.NOT_SET_UP || nowPlaying.link == NowPlayingLink.REJECTED) && !settings.nowPlayingOfferDismissed
                        if (playing != null || (offered && state.connection == ConnectionState.Ready)) {
                            Spacer(Modifier.height(12.dp))
                            val place = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 400.dp).padding(horizontal = 20.dp)
                            if (playing != null) NowPlayingCard(playing, cover, { showPlaying = true }, place) else NowPlayingOffer(viewModel::setUpNowPlaying, viewModel::dismissNowPlayingOffer, place)
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(16.dp))
                        ClickPad(
                            mode = settings.navigationMode,
                            actions = padActions,
                            haptics = haptics,
                            contentDescription = stringResource(R.string.cd_click_pad),
                            size = padSize,
                        )
                        Spacer(Modifier.height(16.dp))
                        Column(Modifier.widthIn(max = 400.dp).fillMaxWidth().padding(horizontal = side), horizontalAlignment = Alignment.CenterHorizontally) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                RemoteButton(
                                    contentDescription = stringResource(R.string.cd_back),
                                    onTap = { viewModel.press(HidButton.MENU) },
                                    onLongPress = { viewModel.press(HidButton.HOME) },
                                    longPressLabel = stringResource(R.string.cd_home),
                                    size = edgeButton,
                                    haptics = haptics,
                                ) { ButtonIcon(Icons.AutoMirrored.Rounded.ArrowBack) }
                                SkipButton(
                                    enabled = state.media.canSkipBackward,
                                    seconds = settings.skipBackwardSeconds,
                                    forward = false,
                                    size = skipButton,
                                    haptics = haptics,
                                    onTap = viewModel::skipBackward,
                                    onHoldStart = { viewModel.buttonDown(HidButton.LEFT) },
                                    onHoldEnd = { viewModel.buttonUp(HidButton.LEFT) },
                                )
                                PlayButton(state.media.playState, playButton, haptics) { viewModel.press(HidButton.PLAY_PAUSE) }
                                SkipButton(
                                    enabled = state.media.canSkipForward,
                                    seconds = settings.skipForwardSeconds,
                                    forward = true,
                                    size = skipButton,
                                    haptics = haptics,
                                    onTap = viewModel::skipForward,
                                    onHoldStart = { viewModel.buttonDown(HidButton.RIGHT) },
                                    onHoldEnd = { viewModel.buttonUp(HidButton.RIGHT) },
                                )
                                RemoteButton(
                                    contentDescription = stringResource(R.string.cd_home),
                                    onTap = { viewModel.press(HidButton.HOME) },
                                    onLongPress = { viewModel.hold(HidButton.HOME, BUTTON_HOLD_MS) },
                                    longPressLabel = stringResource(R.string.cd_control_center),
                                    size = edgeButton,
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
        }
    }
    if (showPlaying) {
        if (playing == null) showPlaying = false else NowPlayingSheet(playing, cover, viewModel::seek, onDismiss = { showPlaying = false }) {
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                SkipButton(state.media.canSkipBackward, settings.skipBackwardSeconds, forward = false, 52.dp, haptics, viewModel::skipBackward, { viewModel.buttonDown(HidButton.LEFT) }, { viewModel.buttonUp(HidButton.LEFT) })
                PlayButton(state.media.playState, 72.dp, haptics) { viewModel.press(HidButton.PLAY_PAUSE) }
                SkipButton(state.media.canSkipForward, settings.skipForwardSeconds, forward = true, 52.dp, haptics, viewModel::skipForward, { viewModel.buttonDown(HidButton.RIGHT) }, { viewModel.buttonUp(HidButton.RIGHT) })
            }
        }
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

/** Shows what a press does; a screen reader is told what the TV is doing. */
@Composable
private fun PlayButton(playState: PlayState?, size: Dp, haptics: Boolean, onTap: () -> Unit) {
    val palette = LocalRemotePalette.current
    RemoteButton(
        contentDescription = stringResource(R.string.cd_play_pause),
        onTap = onTap,
        size = size,
        haptics = haptics,
        color = palette.accent,
        state = when (playState) {
            PlayState.PLAYING -> stringResource(R.string.media_playing)
            PlayState.PAUSED -> stringResource(R.string.media_paused)
            else -> null
        },
    ) {
        when (playState) {
            PlayState.PLAYING -> ButtonIcon(Icons.Rounded.Pause, size = size / 2, tint = palette.onAccent)
            PlayState.PAUSED -> ButtonIcon(Icons.Rounded.PlayArrow, size = size * 0.55f, tint = palette.onAccent)
            else -> PlayPauseGlyph(palette.onAccent)
        }
    }
}

/** How long a tap on the widget's cover waits for the TV to say what plays. */
private const val PLAYING_WAIT_MS = 8_000L

/** Everything on the screen but the pad, with a title playing and all the gaps at their smallest. */
private val AROUND_PAD = 516.dp

/** Taps skip by [seconds]; holding keeps the remote's left or right button down, which rewinds or fast-forwards. */
@Composable
private fun SkipButton(
    enabled: Boolean,
    seconds: Int,
    forward: Boolean,
    size: Dp,
    haptics: Boolean,
    onTap: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldEnd: () -> Unit,
) {
    val description = stringResource(if (forward) R.string.cd_skip_forward else R.string.cd_skip_backward, seconds)
    // Keeps its place while hidden, so the buttons beside it never move.
    Box(modifier = Modifier.width(size), contentAlignment = Alignment.Center) {
        if (enabled) {
            RemoteButton(
                contentDescription = description,
                onTap = onTap,
                size = size,
                onLongPress = onHoldStart,
                longPressLabel = stringResource(if (forward) R.string.cd_fast_forward else R.string.cd_rewind),
                onLongPressEnd = onHoldEnd,
                haptics = haptics,
            ) {
                SkipGlyph(seconds = seconds, forward = forward)
            }
        }
    }
}

/** Circular skip-arrow icon with the number of seconds centered inside. */
@Composable
private fun SkipGlyph(seconds: Int, forward: Boolean) {
    val color = LocalRemotePalette.current.onButton
    Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 2.dp.toPx()
            val inset = stroke * 1.5f
            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
            val topLeft = Offset(inset, inset)
            if (forward) {
                drawArc(color, startAngle = -90f, sweepAngle = 275f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                val tipX = size.width / 2f + 1.5.dp.toPx()
                val tipY = inset
                val head = 3.6.dp.toPx()
                val arrow = Path().apply {
                    moveTo(tipX - head, tipY - head * 0.85f)
                    lineTo(tipX, tipY)
                    lineTo(tipX - head, tipY + head * 0.85f)
                }
                drawPath(arrow, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            } else {
                drawArc(color, startAngle = -90f, sweepAngle = -275f, useCenter = false, topLeft = topLeft, size = arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                val tipX = size.width / 2f - 1.5.dp.toPx()
                val tipY = inset
                val head = 3.6.dp.toPx()
                val arrow = Path().apply {
                    moveTo(tipX + head, tipY - head * 0.85f)
                    lineTo(tipX, tipY)
                    lineTo(tipX + head, tipY + head * 0.85f)
                }
                drawPath(arrow, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Text(
            "$seconds",
            color = color,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            modifier = Modifier.padding(top = 1.dp),
        )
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
            .shadow(
                elevation = if (palette.metal) 3.dp else 1.dp,
                shape = CircleShape,
                ambientColor = Color.Black.copy(alpha = 0.22f),
                spotColor = Color.Black.copy(alpha = 0.28f),
            )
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
        // Four words share the width, so they grow with the phone's text size only as far as they fit.
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.4f))) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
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
