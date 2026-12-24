package com.jrs8205.appletvremote.quick

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.data.Settings
import com.jrs8205.appletvremote.remote.Readiness
import com.jrs8205.appletvremote.ui.WakeDialog
import com.jrs8205.appletvremote.ui.theme.AppTheme
import kotlinx.coroutines.launch

/**
 * Opens an app or a saved title from the widget, a shortcut or a voice command. It stays invisible unless
 * the TV sleeps: then it asks before turning it on, which only an activity can do.
 */
class OpenActivity : ComponentActivity() {

    private var question by mutableStateOf<Readiness?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val id = intent.getStringExtra(QuickControl.EXTRA_APP_ID)
        if (id == null) {
            finish()
            return
        }
        // Touches pass through to the home screen while there is nothing to see.
        window.addFlags(PASS_THROUGH)
        // Keeps the connection for whatever is pressed next.
        QuickControl.start(this)
        val container = appContainer
        lifecycleScope.launch {
            when (val ready = container.readiness()) {
                Readiness.AWAKE -> {
                    container.openNow(id)
                    finish()
                }
                else -> {
                    window.clearFlags(PASS_THROUGH)
                    question = ready
                }
            }
        }
        setContent {
            val settings by container.settingsRepository.settings.collectAsStateWithLifecycle(Settings())
            AppTheme(settings.colorWay) {
                question?.let { WakeDialog(it, onConfirm = { container.wakeAndOpen(id); finish() }, onDismiss = ::finish) }
            }
        }
    }

    companion object {
        private const val PASS_THROUGH = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE

        fun intent(context: Context, id: String): Intent = Intent(context, OpenActivity::class.java)
            // Distinct data keeps the system from treating two titles' pending intents as one.
            .setData(Uri.fromParts("couch", id, null))
            .putExtra(QuickControl.EXTRA_APP_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
