package com.jrs8205.appletvremote.control

import org.json.JSONArray
import org.json.JSONObject

/** An app the Apple TV offers to launch, or a saved title, whose [id] is then a link ([TvLink.isLink]). */
data class TvApp(val id: String, val name: String)

/** The apps last reported by the Apple TV, the user's saved [titles], and the favourites among both, in the order they were added. */
data class AppLibrary(val apps: List<TvApp> = emptyList(), val favoriteIds: List<String> = emptyList(), val titles: List<TvApp> = emptyList()) {

    /** Everything that can be opened by name. */
    val all: List<TvApp> get() = titles + apps

    val favorites: List<TvApp> get() = favoriteIds.mapNotNull { id -> all.firstOrNull { it.id == id } }

    /** The apps: favourites first, then everything else by name. */
    val ordered: List<TvApp> get() = favorites.filter { it in apps } + apps.filter { it.id !in favoriteIds }

    /**
     * Up to [count] apps for places with little room. The user's favourites come first; free slots are
     * filled with well-known streaming apps that are installed, so the widget is useful before anyone picks favourites,
     * unless [onlyStarred].
     */
    fun quickPicks(count: Int, onlyStarred: Boolean = false): List<TvApp> {
        if (onlyStarred) return favorites.take(count)
        val popular = POPULAR_IDS.mapNotNull { id -> apps.firstOrNull { it.id.equals(id, ignoreCase = true) } }
        return (favorites + popular).distinctBy { it.id }.take(count)
    }

    fun isFavorite(app: TvApp): Boolean = app.id in favoriteIds

    companion object {
        private val POPULAR_IDS = listOf(
            "com.netflix.Netflix",
            "com.google.ios.youtube",
            "com.apple.TVWatchList",
            "com.plexapp.plex",
            "com.disney.disneyplus",
            "com.spotify.client",
            "com.apple.TVMusic",
        )

        /** Reads the reply to `FetchLaunchableApplicationsEvent`, which maps bundle identifiers to names. */
        fun appsFromReply(content: Map<*, *>): List<TvApp> = content.entries
            .mapNotNull { (id, name) ->
                val bundleId = (id as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                // The TV writes "App Store" and others with a non-breaking space.
                val title = (name as? String)?.replace('\u00A0', ' ')?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                TvApp(bundleId, title)
            }
            .sortedBy { it.name.lowercase() }

        fun encode(apps: List<TvApp>): String = JSONArray(apps.map { JSONObject().put("id", it.id).put("name", it.name) }).toString()

        fun decode(text: String?): List<TvApp> = if (text == null) emptyList() else runCatching {
            val array = JSONArray(text)
            (0 until array.length()).map { index -> array.getJSONObject(index).let { TvApp(it.getString("id"), it.getString("name")) } }
        }.getOrDefault(emptyList())
    }
}
