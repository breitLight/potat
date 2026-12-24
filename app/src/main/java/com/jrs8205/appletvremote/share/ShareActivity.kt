package com.jrs8205.appletvremote.share

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jrs8205.appletvremote.AppContainer
import com.jrs8205.appletvremote.MainActivity
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.control.LinkResult
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.control.TvLink
import com.jrs8205.appletvremote.data.Settings
import com.jrs8205.appletvremote.quick.QuickControl
import com.jrs8205.appletvremote.remote.Readiness
import com.jrs8205.appletvremote.ui.theme.AppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Opens a link shared from another app on the TV and offers to save it. Any app can start this, so it only
 * ever passes on what [TvLink] recognises. Within the app it also adds a title by hand and renames one.
 */
class ShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val shared = intent.action == Intent.ACTION_SEND
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val link = TvLink.find(text)
        val name = if (shared) TvLink.nameFrom(intent.getStringExtra(Intent.EXTRA_SUBJECT) ?: intent.getStringExtra(Intent.EXTRA_TITLE), text) else intent.getStringExtra(EXTRA_NAME)
        // Connects at once and keeps the connection for whatever is pressed next.
        if (savedInstanceState == null && link != null) QuickControl.start(this)
        setContent {
            val settings by appContainer.settingsRepository.settings.collectAsStateWithLifecycle(Settings())
            AppTheme(settings.colorWay) {
                ShareDialog(appContainer, link, name.orEmpty(), openNow = shared && savedInstanceState == null, onClose = ::finish)
            }
        }
    }

    companion object {
        private const val EXTRA_NAME = "com.jrs8205.appletvremote.extra.NAME"

        /** Opens the same sheet from inside the app: empty, or to change [title]. */
        fun intent(context: Context, title: TvApp? = null): Intent =
            Intent(context, ShareActivity::class.java).putExtra(Intent.EXTRA_TEXT, title?.id).putExtra(EXTRA_NAME, title?.name)
    }
}

private enum class Status { NONE, OPENING, OPENED, REFUSED, UNREACHABLE, NOT_PAIRED, SAVED, ASLEEP, NO_ANSWER, WAKING }

@Composable
private fun ShareDialog(container: AppContainer, given: TvLink?, givenName: String, openNow: Boolean, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var typed by rememberSaveable { mutableStateOf("") }
    val link = given ?: remember(typed) { TvLink.find(typed) }
    var name by rememberSaveable { mutableStateOf(givenName) }
    var status by rememberSaveable { mutableStateOf(Status.NONE) }
    val service = stringResource(
        when (link?.service) {
            TvLink.Service.YOUTUBE -> R.string.share_youtube
            TvLink.Service.PLEX -> R.string.share_plex
            else -> R.string.share_other
        },
    )

    fun outcome(result: LinkResult) = when (result) {
        LinkResult.OPENED -> Status.OPENED
        LinkResult.REFUSED -> Status.REFUSED
        LinkResult.UNREACHABLE -> Status.UNREACHABLE
    }

    fun open(anotherWay: Boolean = false) {
        val target = link ?: return
        status = Status.OPENING
        scope.launch {
            status = if (container.deviceRepository.device.first() == null) {
                Status.NOT_PAIRED
            } else {
                when (container.readiness()) {
                    Readiness.AWAKE -> outcome(if (anotherWay) container.openLinkAnotherWay(target) else container.openLink(target))
                    Readiness.ASLEEP -> Status.ASLEEP
                    Readiness.UNREACHABLE -> Status.NO_ANSWER
                }
            }
        }
    }

    fun wake() {
        val target = link ?: return
        status = Status.WAKING
        scope.launch { status = outcome(container.afterWaking { container.openLink(target) }) }
    }

    LaunchedEffect(Unit) {
        when {
            openNow -> open()
            // Turned while a link was being sent: its answer went to the old screen.
            status.busy -> status = Status.NONE
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (link == null) stringResource(R.string.titles_add) else service) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (given == null) {
                    if (openNow) Text(stringResource(R.string.share_nothing))
                    OutlinedTextField(
                        typed,
                        onValueChange = { typed = it; status = Status.NONE },
                        label = { Text(stringResource(R.string.share_link)) },
                        isError = typed.isNotBlank() && link == null,
                        supportingText = if (typed.isNotBlank() && link == null) ({ Text(stringResource(R.string.share_link_unknown)) }) else null,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    name,
                    onValueChange = { name = it.replace('\n', ' ').take(80); if (status == Status.SAVED) status = Status.NONE },
                    label = { Text(stringResource(R.string.share_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                message(status)?.let { (text, problem) ->
                    Text(
                        stringResource(text),
                        color = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        // A screen reader says what became of the link without being asked.
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                if (link?.service == TvLink.Service.PLEX && "watch.plex.tv" in link.id) {
                    Text(stringResource(R.string.share_plex_catalog), style = MaterialTheme.typography.bodySmall)
                }
                // Both stay in place while a link is on its way, so the sheet does not change size under a finger.
                if (link != null) Column {
                    val flush = PaddingValues(horizontal = 0.dp, vertical = 8.dp)
                    val asleep = status == Status.ASLEEP || status == Status.NO_ANSWER
                    TextButton(onClick = {
                        when {
                            status == Status.NOT_PAIRED -> {
                                context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                onClose()
                            }
                            asleep -> wake()
                            else -> open()
                        }
                    }, enabled = !status.busy, contentPadding = flush) {
                        Text(stringResource(if (status == Status.NOT_PAIRED) R.string.share_pair else if (asleep) R.string.wake_confirm else if (status == Status.OPENED) R.string.share_open_again else R.string.share_open))
                    }
                    if (link.forms.size > 1) {
                        TextButton(onClick = { open(anotherWay = true) }, enabled = status == Status.OPENED, contentPadding = flush) { Text(stringResource(R.string.share_wrong)) }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = link != null && status != Status.SAVED,
                onClick = {
                    val title = TvApp(link!!.id, name.trim().ifEmpty { service })
                    name = title.name
                    scope.launch {
                        container.appsRepository.saveTitle(title)
                        status = Status.SAVED
                    }
                },
            ) { Text(stringResource(R.string.share_save)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.share_close)) } },
    )
}

private val Status.busy: Boolean get() = this == Status.OPENING || this == Status.WAKING

/** What to say about [status], and whether it is a problem. */
private fun message(status: Status): Pair<Int, Boolean>? = when (status) {
    Status.NONE -> null
    Status.OPENING -> R.string.share_opening to false
    Status.OPENED -> R.string.share_opened to false
    Status.SAVED -> R.string.share_saved to false
    Status.REFUSED -> R.string.share_refused to true
    Status.UNREACHABLE -> R.string.widget_unreachable to true
    Status.ASLEEP -> R.string.wake_asleep to false
    Status.NO_ANSWER -> R.string.wake_unreachable to false
    Status.WAKING -> R.string.wake_waking to false
    Status.NOT_PAIRED -> R.string.share_not_paired to true
}
