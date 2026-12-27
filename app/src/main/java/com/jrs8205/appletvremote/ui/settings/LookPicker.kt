package com.jrs8205.appletvremote.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.data.ColorWay
import com.jrs8205.appletvremote.ui.theme.remoteBody
import com.jrs8205.appletvremote.ui.theme.toRemotePalette

/** The metal looks come right after the first one, where they are seen without scrolling. */
private val LOOKS: List<ColorWay> = listOf(ColorWay.DUSK, ColorWay.ALUMINUM, ColorWay.SPACE_BLACK, ColorWay.CHAMPAGNE).let { first -> first + (ColorWay.entries - first.toSet()) }

/** Each look as a small remote in its own colours. With [sameAs] a first choice, null, follows that look. */
@Composable
fun LookPicker(selected: ColorWay?, onSelect: (ColorWay?) -> Unit, sameAs: ColorWay? = null) {
    val context = LocalContext.current
    val phone = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val choices: List<ColorWay?> = if (sameAs == null) LOOKS else listOf(null) + LOOKS
    // Opens at the chosen look, which may lie far to the right.
    val step = with(LocalDensity.current) { 84.dp.roundToPx() }
    val scroll = rememberScrollState()
    LaunchedEffect(selected) { scroll.animateScrollTo(((choices.indexOf(selected) - 1) * step).coerceAtLeast(0)) }
    Row(
        modifier = Modifier
            .horizontalScroll(scroll)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        choices.forEach { way ->
            val palette = (way ?: sameAs)?.palette?.toRemotePalette()
            val top = palette?.top ?: phone.surfaceContainer
            val bottom = palette?.bottom ?: phone.surface
            val pad = palette?.let { it.face(it.pad) } ?: SolidColor(phone.surfaceContainerHighest)
            val accent = palette?.accent ?: phone.primary
            val isSelected = way == selected
            val shape = RoundedCornerShape(20.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.selectable(selected = isSelected, role = Role.RadioButton) { onSelect(way) },
            ) {
                Box {
                    Column(
                        modifier = Modifier
                            .size(width = 72.dp, height = 104.dp)
                            .shadow(if (isSelected) 6.dp else 1.dp, shape)
                            .clip(shape)
                            .then(if (palette != null) Modifier.remoteBody(palette) else Modifier.background(Brush.verticalGradient(listOf(top, bottom))))
                            .border(if (isSelected) 2.5.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                    ) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .background(pad, CircleShape)
                                .border(1.dp, if (palette?.metal == true) Color.Black.copy(alpha = 0.45f) else accent.copy(alpha = 0.25f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (palette?.metal == true) {
                                Box(
                                    Modifier
                                        .size(26.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(lerp(palette.pad, Color.Black, 0.38f), lerp(palette.pad, Color.White, 0.08f)),
                                            ),
                                            CircleShape,
                                        )
                                        .border(1.dp, Color.Black.copy(alpha = 0.5f), CircleShape),
                                )
                            }
                            if (way == null) Icon(Icons.Rounded.Link, contentDescription = null, tint = palette?.highlight ?: accent)
                        }
                        Box(Modifier.size(18.dp).background(accent, CircleShape))
                    }
                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 4.dp, y = (-4).dp)
                                .size(22.dp)
                                .shadow(3.dp, CircleShape)
                                .background(MaterialTheme.colorScheme.primary, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                        }
                    }
                }
                Text(
                    stringResource(way?.label() ?: R.string.look_same),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

/** How solid the widget's background is; its buttons always stay solid so they can be found on any wallpaper. */
@Composable
fun WidgetOpacityRow(selected: Int, onSelect: (Int) -> Unit) {
    ChoiceChips(listOf(100, 75, 40, 0), selected, onSelect, Modifier.padding(horizontal = 16.dp)) { percent ->
        if (percent == 0) stringResource(R.string.widget_no_background) else stringResource(R.string.percent, percent)
    }
}

private fun ColorWay.label(): Int = when (this) {
    ColorWay.DUSK -> R.string.look_dusk
    ColorWay.GRAPHITE -> R.string.look_graphite
    ColorWay.MIDNIGHT -> R.string.look_midnight
    ColorWay.EMBER -> R.string.look_ember
    ColorWay.PINE -> R.string.look_pine
    ColorWay.PORCELAIN -> R.string.look_porcelain
    ColorWay.ALUMINUM -> R.string.look_aluminum
    ColorWay.SPACE_BLACK -> R.string.look_space_black
    ColorWay.CHAMPAGNE -> R.string.look_champagne
    ColorWay.NOIR -> R.string.look_noir
    ColorWay.LAGOON -> R.string.look_lagoon
    ColorWay.BERRY -> R.string.look_berry
    ColorWay.SAGE -> R.string.look_sage
    ColorWay.LILAC -> R.string.look_lilac
    ColorWay.PHONE -> R.string.look_phone
}
