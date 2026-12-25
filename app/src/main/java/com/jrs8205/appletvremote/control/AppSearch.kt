package com.jrs8205.appletvremote.control

/** The TV apps whose own search can be opened from outside, each with the link that does it. */
object AppSearch {

    private val LINKS = mapOf("com.plexapp.plex" to "plex://search")

    fun link(appId: String): String? = LINKS[appId]

    fun covers(app: TvApp): Boolean = app.id in LINKS
}
