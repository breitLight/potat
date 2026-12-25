package com.jrs8205.appletvremote.quick

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.jrs8205.appletvremote.AppContainer
import com.jrs8205.appletvremote.MainActivity
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.data.Settings
import com.jrs8205.appletvremote.remote.Readiness
import com.jrs8205.appletvremote.ui.theme.AppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Asks what to look for in one of the TV's apps, or gets it from a voice command, and moves on to the remote. */
class SearchActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getStringExtra(QuickControl.EXTRA_APP_ID)
        if (id == null) {
            finish()
            return
        }
        val app = TvApp(id, intent.getStringExtra(EXTRA_NAME) ?: id)
        // Connects while the text is being typed, and keeps the connection for what follows.
        if (savedInstanceState == null) QuickControl.start(this)
        setContent {
            val settings by appContainer.settingsRepository.settings.collectAsStateWithLifecycle(Settings())
            AppTheme(settings.colorWay) {
                SearchDialog(appContainer, app, intent.getStringExtra(EXTRA_TEXT).orEmpty(), goNow = savedInstanceState == null, onRemote = ::showRemote, onClose = ::finish)
            }
        }
    }

    private fun showRemote() {
        startActivity(MainActivity.remote(this))
        finish()
    }

    companion object {
        private const val EXTRA_NAME = "com.jrs8205.appletvremote.extra.NAME"
        private const val EXTRA_TEXT = "com.jrs8205.appletvremote.extra.TEXT"

        /** Without [text] it asks for one. */
        fun intent(context: Context, app: TvApp, text: String? = null): Intent = Intent(context, SearchActivity::class.java)
            .setAction(Intent.ACTION_VIEW).putExtra(QuickControl.EXTRA_APP_ID, app.id).putExtra(EXTRA_NAME, app.name).putExtra(EXTRA_TEXT, text)
    }
}

private enum class Step { ASK, CHECK, ASLEEP, NO_ANSWER, NOT_PAIRED }

@Composable
private fun SearchDialog(container: AppContainer, app: TvApp, given: String, goNow: Boolean, onRemote: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val focus = remember { FocusRequester() }
    var text by rememberSaveable { mutableStateOf(given) }
    var step by rememberSaveable { mutableStateOf(Step.ASK) }

    fun go() {
        if (text.isBlank() || step == Step.CHECK) return
        step = Step.CHECK
        scope.launch {
            val next = if (container.deviceRepository.device.first() == null) Step.NOT_PAIRED else when (container.readiness()) {
                Readiness.AWAKE -> null
                Readiness.ASLEEP -> Step.ASLEEP
                Readiness.UNREACHABLE -> Step.NO_ANSWER
            }
            if (next != null) {
                step = next
            } else {
                lifecycle.withResumed {
                    container.searchIn(app, text.trim(), wake = false)
                    onRemote()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        when {
            given.isNotBlank() && goNow -> go()
            // Turned while the TV was being asked: its answer went to the old screen.
            step == Step.CHECK -> step = Step.ASK
            step == Step.ASK -> focus.requestFocus()
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.app_search, app.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    text,
                    onValueChange = { text = it.replace('\n', ' ').take(200) },
                    label = { Text(stringResource(R.string.app_search_label)) },
                    singleLine = true,
                    enabled = step != Step.CHECK,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (step == Step.ASK) go() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                when (step) {
                    Step.ASK -> null
                    Step.CHECK -> R.string.share_opening
                    Step.ASLEEP -> R.string.wake_asleep
                    Step.NO_ANSWER -> R.string.wake_unreachable
                    Step.NOT_PAIRED -> R.string.share_not_paired
                }?.let { Text(stringResource(it), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        confirmButton = {
            when (step) {
                Step.ASK, Step.CHECK -> Button(onClick = ::go, enabled = step == Step.ASK && text.isNotBlank()) { Text(stringResource(R.string.app_search_go)) }
                Step.NOT_PAIRED -> Button(onClick = onRemote) { Text(stringResource(R.string.share_pair)) }
                Step.ASLEEP, Step.NO_ANSWER -> Button(enabled = text.isNotBlank(), onClick = { container.searchIn(app, text.trim(), wake = true); onRemote() }) { Text(stringResource(R.string.wake_confirm)) }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.share_close)) } },
    )
}
