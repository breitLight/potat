package com.jrs8205.appletvremote.voice

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.control.VoiceCommand
import com.jrs8205.appletvremote.control.VoiceCommandParser
import com.jrs8205.appletvremote.control.VoiceResult
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.quick.OpenActivity
import com.jrs8205.appletvremote.quick.QuickControl
import com.jrs8205.appletvremote.quick.SearchActivity
import com.jrs8205.appletvremote.remote.RemoteController
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Listens for one command through the phone's own speech recogniser, which shows its dialog and holds
 * the microphone permission itself. This activity is an invisible host for that dialog.
 */
class VoiceActivity : ComponentActivity() {

    private val listen = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val guesses = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()
        if (result.resultCode != Activity.RESULT_OK || guesses.isEmpty()) finish() else handle(guesses)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        // Connects while the user is still speaking, and keeps the connection for the next command.
        QuickControl.start(this)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            // The commands are English whatever language the phone is set to.
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, getString(R.string.voice_prompt))
        try {
            listen.launch(intent)
        } catch (_: ActivityNotFoundException) {
            say(getString(R.string.voice_unavailable))
            finish()
        }
    }

    private fun handle(guesses: List<String>) {
        lifecycleScope.launch {
            val container = appContainer
            val apps = container.appsRepository.library.first().all
            when (val result = VoiceCommandParser.parse(guesses, apps)) {
                is VoiceResult.Understood -> {
                    perform(container.remoteController, result.command)
                    say(describe(result.command))
                }
                is VoiceResult.AppNotFound -> say(getString(R.string.voice_app_not_found, result.name))
                VoiceResult.NotUnderstood -> say(getString(R.string.voice_not_understood, guesses.first()))
            }
            finish()
        }
    }

    private fun perform(controller: RemoteController, command: VoiceCommand) = when (command) {
        is VoiceCommand.Press -> controller.pressRepeatedly(command.button, command.times)
        is VoiceCommand.SetPlaying -> controller.setPlaying(command.playing)
        is VoiceCommand.Skip -> controller.skip(command.seconds.toDouble())
        is VoiceCommand.Media -> controller.media(command.command)
        is VoiceCommand.Open -> startActivity(OpenActivity.intent(this, command.app.id))
        is VoiceCommand.Search -> controller.search(command.text)
        is VoiceCommand.SearchIn -> startActivity(SearchActivity.intent(this, command.app, command.text))
        is VoiceCommand.TypeText -> controller.sendText(command.text)
        VoiceCommand.Sleep -> controller.sleepTv()
        VoiceCommand.Wake -> controller.wakeAndConnect()
    }

    private fun describe(command: VoiceCommand): String = when (command) {
        is VoiceCommand.Press -> getString(R.string.voice_done)
        is VoiceCommand.SetPlaying -> getString(if (command.playing) R.string.voice_play else R.string.voice_pause)
        is VoiceCommand.Skip -> getString(if (command.seconds < 0) R.string.cd_skip_backward else R.string.cd_skip_forward, kotlin.math.abs(command.seconds))
        is VoiceCommand.Media -> getString(R.string.voice_done)
        is VoiceCommand.Open -> getString(R.string.voice_opening, command.app.name)
        is VoiceCommand.Search -> getString(R.string.voice_searching, command.text)
        is VoiceCommand.SearchIn -> getString(R.string.voice_searching_in, command.app.name, command.text)
        is VoiceCommand.TypeText -> getString(R.string.voice_typing, command.text)
        VoiceCommand.Sleep -> getString(R.string.voice_sleep)
        VoiceCommand.Wake -> getString(R.string.voice_wake)
    }

    private fun say(text: String) {
        val unreachable = appContainer.remoteController.state.value.connection is ConnectionState.Failed
        Toast.makeText(applicationContext, if (unreachable) getString(R.string.widget_unreachable) else text, Toast.LENGTH_SHORT).show()
    }
}
