package com.jrs8205.appletvremote.protocol.airplay

import com.dd.plist.BinaryPropertyListParser
import com.dd.plist.BinaryPropertyListWriter
import com.dd.plist.NSDictionary
import com.dd.plist.NSObject
import com.jrs8205.appletvremote.protocol.companion.SocketConnector
import com.jrs8205.appletvremote.protocol.crypto.RandomSource
import com.jrs8205.appletvremote.protocol.pairing.Credentials
import com.jrs8205.appletvremote.protocol.pairing.PairVerify
import com.jrs8205.appletvremote.protocol.pairing.PairingException
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.util.Locale

/** The TV answered an AirPlay request with an error. 470 and 403 mean it does not accept this phone. */
class AirPlayHttpException(val status: Int, request: String) : IOException("$request was answered with $status")

/** The message head both directions share: a first line, headers in lower case and a body. */
internal class HttpMessage(val firstLine: String, val headers: Map<String, String>, val body: ByteArray) {
    companion object {
        private const val MAX_BODY = 16 * 1024 * 1024

        /** Null when the other side closed the connection between two messages. */
        fun read(input: InputStream): HttpMessage? {
            val firstLine = line(input) ?: return null
            val headers = HashMap<String, String>()
            while (true) {
                val line = line(input) ?: throw EOFException("the TV closed the connection")
                if (line.isEmpty()) break
                headers[line.substringBefore(':').trim().lowercase(Locale.ROOT)] = line.substringAfter(':', "").trim()
            }
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            if (length !in 0..MAX_BODY) throw IOException("unreasonable message length $length")
            return HttpMessage(firstLine, headers, input.exactly(length))
        }

        private fun line(input: InputStream): String? {
            val text = StringBuilder()
            while (true) {
                val byte = input.read()
                if (byte < 0) return if (text.isEmpty()) null else throw EOFException("the TV closed the connection")
                if (byte == '\n'.code) return text.toString().removeSuffix("\r")
                text.append(byte.toChar())
                if (text.length > 8192) throw IOException("unreasonable header line")
            }
        }
    }
}

/** AirPlay's control connection: HTTP for pairing, RTSP for the session, both over one socket. Blocking. */
internal class AirPlayControl(connector: SocketConnector, host: String, port: Int) : AutoCloseable {

    private val socket = connector.connect(host, port, TIMEOUT_MS).apply { soTimeout = TIMEOUT_MS }
    private val channel = HapChannel(socket)
    private val localAddress = socket.localAddress.hostAddress?.substringBefore('%') ?: "0.0.0.0"
    private var sequence = 0

    fun pairing(path: String, body: ByteArray?): ByteArray = exchange(
        "POST $path HTTP/1.1",
        listOf("User-Agent" to "AirPlay/320.20", "Connection" to "keep-alive", "X-Apple-HKP" to "3", "Content-Type" to "application/octet-stream"),
        body,
    ).body

    /** Proves the pairing and turns encryption on; the returned exchange derives the keys of the other channels. */
    fun verify(credentials: Credentials, random: RandomSource): PairVerify {
        val verify = PairVerify(credentials, random)
        val m2 = pairing("/pair-verify", payload(verify.m1()))
        val m4 = pairing("/pair-verify", payload(verify.m3(mapOf("_pd" to m2))))
        // Some versions answer the last step with an empty body; a refusal always carries an error.
        if (m4.isNotEmpty()) verify.finish(mapOf("_pd" to m4))
        channel.encrypt(verify.channelKeys("Control-Salt", "Control-Write-Encryption-Key", "Control-Read-Encryption-Key"))
        return verify
    }

    fun rtsp(method: String, sessionId: Long, remoteId: String, body: NSDictionary? = null, uri: String = "rtsp://$localAddress/$sessionId"): NSObject? {
        val headers = mutableListOf(
            "User-Agent" to "AirPlay/550.10",
            "CSeq" to "${sequence++}",
            "DACP-ID" to remoteId,
            "Active-Remote" to "$sessionId",
            "Client-Instance" to remoteId,
        )
        if (body != null) headers += "Content-Type" to PLIST
        val reply = exchange("$method $uri RTSP/1.0", headers, body?.let(BinaryPropertyListWriter::writeToArray))
        return if (reply.body.isEmpty() || reply.headers["content-type"] != PLIST) null else BinaryPropertyListParser.parse(reply.body)
    }

    @Synchronized
    private fun exchange(request: String, headers: List<Pair<String, String>>, body: ByteArray?): HttpMessage {
        val head = buildString {
            append(request).append("\r\n")
            headers.forEach { (name, value) -> append(name).append(": ").append(value).append("\r\n") }
            append("Content-Length: ").append(body?.size ?: 0).append("\r\n\r\n")
        }
        channel.write(head.toByteArray() + (body ?: ByteArray(0)))
        val reply = HttpMessage.read(channel.input) ?: throw EOFException("the TV closed the connection")
        val status = reply.firstLine.split(' ').getOrNull(1)?.toIntOrNull() ?: throw IOException("not an AirPlay reply")
        if (status !in 200..299) throw AirPlayHttpException(status, request.substringBeforeLast(' '))
        return reply
    }

    override fun close() = channel.close()

    companion object {
        private const val TIMEOUT_MS = 5_000
        private const val PLIST = "application/x-apple-binary-plist"

        fun payload(message: Map<String, Any?>): ByteArray = message["_pd"] as ByteArray
    }
}

/** Whether [this] means the TV does not know, or no longer accepts, the stored pairing. */
fun Throwable.isRejectedPairing(): Boolean =
    this is PairingException.CredentialsRejected || this is PairingException.SignatureInvalid || (this is AirPlayHttpException && status == 470)
