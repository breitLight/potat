package com.jrs8205.appletvremote

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.os.Build
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import com.jrs8205.appletvremote.control.AppSearch
import com.jrs8205.appletvremote.control.LinkResult
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.control.TvLink
import com.jrs8205.appletvremote.data.AirPlayRepository
import com.jrs8205.appletvremote.data.AppButtons
import com.jrs8205.appletvremote.data.AppIcon
import com.jrs8205.appletvremote.data.AppsRepository
import com.jrs8205.appletvremote.data.DeviceRepository
import com.jrs8205.appletvremote.data.IdentityRepository
import com.jrs8205.appletvremote.data.KeystoreSecretCipher
import com.jrs8205.appletvremote.data.Settings
import com.jrs8205.appletvremote.data.SettingsRepository
import com.jrs8205.appletvremote.data.appDataStore
import com.jrs8205.appletvremote.discovery.AndroidSocketConnector
import com.jrs8205.appletvremote.discovery.DeviceDiscovery
import com.jrs8205.appletvremote.discovery.NsdDiscovery
import com.jrs8205.appletvremote.nowplaying.Images
import com.jrs8205.appletvremote.nowplaying.NowPlayingManager
import com.jrs8205.appletvremote.protocol.airplay.AIRPLAY_PORT
import com.jrs8205.appletvremote.protocol.airplay.coverTag
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.PlayState
import com.jrs8205.appletvremote.quick.AppPage
import com.jrs8205.appletvremote.quick.PlayingWidget
import com.jrs8205.appletvremote.quick.RemoteWidget
import com.jrs8205.appletvremote.quick.Shortcuts
import com.jrs8205.appletvremote.quick.WidgetContent
import com.jrs8205.appletvremote.remote.ConnectionLog
import com.jrs8205.appletvremote.remote.FileLogSink
import com.jrs8205.appletvremote.remote.Readiness
import com.jrs8205.appletvremote.remote.RemoteController
import com.jrs8205.appletvremote.service.media.RemoteMediaService
import com.jrs8205.appletvremote.service.wake.WakeService
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppContainer(private val context: Context) {

    /** The menu on the icon belongs to one entry of the home screen, so it has to move along. */
    fun setIcon(icon: AppIcon) {
        AppIcon.choose(context, icon)
        appScope.launch {
            runCatching { publishShortcuts() }
                .onFailure { connectionLog.log { "shortcut update failed: $it" } }
        }
    }

    suspend fun publishShortcuts() =
        Shortcuts.publish(context, appsRepository.library.first(), onlyStarred = settingsRepository.settings.first().appButtons == AppButtons.STARRED)

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settingsRepository = SettingsRepository(context.appDataStore)
    val deviceRepository = DeviceRepository(context.appDataStore, KeystoreSecretCipher())
    val identityRepository = IdentityRepository(context.appDataStore)
    val appsRepository = AppsRepository(context.appDataStore)
    private val connector = AndroidSocketConnector(context.getSystemService(ConnectivityManager::class.java))
    /** Where the TV offers AirPlay; only tests change it. */
    @Volatile var airPlayPort = AIRPLAY_PORT
    val logSink = FileLogSink(File(context.filesDir, "logs"))
    val connectionLog = ConnectionLog(sink = logSink::append)
    /** Finds TVs for the pairing screen; only tests change it. */
    @Volatile var discovery: DeviceDiscovery = NsdDiscovery(context, connectionLog)
    val remoteController = RemoteController(
        scope = appScope,
        deviceRepository = deviceRepository,
        identityRepository = identityRepository,
        connector = connector,
        discovery = discovery,
        clientName = context.getString(R.string.app_name),
        clientModel = Build.MODEL,
        log = connectionLog,
    )

    val nowPlaying = NowPlayingManager(
        scope = appScope,
        controller = remoteController,
        repository = AirPlayRepository(context.appDataStore, KeystoreSecretCipher()),
        connector = connector,
        clientName = context.getString(R.string.app_name),
        log = connectionLog,
        coverDownloads = settingsRepository.settings.map { it.coverDownloads },
        fetchImage = Images::fetch,
        port = { airPlayPort },
    )

    /** The decoded cover of what plays. */
    val cover: StateFlow<Bitmap?> = nowPlaying.state.map { it.artwork }.distinctUntilChanged { old, new -> old === new }
        .map { artwork -> withContext(Dispatchers.Default) { artwork?.let { cover -> Images.decode(cover.image).also { if (it == null) connectionLog.log { "cover: ${coverTag(cover.id)} is not a picture this phone can read" } } } } }
        .stateIn(appScope, SharingStarted.Eagerly, null)

    val widgetContent: Flow<WidgetContent> = combine(
        // Media events arrive far more often than the widget should be redrawn.
        remoteController.state.distinctUntilChanged { old, new ->
            old.device?.name == new.device?.name && old.connection == new.connection && old.wakingTv == new.wakingTv
        },
        appsRepository.library,
        settingsRepository.settings.map {
            // Only these make the widgets look different.
            Settings(colorWay = it.widgetColorWay ?: it.colorWay, widgetOpacity = it.widgetOpacity, widgetShowsPlaying = it.widgetShowsPlaying, widgetArtTint = it.widgetArtTint, skipBackwardSeconds = it.skipBackwardSeconds, skipForwardSeconds = it.skipForwardSeconds, appButtons = it.appButtons, widgetApps = it.widgetApps)
        }.distinctUntilChanged(),
        nowPlaying.state.map { it.playing }.distinctUntilChanged { old, new -> old?.appearance == new?.appearance },
        cover.map { image -> image?.let { Images.thumbnail(it, WIDGET_ART_PX) to Images.poster(it, WIDGET_POSTER_PX) } },
    ) { state, library, settings, playing, art ->
        val shown = art?.first?.takeIf { playing != null }
        WidgetContent(
            state, library, settings.colorWay, settings.widgetOpacity, playing?.headline, playing?.detail ?: playing?.appName, shown, settings.widgetShowsPlaying,
            settings.skipBackwardSeconds, settings.skipForwardSeconds, shown?.takeIf { settings.widgetArtTint }?.let(Images::tint), art?.second?.takeIf { playing != null },
            AppPage.onWidgets(library, settings) { context.getString(it.title) },
        )
    }

    /** Skips by as much as the settings say. */
    fun skip(forward: Boolean) {
        appScope.launch {
            val settings = settingsRepository.settings.first()
            remoteController.skip(if (forward) settings.skipForwardSeconds.toDouble() else -settings.skipBackwardSeconds.toDouble())
        }
    }

    /** Fetches the TV's app list and stores it. An empty reply is not stored: it would wipe a good list. */
    suspend fun refreshApps() {
        val apps = remoteController.fetchApps()
        if (apps.isNotEmpty()) appsRepository.setApps(apps)
    }

    /** What the app itself asks before turning a sleeping TV on; the answer is [wakeAndOpen] or [dismissWake]. */
    data class WakeQuestion(val id: String, val readiness: Readiness)

    private val _wakeQuestion = MutableStateFlow<WakeQuestion?>(null)
    val wakeQuestion: StateFlow<WakeQuestion?> = _wakeQuestion

    fun dismissWake() {
        _wakeQuestion.value = null
    }

    suspend fun readiness(): Readiness = remoteController.readiness()

    /** Opens an app or a saved title on the TV, or asks first when the TV sleeps. For the app's own screens. */
    fun open(id: String) {
        appScope.launch {
            val ready = readiness()
            if (ready == Readiness.AWAKE) report(send(id)) else _wakeQuestion.value = WakeQuestion(id, ready)
        }
    }

    /** Opens an app or a saved title on a TV known to be awake. */
    fun openNow(id: String) {
        appScope.launch { report(send(id)) }
    }

    fun wakeAndOpen(id: String) {
        dismissWake()
        appScope.launch { report(afterWaking { send(id) }) }
    }

    /** Turns the TV on, then runs [send]; a refusal right after waking gets one more try on a new session. */
    suspend fun afterWaking(send: suspend () -> LinkResult): LinkResult {
        if (!remoteController.wakeAndSettle()) return LinkResult.UNREACHABLE
        val first = send()
        if (first != LinkResult.REFUSED) return first
        remoteController.reconnect()
        return send()
    }

    /** A link another app shared, once the TV has answered: what the remote then offers to open again or save. */
    data class SharedTitle(val link: TvLink, val name: String, val result: LinkResult)

    private val _sharedTitle = MutableStateFlow<SharedTitle?>(null)
    val sharedTitle: StateFlow<SharedTitle?> = _sharedTitle

    fun offerShared(title: SharedTitle?) {
        _sharedTitle.value = title
    }

    /** Runs on without the share sheet, so the remote is in reach should the TV stop at its choice of profiles. */
    fun wakeAndOpenShared(link: TvLink, name: String) {
        offerShared(null)
        appScope.launch { offerShared(SharedTitle(link, name, afterWaking { openLink(link) })) }
    }

    /** Has [app] on the TV search for [text], after turning the TV on when [wake] says so. Runs on without a screen. */
    fun searchIn(app: TvApp, text: String, wake: Boolean) {
        val link = AppSearch.link(app.id) ?: return
        appScope.launch {
            val result = remoteController.searchIn(text, settingsRepository.settings.first().answerPrompt) {
                if (wake) afterWaking { remoteController.openLink(listOf(link)) } else remoteController.openLink(listOf(link))
            }
            if (result == null) toast(context.getString(R.string.app_search_no_field, app.name)) else report(result)
        }
    }

    private suspend fun toast(text: String) = withContext(Dispatchers.Main) { Toast.makeText(context.applicationContext, text, Toast.LENGTH_LONG).show() }

    private suspend fun send(id: String): LinkResult {
        val link = if (TvLink.isLink(id)) TvLink.find(id) else null
        return if (link != null) openLink(link) else remoteController.openApp(id)
    }

    private suspend fun report(result: LinkResult) {
        val problem = when (result) {
            LinkResult.OPENED -> return
            LinkResult.REFUSED -> R.string.link_refused_short
            LinkResult.UNREACHABLE -> R.string.widget_unreachable
        }
        toast(context.getString(problem))
    }

    suspend fun openLink(link: TvLink): LinkResult =
        remoteController.openLink(link.formsFrom(appsRepository.linkForm(link.service).first()), settingsRepository.settings.first().answerPrompt)

    /** For a link the TV took but its app did not understand: tries the next form and keeps to it from now on. */
    suspend fun openLinkAnotherWay(link: TvLink): LinkResult {
        appsRepository.setLinkForm(link.service, (appsRepository.linkForm(link.service).first() + 1) % link.forms.size)
        return openLink(link)
    }

    private companion object {
        const val WIDGET_ART_PX = 240
        const val WIDGET_POSTER_PX = 640
    }
}

class RemoteApp : Application() {

    lateinit var container: AppContainer
        private set

    private val foreground = MutableStateFlow(false)

    @OptIn(UnstableApi::class)
    @kotlin.OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        // A process killed while the media notification was detached (paused TV) leaves it behind; it is stale by now.
        getSystemService(NotificationManager::class.java)?.cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        container = AppContainer(this)
        container.connectionLog.log {
            "app start: ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE}, code ${BuildConfig.VERSION_CODE}) on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"
        }
        container.appScope.launch { runCatching { container.settingsRepository.removeRetiredData() } }
        container.appScope.launch {
            combine(container.remoteController.state, container.settingsRepository.settings, foreground) { state, settings, visible ->
                visible && settings.mediaNotificationEnabled && state.connection == ConnectionState.Ready && state.media.playState != PlayState.INACTIVE
            }.distinctUntilChanged().collect { wanted ->
                // A plain start while the app is visible: Media3 raises the service to the foreground itself once the
                // TV is playing, and a paused TV would never satisfy startForegroundService's deadline.
                if (wanted) {
                    runCatching { startService(Intent(this@RemoteApp, RemoteMediaService::class.java)) }
                        .onSuccess { container.connectionLog.log { "media service started" } }
                        .onFailure { container.connectionLog.log { "media service start failed: $it" } }
                }
            }
        }
        container.appScope.launch {
            container.remoteController.state.map { it.wakeUpPending }.distinctUntilChanged().collect { pending ->
                // Started at the power tap that may wake the TV, while the app is still on screen; it stops itself at the end.
                if (pending) {
                    runCatching { startForegroundService(Intent(this@RemoteApp, WakeService::class.java)) }
                        .onFailure { container.connectionLog.log { "wake service start failed: $it" } }
                }
            }
        }
        container.appScope.launch {
            container.widgetContent.debounce(WIDGET_DEBOUNCE_MS).collect { content ->
                runCatching {
                    RemoteWidget.update(this@RemoteApp, content)
                    PlayingWidget.update(this@RemoteApp, content)
                }
                    .onFailure { container.connectionLog.log { "widget update failed: $it" } }
            }
        }
        container.appScope.launch {
            combine(container.appsRepository.library, container.settingsRepository.settings) { library, settings -> library.quickPicks(2, onlyStarred = settings.appButtons == AppButtons.STARRED) }.distinctUntilChanged().collect {
                runCatching { container.publishShortcuts() }
                    .onFailure { container.connectionLog.log { "shortcut update failed: $it" } }
            }
        }
        container.appScope.launch {
            // Once per process is enough: apps are rarely installed, and the Apps screen refreshes on its own.
            container.remoteController.state.first { it.connection == ConnectionState.Ready }
            try {
                container.refreshApps()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                container.connectionLog.log { "app list failed: $e" }
            }
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                foreground.value = true
                container.remoteController.onAppForeground()
            }

            override fun onStop(owner: LifecycleOwner) {
                foreground.value = false
                container.appScope.launch {
                    val keepAlive = container.settingsRepository.settings.first().mediaNotificationEnabled
                    container.remoteController.onAppBackground(keepAlive)
                }
            }
        })
    }

    private companion object {
        const val WIDGET_DEBOUNCE_MS = 200L
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as RemoteApp).container
