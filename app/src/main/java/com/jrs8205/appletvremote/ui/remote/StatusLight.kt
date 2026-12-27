package com.jrs8205.appletvremote.ui.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jrs8205.appletvremote.protocol.companion.ConnectionState
import com.jrs8205.appletvremote.protocol.companion.SystemStatus
import com.jrs8205.appletvremote.remote.RemoteState
import com.jrs8205.appletvremote.ui.theme.LocalRemotePalette

/**
 * What the light under the TV's name says; the words next to it say the same. Its colours do not follow the
 * look: the quiet text of some looks is a greenish grey, too close to [ASLEEP].
 */
enum class StatusLight(val onDark: Color, val onLight: Color) {
    /** Connected, and the TV is on, or does not say. */
    ON(Color(0xFF22C55E), Color(0xFF16A34A)),
    ASLEEP(Color(0xFF3F8F5C), Color(0xFF3F7F58)),
    /** Not connected, which is no fault: Potat hangs up by itself when it is not used. */
    OFF(Color(0xFF9A9A9E), Color(0xFF7A7B80)),
    ERROR(Color(0xFFFF5A52), Color(0xFFDC2626)),
    ;

    companion object {
        fun of(state: RemoteState): StatusLight = when (state.connection) {
            ConnectionState.Ready -> if (state.systemStatus == SystemStatus.ASLEEP) ASLEEP else ON
            // A TV that is waking up does not answer at first.
            is ConnectionState.Failed -> if (state.wakingTv) OFF else ERROR
            ConnectionState.Connecting, ConnectionState.Disconnected -> OFF
        }
    }
}

/** Only [StatusLight.ON] glows, so that it differs from the others in more than its colour. */
@Composable
fun StatusDot(light: StatusLight, modifier: Modifier = Modifier) {
    val color = if (LocalRemotePalette.current.dark) light.onDark else light.onLight
    Box(modifier.size(12.dp), contentAlignment = Alignment.Center) {
        if (light == StatusLight.ON) Box(Modifier.size(12.dp).background(color.copy(alpha = 0.24f), CircleShape))
        Box(Modifier.size(7.dp).background(color, CircleShape))
    }
}
