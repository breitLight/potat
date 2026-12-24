package com.jrs8205.appletvremote.protocol.airplay

import com.dd.plist.BinaryPropertyListParser
import com.dd.plist.BinaryPropertyListWriter
import com.dd.plist.NSArray
import com.dd.plist.NSData
import com.dd.plist.NSDictionary
import com.dd.plist.NSNumber
import com.jrs8205.appletvremote.protocol.pairing.FakeAccessory
import com.jrs8205.appletvremote.protocol.pairing.SessionKeys
import com.jrs8205.appletvremote.protocol.tlv8.Tlv8
import com.jrs8205.appletvremote.protocol.tlv8.TlvType
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** The AirPlay side of an Apple TV on localhost: pairing, the session's channels and the media remote messages. */
class FakeAirPlayTv(val pin: String = "3939") : AutoCloseable {

    @Volatile var accessory = FakeAccessory(pin)
    @Volatile var artwork: ByteArray? = null
    @Volatile var state: ByteArray? = null
    @Volatile var sessions = 0
        private set
    @Volatile var pinsShown = 0
        private set
    val seeks = CopyOnWriteArrayList<Double>()

    private val loopback = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private val server = ServerSocket(0, 8, loopback)
    private val open = CopyOnWriteArrayList<AutoCloseable>()
    @Volatile private var messages: HapChannel? = null
    val port: Int get() = server.localPort

    init {
        background {
            while (true) {
                val channel = HapChannel(server.accept()).also(open::add)
                background { serve(channel) }
            }
        }
    }

    /** Ends the current session as if the TV had gone. */
    fun drop() = open.forEach { runCatching { it.close() } }

    override fun close() {
        server.close()
        drop()
    }

    /** Reports an episode. */
    fun play(title: String, elapsed: Double, artworkId: String? = title, playing: Boolean = true, artworkUrl: String? = null, appName: String = "Netflix") {
        val path: ProtoWriter.() -> Unit = {
            message(2) { string(2, "com.netflix.Netflix"); string(7, appName) }
            message(3) { string(1, "player") }
        }
        send(Mrp.message(Mrp.SET_NOW_PLAYING_CLIENT) { message(50) { message(1) { string(2, "com.netflix.Netflix") } } })
        send(Mrp.message(Mrp.SET_NOW_PLAYING_PLAYER) { message(51) { message(1, path) } })
        val update = Mrp.message(Mrp.SET_STATE) {
            message(9) {
                message(2) { message(1) { int(1, Mrp.COMMAND_SEEK); bool(2, true) } }
                message(3) {
                    int(1, 0)
                    message(2) {
                        string(1, title)
                        message(2) {
                            string(1, title)
                            string(63, "Harbor Lights")
                            int(10, 2)
                            int(11, 3)
                            double(14, 3000.0)
                            double(35, elapsed)
                            if (artworkId != null) {
                                bool(19, true)
                                string(80, artworkId)
                            }
                            if (artworkUrl != null) string(70, artworkUrl)
                        }
                    }
                }
                int(6, if (playing) 1 else 2)
                message(9, path)
            }
        }
        state = update
        send(update)
    }

    private fun background(block: () -> Unit) {
        thread(isDaemon = true) {
            try {
                block()
            } catch (_: IOException) {
            }
        }
    }

    private fun serve(control: HapChannel) {
        while (true) {
            val request = HttpMessage.read(control.input) ?: return
            val (method, path) = request.firstLine.split(' ')
            var keys: SessionKeys? = null
            val body: ByteArray = when {
                path == "/pair-pin-start" -> ByteArray(0).also { pinsShown++ }
                path == "/pair-setup" -> payload(
                    when (step(request.body)) {
                        1 -> accessory.handleSetupM1(mapOf("_pd" to request.body, "_pwTy" to 1L))
                        3 -> accessory.handleSetupM3(mapOf("_pd" to request.body))
                        else -> accessory.handleSetupM5(mapOf("_pd" to request.body))
                    },
                )
                path == "/pair-verify" -> if (step(request.body) == 1) {
                    payload(accessory.handleVerifyM1(mapOf("_pd" to request.body, "_auTy" to 4L)))
                } else {
                    payload(accessory.handleVerifyM3(mapOf("_pd" to request.body))).also {
                        if (accessory.verifySignatureValid == true) keys = accessory.channelKeys("Control-Salt", "Control-Read-Encryption-Key", "Control-Write-Encryption-Key")
                    }
                }
                method == "SETUP" -> BinaryPropertyListWriter.writeToArray(setUp(BinaryPropertyListParser.parse(request.body) as NSDictionary))
                else -> ByteArray(0)
            }
            val type = if (method == "SETUP") "application/x-apple-binary-plist" else "application/octet-stream"
            control.write("RTSP/1.0 200 OK\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray() + body)
            keys?.let(control::encrypt)
        }
    }

    private fun setUp(request: NSDictionary): NSDictionary {
        val stream = (request.objectForKey("streams") as? NSArray)?.array?.first() as? NSDictionary
        if (stream == null) {
            check((request.objectForKey("isRemoteControlOnly") as NSNumber).boolValue())
            val port = offer(accessory.channelKeys("Events-Salt", "Events-Write-Encryption-Key", "Events-Read-Encryption-Key")) { events ->
                events.write("POST /command RTSP/1.0\r\nCSeq: 1\r\nContent-Length: 0\r\n\r\n".toByteArray())
                while (true) HttpMessage.read(events.input) ?: break
            }
            return NSDictionary().apply { put("eventPort", port) }
        }
        val salt = "DataStream-Salt" + (stream.objectForKey("seed") as NSNumber).longValue()
        val port = offer(accessory.channelKeys(salt, "DataStream-Input-Encryption-Key", "DataStream-Output-Encryption-Key"), ::exchange)
        return NSDictionary().apply { put("streams", NSArray(NSDictionary().apply { put("dataPort", port) })) }
    }

    private fun offer(keys: SessionKeys, serve: (HapChannel) -> Unit): Int {
        val listener = ServerSocket(0, 1, loopback)
        background { listener.use { val channel = HapChannel(it.accept()).also(open::add); channel.encrypt(keys); serve(channel) } }
        return listener.localPort
    }

    private fun exchange(channel: HapChannel) {
        messages = channel
        sessions++
        while (true) {
            val header = ByteBuffer.wrap(channel.input.exactly(32))
            val payload = channel.input.exactly(header.int - 32)
            if (payload.isEmpty()) continue
            val data = ((BinaryPropertyListParser.parse(payload) as NSDictionary).objectForKey("params") as NSDictionary).objectForKey("data") as NSData
            val (_, start) = ProtoMessage.varint(data.bytes(), 0)
            answer(ProtoMessage.parse(data.bytes().copyOfRange(start, data.bytes().size)))
        }
    }

    private fun answer(message: ProtoMessage) {
        val id = message.string(Mrp.IDENTIFIER) ?: return
        when (message.int(Mrp.TYPE)) {
            Mrp.PLAYBACK_QUEUE_REQUEST -> send(Mrp.message(Mrp.SET_STATE, id) { message(9) { message(3) { message(2) { artwork?.let { bytes(3, it) } } } } })
            Mrp.SEND_COMMAND -> {
                message.message(6)?.message(2)?.double(9)?.let { seeks += it }
                send(Mrp.message(2, id))
            }
            Mrp.CLIENT_UPDATES_CONFIG -> {
                send(Mrp.message(0, id))
                if (state != null) play("The Ferry", 1200.0)
            }
            else -> send(Mrp.message(0, id))
        }
    }

    private fun send(message: ByteArray) {
        val channel = messages ?: return
        val data = ByteArrayOutputStream().also { ProtoWriter.varint(it, message.size.toLong()); it.write(message) }.toByteArray()
        val payload = BinaryPropertyListWriter.writeToArray(NSDictionary().apply { put("params", NSDictionary().apply { put("data", NSData(data)) }) })
        val frame = ByteBuffer.allocate(32 + payload.size).putInt(32 + payload.size).put("sync".toByteArray().copyOf(12)).put("comm".toByteArray()).putLong(9).putInt(0).put(payload)
        runCatching { channel.write(frame.array()) }
    }

    private fun step(body: ByteArray) = Tlv8.decode(body).getValue(TlvType.STATE)[0].toInt()
    private fun payload(reply: Map<String, Any?>) = reply["_pd"] as ByteArray
}
