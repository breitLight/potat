package com.jrs8205.appletvremote.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jrs8205.appletvremote.data.AppIcon

@Composable
fun IconPicker(selected: AppIcon, onSelect: (AppIcon) -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AppIcon.entries.forEach { icon ->
            val isSelected = icon == selected
            val shape = RoundedCornerShape(20.dp)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.selectable(selected = isSelected, role = Role.RadioButton) { onSelect(icon) },
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(shape)
                        .border(if (isSelected) 3.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
                        .padding(if (isSelected) 3.dp else 1.dp)
                        .clip(RoundedCornerShape(17.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    // A launcher shows the middle two thirds of these pictures.
                    Image(painterResource(icon.background), contentDescription = null, modifier = Modifier.requiredSize(108.dp))
                    Image(painterResource(icon.foreground), contentDescription = null, modifier = Modifier.requiredSize(108.dp))
                }
                Text(
                    stringResource(icon.label),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}
