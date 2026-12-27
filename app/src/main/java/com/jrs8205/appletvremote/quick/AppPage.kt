package com.jrs8205.appletvremote.quick

import androidx.annotation.StringRes
import com.jrs8205.appletvremote.R
import com.jrs8205.appletvremote.control.AppLibrary
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.data.AppButtons
import com.jrs8205.appletvremote.data.Settings

/** As many apps as the largest widget has room for. */
const val WIDGET_APPS_MAX = 8

/** Places inside the TV's apps that their own links reach, each seen to work on a real TV with the app open and closed. */
enum class AppPage(private val appId: String, val link: String, @param:StringRes val title: Int, val letter: String) {
    PLEX_HOME("com.plexapp.plex", "plex://home", R.string.page_plex_home, "H"),
    PLEX_WATCHLIST("com.plexapp.plex", "plex://watchlist", R.string.page_plex_watchlist, "W"),
    /** The TV's app plays the first video instead of showing the list. */
    YOUTUBE_WATCH_LATER("com.google.ios.youtube", "youtube://www.youtube.com/playlist?list=WL", R.string.page_youtube_watch_later, "W"),
    ;

    companion object {
        fun of(app: TvApp): List<AppPage> = entries.filter { it.appId == app.id }

        /** Everything a widget can offer, once each: the saved titles, and each app followed by its pages, called what [name] says. */
        fun choices(library: AppLibrary, name: (AppPage) -> String): List<TvApp> =
            (library.titles + library.ordered.flatMap { app -> listOf(app) + of(app).map { TvApp(it.link, name(it)) } }).distinctBy { it.id }

        /** What the widgets do offer. What was chosen but is no longer on the TV is passed over, and is back when it is. */
        fun onWidgets(library: AppLibrary, settings: Settings, name: (AppPage) -> String): List<TvApp> {
            val chosen = settings.widgetApps ?: return library.quickPicks(WIDGET_APPS_MAX, onlyStarred = settings.appButtons == AppButtons.STARRED)
            val choices = choices(library, name).associateBy { it.id }
            return chosen.mapNotNull(choices::get).take(WIDGET_APPS_MAX)
        }
    }
}
