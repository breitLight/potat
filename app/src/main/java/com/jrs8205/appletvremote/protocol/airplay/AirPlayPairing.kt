package com.jrs8205.appletvremote.protocol.airplay

import com.jrs8205.appletvremote.protocol.companion.SocketConnector
import com.jrs8205.appletvremote.protocol.crypto.RandomSource
import com.jrs8205.appletvremote.protocol.crypto.SecureRandomSource
import com.jrs8205.appletvremote.protocol.pairing.ControllerIdentity
import com.jrs8205.appletvremote.protocol.pairing.Credentials
import com.jrs8205.appletvremote.protocol.pairing.PairSetup
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val AIRPLAY_PORT = 7000

/** AirPlay keeps its own list of paired devices, so it asks for a PIN of its own. One attempt per instance. */
class AirPlayPairing(
    private val connector: SocketConnector,
    private val host: String,
    private val port: Int,
    identity: ControllerIdentity,
    private val random: RandomSource = SecureRandomSource,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AutoCloseable {

    private val setup = PairSetup(identity, random)
    @Volatile private var control: AirPlayControl? = null
    private var m2 = ByteArray(0)

    /** Makes the TV show its PIN. */
    suspend fun start() = withContext(io) {
        val current = AirPlayControl(connector, host, port).also { control = it }
        current.pairing("/pair-pin-start", null)
        m2 = current.pairing("/pair-setup", AirPlayControl.payload(setup.m1()))
    }

    suspend fun finish(pin: String): Credentials = withContext(io) {
        val current = checkNotNull(control) { "start must run before finish" }
        val m4 = current.pairing("/pair-setup", AirPlayControl.payload(setup.m3(mapOf("_pd" to m2), pin)))
        val m6 = current.pairing("/pair-setup", AirPlayControl.payload(setup.m5(mapOf("_pd" to m4))))
        setup.finish(mapOf("_pd" to m6))
    }

    override fun close() {
        runCatching { control?.close() }
    }

    companion object {
        /** Whether the TV accepts [credentials] for AirPlay as they are, without another PIN. */
        suspend fun accepts(connector: SocketConnector, host: String, port: Int, credentials: Credentials, io: CoroutineDispatcher = Dispatchers.IO): Boolean =
            withContext(io) {
                try {
                    AirPlayControl(connector, host, port).use { it.verify(credentials, SecureRandomSource) }
                    true
                } catch (_: Exception) {
                    false
                }
            }
    }
}
