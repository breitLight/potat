package com.jrs8205.appletvremote.quick

import com.jrs8205.appletvremote.control.AppLibrary
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.control.TvLink
import com.jrs8205.appletvremote.data.AppButtons
import com.jrs8205.appletvremote.data.FakeDataStore
import com.jrs8205.appletvremote.data.Settings
import com.jrs8205.appletvremote.data.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppPageTest {

    @Test
    fun everyPageIsSentExactlyAsItWasSeenToWork() {
        for (page in AppPage.entries) assertEquals(listOf(page.link), TvLink.find(page.link)?.forms)
    }

    @Test
    fun onlyTheAppItselfOffersItsPages() {
        assertEquals(listOf(AppPage.PLEX_HOME, AppPage.PLEX_WATCHLIST), AppPage.of(TvApp("com.plexapp.plex", "Plex")))
        assertTrue(AppPage.of(TvApp("com.netflix.Netflix", "Netflix")).isEmpty())
    }

    private val plex = TvApp("com.plexapp.plex", "Plex")
    private val netflix = TvApp("com.netflix.Netflix", "Netflix")
    private val film = TvApp("youtube://www.youtube.com/watch?v=aqz-KE-bpKQ", "Bunny")
    private val library = AppLibrary(listOf(netflix, plex), favoriteIds = listOf(plex.id), titles = listOf(film))

    private fun onWidgets(settings: Settings) = AppPage.onWidgets(library, settings) { it.name }.map { it.name }

    @Test
    fun widgetsFollowTheRemoteUnlessToldOtherwise() {
        assertEquals(listOf("Plex", "Netflix"), onWidgets(Settings()))
        assertEquals(listOf("Plex"), onWidgets(Settings(appButtons = AppButtons.STARRED)))
        assertEquals(listOf("Plex", "Netflix"), onWidgets(Settings(appButtons = AppButtons.OFF)))
    }

    @Test
    fun widgetsShowWhatWasChosenInThatOrder() {
        val chosen = listOf(AppPage.PLEX_WATCHLIST.link, "gone.from.the.tv", film.id, netflix.id)
        assertEquals(listOf("PLEX_WATCHLIST", "Bunny", "Netflix"), onWidgets(Settings(widgetApps = chosen, appButtons = AppButtons.STARRED)))
        assertEquals(emptyList<String>(), onWidgets(Settings(widgetApps = emptyList())))
    }

    @Test
    fun theChoiceIsKept() = runBlocking {
        val repository = SettingsRepository(FakeDataStore())
        repository.setWidgetApps(listOf("b", "a"))
        assertEquals(listOf("b", "a"), repository.settings.first().widgetApps)
        repository.setWidgetApps(null)
        assertEquals(null, repository.settings.first().widgetApps)
    }
}
