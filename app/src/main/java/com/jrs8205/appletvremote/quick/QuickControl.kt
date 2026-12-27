package com.jrs8205.appletvremote.quick

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.jrs8205.appletvremote.AppContainer
import com.jrs8205.appletvremote.MainActivity
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.control.RemoteAction
import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.voice.VoiceActivity

/** Everything that controls the TV from outside the app's own screen goes through here. */
object QuickControl {

    const val EXTRA_ACTION = "com.jrs8205.appletvremote.extra.ACTION"
    const val EXTRA_APP_ID = "com.jrs8205.appletvremote.extra.APP_ID"
    const val ACTION_STOP = "com.jrs8205.appletvremote.action.STOP"

    /** Runs what [intent] asks for: a button, an app launch, or nothing but a connection. */
    fun perform(container: AppContainer, intent: Intent?) {
        val controller = container.remoteController
        val appId = intent?.getStringExtra(EXTRA_APP_ID)
        if (appId != null) {
            container.openNow(appId)
            return
        }
        when (RemoteAction.fromName(intent?.getStringExtra(EXTRA_ACTION))) {
            RemoteAction.UP -> controller.press(HidButton.UP)
            RemoteAction.DOWN -> controller.press(HidButton.DOWN)
            RemoteAction.LEFT -> controller.press(HidButton.LEFT)
            RemoteAction.RIGHT -> controller.press(HidButton.RIGHT)
            RemoteAction.SELECT -> controller.press(HidButton.SELECT)
            RemoteAction.BACK -> controller.press(HidButton.MENU)
            RemoteAction.HOME -> controller.press(HidButton.HOME)
            RemoteAction.PLAY_PAUSE -> controller.press(HidButton.PLAY_PAUSE)
            RemoteAction.SKIP_BACK -> container.skip(forward = false)
            RemoteAction.SKIP_FORWARD -> container.skip(forward = true)
            RemoteAction.VOLUME_UP -> controller.press(HidButton.VOLUME_UP)
            RemoteAction.VOLUME_DOWN -> controller.press(HidButton.VOLUME_DOWN)
            RemoteAction.MUTE -> controller.press(HidButton.MUTE)
            RemoteAction.POWER -> controller.togglePowerFromOutside()
            null -> controller.connect()
        }
    }

    fun intent(context: Context, action: RemoteAction? = null, appId: String? = null): Intent =
        Intent(context, QuickControlService::class.java)
            // Distinct data keeps the system from treating two buttons' pending intents as one.
            .setData(Uri.fromParts("couch", appId ?: action?.name ?: "connect", null))
            .putExtra(EXTRA_ACTION, action?.name)
            .putExtra(EXTRA_APP_ID, appId)

    fun pendingIntent(context: Context, action: RemoteAction? = null, appId: String? = null): PendingIntent =
        PendingIntent.getForegroundService(context, 0, intent(context, action, appId), IMMUTABLE)

    fun openApp(context: Context, screen: String? = null): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .setData(Uri.fromParts("couch", screen ?: "remote", null))
            .putExtra(MainActivity.EXTRA_SCREEN, screen)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        IMMUTABLE,
    )

    fun voice(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, VoiceActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        IMMUTABLE,
    )

    /**
     * Performs an action through [QuickControlService], which keeps the connection ready for the next one.
     * Should Android refuse the service, the action still runs in this process while it lasts.
     */
    fun start(context: Context, action: RemoteAction? = null, appId: String? = null) {
        val intent = intent(context, action, appId)
        try {
            context.startForegroundService(intent)
        } catch (e: IllegalStateException) {
            val container = context.appContainer
            container.connectionLog.log { "quick control service refused, acting without it: $e" }
            perform(container, intent)
        }
    }

    private const val IMMUTABLE = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
}
