package com.jrs8205.appletvremote.protocol.airplay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerTrackerTest {

    private var now = 1_000_000L
    private val tracker = PlayerTracker { now }

    private fun handle(message: ByteArray) = tracker.handle(ProtoMessage.parse(message))

    private fun path(app: String): ProtoWriter.() -> Unit = { message(2) { string(2, app) } }

    private fun front(app: String) = handle(Mrp.message(Mrp.SET_NOW_PLAYING_CLIENT) { message(50) { message(1) { string(2, app); string(7, app.uppercase()) } } })

    private fun state(app: String, status: Int, item: ProtoWriter.() -> Unit) = handle(
        Mrp.message(Mrp.SET_STATE) { message(9) { message(3) { message(2) { string(1, "id"); message(2, item) } }; int(6, status); message(9, path(app)) } },
    )

    @Test
    fun showsTheAppInFront() {
        state("music", 2) { string(1, "Song"); string(7, "Band"); string(6, "Record") }
        assertNull(tracker.nowPlaying())
        front("music")
        assertEquals("Song", tracker.nowPlaying()?.headline)
        assertEquals("Band · Record", tracker.nowPlaying()?.detail)
        assertEquals("MUSIC", tracker.nowPlaying()?.appName)
        assertEquals(PlaybackStatus.PAUSED, tracker.nowPlaying()?.status)

        state("film", 1) { string(1, "Film") }
        assertEquals("Song", tracker.nowPlaying()?.title)
        front("film")
        assertEquals("Film", tracker.nowPlaying()?.title)
        handle(Mrp.message(Mrp.REMOVE_CLIENT) { message(57) { message(1) { string(2, "film") } } })
        assertNull(tracker.nowPlaying())
    }

    @Test
    fun updatesKeepWhatTheyDoNotMention() {
        front("film")
        state("film", 1) { string(1, "Film"); double(14, 100.0); double(35, 10.0) }
        now += 5_000
        assertEquals(15.0, tracker.nowPlaying()!!.positionSeconds(now)!!, 0.01)
        handle(Mrp.message(Mrp.UPDATE_CONTENT_ITEM) { message(60) { message(1) { string(1, "id"); message(2) { double(35, 50.0) } }; message(2, path("film")) } })
        val playing = tracker.nowPlaying()!!
        assertEquals("Film", playing.title)
        assertEquals(50.0, playing.positionSeconds(now)!!, 0.01)
        assertEquals("never past the end", 100.0, playing.positionSeconds(now + 3_600_000)!!, 0.01)
    }

    @Test
    fun aStoppedOrNamelessItemIsNotShown() {
        front("film")
        state("film", 3) { string(1, "Film") }
        assertNull(tracker.nowPlaying())
        state("film", 1) { double(14, 100.0) }
        assertNull(tracker.nowPlaying())
    }

    @Test
    fun brokenMessagesAreRefusedNotFollowed() {
        for (bytes in listOf(byteArrayOf(0x0A, 0x7F, 1), byteArrayOf(0x09, 1), byteArrayOf(-1, -1), byteArrayOf(0x0B))) {
            assertEquals(ProtoException::class.java, runCatching { ProtoMessage.parse(bytes) }.exceptionOrNull()?.javaClass)
        }
    }

    private fun assertEquals(expected: Double, actual: Double, within: Double) = assertEquals("", expected, actual, within)
    private fun assertEquals(message: String, expected: Double, actual: Double, within: Double) = org.junit.Assert.assertTrue("$message $actual", kotlin.math.abs(expected - actual) <= within)
}
