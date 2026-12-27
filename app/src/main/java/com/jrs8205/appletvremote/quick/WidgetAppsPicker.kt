package com.jrs8205.appletvremote.quick

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.ui.settings.ChoiceChips

/** Whether the widgets offer the remote's apps or their own: [chosen] out of [choices], or null for the remote's, which are [shown]. */
@Composable
fun WidgetAppsPicker(choices: List<TvApp>, chosen: List<String>?, shown: List<TvApp>, onChoose: (List<String>?) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.widget_apps), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
    ChoiceChips(listOf(false, true), chosen != null, { own ->
        // Starts from what the widgets show already.
        if (!own) onChoose(null) else if (chosen == null) onChoose(shown.map { it.id })
        choosing = own
    }, Modifier.padding(horizontal = 16.dp)) { own -> stringResource(if (own) R.string.widget_apps_own else R.string.widget_apps_same) }
    if (chosen != null) {
        ListItem(
            headlineContent = { Text(shown.joinToString { it.name }.ifEmpty { stringResource(R.string.widget_apps_none) }) },
            supportingContent = { Text(stringResource(R.string.widget_apps_change), color = MaterialTheme.colorScheme.primary) },
            modifier = Modifier.clickable(role = Role.Button) { choosing = true },
        )
    }
    if (choosing && chosen != null) ChooseDialog(choices, chosen, onChoose) { choosing = false }
}

@Composable
private fun ChooseDialog(choices: List<TvApp>, chosen: List<String>, onChoose: (List<String>) -> Unit, onDismiss: () -> Unit) {
    // Those chosen before come first; nothing moves under the finger after that.
    val listed = remember(choices) { choices.sortedBy { app -> chosen.indexOf(app.id).let { if (it < 0) Int.MAX_VALUE else it } } }
    // What is no longer on the TV cannot be seen here, so it must not take up a place either.
    var present by remember { mutableStateOf(chosen.filter { id -> choices.any { it.id == id } }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.widget_apps)) },
        text = {
            Column {
                Text(stringResource(R.string.widget_apps_hint), modifier = Modifier.padding(bottom = 8.dp))
                LazyColumn {
                    items(listed, key = { it.id }) { app ->
                        val place = present.indexOf(app.id)
                        val possible = place >= 0 || present.size < WIDGET_APPS_MAX
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxWidth()
                                .toggleable(value = place >= 0, enabled = possible, role = Role.Checkbox) { on ->
                                    present = if (on) present + app.id else present - app.id
                                    onChoose(present)
                                }
                                .alpha(if (possible) 1f else 0.4f)
                                .padding(vertical = 10.dp),
                        ) {
                            Box(
                                Modifier.size(28.dp).background(if (place >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { if (place >= 0) Text("${place + 1}", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge) }
                            Text(app.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.done)) } },
    )
}
