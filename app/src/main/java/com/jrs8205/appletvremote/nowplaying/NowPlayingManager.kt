package com.jrs8205.appletvremote.nowplaying

import com.jrs8205.appletvremote.data.AirPlayRepository
import com.jrs8205.appletvremote.protocol.airplay.AIRPLAY_PORT
import com.jrs8205.appletvremote.protocol.airplay.AirPlayPairing
import com.jrs8205.appletvremote.protocol.airplay.Artwork
import com.jrs8205.appletvremote.protocol.airplay.NowPlaying
import com.jrs8205.appletvremote.protocol.airplay.NowPlayingSession
import com.jrs8205.appletvremote.protocol.airplay.coverTag
import com.jrs8205.appletvremote.protocol.airplay.isRejectedPairing
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.SocketConnector
import com.jrs8205.appletvremote.protocol.crypto.Ed25519KeyPair
import com.jrs8205.appletvremote.protocol.crypto.SecureRandomSource
import com.jrs8205.appletvremote.protocol.pairing.ControllerIdentity
import com.jrs8205.appletvremote.protocol.pairing.Credentials
import com.jrs8205.appletvremote.protocol.pairing.PairingException
import com.jrs8205.appletvremote.remote.ConnectionLog
import com.jrs8205.appletvremote.remote.RemoteController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.net.URI
import java.util.UUID

enum class NowPlayingLink {
    /** The second pairing has not been made. */
    NOT_SET_UP,
    /** Waits for the remote to be connected. */
    IDLE,
    CONNECTING,
    CONNECTED,
    FAILED,
    /** The TV no longer accepts the second pairing. */
    REJECTED,
}

data class NowPlayingState(
    val link: NowPlayingLink = NowPlayingLink.IDLE,
    val playing: NowPlaying? = null,
    /** The picture of [playing], null until it has arrived. */
    val artwork: Artwork? = null,
)

/** The server answered, but not with a cover; [message] holds no address. When [final], asking again would not change the answer. */
class CoverRefused(message: String, val final: Boolean) : Exception(message)

sealed interface NowPlayingSetup {
    data object Idle : NowPlayingSetup
    data object Starting : NowPlayingSetup
    data class EnterPin(val lastWasWrong: Boolean) : NowPlayingSetup
    data object Checking : NowPlayingSetup
    data object Done : NowPlayingSetup
    data class Failed(val reason: Throwable) : NowPlayingSetup
}

/** Keeps a [NowPlayingSession] open whenever the remote itself is connected, and leads through its pairing. */
class NowPlayingManager(
    private val scope: CoroutineScope,
    private val controller: RemoteController,
    private val repository: AirPlayRepository,
    private val connector: SocketConnector,
    private val clientName: String,
    private val log: ConnectionLog,
    /** Whether the user lets covers be fetched from the web; null as long as nobody has asked. */
    private val coverDownloads: Flow<Boolean?> = flowOf(false),
    /** Loads what is at an address, or throws. */
    private val fetchImage: suspend (url: String) -> ByteArray? = { null },
    private val port: () -> Int = { AIRPLAY_PORT },
    private val firstRetryMs: Long = 2_000,
    private val lastRetryMs: Long = 60_000,
    private val artworkPatienceMs: Long = 4_000,
    private val artworkRetriesMs: List<Long> = NowPlayingSession.ARTWORK_RETRIES_MS,
    private val downloadRetriesMs: List<Long> = listOf(2_000, 6_000, 15_000),
) {
    private val _state = MutableStateFlow(NowPlayingState())
    private val _setup = MutableStateFlow<NowPlayingSetup>(NowPlayingSetup.Idle)
    private val _coverQuestion = MutableStateFlow<String?>(null)
    private var setupJob: Job? = null
    @Volatile private var pairing: AirPlayPairing? = null
    @Volatile private var session: NowPlayingSession? = null

    val state: StateFlow<NowPlayingState> = _state
    val setup: StateFlow<NowPlayingSetup> = _setup

    /** The web server that has the cover of what plays, while the user has not said whether to fetch covers. */
    val coverQuestion: StateFlow<String?> = _coverQuestion

    init {
        scope.launch {
            val host = controller.state.map { state -> state.device?.host?.takeIf { state.connection == ConnectionState.Ready } }.distinctUntilChanged()
            combine(host, repository.credentials) { address, credentials -> address to credentials }.collectLatest { (address, credentials) ->
                when {
                    credentials == null -> _state.value = NowPlayingState(NowPlayingLink.NOT_SET_UP)
                    address == null -> _state.value = NowPlayingState(NowPlayingLink.IDLE)
                    else -> follow(address, credentials)
                }
            }
        }
    }

    private suspend fun follow(host: String, credentials: Credentials) {
        var pause = firstRetryMs
        while (true) {
            _state.value = NowPlayingState(NowPlayingLink.CONNECTING)
            val current = NowPlayingSession(connector, host, port(), credentials, clientName, log, artworkRetriesMs = artworkRetriesMs)
            try {
                coroutineScope {
                    val mirror = launch { mirror(current) }
                    session = current
                    try {
                        current.run {
                            pause = firstRetryMs
                            _state.value = NowPlayingState(NowPlayingLink.CONNECTED, current.playing.value)
                        }
                    } finally {
                        session = null
                        mirror.cancel()
                    }
                }
            } catch (e: Exception) {
                // Closing the sockets of a cancelled session surfaces as an I/O error; that one is no failure.
                currentCoroutineContext().ensureActive()
                log.log { "now playing: connection ended: $e" }
                if (e.isRejectedPairing()) {
                    _state.value = NowPlayingState(NowPlayingLink.REJECTED)
                    return
                }
            }
            _state.value = NowPlayingState(NowPlayingLink.FAILED)
            delay(pause)
            pause = (pause * 2).coerceAtMost(lastRetryMs)
        }
    }

    private suspend fun mirror(session: NowPlayingSession) = coroutineScope {
        val downloaded = MutableStateFlow<Artwork?>(null)
        launch {
            val cover = session.playing.map { it?.artworkId to it?.artworkUrl }.distinctUntilChanged()
            combine(cover, coverDownloads.distinctUntilChanged()) { (id, url), allowed -> Triple(id, url, allowed) }.collectLatest { (id, url, allowed) ->
                if (allowed == false) downloaded.value = null
                if (id == null || url == null || allowed == false || downloaded.value?.id == id) return@collectLatest
                // The TV's own copy is preferred; some apps only name an address.
                delay(artworkPatienceMs)
                if (session.artwork.value?.id == id) return@collectLatest
                if (allowed == true) {
                    download(id, url) { session.artwork.value?.id == id }?.let { downloaded.value = it }
                } else {
                    try {
                        _coverQuestion.value = runCatching { URI(url).host }.getOrNull() ?: return@collectLatest
                        session.artwork.first { it?.id == id }
                    } finally {
                        _coverQuestion.value = null
                    }
                }
            }
        }
        combine(session.playing, session.artwork, downloaded) { playing, sent, fetched ->
            playing to listOf(sent, fetched).firstOrNull { it != null && it.id == playing?.artworkId }
        }.collect { (playing, artwork) ->
            if (_state.value.link == NowPlayingLink.CONNECTED) _state.value = NowPlayingState(NowPlayingLink.CONNECTED, playing, artwork)
        }
    }

    /** Tries again after a failure that may pass, until the TV has sent the cover itself. */
    private suspend fun download(id: String, url: String, arrived: () -> Boolean): Artwork? {
        for (attempt in 0..downloadRetriesMs.size) {
            if (attempt > 0) delay(downloadRetriesMs[attempt - 1])
            if (arrived()) return null
            try {
                val image = fetchImage(url) ?: return null
                log.log { "cover: ${coverTag(id)} from the web, try ${attempt + 1}: ${image.size} bytes" }
                return Artwork(id, image)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Messages of other failures can hold the whole address.
                log.log { "cover: ${coverTag(id)} from the web, try ${attempt + 1} failed: ${if (e is CoverRefused) e.message else e.javaClass.simpleName}" }
                if (e is CoverRefused && e.final) return null
            }
        }
        return null
    }

    fun seek(seconds: Double) {
        val current = session ?: return
        scope.launch {
            try {
                current.seek(seconds)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.log { "now playing: seek failed: $e" }
            }
        }
    }

    fun startSetup() = runSetup {
        val device = controller.state.value.device ?: return@runSetup
        _setup.value = NowPlayingSetup.Starting
        // Some TVs accept the remote's own pairing here, which saves the user a second PIN.
        if (_state.value.link != NowPlayingLink.REJECTED && AirPlayPairing.accepts(connector, device.host, port(), device.credentials)) {
            log.log { "now playing: the TV accepts the remote's pairing" }
            finish(device.credentials)
        } else {
            showPin(device.host, lastWasWrong = false)
        }
    }

    fun submitPin(pin: String) = runSetup {
        val current = pairing ?: return@runSetup
        val host = controller.state.value.device?.host ?: return@runSetup
        _setup.value = NowPlayingSetup.Checking
        try {
            finish(current.finish(pin))
        } catch (_: PairingException.WrongPin) {
            // An attempt is spent with its PIN; the TV shows a new one.
            showPin(host, lastWasWrong = true)
        }
    }

    fun endSetup() {
        setupJob?.cancel()
        pairing?.close()
        pairing = null
        _setup.value = NowPlayingSetup.Idle
    }

    fun turnOff() {
        scope.launch { repository.forget() }
    }

    private suspend fun showPin(host: String, lastWasWrong: Boolean) {
        pairing?.close()
        val identity = ControllerIdentity(UUID.randomUUID().toString().uppercase(), Ed25519KeyPair.generate(SecureRandomSource), clientName)
        val next = AirPlayPairing(connector, host, port(), identity)
        pairing = next
        next.start()
        _setup.value = NowPlayingSetup.EnterPin(lastWasWrong)
    }

    private suspend fun finish(credentials: Credentials) {
        pairing?.close()
        pairing = null
        repository.save(credentials)
        _setup.value = NowPlayingSetup.Done
    }

    private fun runSetup(step: suspend () -> Unit) {
        setupJob?.cancel()
        setupJob = scope.launch {
            try {
                step()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.log { "now playing: setup failed: $e" }
                _setup.value = NowPlayingSetup.Failed(e)
            }
        }
    }
}
