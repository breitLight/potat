package com.jrs8205.appletvremote.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** A 4-cell segmented PIN input backed by a standard text field so keyboards, paste and tests work naturally. */
@Composable
fun PinCodeField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val cursorAlpha by rememberInfiniteTransition(label = "pinCursor").animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
        label = "pinCursorAlpha",
    )
    BasicTextField(
        value = value,
        onValueChange = { raw -> onValueChange(raw.filter(Char::isDigit).take(4)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        cursorBrush = SolidColor(scheme.primary),
        modifier = modifier
            .widthIn(max = 280.dp)
            .fillMaxWidth()
            .semantics { contentDescription = label },
        decorationBox = { field ->
            // The field itself, unseen: it keeps the keyboard, pasting and screen readers working.
            Box(Modifier.alpha(0f)) { field() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(4) { index ->
                    val ch = value.getOrNull(index)
                    val active = index == value.length
                    val shape = RoundedCornerShape(16.dp)
                    val borderColor = when {
                        isError -> scheme.error
                        active -> scheme.primary
                        ch != null -> scheme.outline.copy(alpha = 0.45f)
                        else -> scheme.outlineVariant
                    }
                    val fillColor = when {
                        ch != null -> scheme.surfaceContainerHigh
                        active -> scheme.surfaceContainer
                        else -> scheme.surfaceContainerLow
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(64.dp)
                            .clip(shape)
                            .background(fillColor)
                            .border(if (active || isError) 2.dp else 1.dp, borderColor, shape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (ch != null) {
                            Text(
                                text = ch.toString(),
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = scheme.onSurface,
                            )
                        } else if (active) {
                            Box(
                                Modifier
                                    .width(2.dp)
                                    .height(26.dp)
                                    .alpha(cursorAlpha)
                                    .background(scheme.primary, RoundedCornerShape(1.dp)),
                            )
                        }
                    }
                }
            }
        },
    )
}
