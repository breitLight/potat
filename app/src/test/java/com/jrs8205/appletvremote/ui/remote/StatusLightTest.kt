package com.jrs8205.appletvremote.ui.remote

import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.SystemStatus
import com.jrs8205.appletvremote.remote.RemoteState
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusLightTest {

    private fun light(connection: ConnectionState, status: SystemStatus = SystemStatus.UNKNOWN, waking: Boolean = false) =
        StatusLight.of(RemoteState(connection = connection, systemStatus = status, wakingTv = waking))

    @Test
    fun onlyASleepingTvDimsTheLight() {
        assertEquals(StatusLight.ASLEEP, light(ConnectionState.Ready, SystemStatus.ASLEEP))
        (SystemStatus.entries - SystemStatus.ASLEEP).forEach { assertEquals(it.name, StatusLight.ON, light(ConnectionState.Ready, it)) }
    }

    @Test
    fun onlyAFailureIsRed() {
        assertEquals(StatusLight.OFF, light(ConnectionState.Disconnected))
        assertEquals(StatusLight.OFF, light(ConnectionState.Connecting))
        assertEquals(StatusLight.ERROR, light(ConnectionState.Failed(IOException())))
        assertEquals(StatusLight.OFF, light(ConnectionState.Failed(IOException()), waking = true))
    }
}
