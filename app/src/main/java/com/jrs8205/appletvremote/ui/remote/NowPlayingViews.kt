package com.jrs8205.appletvremote.ui.remote

import android.graphics.Bitmap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.nowplaying.NowPlayingSetup
import com.jrs8205.appletvremote.protocol.airplay.AirPlayHttpException
import com.jrs8205.appletvremote.protocol.airplay.NowPlaying
import com.jrs8205.appletvremote.protocol.airplay.PlaybackStatus
import com.jrs8205.appletvremote.protocol.pairing.PairingException
import com.jrs8205.appletvremote.ui.PinCodeField
import com.jrs8205.appletvremote.ui.theme.LocalRemotePalette
import java.util.Locale
import kotlinx.coroutines.delay

/** The position in seconds, moving on by itself while the TV plays. */
@Composable
private fun positionOf(playing: NowPlaying): Double? {
    val position by produceState(playing.positionSeconds(System.currentTimeMillis()), playing) {
        while (true) {
            value = playing.positionSeconds(System.currentTimeMillis())
            if (playing.status != PlaybackStatus.PLAYING) break
            delay(500)
        }
    }
    return position
}

/** The same in whole seconds, so that it changes no more often than a clock does. */
@Composable
private fun secondOf(playing: NowPlaying): State<Long> = produceState(playing.wholeSecond(), playing) {
    while (true) {
        value = playing.wholeSecond()
        if (playing.status != PlaybackStatus.PLAYING) break
        delay(500)
    }
}

private fun NowPlaying.wholeSecond(): Long = positionSeconds(System.currentTimeMillis())?.toLong() ?: 0

@Composable
private fun Cover(art: Bitmap?, modifier: Modifier) {
    val palette = LocalRemotePalette.current
    Box(modifier.background(palette.pad), contentAlignment = Alignment.Center) {
        if (art != null) {
            Image(art.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(Icons.Rounded.Movie, contentDescription = null, tint = palette.onButtonMuted)
        }
    }
}

/** What plays and how far along it is, above the remote; a tap opens the full view. */
@Composable
fun NowPlayingCard(playing: NowPlaying, art: Bitmap?, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalRemotePalette.current
    // Two lines, the bar and the times under them, at any text size.
    val height = 88.dp * LocalDensity.current.fontScale.coerceIn(1f, 2f)
    val cardShape = RoundedCornerShape(22.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .shadow(
                elevation = if (palette.metal) 5.dp else 2.dp,
                shape = cardShape,
                ambientColor = Color.Black.copy(alpha = 0.24f),
                spotColor = Color.Black.copy(alpha = 0.30f),
            )
            .clip(cardShape)
            .background(palette.face())
            .border(1.dp, palette.edge, cardShape)
            .clickable(onClickLabel = stringResource(R.string.now_playing_open), role = Role.Button, onClick = onOpen)
            .padding(start = 6.dp, top = 6.dp, bottom = 6.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(art, Modifier.fillMaxHeight().aspectRatio(1f).clip(RoundedCornerShape(16.dp)))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(playing.headline.orEmpty(), style = MaterialTheme.typography.titleSmall, color = palette.onButton, maxLines = 1, overflow = TextOverflow.Ellipsis)
            (playing.detail ?: playing.appName)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = palette.onButtonMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val length = playing.durationSeconds
            if (length != null && playing.elapsedSeconds != null) {
                Spacer(Modifier.height(7.dp))
                Progress(playing, length)
            }
        }
    }
}

/**
 * The bar with the elapsed and the remaining time under it. The second is read only while drawing, so that its passing costs
 * a redraw of the card and nothing else: no new layout, and no change reported to a screen reader, which has the full view for it.
 */
@Composable
private fun Progress(playing: NowPlaying, length: Double) {
    val palette = LocalRemotePalette.current
    val second = secondOf(playing)
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", color = palette.onButtonMuted)
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    Spacer(
        Modifier.fillMaxWidth().height(6.dp + lineHeight).drawBehind {
            val at = second.value
            val bar = 3.dp.toPx()
            val round = CornerRadius(bar / 2)
            drawRoundRect(palette.onButtonMuted.copy(alpha = 0.3f), size = Size(size.width, bar), cornerRadius = round)
            drawRoundRect(palette.highlight, size = Size(size.width * (at / length).toFloat().coerceIn(0f, 1f), bar), cornerRadius = round)
            val top = 6.dp.toPx()
            drawText(measurer.measure(clock(at.toDouble()), style, maxLines = 1), topLeft = Offset(0f, top))
            val left = measurer.measure("-" + clock(length - at), style, maxLines = 1)
            drawText(left, topLeft = Offset(size.width - left.size.width, top))
        },
    )
}

/** Offered once, in the same place, as long as the second pairing is missing. */
@Composable
fun NowPlayingOffer(onSetUp: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalRemotePalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(palette.face())
            .border(1.dp, palette.edge, RoundedCornerShape(22.dp))
            .clickable(role = Role.Button, onClick = onSetUp)
            .padding(start = 18.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.now_playing_offer), style = MaterialTheme.typography.titleSmall, color = palette.onButton)
            Text(stringResource(R.string.now_playing_offer_hint), style = MaterialTheme.typography.bodySmall, color = palette.onButtonMuted)
        }
        IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.dismiss), tint = palette.onButtonMuted) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(playing: NowPlaying, art: Bitmap?, onSeek: (Double) -> Unit, onDismiss: () -> Unit, controls: @Composable () -> Unit) {
    val palette = LocalRemotePalette.current
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = palette.top) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp).navigationBarsPadding().padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Posters stand, stills lie down: the picture keeps its own shape inside a fixed height.
            val shape = RoundedCornerShape(20.dp)
            if (art != null) {
                Image(
                    art.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .heightIn(max = 200.dp)
                        .widthIn(max = 360.dp)
                        .aspectRatio(art.width / art.height.toFloat())
                        .shadow(8.dp, shape, ambientColor = Color.Black.copy(alpha = 0.28f), spotColor = Color.Black.copy(alpha = 0.34f))
                        .clip(shape)
                        .border(1.dp, palette.edge, shape),
                )
            } else {
                Cover(null, Modifier.size(width = 180.dp, height = 180.dp).clip(shape))
            }
            Spacer(Modifier.height(20.dp))
            Text(playing.headline.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = palette.text, textAlign = TextAlign.Center)
            playing.detail?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = palette.muted, textAlign = TextAlign.Center) }
            playing.appName?.let { Text(stringResource(R.string.now_playing_app, it), style = MaterialTheme.typography.bodySmall, color = palette.muted, modifier = Modifier.padding(top = 4.dp)) }
            val length = playing.durationSeconds
            val position = positionOf(playing)
            if (length != null && position != null) {
                Spacer(Modifier.height(16.dp))
                // While a finger holds the slider, or the TV has not caught up with it, the chosen place is shown.
                var chosen by remember { mutableStateOf<Double?>(null) }
                LaunchedEffect(playing) { chosen = null }
                val shown = chosen ?: position
                val at = clock(shown)
                val positionLabel = stringResource(R.string.now_playing_position)
                val interaction = remember { MutableInteractionSource() }
                val activeDrag by interaction.collectIsDraggedAsState()
                val activePress by interaction.collectIsPressedAsState()
                val thumbSize by animateDpAsState(if (activeDrag || activePress) 18.dp else 14.dp, label = "scrubThumb")
                val fill = if (palette.metal && !palette.dark) palette.text else palette.accent
                val trackBg = palette.muted.copy(alpha = 0.25f)
                Slider(
                    value = shown.toFloat().coerceIn(0f, length.toFloat()),
                    onValueChange = { chosen = it.toDouble() },
                    onValueChangeFinished = { chosen?.let(onSeek) },
                    valueRange = 0f..length.toFloat().coerceAtLeast(1f),
                    enabled = playing.canSeek,
                    interactionSource = interaction,
                    thumb = {
                        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .size(thumbSize)
                                    .shadow(3.dp, CircleShape)
                                    .background(fill, CircleShape),
                            )
                        }
                    },
                    track = { sliderState ->
                        val fraction = ((sliderState.value - sliderState.valueRange.start) /
                            (sliderState.valueRange.endInclusive - sliderState.valueRange.start).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(trackBg),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .background(fill, CircleShape),
                            )
                        }
                    },
                    // Read out as a time instead of a percentage.
                    modifier = Modifier.semantics { contentDescription = positionLabel; stateDescription = at },
                )
                val timeStyle = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(at, style = timeStyle, color = palette.muted)
                    Text("-" + clock(length - shown), style = timeStyle, color = palette.muted)
                }
            }
            Spacer(Modifier.height(16.dp))
            controls()
        }
    }
}

private fun clock(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0)
    val hours = total / 3600
    return if (hours > 0) String.format(Locale.ROOT, "%d:%02d:%02d", hours, total / 60 % 60, total % 60) else String.format(Locale.ROOT, "%d:%02d", total / 60, total % 60)
}

/** Leads through the second pairing; shown over whatever screen started it. */
@Composable
fun NowPlayingSetupDialog(setup: NowPlayingSetup, onPin: (String) -> Unit, onRetry: () -> Unit, onClose: () -> Unit) {
    if (setup == NowPlayingSetup.Idle) return
    LaunchedEffect(setup) { if (setup == NowPlayingSetup.Done) onClose() }
    AlertDialog(
        onDismissRequest = { },
        title = { Text(stringResource(R.string.now_playing_setup)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                when (setup) {
                    is NowPlayingSetup.EnterPin -> {
                        Text(stringResource(if (setup.lastWasWrong) R.string.now_playing_pin_wrong else R.string.now_playing_pin))
                        Spacer(Modifier.height(16.dp))
                        var pin by remember(setup) { mutableStateOf("") }
                        val focus = remember { FocusRequester() }
                        LaunchedEffect(Unit) { focus.requestFocus() }
                        LaunchedEffect(pin) { if (pin.length == 4) onPin(pin) }
                        PinCodeField(
                            value = pin,
                            onValueChange = { pin = it },
                            label = stringResource(R.string.pairing_pin),
                            isError = setup.lastWasWrong,
                            modifier = Modifier.focusRequester(focus),
                        )
                    }
                    is NowPlayingSetup.Failed -> Text(stringResource(failure(setup.reason)))
                    else -> CircularProgressIndicator()
                }
            }
        },
        confirmButton = { if (setup is NowPlayingSetup.Failed) TextButton(onClick = onRetry) { Text(stringResource(R.string.retry)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun failure(reason: Throwable): Int = when (reason) {
    is AirPlayHttpException -> R.string.now_playing_refused
    is PairingException.Backoff, is PairingException.MaxTries -> R.string.now_playing_backoff
    is PairingException -> R.string.now_playing_refused
    else -> R.string.now_playing_unreachable
}

/** Asked the first time an app on the TV names a web address instead of sending its cover. */
@Composable
fun CoverQuestionDialog(server: String, onAnswer: (Boolean) -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = onLater,
        title = { Text(stringResource(R.string.covers_question)) },
        text = { Text(stringResource(R.string.covers_question_body, server), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { onAnswer(true) }) { Text(stringResource(R.string.covers_allow)) } },
        dismissButton = { TextButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.covers_refuse)) } },
    )
}
