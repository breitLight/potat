package com.jrs8205.appletvremote.ui.remote

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.ui.theme.LocalRemotePalette
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * A round remote button with tap, optional long press and a haptic tick. [onLongPressEnd] follows a long
 * press when the finger lifts, or when the gesture ends any other way.
 */
@Composable
fun RemoteButton(
    contentDescription: String,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 68.dp,
    onLongPress: (() -> Unit)? = null,
    onLongPressEnd: (() -> Unit)? = null,
    haptics: Boolean = true,
    color: Color = LocalRemotePalette.current.button,
    /** What a screen reader says the long press does, and what it says about the button's state. */
    longPressLabel: String? = null,
    state: String? = null,
    content: @Composable () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val palette = LocalRemotePalette.current
    val tap by rememberUpdatedState(onTap)
    val longPress by rememberUpdatedState(onLongPress)
    val longPressEnd by rememberUpdatedState(onLongPressEnd)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(dampingRatio = 0.55f, stiffness = 900f), label = "press")
    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .background(palette.face(color), CircleShape)
            .border(1.dp, palette.edge, CircleShape)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
                // The gestures below never reach a screen reader; these actions do.
                onClick { tap(); true }
                // A screen reader's long press has no release to wait for, so it ends at once.
                state?.let { stateDescription = it }
                longPress?.let { handler -> onLongClick(longPressLabel) { handler(); longPressEnd?.invoke(); true } }
            }
            .pointerInput(haptics) {
                var longPressed = false
                detectTapGestures(
                    onPress = {
                        pressed = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            pressed = false
                            if (longPressed) {
                                longPressed = false
                                longPressEnd?.invoke()
                            }
                        }
                    },
                    onTap = {
                        if (haptics) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                        tap()
                    },
                    onLongPress = longPress?.let { handler ->
                        {
                            if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            longPressed = true
                            handler()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
fun ButtonIcon(icon: ImageVector, modifier: Modifier = Modifier, size: Dp = 28.dp, tint: Color = LocalRemotePalette.current.onButton) {
    Icon(icon, contentDescription = null, tint = tint, modifier = modifier.size(size))
}

/** The combined play/pause glyph the physical remote carries, for when the TV does not say whether it plays. */
@Composable
fun PlayPauseGlyph(color: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier = modifier.size(size)) {
        val h = this.size.height
        val w = this.size.width
        val triangle = Path().apply {
            moveTo(0f, h * 0.06f)
            lineTo(w * 0.52f, h / 2f)
            lineTo(0f, h * 0.94f)
            close()
        }
        drawPath(triangle, color)
        val bar = Size(w * 0.14f, h * 0.88f)
        val radius = CornerRadius(w * 0.04f)
        drawRoundRect(color, topLeft = Offset(w * 0.62f, h * 0.06f), size = bar, cornerRadius = radius)
        drawRoundRect(color, topLeft = Offset(w * 0.86f, h * 0.06f), size = bar, cornerRadius = radius)
    }
}

/** Volume down, mute and volume up in one bar. A tap on either end sends one step, holding repeats after a short delay. */
@Composable
fun VolumeBar(
    onUp: () -> Unit,
    onDown: () -> Unit,
    onMute: () -> Unit,
    upDescription: String,
    downDescription: String,
    muteDescription: String,
    modifier: Modifier = Modifier,
    haptics: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    val palette = LocalRemotePalette.current
    val up by rememberUpdatedState(onUp)
    val down by rememberUpdatedState(onDown)
    val mute by rememberUpdatedState(onMute)
    val tick: () -> Unit = { if (haptics) haptic.performHapticFeedback(HapticFeedbackType.ContextClick) }
    Row(
        modifier = modifier
            .height(64.dp)
            .clip(CircleShape)
            .background(palette.face())
            .border(1.dp, palette.edge, CircleShape),
    ) {
        RockerHalf(description = downDescription, haptics = haptics, onStep = { tick(); down() }, modifier = Modifier.weight(1.4f).fillMaxHeight()) {
            ButtonIcon(Icons.Rounded.Remove, size = 26.dp)
        }
        // Narrower than its neighbours, set apart by lines and with a stronger buzz: it must not be taken for one of them by feel.
        Divider()
        Box(
            modifier = Modifier
                .weight(0.8f)
                .fillMaxHeight()
                .clickable(onClickLabel = muteDescription, role = Role.Button) {
                    if (haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    mute()
                }
                .semantics { contentDescription = muteDescription },
            contentAlignment = Alignment.Center,
        ) { ButtonIcon(ImageVector.vectorResource(R.drawable.ic_mute), size = 24.dp) }
        Divider()
        RockerHalf(description = upDescription, haptics = haptics, onStep = { tick(); up() }, modifier = Modifier.weight(1.4f).fillMaxHeight()) {
            ButtonIcon(Icons.Rounded.Add, size = 26.dp)
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.width(1.dp).fillMaxHeight().padding(vertical = 14.dp).background(LocalRemotePalette.current.onButtonMuted.copy(alpha = 0.4f)))

@Composable
private fun RockerHalf(
    description: String,
    haptics: Boolean,
    onStep: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val step by rememberUpdatedState(onStep)
    Box(
        modifier = modifier
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick { step(); true }
            }
            .pointerInput(haptics) {
                detectTapGestures(
                    onPress = {
                        coroutineScope {
                            val repeater = launch {
                                step()
                                delay(REPEAT_DELAY_MS)
                                while (isActive) {
                                    step()
                                    delay(REPEAT_INTERVAL_MS)
                                }
                            }
                            tryAwaitRelease()
                            repeater.cancel()
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

private const val REPEAT_DELAY_MS = 400L
private const val REPEAT_INTERVAL_MS = 150L

/** Hit-testing helper shared by the click pad: which region of a circle a point falls in. */
enum class PadRegion { CENTER, UP, DOWN, LEFT, RIGHT }

fun padRegion(point: Offset, bounds: Rect, centerFraction: Float = 0.38f): PadRegion {
    val dx = point.x - bounds.center.x
    val dy = point.y - bounds.center.y
    val radius = minOf(bounds.width, bounds.height) / 2f
    if (dx * dx + dy * dy <= (radius * centerFraction) * (radius * centerFraction)) return PadRegion.CENTER
    return if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
        if (dx > 0) PadRegion.RIGHT else PadRegion.LEFT
    } else {
        if (dy > 0) PadRegion.DOWN else PadRegion.UP
    }
}
