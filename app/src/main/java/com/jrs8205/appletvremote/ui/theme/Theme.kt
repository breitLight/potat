package com.jrs8205.appletvremote.ui.theme

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.jrs8205.appletvremote.data.ColorWay

/** The colours of the remote screen, taken from the chosen [ColorWay]. */
data class RemotePalette(
    val dark: Boolean,
    val top: Color,
    val bottom: Color,
    val pad: Color,
    val button: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val onButton: Color = text,
    val onButtonMuted: Color = muted,
    val highlight: Color = accent,
    val metal: Boolean = false,
) {
    /** The hairline that separates raised surfaces from the background. */
    val edge: Color get() = if (metal) Color.Black.copy(alpha = 0.45f) else if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.08f)

    /** Between the rows of a list, and around it: as faint on every look. */
    fun line(card: Color): Color = text.copy(alpha = 0.13f).compositeOver(card)

    /** A button's face in [color]: flat, or on a metal remote lit softly from above. */
    fun face(color: Color = button): Brush =
        if (metal) Brush.verticalGradient(0f to lerp(color, Color.White, 0.17f), 0.42f to lerp(color, Color.White, 0.04f), 1f to lerp(color, Color.Black, 0.25f)) else SolidColor(color)
}

/** The remote's body: a quiet gradient, with light catching the rounded sides where it is metal. */
fun Modifier.remoteBody(palette: RemotePalette): Modifier {
    val base = background(Brush.verticalGradient(listOf(palette.top, palette.bottom)))
    if (!palette.metal) return base
    val shine = Color.White.copy(alpha = if (palette.dark) 0.09f else 0.40f)
    val shade = Color.Black.copy(alpha = if (palette.dark) 0.18f else 0.09f)
    return base.background(Brush.horizontalGradient(0f to shade, 0.05f to shine, 0.24f to Color.Transparent, 0.80f to Color.Transparent, 0.95f to shine.copy(alpha = shine.alpha / 2), 1f to shade))
}

val LocalRemotePalette = staticCompositionLocalOf { ColorWay.DEFAULT.palette!!.toRemotePalette() }

fun rgb(value: Int): Color = Color(0xFF000000 or value.toLong())

fun ColorWay.Palette.toRemotePalette() = RemotePalette(dark, rgb(top), rgb(bottom), rgb(pad), rgb(button), rgb(text), rgb(muted), rgb(accent), rgb(onAccent), rgb(onButton), rgb(onButtonMuted), rgb(highlight), metal)

private fun ColorScheme.toRemotePalette(dark: Boolean) =
    RemotePalette(dark, surfaceContainer, surface, surfaceContainerHigh, surfaceContainerHighest, onSurface, onSurfaceVariant, primary, onPrimary)

/** Buttons, lists and dialogs of the other screens in the same colours. */
private fun RemotePalette.toColorScheme(): ColorScheme {
    val tint = accent.copy(alpha = 0.18f).compositeOver(bottom)
    return if (dark) {
        val cardSurface = if (top == bottom) pad else top
        darkColorScheme(
            primary = accent, onPrimary = onAccent, primaryContainer = tint, onPrimaryContainer = text,
            secondary = accent, onSecondary = onAccent, secondaryContainer = tint, onSecondaryContainer = text,
            background = bottom, onBackground = text, surface = bottom, onSurface = text, onSurfaceVariant = muted, surfaceVariant = button,
            surfaceContainerLowest = bottom, surfaceContainerLow = cardSurface, surfaceContainer = cardSurface, surfaceContainerHigh = pad, surfaceContainerHighest = button,
            outline = muted, outlineVariant = line(cardSurface),
        )
    } else {
        val cardSurface = lerp(top, Color.White, 0.55f)
        lightColorScheme(
            primary = accent, onPrimary = onAccent, primaryContainer = tint, onPrimaryContainer = text,
            secondary = accent, onSecondary = onAccent, secondaryContainer = tint, onSecondaryContainer = text,
            background = top, onBackground = text, surface = top, onSurface = text, onSurfaceVariant = muted, surfaceVariant = bottom,
            surfaceContainerLowest = if (onButton == text) pad else cardSurface, surfaceContainerLow = cardSurface, surfaceContainer = lerp(top, Color.White, 0.35f), surfaceContainerHigh = bottom, surfaceContainerHighest = bottom,
            outline = muted, outlineVariant = line(cardSurface),
        )
    }
}

@Composable
fun AppTheme(colorWay: ColorWay = ColorWay.DEFAULT, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val fixed = colorWay.palette?.toRemotePalette()
    val scheme = fixed?.toColorScheme() ?: if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val palette = fixed ?: scheme.toRemotePalette(systemDark)
    val view = LocalView.current
    SideEffect {
        // A dark look on a phone in light mode still needs light clock and battery icons, and the other way round.
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !palette.dark
                isAppearanceLightNavigationBars = !palette.dark
            }
        }
    }
    CompositionLocalProvider(LocalRemotePalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
