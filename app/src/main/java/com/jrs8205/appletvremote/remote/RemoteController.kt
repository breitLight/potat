package com.jrs8205.appletvremote.remote

import com.jrs8205.appletvremote.control.AppLibrary
import com.jrs8205.appletvremote.control.LinkResult
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.data.DeviceRepository
import com.jrs8205.appletvremote.data.IdentityRepository
import com.jrs8205.appletvremote.data.PairedDevice
import com.jrs8205.appletvremote.discovery.DeviceDiscovery
import com.jrs8205.appletvremote.discovery.DiscoveredDevice
import com.jrs8205.appletvremote.protocol.companion.CompanionException
import com.jrs8205.appletvremote.protocol.companion.ClientInfo
import com.jrs8205.appletvremote.protocol.companion.CompanionClient
import com.jrs8205.appletvremote.protocol.companion.CompanionConnection
import com.jrs8205.appletvremote.protocol.companion.CompanionEvent
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.protocol.companion.MediaCapabilities
import com.jrs8205.appletvremote.protocol.companion.MediaCommand
import com.jrs8205.appletvremote.protocol.companion.PlayState
import com.jrs8205.appletvremote.protocol.companion.PairingSession
import com.jrs8205.appletvremote.protocol.companion.SocketConnector
import com.jrs8205.appletvremote.protocol.companion.SystemStatus
import com.jrs8205.appletvremote.protocol.companion.TouchPhase
import com.jrs8205.appletvremote.protocol.companion.TouchPump
import com.jrs8205.appletvremote.protocol.companion.TouchSample
import com.jrs8205.appletvremote.protocol.crypto.Ed25519KeyPair
import com.jrs8205.appletvremote.protocol.crypto.SecureRandomSource
import com.jrs8205.appletvremote.protocol.pairing.ControllerIdentity
import com.jrs8205.appletvremote.protocol.pairing.Credentials
import com.jrs8205.appletvremote.protocol.textinput.TextInputState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

data class RemoteState(
    val device: PairedDevice? = null,
    val connection: ConnectionState = ConnectionState.Disconnected,
    val systemStatus: SystemStatus = SystemStatus.UNKNOWN,
    val media: MediaCapabilities = MediaCapabilities(0),
    val keyboard: TextInputState? = null,
    /** While the app itself fills in a search on the TV, a text field gaining focus there is no reason to ask for text. */
    val searching: Boolean = false,
    val wakingTv: Boolean = false,
    /** Power taps waiting behind a connect attempt for their decision, which may start a wake-up. */
    val queuedPowerTaps: Int = 0,
    /** When the running wake-up began; null until it starts and once it has ended. */
    val wakeStartedAtMs: Long? = null,
    val lastError: Throwable? = null,
) {
    val powerTapQueued: Boolean get() = queuedPowerTaps > 0

    /** A wake-up runs, or may start once a queued power tap is decided; the app keeps itself running meanwhile. */
    val wakeUpPending: Boolean get() = wakingTv || powerTapQueued
}

/** Whether the TV can show something right now. */
enum class Readiness { AWAKE, ASLEEP, UNREACHABLE }

/** One pairing conversation with a TV, from PIN prompt to credentials; opaque outside [RemoteController]. */
class PairingAttempt internal constructor(
    internal val device: DiscoveredDevice,
    internal val identity: ControllerIdentity,
    internal val connection: CompanionConnection,
    internal val session: PairingSession,
)

/**
 * The app's single owner of the Apple TV session. UI actions become ordered commands on one
 * queue; events from the TV fold into [state].
 */
class RemoteController(
    private val scope: CoroutineScope,
    private val deviceRepository: DeviceRepository,
    private val identityRepository: IdentityRepository,
    private val connector: SocketConnector,
    private val discovery: DeviceDiscovery,
    private val clientName: String,
    private val clientModel: String,
    val log: ConnectionLog,
    private val timings: Timings = Timings(),
) {

    /** The delays and limits of the connection and wake-up logic; tests shorten them. */
    data class Timings(
        val backgroundDisconnectMs: Long = 30_000,
        val wakeRetryDelayMs: Long = 4_000,
        val wakeConnectAttempts: Int = 6,
        val addressRefreshMs: Long = 6_000,
        /** How long the Search app may take to open and focus its text field. */
        val searchFieldMs: Long = 8_000,
        val searchPollMs: Long = 400,
        /** The TV reports what it plays just after a session opens; a play or pause on a fresh session waits this long for it. */
        val playStateMs: Long = 800,
        /** Between repeated presses, so tvOS counts each one. */
        val repeatGapMs: Long = 90,
        val statusMs: Long = 600,
        /** After waking, tvOS needs a moment before it opens anything. */
        val settleMs: Long = 5_000,
        /** How long the TV takes to put up its question about opening another app. */
        val promptMs: Long = 2_000,
        /** How long an app may take to show its search, a choice of profiles included. */
        val appSearchMs: Long = 40_000,
        /** Before that a text field in focus may still be the one of the screen before. */
        val appSearchOpenMs: Long = 1_200,
        /** How long the TV goes on reporting the field after the text is in. */
        val keyboardQuietMs: Long = 3_000,
    )
    private val _state = MutableStateFlow(RemoteState())
    val state: StateFlow<RemoteState> = _state.asStateFlow()

    private val clientMutex = Mutex()
    private var client: CompanionClient? = null
    private var clientDevice: PairedDevice? = null
    private var eventJob: Job? = null
    private var backgroundDisconnect: Job? = null
    /** Something outside the app's own screen (the widget, a tile) is using the connection. */
    @Volatile private var held = false
    @Volatile private var visible = false
    @Volatile private var mediaKeepAlive = false
    @Volatile private var pairing: PairingAttempt? = null

    /** UI actions in order; each looks the TV's client up itself when its turn comes, so a lookup that fails only fails that action. */
    private val commands = Channel<suspend () -> Unit>(Channel.UNLIMITED)
    private val touchRecovery = AtomicBoolean(false)
    private val connectPending = AtomicBoolean(false)
    /** The wake-up chain in the queue, if any; it retries on its own and must not be repeated by address recovery. */
    @Volatile private var wakeCommand: (suspend () -> Unit)? = null
    private val connectCommand: suspend () -> Unit = {
        try {
            requireClient().ensureConnected()
        } finally {
            connectPending.set(false)
        }
    }
    /** The power decision queued behind a connect attempt, if any; a failure of that attempt must not spend 6 s on mDNS first. */
    @Volatile private var pendingPowerDecision: (suspend () -> Unit)? = null
    private val touchPump = TouchPump(scope) { sample ->
        val active = currentClient() ?: return@TouchPump
        try {
            active.touch(sample.phase, sample.x, sample.y)
        } catch (e: CompanionException.ConnectionClosed) {
            // Touch samples bypass the command queue, so a dead connection is handed to it for address recovery.
            if (touchRecovery.compareAndSet(false, true)) {
                enqueue {
                    try {
                        ensureConnected()
                    } finally {
                        touchRecovery.set(false)
                    }
                }
            }
            throw e
        }
    }

    init {
        scope.launch {
            deviceRepository.device.collect { device ->
                _state.update { it.copy(device = device) }
                if (device == null) dropClient()
            }
        }
        scope.launch {
            for (command in commands) run(command)
        }
    }

    private suspend fun run(command: suspend () -> Unit) {
        // Cleared as soon as the decision leaves the queue, whether it runs through or fails.
        if (command === pendingPowerDecision) pendingPowerDecision = null
        try {
            command()
            _state.update { it.copy(lastError = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.log { "command failed: $e" }
            _state.update { it.copy(lastError = e) }
            if (e !is CompanionException.ConnectionClosed) return
            if (command === connectCommand) {
                // A TV that is asleep is the usual reason; the next button or power tap searches for it if it is not.
                log.log { "not searching for the TV after a failed connect" }
                return
            }
            if (command === wakeCommand) return
            if (_state.value.wakingTv || pendingPowerDecision != null) {
                // The wake-up waiting behind this command re-resolves the address itself; recovering here would only delay it.
                log.log { "skipping address recovery: ${if (_state.value.wakingTv) "wake-up" else "power tap"} queued" }
                return
            }
            try {
                recover(command)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.log { "recovery failed: $e" }
            }
        }
    }

    /**
     * The Apple TV picks a new port on every boot and may get a new address, so a failed command
     * re-resolves it over mDNS and repeats the command once. The repeat also happens when the address
     * is unchanged but the TV is still on the network: a hand-over between mesh nodes drops the socket
     * without moving the TV. A TV that mDNS no longer lists is asleep and stays unreachable until the
     * power button wakes it.
     */
    private suspend fun recover(command: suspend () -> Unit) {
        val device = _state.value.device ?: return
        if (refreshAddress(device) == AddressCheck.UNRESOLVED) return
        try {
            command()
            _state.update { it.copy(lastError = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.log { "command failed after recovery: $e" }
        }
    }

    private enum class AddressCheck { UNRESOLVED, UNCHANGED, CHANGED }

    /** Looks the TV up by name for a few seconds and stores its address and port when they changed. */
    private suspend fun refreshAddress(device: PairedDevice): AddressCheck {
        val found = discover(timings.addressRefreshMs) { list -> list.firstOrNull { it.serviceName == device.name } }
        if (found == null) {
            log.log { "${device.name} not resolved by mDNS within ${timings.addressRefreshMs / 1000} s" }
            return AddressCheck.UNRESOLVED
        }
        if (found.host == device.host && found.port == device.port) {
            log.log { "address unchanged: ${found.host}:${found.port}" }
            return AddressCheck.UNCHANGED
        }
        log.log { "address changed to ${found.host}:${found.port}" }
        deviceRepository.updateAddress(found.host, found.port)
        withTimeoutOrNull(2000) { _state.first { it.device?.host == found.host && it.device?.port == found.port } }
        return AddressCheck.CHANGED
    }

    /** Watches discovery for up to [timeoutMs] until [pick] yields a value; null on timeout or when discovery cannot start. */
    private suspend fun <T : Any> discover(timeoutMs: Long, pick: (List<DiscoveredDevice>) -> T?): T? = try {
        withTimeoutOrNull(timeoutMs) { discovery.devices().mapNotNull(pick).first() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log.log { "discovery failed: $e" }
        null
    }

    /**
     * Connects to an Apple TV that may be asleep and presses its wake button, which also turns on a
     * television that listens to HDMI-CEC. A booting Apple TV gets several attempts.
     */
    fun wakeAndConnect() {
        var claimed = false
        _state.update { current ->
            claimed = !current.wakingTv
            if (current.wakingTv) current else current.copy(wakingTv = true)
        }
        if (!claimed) {
            log.log { "wake-up already in progress, not starting another" }
            return
        }
        val wake: suspend () -> Unit = {
            val started = System.currentTimeMillis()
            try {
                log.log { "wake-up started: Apple TV ${_state.value.device?.let { "${it.host}:${it.port}" } ?: "not paired"}" }
                _state.update { it.copy(wakeStartedAtMs = started) }
                var attempt = 0
                // The address and port may change while the TV boots, so every attempt asks for the client afresh.
                while (true) {
                    try {
                        requireClient().ensureConnected()
                        break
                    } catch (e: CompanionException) {
                        log.log { "Apple TV attempt ${attempt + 1}/${timings.wakeConnectAttempts} failed: $e" }
                        if (++attempt >= timings.wakeConnectAttempts) throw e
                        delay(timings.wakeRetryDelayMs)
                        refreshAddress(_state.value.device ?: throw e)
                    }
                }
                requireClient().pressButton(HidButton.WAKE)
                _state.update { it.copy(systemStatus = SystemStatus.AWAKE) }
                log.log { "wake-up done in ${(System.currentTimeMillis() - started) / 1000} s" }
            } catch (e: Exception) {
                if (e !is CancellationException) log.log { "wake-up failed after ${(System.currentTimeMillis() - started) / 1000} s: $e" }
                throw e
            } finally {
                _state.update { it.copy(wakingTv = false, wakeStartedAtMs = null) }
            }
        }
        wakeCommand = wake
        commands.trySend(wake)
    }

    fun press(button: HidButton, holdMs: Long = 0) = enqueue {
        log.log { if (holdMs > 0) "hold $button for $holdMs ms" else "press $button" }
        pressButton(button, holdMs)
    }

    /** Presses [button] and keeps it down until [buttonUp], as a finger held on the Siri Remote does. */
    fun buttonDown(button: HidButton) = enqueue {
        log.log { "hold $button down" }
        hid(button, down = true)
    }

    fun buttonUp(button: HidButton) = enqueue {
        log.log { "release $button" }
        hid(button, down = false)
    }

    fun media(command: MediaCommand) = enqueue {
        log.log { "media $command" }
        media(command)
    }

    fun skip(seconds: Double) = enqueue {
        log.log { "skip $seconds s" }
        skip(seconds)
    }

    /** Presses [button] [times] times in a row. */
    fun pressRepeatedly(button: HidButton, times: Int) = enqueue {
        log.log { "press $button x$times" }
        repeat(times) { index ->
            if (index > 0) delay(timings.repeatGapMs)
            pressButton(button)
        }
    }

    /**
     * Starts or pauses playback, and does nothing when the TV already reports the wanted state: the only
     * command every tvOS app obeys is the play/pause button, which would do the opposite then.
     */
    fun setPlaying(playing: Boolean) = enqueue {
        ensureConnected()
        val wanted = if (playing) PlayState.PLAYING else PlayState.PAUSED
        val current = withTimeoutOrNull(timings.playStateMs) { _state.first { it.media.flags != 0L } }?.media?.playState
        if (current == wanted) {
            log.log { "already $wanted, nothing to press" }
        } else {
            log.log { "want $wanted, TV reports $current" }
            pressButton(HidButton.PLAY_PAUSE)
        }
    }

    fun launchApp(bundleId: String) = enqueue {
        log.log { "launch $bundleId" }
        launchApp(bundleId)
    }

    /** Whether the TV can show something right now; connects to find out. */
    suspend fun readiness(): Readiness = ask(Readiness.UNREACHABLE) { answer ->
        ensureConnected()
        // Asked anew, since a connection can look open long after the TV has gone; some tvOS versions never reply, and then the last report counts.
        val status = withTimeoutOrNull(timings.statusMs) { fetchAttentionState() } ?: _state.value.systemStatus
        answer(if (status == SystemStatus.ASLEEP) Readiness.ASLEEP else Readiness.AWAKE)
    }

    /** Turns the TV on and waits until it can take a command; false when it does not answer. */
    suspend fun wakeAndSettle(): Boolean {
        wakeAndConnect()
        // Queued behind the wake-up, so it runs once that has succeeded or given up.
        val awake = ask(false) { answer -> answer(state.value == ConnectionState.Ready) }
        if (awake) delay(timings.settleMs)
        return awake
    }

    /** Starts over with a new session: one opened while the TV was waking can refuse to open anything. */
    fun reconnect() = enqueue {
        log.log { "reconnecting" }
        disconnect()
        ensureConnected()
    }

    suspend fun openApp(bundleId: String): LinkResult = ask(LinkResult.UNREACHABLE) { answer ->
        log.log { "launch $bundleId" }
        try {
            launchApp(bundleId)
            answer(LinkResult.OPENED)
        } catch (e: CompanionException.Remote) {
            log.log { "the TV refused it: ${e.remoteMessage}" }
            answer(LinkResult.REFUSED)
        }
    }

    /**
     * Opens the first of [forms], spellings of one link, that the TV accepts. For an app's own kind of link tvOS
     * asks "Open in …?" with Open already chosen; with [answerPrompt] an OK follows. The TV never says whether it asked.
     */
    suspend fun openLink(forms: List<String>, answerPrompt: Boolean = false): LinkResult = ask(LinkResult.UNREACHABLE) { answer ->
        for (form in forms) {
            val scheme = form.substringBefore("://")
            // The service only: the rest says what somebody watches, and the log can be shared.
            log.log { "open a $scheme link" }
            try {
                openUrl(form)
            } catch (e: CompanionException.Remote) {
                log.log { "the TV refused it: ${e.remoteMessage}" }
                continue
            }
            answer(LinkResult.OPENED)
            if (answerPrompt && !scheme.startsWith("http", ignoreCase = true)) {
                delay(timings.promptMs)
                // With a text field in focus there is no question, and OK would type the letter under the cursor.
                if (textInputState() == null) {
                    log.log { "answering the TV's question" }
                    pressButton(HidButton.SELECT)
                }
            }
            return@ask
        }
        answer(LinkResult.REFUSED)
    }

    /** Runs [command] in the queue and returns its answer, or [unanswered] when the TV could not be reached for one. */
    private suspend fun <T> ask(unanswered: T, command: suspend CompanionClient.(answer: (T) -> Unit) -> Unit): T {
        val result = CompletableDeferred<T>()
        enqueue { command { result.complete(it) } }
        // Runs once the command above, with its own recovery, is over; by then only a failed connection leaves the result open.
        commands.trySend { result.complete(unanswered) }
        return result.await()
    }

    /** Asks the TV which apps it can launch. */
    suspend fun fetchApps(): List<TvApp> = AppLibrary.appsFromReply(requireClient().fetchApps()).also { apps -> log.log { "TV lists ${apps.size} apps" } }

    /** Types [text] into the focused field, or opens the TV's Search app and types it there. */
    fun search(text: String) = enqueue {
        if (trySendText(text)) return@enqueue
        log.log { "no text field focused, opening Search" }
        launchApp(SEARCH_APP)
        val typed = withTimeoutOrNull(timings.searchFieldMs) {
            do delay(timings.searchPollMs) while (!trySendText(text))
            true
        }
        if (typed == null) throw CompanionException.Protocol("Search did not offer a text field")
    }

    /**
     * Opens an app's own search with [open], then types [text] there; null when no text field turned up. Every step
     * is queued by itself, so the remote keeps working in between: the app may first ask who is watching.
     */
    suspend fun searchIn(text: String, answerPrompt: Boolean, open: suspend () -> LinkResult): LinkResult? {
        _state.update { it.copy(searching = true) }
        try {
            val opened = open()
            if (opened != LinkResult.OPENED) return opened
            delay(timings.appSearchOpenMs)
            var toAnswer = answerPrompt
            val answerAt = System.nanoTime() + (timings.promptMs - timings.appSearchOpenMs).coerceAtLeast(0) * 1_000_000
            return withTimeoutOrNull(timings.appSearchMs) {
                while (!ask(false) { answer -> answer(trySendText(text)) }) {
                    if (toAnswer && System.nanoTime() >= answerAt) {
                        toAnswer = false
                        log.log { "answering the TV's question" }
                        press(HidButton.SELECT)
                    }
                    delay(timings.searchPollMs)
                }
                LinkResult.OPENED
            }.also { if (it == null) log.log { "the app's search did not offer a text field" } }
        } finally {
            scope.launch {
                delay(timings.keyboardQuietMs)
                _state.update { it.copy(searching = false) }
            }
        }
    }

    private suspend fun CompanionClient.trySendText(text: String): Boolean = try {
        sendText(text, replace = true)
        true
    } catch (_: CompanionException.Protocol) {
        false
    }

    /**
     * The power button for places that press it without an open connection, such as the widget. There
     * "not connected" says nothing about the TV, so this connects first: a TV that answers is toggled, one that does not is woken.
     */
    fun togglePowerFromOutside() {
        if (_state.value.wakingTv) return
        enqueue {
            val reachable = try {
                ensureConnected()
                true
            } catch (e: CompanionException) {
                log.log { "power from outside the app, TV not reachable: $e" }
                false
            }
            if (reachable) togglePowerOrWake() else wakeAndConnect()
        }
    }

    fun sleepTv() = enqueue {
        log.log { "sleep" }
        pressButton(HidButton.SLEEP)
        _state.update { it.copy(systemStatus = SystemStatus.ASLEEP) }
    }

    /** Keeps the connection open while the app is not on screen, until [release]. */
    fun hold() {
        held = true
        backgroundDisconnect?.cancel()
        backgroundDisconnect = null
    }

    fun release() {
        if (!held) return
        held = false
        val playing = _state.value.media.playState != PlayState.INACTIVE
        if (visible || (mediaKeepAlive && playing)) return
        scope.launch {
            // Taken again while this waited for the lock.
            clientMutex.withLock { if (!held && !visible) client?.disconnect() }
        }
    }

    fun togglePower() {
        val current = _state.value
        if (current.wakingTv) {
            log.log { "power tap ignored: wake-up already in progress" }
            return
        }
        when (current.connection) {
            ConnectionState.Ready -> {
                log.log { "power tap while connected, TV status ${current.systemStatus}" }
                enqueue { togglePowerOrWake() }
            }
            ConnectionState.Connecting -> {
                // The queue runs this after the connect attempt in flight, so the TV has by then answered or not.
                log.log { "power tap while connecting: deciding when the connect attempt ends" }
                // The client's own state is current here; the copy in [_state] is made by another coroutine and may lag.
                val decision: suspend CompanionClient.() -> Unit = {
                    val connection = state.value
                    when {
                        _state.value.wakingTv -> log.log { "power tap dropped: wake-up already in progress" }
                        connection == ConnectionState.Ready -> togglePowerOrWake()
                        else -> {
                            log.log { "connect attempt ended in $connection: waking the chain" }
                            wakeAndConnect()
                        }
                    }
                }
                val decide = withClient(decision)
                // Counted from the tap on, so the app can keep itself running while the tap waits; a wake-up the
                // decision starts has claimed the TV by the time the count drops.
                val queued: suspend () -> Unit = {
                    try {
                        decide()
                    } finally {
                        _state.update { it.copy(queuedPowerTaps = it.queuedPowerTaps - 1) }
                    }
                }
                _state.update { it.copy(queuedPowerTaps = it.queuedPowerTaps + 1) }
                pendingPowerDecision = queued
                commands.trySend(queued)
            }
            else -> {
                log.log { "power tap while ${current.connection}: waking the chain" }
                wakeAndConnect()
            }
        }
    }

    private suspend fun CompanionClient.togglePowerOrWake() {
        try {
            togglePowerConnected()
        } catch (e: CompanionException) {
            // The socket looked open but the TV had gone to sleep behind it: treat this as a wake request.
            log.log { "power command failed on a stale connection, waking instead: $e" }
            wakeAndConnect()
        }
    }

    private suspend fun CompanionClient.togglePowerConnected() {
        // A TV that answers our session is awake unless it told us otherwise, so an unknown state means sleep.
        val status = fetchAttentionState() ?: _state.value.systemStatus
        val button = if (status == SystemStatus.ASLEEP) HidButton.WAKE else HidButton.SLEEP
        log.log { "TV status $status, pressing $button" }
        pressButton(button)
        _state.update { it.copy(systemStatus = if (button == HidButton.WAKE) SystemStatus.AWAKE else SystemStatus.ASLEEP) }
    }

    fun touch(phase: TouchPhase, x: Int, y: Int) = touchPump.submit(TouchSample(phase, x, y))

    /** Replaces the text in the focused field on the TV. */
    fun sendText(text: String) = enqueue {
        // Only the length: the text may be a password typed into the TV.
        log.log { "send text, ${text.length} characters" }
        sendText(text, replace = true)
    }

    /** Asks the TV whether a text field is focused and updates [RemoteState.keyboard]. */
    fun refreshKeyboard() = enqueue {
        val state = textInputState()
        _state.update { it.copy(keyboard = state) }
    }

    /** Opens the session unless a connect is already queued or running: the remote screen and the foreground callback both ask on one launch. */
    fun connect() {
        if (!connectPending.compareAndSet(false, true)) return
        commands.trySend(connectCommand)
    }

    fun onAppForeground() {
        visible = true
        backgroundDisconnect?.cancel()
        backgroundDisconnect = null
        val device = _state.value.device
        // The paired TV is still being read from disk when the app starts, so a missing device says nothing about pairing yet.
        log.log { "app in foreground, ${if (device == null) "no paired TV loaded yet" else "connection ${_state.value.connection}"}" }
        if (device != null) connect()
    }

    fun onAppBackground(keepAlive: Boolean) {
        log.log { if (keepAlive) "app in background, keeping the connection for the media notification" else "app in background, disconnecting in ${timings.backgroundDisconnectMs / 1000} s" }
        visible = false
        mediaKeepAlive = keepAlive
        if (keepAlive || held) return
        backgroundDisconnect?.cancel()
        backgroundDisconnect = scope.launch {
            delay(timings.backgroundDisconnectMs)
            log.log { "background disconnect" }
            clientMutex.withLock { client?.disconnect() }
        }
    }

    suspend fun forget() {
        dropClient()
        deviceRepository.forget()
    }

    /** Opens a connection to [device] and asks it to show its PIN; [finishPairing] and [cancelPairing] take the returned attempt. */
    suspend fun startPairing(device: DiscoveredDevice): PairingAttempt {
        cancelCurrentPairing()
        val identity = ControllerIdentity(
            pairingId = UUID.randomUUID().toString(),
            signingKey = Ed25519KeyPair.generate(SecureRandomSource),
            displayName = clientName,
        )
        val connection = CompanionConnection(connector, device.host, device.port, log)
        log.log { "pairing started with ${device.serviceName} at ${device.host}:${device.port} (${device.model})" }
        try {
            connection.open()
            val session = PairingSession(connection, identity, SecureRandomSource)
            session.start()
            return PairingAttempt(device, identity, connection, session).also { pairing = it }
        } catch (e: Throwable) {
            // Also on cancellation: nothing else holds this connection yet.
            withContext(NonCancellable) { connection.close() }
            throw e
        }
    }

    /**
     * Completes [attempt] with the PIN. The attempt is spent either way: the TV drops its pair-setup after
     * a wrong PIN, so a retry needs a fresh [startPairing].
     */
    suspend fun finishPairing(attempt: PairingAttempt, pin: String): PairedDevice {
        val credentials: Credentials = try {
            attempt.session.finish(pin)
        } finally {
            withContext(NonCancellable) { release(attempt) }
        }
        val device = PairedDevice(attempt.device.serviceName, attempt.device.host, attempt.device.port, credentials)
        log.log { "paired with ${device.name}" }
        dropClient()
        deviceRepository.save(device)
        _state.update { it.copy(device = device) }
        connect()
        return device
    }

    /** Closes [attempt]; a newer attempt that has already replaced it is left alone. */
    suspend fun cancelPairing(attempt: PairingAttempt) = release(attempt)

    private suspend fun cancelCurrentPairing() {
        pairing?.let { release(it) }
    }

    private suspend fun release(attempt: PairingAttempt) {
        attempt.connection.close()
        if (pairing === attempt) pairing = null
    }

    private fun enqueue(command: suspend CompanionClient.() -> Unit) {
        commands.trySend(withClient(command))
    }

    /** [command] as a queue item that looks the TV's client up when its turn comes. */
    private fun withClient(command: suspend CompanionClient.() -> Unit): suspend () -> Unit = { requireClient().command() }

    private suspend fun requireClient(): CompanionClient = currentClient() ?: throw CompanionException.ConnectionClosed(null)

    private suspend fun currentClient(): CompanionClient? = clientMutex.withLock {
        val device = _state.value.device ?: deviceRepository.device.first() ?: return null
        client?.takeIf { device.sameAs(clientDevice) }?.let { return it }
        client?.let { stale -> scope.launch { stale.disconnect() } }
        eventJob?.cancel()
        val created = CompanionClient(
            connector = connector,
            host = device.host,
            port = device.port,
            credentials = device.credentials,
            clientInfo = ClientInfo(name = clientName, model = clientModel, publicId = identityRepository.publicId()),
            log = log,
        )
        client = created
        clientDevice = device
        log.log { "client for ${device.name} at ${device.host}:${device.port}" }
        eventJob = scope.launch {
            launch {
                created.state.collect { connection ->
                    if (connection != _state.value.connection) log.log { "connection: $connection" }
                    _state.update { it.copy(connection = connection) }
                }
            }
            created.events.collect { event ->
                when (event) {
                    is CompanionEvent.SystemStatusChanged -> {
                        if (event.status != _state.value.systemStatus) log.log { "TV status: ${event.status}" }
                        _state.update { it.copy(systemStatus = event.status) }
                    }
                    is CompanionEvent.MediaCapabilitiesChanged -> {
                        val media = event.capabilities
                        if (media != _state.value.media) log.log { "media flags 0x${media.flags.toString(16)}: ${media.playState}" }
                        _state.update { it.copy(media = media) }
                    }
                    is CompanionEvent.TextInputStarted -> _state.update { it.copy(keyboard = event.state ?: TextInputState(null, null, null)) }
                    CompanionEvent.TextInputStopped -> _state.update { it.copy(keyboard = null) }
                    else -> Unit
                }
            }
        }
        created
    }

    private suspend fun dropClient() {
        clientMutex.withLock {
            val stale = client ?: return
            client = null
            clientDevice = null
            eventJob?.cancel()
            eventJob = null
            log.log { "dropping the connection" }
            stale.disconnect()
            _state.update { it.copy(connection = ConnectionState.Disconnected, systemStatus = SystemStatus.UNKNOWN, media = MediaCapabilities(0), keyboard = null) }
        }
    }

    private companion object {
        const val SEARCH_APP = "com.apple.TVSearch"
    }
}
