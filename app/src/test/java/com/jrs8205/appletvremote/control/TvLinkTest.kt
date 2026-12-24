package com.jrs8205.appletvremote.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLinkTest {

    private val video = listOf("youtube://www.youtube.com/watch?v=aqz-KE-bpKQ", "youtube://watch/aqz-KE-bpKQ")
    private val item = listOf("plex://libraries/abc123/unmatched/%2Flibrary%2Fmetadata%2F42", "plex://play/?metadataKey=%2Flibrary%2Fmetadata%2F42&server=abc123")

    @Test
    fun everyYouTubeVideoLinkBecomesTheAppsOwn() = listOf(
        "https://youtu.be/aqz-KE-bpKQ?si=Xyz_123",
        "https://www.youtube.com/watch?v=aqz-KE-bpKQ&t=30s",
        "https://m.youtube.com/watch?app=desktop&v=aqz-KE-bpKQ",
        "https://music.youtube.com/watch?v=aqz-KE-bpKQ",
        "https://youtube.com/shorts/aqz-KE-bpKQ?feature=share",
        "https://www.youtube.com/live/aqz-KE-bpKQ",
        "Look at this: https://youtu.be/aqz-KE-bpKQ.",
        video[0],
        video[1],
    ).forEach { text ->
        assertEquals(text, TvLink(TvLink.Service.YOUTUBE, video), TvLink.find(text))
    }

    @Test
    fun otherYouTubePagesKeepTheirAddress() =
        assertEquals(listOf("youtube://www.youtube.com/playlist?list=PL123"), TvLink.find("https://www.youtube.com/playlist?list=PL123")?.forms)

    @Test
    fun plexWebAddressesNameTheServerAndTheItem() = listOf(
        "https://app.plex.tv/desktop/#!/server/abc123/details?key=%2Flibrary%2Fmetadata%2F42",
        "https://app.plex.tv/desktop#!/server/abc123/details?context=home&key=%2Flibrary%2Fmetadata%2F42&x=1",
        "http://192.168.1.5:32400/web/index.html#!/server/abc123/details?key=/library/metadata/42",
        item[0],
        item[1],
    ).forEach { text ->
        assertEquals(text, TvLink(TvLink.Service.PLEX, item), TvLink.find(text))
    }

    @Test
    fun otherLinksPassUnchanged() {
        assertEquals(TvLink(TvLink.Service.PLEX, listOf("https://watch.plex.tv/movie/metropolis")), TvLink.find("https://watch.plex.tv/movie/metropolis"))
        assertEquals(TvLink(TvLink.Service.OTHER, listOf("https://tv.apple.com/us/show/x")), TvLink.find("https://tv.apple.com/us/show/x"))
    }

    @Test
    fun refusesWhatIsNotALinkToATitle() = listOf(null, "", "no link", "http://example.com/x", "file:///etc/passwd", "javascript:alert(1)", "prefs:root=General", "https://").forEach {
        assertNull(it, TvLink.find(it))
    }

    @Test
    fun thePreferredFormComesFirst() {
        val link = TvLink(TvLink.Service.YOUTUBE, video)
        assertEquals(video, link.formsFrom(0))
        assertEquals(video.reversed(), link.formsFrom(1))
        assertEquals(video, link.formsFrom(2))
    }

    @Test
    fun namesComeFromWhatTheSharingAppSays() {
        assertEquals("Big Buck Bunny", TvLink.nameFrom("Watch \"Big Buck Bunny\" on YouTube", "https://youtu.be/aqz-KE-bpKQ"))
        assertEquals("Metropolis", TvLink.nameFrom("Metropolis - Plex", "https://app.plex.tv/x"))
        assertEquals("See Metropolis", TvLink.nameFrom(null, "See Metropolis: https://watch.plex.tv/movie/metropolis"))
        assertNull(TvLink.nameFrom(null, "https://youtu.be/aqz-KE-bpKQ"))
        assertNull(TvLink.nameFrom("YouTube", null))
    }

    @Test
    fun savedTitlesActLikeApps() {
        val saved = TvApp(video[0], "Big Buck Bunny")
        val library = AppLibrary(listOf(TvApp("com.plexapp.plex", "Plex")), listOf(saved.id), listOf(saved))
        assertTrue(TvLink.isLink(saved.id))
        assertEquals(listOf("Big Buck Bunny", "Plex"), library.quickPicks(4).map { it.name })
        assertEquals(listOf("Plex"), library.ordered.map { it.name })
    }
}
