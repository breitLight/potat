package com.jrs8205.appletvremote.protocol.airplay

import com.jrs8205.appletvremote.protocol.crypto.AuthenticationFailedException
import com.jrs8205.appletvremote.protocol.crypto.ChaChaBox
import com.jrs8205.appletvremote.protocol.pairing.SessionKeys
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Socket

/**
 * A socket that speaks HomeKit's session encryption once [encrypt] has been called: blocks of at most
 * 1024 bytes, each led by its length and sealed under a counter. Plain before that.
 */
class HapChannel(private val socket: Socket) : AutoCloseable {

    private val source = DataInputStream(socket.getInputStream().buffered())
    private val sink: OutputStream = socket.getOutputStream()
    private val writeLock = Any()
    private var sealer: ChaChaBox? = null
    private var opener: ChaChaBox? = null
    private var sealed = 0L
    private var opened = 0L
    private var block = ByteArray(0)
    private var blockAt = 0

    val input: InputStream = object : InputStream() {
        override fun read(): Int = if (fill()) block[blockAt++].toInt() and 0xFF else -1

        override fun read(target: ByteArray, offset: Int, length: Int): Int {
            if (length == 0) return 0
            if (!fill()) return -1
            val count = minOf(length, block.size - blockAt)
            block.copyInto(target, offset, blockAt, blockAt + count)
            blockAt += count
            return count
        }
    }

    fun encrypt(keys: SessionKeys) {
        sealer = ChaChaBox(keys.encryptKey)
        opener = ChaChaBox(keys.decryptKey)
    }

    fun write(data: ByteArray) = synchronized(writeLock) {
        val box = sealer
        if (box == null) {
            sink.write(data)
        } else {
            val out = ByteArrayOutputStream(data.size + data.size / BLOCK * 18 + 18)
            for (start in data.indices step BLOCK) {
                val part = data.copyOfRange(start, minOf(start + BLOCK, data.size))
                val length = byteArrayOf(part.size.toByte(), (part.size shr 8).toByte())
                out.write(length)
                out.write(box.seal(nonce(sealed++), part, length))
            }
            sink.write(out.toByteArray())
        }
        sink.flush()
    }

    override fun close() = socket.close()

    /** Makes sure a byte is ready to be read; false at the end of the stream. */
    private fun fill(): Boolean {
        while (blockAt >= block.size) {
            val box = opener
            if (box == null) {
                val single = source.read()
                if (single < 0) return false
                block = byteArrayOf(single.toByte())
            } else {
                val length = ByteArray(2)
                val first = source.read()
                if (first < 0) return false
                length[0] = first.toByte()
                length[1] = source.readByte()
                val sealedBlock = ByteArray((length[0].toInt() and 0xFF) + ((length[1].toInt() and 0xFF) shl 8) + TAG)
                source.readFully(sealedBlock)
                block = try {
                    box.open(nonce(opened++), sealedBlock, length)
                } catch (e: AuthenticationFailedException) {
                    throw IOException("could not decrypt from the TV", e)
                }
            }
            blockAt = 0
        }
        return true
    }

    private companion object {
        const val BLOCK = 1024
        const val TAG = 16

        /** Unlike the companion link, the counter fills the last eight of the twelve bytes. */
        fun nonce(counter: Long): ByteArray = ByteArray(12).also { for (i in 0 until 8) it[4 + i] = (counter ushr (8 * i)).toByte() }
    }
}

/** Reads exactly [count] bytes or fails. */
internal fun InputStream.exactly(count: Int): ByteArray {
    val data = ByteArray(count)
    var at = 0
    while (at < count) {
        val read = read(data, at, count - at)
        if (read < 0) throw EOFException("the TV closed the connection")
        at += read
    }
    return data
}
