package com.jrs8205.appletvremote.control

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLibraryTest {

    private val apps = AppLibrary.appsFromReply(
        mapOf("com.plexapp.plex" to "Plex", "com.apple.TVAppStore" to "App\u00A0Store", "com.netflix.Netflix" to "Netflix", "x" to "  ", "" to "Nameless", "n" to 5L),
    )

    @Test
    fun readsTheReplySortedAndCleaned() = assertEquals(listOf("App Store", "Netflix", "Plex"), apps.map { it.name })

    @Test
    fun survivesStorage() {
        assertEquals(apps, AppLibrary.decode(AppLibrary.encode(apps)))
        assertEquals(emptyList<TvApp>(), AppLibrary.decode("not json"))
        assertEquals(emptyList<TvApp>(), AppLibrary.decode(null))
    }

    @Test
    fun favouritesComeFirstInTheirOwnOrder() {
        val library = AppLibrary(apps, listOf("com.plexapp.plex", "gone.from.tv", "com.apple.TVAppStore"))
        assertEquals(listOf("Plex", "App Store", "Netflix"), library.ordered.map { it.name })
        assertEquals(listOf("Plex", "App Store", "Netflix"), library.quickPicks(4).map { it.name })
        assertEquals(listOf("Plex", "App Store"), library.quickPicks(2).map { it.name })
    }

    @Test
    fun popularAppsFillTheGapBeforeFavouritesArePicked() = assertEquals(listOf("Netflix", "Plex"), AppLibrary(apps).quickPicks(4).map { it.name })
}
