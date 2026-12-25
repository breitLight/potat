package com.jrs8205.appletvremote.control

import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.protocol.companion.MediaCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCommandParserTest {

    private val netflix = TvApp("com.netflix.Netflix", "Netflix")
    private val disney = TvApp("com.disney.disneyplus", "Disney+")
    private val prime = TvApp("com.amazon.aiv.AIVApp", "Prime Video")
    private val tv = TvApp("com.apple.TVWatchList", "TV")
    private val music = TvApp("com.apple.TVMusic", "Music")
    private val plex = TvApp("com.plexapp.plex", "Plex")
    private val apps = listOf(netflix, disney, prime, tv, music, plex)

    private fun parse(vararg guesses: String) = VoiceCommandParser.parse(guesses.toList(), apps)
    private fun check(spoken: String, expected: VoiceCommand) = assertEquals(spoken, VoiceResult.Understood(expected), parse(spoken))

    @Test
    fun playbackWords() {
        check("Pause", VoiceCommand.SetPlaying(false))
        check("play", VoiceCommand.SetPlaying(true))
        check("Resume please", VoiceCommand.SetPlaying(true))
        check("next episode", VoiceCommand.Media(MediaCommand.NEXT))
    }

    @Test
    fun skipping() {
        check("skip ahead 30 seconds", VoiceCommand.Skip(30))
        check("skip ahead", VoiceCommand.Skip(30))
        check("rewind", VoiceCommand.Skip(-30))
        check("Go back ten seconds", VoiceCommand.Skip(-10))
        check("fast forward two minutes", VoiceCommand.Skip(120))
        check("skip back a minute", VoiceCommand.Skip(-60))
        check("skip 45 seconds", VoiceCommand.Skip(45))
        check("go back forty-five seconds", VoiceCommand.Skip(-45))
    }

    @Test
    fun buttons() {
        check("go back", VoiceCommand.Press(HidButton.MENU))
        check("back", VoiceCommand.Press(HidButton.MENU))
        check("go home", VoiceCommand.Press(HidButton.HOME))
        check("OK", VoiceCommand.Press(HidButton.SELECT))
        check("down three", VoiceCommand.Press(HidButton.DOWN, 3))
        check("scroll right 5 times", VoiceCommand.Press(HidButton.RIGHT, 5))
        check("up", VoiceCommand.Press(HidButton.UP))
        check("down 500", VoiceCommand.Press(HidButton.DOWN, 20))
    }

    @Test
    fun volume() {
        check("volume up", VoiceCommand.Press(HidButton.VOLUME_UP, 2))
        check("turn it up", VoiceCommand.Press(HidButton.VOLUME_UP, 2))
        check("turn up the volume", VoiceCommand.Press(HidButton.VOLUME_UP, 2))
        check("turn the volume down by five", VoiceCommand.Press(HidButton.VOLUME_DOWN, 5))
        check("volume down 3", VoiceCommand.Press(HidButton.VOLUME_DOWN, 3))
        check("louder", VoiceCommand.Press(HidButton.VOLUME_UP, 2))
        check("mute", VoiceCommand.Press(HidButton.MUTE))
        assertEquals(VoiceResult.NotUnderstood, parse("volume 20"))
        assertEquals(VoiceResult.NotUnderstood, parse("volume"))
    }

    @Test
    fun power() {
        check("Turn off the TV", VoiceCommand.Sleep)
        check("wake up", VoiceCommand.Wake)
    }

    @Test
    fun apps() {
        check("Open Netflix", VoiceCommand.Open(netflix))
        check("launch the Netflix app", VoiceCommand.Open(netflix))
        check("open Disney Plus", VoiceCommand.Open(disney))
        check("open disney", VoiceCommand.Open(disney))
        check("open prime", VoiceCommand.Open(prime))
        check("go to TV", VoiceCommand.Open(tv))
        check("Netflix", VoiceCommand.Open(netflix))
        check("play Netflix", VoiceCommand.Open(netflix))
        assertEquals(VoiceResult.AppNotFound("Hulu"), parse("open Hulu"))
    }

    @Test
    fun searching() {
        check("search for Severance", VoiceCommand.Search("Severance"))
        check("play The Great British Bake Off", VoiceCommand.Search("The Great British Bake Off"))
        check("type Hello World", VoiceCommand.TypeText("Hello World"))
    }

    @Test
    fun anAppsOwnSearch() {
        val bob = VoiceCommand.SearchIn(plex, "Bob's Burgers")
        for (words in listOf("search Plex for Bob's Burgers", "Search in Plex for Bob's Burgers", "search for Bob's Burgers on Plex", "find Bob's Burgers in plex", "watch Bob's Burgers on Plex", "Bob's Burgers on Plex.")) check(words, bob)
        check("search Plex for Search for Tomorrow", VoiceCommand.SearchIn(plex, "Search for Tomorrow"))
        // Netflix's search cannot be opened from outside.
        check("search for Dark on Netflix", VoiceCommand.Search("Dark on Netflix"))
        check("search for Only Murders in the Building", VoiceCommand.Search("Only Murders in the Building"))
        check("open Plex", VoiceCommand.Open(plex))
    }

    @Test
    fun aBareTitleIsSearchedFor() {
        check("Bob's Burgers", VoiceCommand.Search("Bob's Burgers"))
        check("The Bear.", VoiceCommand.Search("The Bear"))
        // Not a request for the Music app.
        check("music video", VoiceCommand.Search("music video"))
        assertEquals("the likeliest guess", VoiceResult.Understood(VoiceCommand.Search("Bob's Burgers")), parse("Bob's Burgers", "Bobs burger"))
        assertEquals("a command wins", VoiceResult.Understood(VoiceCommand.SetPlaying(false)), parse("Paws", "pause"))
        assertEquals("an app the TV lacks is not a title", VoiceResult.AppNotFound("Hulu"), parse("open Hulu", "Hulu"))
    }

    @Test
    fun anUnfinishedCommandIsRefused() {
        for (words in listOf("open", "search for", "Search", "type", "watch", "please")) assertEquals(words, VoiceResult.NotUnderstood, parse(words))
        assertEquals(VoiceResult.NotUnderstood, parse(""))
        assertEquals(VoiceResult.NotUnderstood, parse())
    }

    @Test
    fun aLaterGuessWinsWhenItIsAClearerCommand() {
        assertEquals(VoiceResult.Understood(VoiceCommand.SetPlaying(false)), parse("paws", "pause"))
        assertEquals(VoiceResult.Understood(VoiceCommand.Open(netflix)), parse("play net flicks", "play Netflix"))
    }

    @Test
    fun numbers() {
        assertEquals(21, VoiceCommandParser.number("twenty one"))
        assertEquals(90, VoiceCommandParser.number("ninety"))
        assertNull(VoiceCommandParser.number("0"))
        assertNull(VoiceCommandParser.number("many"))
    }
}
