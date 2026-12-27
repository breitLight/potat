package com.jrs8205.appletvremote.protocol.airplay

import com.dd.plist.BinaryPropertyListParser
import com.dd.plist.BinaryPropertyListWriter
import com.dd.plist.NSArray
import com.dd.plist.NSData
import com.dd.plist.NSDictionary
import com.dd.plist.NSNumber
import com.jrs8205.appletvremote.protocol.companion.SocketConnector
import com.jrs8205.appletvremote.protocol.crypto.RandomSource
import com.jrs8205.appletvremote.protocol.crypto.SecureRandomSource
import com.jrs8205.appletvremote.protocol.log.ProtocolLog
import com.jrs8205.appletvremote.protocol.pairing.Credentials
import com.jrs8205.appletvremote.protocol.pairing.SessionKeys
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

class Artwork(val id: String, val image: ByteArray)

/**
 * Listens to what an Apple TV plays. tvOS carries its media remote messages inside an AirPlay session that
 * streams nothing: a control connection, an event channel that only has to exist, and a data channel with the messages.
 * One instance is one connection; [run] lasts as long as it does.
 */
class NowPlayingSession(
    private val connector: SocketConnector,
    private val host: String,
    private val port: Int,
    private val credentials: Credentials,
    private val clientName: String,
    private val log: ProtocolLog = ProtocolLog.None,
    private val random: RandomSource = SecureRandomSource,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val feedbackMs: Long = 2_000,
    private val replyMs: Long = 5_000,
    /** The pauses between the requests for a picture: short at first, as most covers follow within seconds, and half a minute in all. */
    private val artworkRetriesMs: List<Long> = ARTWORK_RETRIES_MS,
) {
    private val _playing = MutableStateFlow<NowPlaying?>(null)
    private val _artwork = MutableStateFlow<Artwork?>(null)
    private val tracker = PlayerTracker()
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<ProtoMessage>>()
    private val sequence = 0x1_0000_0000L + (random.nextBytes(4).fold(0L) { all, byte -> (all shl 8) or (byte.toLong() and 0xFF) })
    @Volatile private var data: HapChannel? = null

    val playing: StateFlow<NowPlaying?> = _playing
    val artwork: StateFlow<Artwork?> = _artwork

    /** Connects and follows the TV until the connection ends, which it reports by throwing. */
    suspend fun run(onConnected: () -> Unit) = withContext(io) {
        coroutineScope {
            val open = CopyOnWriteArrayList<AutoCloseable>()
            // Blocking reads do not notice a cancelled coroutine; closing their sockets ends them.
            launch {
                try {
                    awaitCancellation()
                } finally {
                    open.forEach { runCatching { it.close() } }
                }
            }
            val control = AirPlayControl(connector, host, port).also(open::add)
            val verify = control.verify(credentials, random)
            val sessionId = random.nextBytes(4).fold(0L) { all, byte -> (all shl 8) or (byte.toLong() and 0xFF) }
            val remoteId = random.nextBytes(8).joinToString("") { "%02X".format(it) }

            val eventPort = portFrom(control.rtsp("SETUP", sessionId, remoteId, sessionSetup()) as? NSDictionary, "eventPort")
            // The TV is the one that talks here, so its reading key is our writing key.
            val events = channel(eventPort, verify.channelKeys("Events-Salt", "Events-Read-Encryption-Key", "Events-Write-Encryption-Key")).also(open::add)
            launch {
                try {
                    answerEvents(events)
                } catch (e: IOException) {
                    // Only the data channel matters; if the TV means to end the session, that one closes too.
                    log.log { "now playing: event channel ended: $e" }
                }
            }
            control.rtsp("RECORD", sessionId, remoteId)

            val seed = random.nextBytes(7).fold(0L) { all, byte -> (all shl 8) or (byte.toLong() and 0xFF) }
            val streams = (control.rtsp("SETUP", sessionId, remoteId, streamSetup(seed)) as? NSDictionary)?.objectForKey("streams") as? NSArray
            val dataPort = portFrom(streams?.array?.firstOrNull() as? NSDictionary, "dataPort")
            val messages = channel(dataPort, verify.channelKeys("DataStream-Salt$seed", "DataStream-Output-Encryption-Key", "DataStream-Input-Encryption-Key")).also(open::add)
            data = messages
            launch { read(messages) }
            launch {
                while (true) {
                    delay(feedbackMs)
                    control.rtsp("POST", sessionId, remoteId, uri = "/feedback")
                }
            }

            ask { Mrp.deviceInfo(it, clientName, credentials.controller.pairingId) } ?: throw IOException("the TV did not introduce itself")
            send(Mrp.connected())
            ask(Mrp::subscribe)
            ask(Mrp::keyboardSession)
            log.log { "now playing: connected to $host" }
            onConnected()
            launch { _playing.map { it?.artworkNote ?: "nothing plays" }.distinctUntilChanged().collect { log.log { "cover: $it" } } }
            // Asked for even when the app does not say it has one, and once more when it then does.
            _playing.map { it?.artworkId to (it?.artworkAnnounced == true) }.distinctUntilChanged().collectLatest { (id, _) -> loadArtwork(id) }
        }
    }

    /** Moves playback to [seconds]; ignored without a connection. */
    suspend fun seek(seconds: Double) = withContext(io) { ask { Mrp.seek(it, seconds) } }

    private fun channel(port: Int, keys: SessionKeys): HapChannel = HapChannel(connector.connect(host, port, CONNECT_MS)).apply { encrypt(keys) }

    private fun portFrom(reply: NSDictionary?, key: String): Int =
        (reply?.objectForKey(key) as? NSNumber)?.intValue()?.takeIf { it in 1..65535 } ?: throw IOException("the TV offered no $key")

    private fun sessionSetup() = NSDictionary().apply {
        val address = random.nextBytes(6).also { it[0] = 0x02 }.joinToString(":") { "%02X".format(it) }
        put("isRemoteControlOnly", true)
        put("osName", "iPhone OS")
        put("sourceVersion", "550.10")
        put("timingProtocol", "None")
        put("model", "iPhone10,6")
        put("deviceID", address)
        put("osVersion", "14.7.1")
        put("osBuildVersion", Mrp.OS_BUILD)
        put("macAddress", address)
        put("sessionUUID", uuid())
        put("name", clientName)
    }

    private fun streamSetup(seed: Long) = NSDictionary().apply {
        val stream = NSDictionary().apply {
            put("controlType", 2)
            put("channelID", uuid())
            put("seed", seed)
            put("clientUUID", uuid())
            put("type", 130)
            put("wantsDedicatedSocket", true)
            put("clientTypeUUID", "1910A70F-DBC0-4242-AF95-115DB30604E1")
        }
        put("streams", NSArray(stream))
    }

    private fun uuid() = UUID.randomUUID().toString().uppercase()

    /** Nothing sent here is of interest, but the TV ends the session when it gets no answer. */
    private fun answerEvents(events: HapChannel) {
        while (true) {
            val request = HttpMessage.read(events.input) ?: throw EOFException("the TV closed the event channel")
            val protocol = request.firstLine.substringAfterLast(' ', "RTSP/1.0")
            val sequence = request.headers["cseq"]?.let { "CSeq: $it\r\n" }.orEmpty()
            events.write("$protocol 200 OK\r\nContent-Length: 0\r\nAudio-Latency: 0\r\n$sequence\r\n".toByteArray())
        }
    }

    private fun read(channel: HapChannel) {
        while (true) {
            val header = ByteBuffer.wrap(channel.input.exactly(HEADER))
            val size = header.int
            if (size !in HEADER..MAX_FRAME) throw IOException("unreasonable frame length $size")
            val kind = ByteArray(12).also(header::get)
            header.int
            val number = header.long
            val payload = channel.input.exactly(size - HEADER)
            if (payload.isNotEmpty()) {
                // One message this version cannot read must not take the whole view down.
                runCatching { messagesIn(payload).forEach(::receive) }.onFailure { log.log { "now playing: skipped a message: $it" } }
            }
            if (String(kind, 0, 4, Charsets.US_ASCII) == "sync") channel.write(frame("rply", ByteArray(4), number, ByteArray(0)))
        }
    }

    private fun messagesIn(payload: ByteArray): List<ProtoMessage> {
        val root = BinaryPropertyListParser.parse(payload) as? NSDictionary ?: return emptyList()
        val bytes = ((root.objectForKey("params") as? NSDictionary)?.objectForKey("data") as? NSData)?.bytes() ?: return emptyList()
        // A message always starts with its type, tag 0x08; as a length that would be too short, so this one has no length.
        if (bytes.isNotEmpty() && bytes[0] == 0x08.toByte()) return listOf(ProtoMessage.parse(bytes))
        val found = ArrayList<ProtoMessage>()
        var at = 0
        while (at < bytes.size) {
            val (length, start) = ProtoMessage.varint(bytes, at)
            if (length < 0 || length > bytes.size - start) throw ProtoException("message ends early")
            at = start + length.toInt()
            found += ProtoMessage.parse(bytes.copyOfRange(start, at))
        }
        return found
    }

    private fun receive(message: ProtoMessage) {
        val reply = message.string(Mrp.IDENTIFIER)?.let(waiting::remove)
        if (reply != null) {
            reply.complete(message)
            return
        }
        tracker.handle(message)
        _playing.value = tracker.nowPlaying()
    }

    private suspend fun ask(build: (String) -> ByteArray): ProtoMessage? {
        val identifier = uuid()
        val reply = CompletableDeferred<ProtoMessage>()
        waiting[identifier] = reply
        try {
            send(build(identifier))
            return withTimeoutOrNull(replyMs) { reply.await() }
        } finally {
            waiting.remove(identifier)
        }
    }

    private fun send(message: ByteArray) {
        val channel = data ?: return
        val bytes = ByteArrayOutputStream().also { ProtoWriter.varint(it, message.size.toLong()); it.write(message) }.toByteArray()
        val payload = NSDictionary().apply { put("params", NSDictionary().apply { put("data", NSData(bytes)) }) }
        channel.write(frame("sync", "comm".toByteArray(), sequence, BinaryPropertyListWriter.writeToArray(payload)))
    }

    private fun frame(kind: String, command: ByteArray, number: Long, payload: ByteArray): ByteArray =
        ByteBuffer.allocate(HEADER + payload.size)
            .putInt(HEADER + payload.size)
            .put(kind.toByteArray().copyOf(12))
            .put(command)
            .putLong(number)
            .putInt(0)
            .put(payload)
            .array()

    private suspend fun loadArtwork(id: String?) {
        // The old picture stays until the new one is there, unless there is nothing to show.
        if (id == null) {
            _artwork.value = null
            return
        }
        // Right after a change the TV often has no picture yet.
        for (attempt in 0..artworkRetriesMs.size) {
            if (attempt > 0) delay(artworkRetriesMs[attempt - 1])
            val reply = ask { Mrp.artworkRequest(it, tracker.location, ARTWORK_HEIGHT) }
            val items = reply?.message(9)?.message(3)?.messages(2)
            val image = items?.firstNotNullOfOrNull { item -> item.bytes(3)?.takeIf { it.isNotEmpty() } }
            log.log {
                val answer = when {
                    image != null -> "${image.size} bytes"
                    reply == null -> "no answer"
                    else -> "no picture in ${items?.size ?: 0} items"
                }
                "cover: ${coverTag(id)} from the TV, try ${attempt + 1}: $answer"
            }
            if (image != null) {
                _artwork.value = Artwork(id, image)
                return
            }
        }
        log.log { "now playing: the TV sent no artwork" }
        if (_artwork.value?.id != id) _artwork.value = null
    }

    companion object {
        val ARTWORK_RETRIES_MS = listOf(1_500L, 1_500L, 3_000L, 5_000L, 8_000L, 12_000L)

        private const val HEADER = 32
        private const val MAX_FRAME = 32 * 1024 * 1024
        private const val CONNECT_MS = 5_000
        private const val ARTWORK_HEIGHT = 600
    }
}
