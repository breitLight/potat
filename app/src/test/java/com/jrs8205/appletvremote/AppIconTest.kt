package com.jrs8205.appletvremote

import com.jrs8205.appletvremote.data.AppIcon
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class AppIconTest {

    /** An icon missing from the manifest would crash the app when chosen, and two that are on would show it twice. */
    @Test
    fun everyIconHasItsEntryAndOnlyTheFirstIsOn() {
        val entries = Regex("<activity-alias.*?android:name=\"\\.icon\\.(\\w+)\".*?android:enabled=\"(\\w+)\"", RegexOption.DOT_MATCHES_ALL)
            .findAll(File("src/main/AndroidManifest.xml").readText()).associate { it.groupValues[1].uppercase() to it.groupValues[2].toBoolean() }
        assertEquals(AppIcon.entries.associate { it.name to (it == AppIcon.GRAPHITE) }, entries)
    }
}
