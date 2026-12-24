package com.jrs8205.appletvremote

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class HistoryTest {

    /** A new version cannot be built without saying what is new in it. */
    @Test
    fun theHistoryBeginsWithThisVersion() {
        val first = File("src/main/res/raw/history.txt").useLines { it.first().trim() }
        assertEquals(first, BuildConfig.VERSION_NAME.substringBefore('-'))
    }
}
