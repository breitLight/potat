package com.jrs8205.appletvremote.quick

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.appContainer
import com.jrs8205.appletvremote.control.RemoteAction
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.remote.RemoteState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Carries out presses from the widget, the tiles and the icon shortcuts. Android cuts an app off the
 * network seconds after it leaves the screen, so without this every press would first have to connect.
 * The service keeps the connection open for a while after the last press and then ends itself.
 */
class QuickControlService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var idle: Job? = null
    private var watch: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = appContainer
        val controller = container.remoteController
        val foreground = try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(controller.state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            true
        } catch (e: Exception) {
            container.connectionLog.log { "quick control service could not enter the foreground: $e" }
            false
        }
        if (intent?.action == QuickControl.ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        controller.hold()
        QuickControl.perform(container, intent)
        if (!foreground) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (watch == null) {
            watch = scope.launch {
                combine(controller.state, container.nowPlaying.state) { state, now -> Shown(state.device?.name, state.connection.javaClass, now.playing?.appearance) }.distinctUntilChanged().collect {
                    // Only refreshes the notification already on screen; without the permission there is none to refresh.
                    if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                        NotificationManagerCompat.from(this@QuickControlService).notify(NOTIFICATION_ID, notification(controller.state.value))
                    }
                }
            }
        }
        idle?.cancel()
        idle = scope.launch {
            delay(container.settingsRepository.settings.first().readyMinutes * 60_000L)
            container.connectionLog.log { "quick control idle, closing" }
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        appContainer.remoteController.release()
        super.onDestroy()
    }

    private data class Shown(val name: String?, val connection: Class<*>, val playing: List<Any?>?)

    private fun notification(state: RemoteState): Notification {
        val playing = appContainer.nowPlaying.state.value.playing
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.quick_channel))
                .setShowBadge(false)
                .build(),
        )
        val stop = PendingIntent.getService(
            this,
            0,
            Intent(this, QuickControlService::class.java).setAction(QuickControl.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_tile_remote)
            .setContentTitle(playing?.headline ?: state.device?.name ?: getString(R.string.app_name))
            .setContentText(playing?.let { it.detail ?: it.appName } ?: getString(statusRes(state)))
            .setSilent(true)
            .setShowWhen(false)
            .setOngoing(true)
            .setContentIntent(QuickControl.openApp(this))
            // Swiping the notification away means "I am done": it ends the connection too.
            .setDeleteIntent(stop)
            .addAction(R.drawable.ic_volume_down, getString(R.string.cd_volume_down), QuickControl.pendingIntent(this, RemoteAction.VOLUME_DOWN))
            .addAction(R.drawable.ic_play_pause, getString(R.string.cd_play_pause), QuickControl.pendingIntent(this, RemoteAction.PLAY_PAUSE))
            .addAction(R.drawable.ic_volume_up, getString(R.string.cd_volume_up), QuickControl.pendingIntent(this, RemoteAction.VOLUME_UP))
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "quick_control"
        private const val NOTIFICATION_ID = 3

        fun statusRes(state: RemoteState): Int = when {
            state.wakingTv -> R.string.state_waking_apple_tv_short
            else -> when (state.connection) {
                ConnectionState.Ready -> R.string.state_connected
                ConnectionState.Connecting -> R.string.state_connecting
                is ConnectionState.Failed -> R.string.widget_unreachable
                ConnectionState.Disconnected -> R.string.widget_ready
            }
        }
    }
}
