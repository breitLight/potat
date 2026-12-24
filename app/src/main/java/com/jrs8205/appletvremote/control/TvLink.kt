package com.jrs8205.appletvremote.control

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * A link to one title, in the spellings the TV's own app understands. The TV only reports whether some app
 * took the link, not whether it found the title, so a link can carry several [forms] for the user to switch between.
 */
data class TvLink(val service: Service, val forms: List<String>) {

    enum class Service { YOUTUBE, PLEX, OTHER }

    /** How the link is stored: parsing it again gives the same link. */
    val id: String get() = forms.first()

    /** [forms] beginning with the one at [preferred], the rest following in turn. */
    fun formsFrom(preferred: Int): List<String> = Math.floorMod(preferred, forms.size).let { forms.drop(it) + forms.take(it) }

    companion object {
        private val LINK = Regex("""(?i)\b(?:https?|youtube|plex)://[^\s<>"]+""")
        private val PARTS = Regex("""(?i)^([a-z]+)://([^/?#]*)([^?#]*)(?:\?([^#]*))?(?:#(.*))?$""")
        private val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        private val VIDEO_PATH = Regex("^/(?:shorts|live|embed|v|watch)/([^/]+)")
        private val YOUTUBE_HOSTS = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com")
        private val PLEX_WEB = Regex("""/server/([A-Za-z0-9-]+)/details\?(?:.*&)?key=([^&]+)""")
        private val PLEX_LIBRARY = Regex("""^plex://libraries/([A-Za-z0-9-]+)/unmatched/([^/?#]+)""", RegexOption.IGNORE_CASE)
        private val PLEX_ITEM = Regex("""^/library/metadata/(\d+)(?:/children)?/?$""")

        /** Whether an identifier in the app list is a saved title rather than an app. */
        fun isLink(id: String): Boolean = "://" in id

        /** The first link in [text] that is safe to hand to the TV, or null. */
        fun find(text: String?): TvLink? = text?.let { LINK.findAll(it).firstNotNullOfOrNull { match -> parse(match.value.trimEnd('.', ',', ';', '!', ')', '\'', ']')) } }

        private fun parse(link: String): TvLink? {
            val (scheme, authority, path, query, fragment) = PARTS.find(link)?.destructured ?: return null
            val host = authority.lowercase()
            plexItem(link, scheme, host, path, query, fragment)?.let { return it }
            return when (scheme.lowercase()) {
                "youtube" -> youtube(if (host in YOUTUBE_HOSTS) path else "/$authority$path", query)
                "plex" -> TvLink(Service.PLEX, listOf(link))
                "https", "http" -> when {
                    host in YOUTUBE_HOSTS -> youtube(path, query)
                    host == "youtu.be" -> youtube("/watch$path", query)
                    host == "plex.tv" || host.endsWith(".plex.tv") -> TvLink(Service.PLEX, listOf(link))
                    scheme.equals("https", ignoreCase = true) && host.isNotEmpty() -> TvLink(Service.OTHER, listOf(link))
                    else -> null
                }
                else -> null
            }
        }

        /** tvOS does not pass youtube.com web links to the YouTube app, only the app's own kind. */
        private fun youtube(path: String, query: String): TvLink {
            val video = (parameter(query, "v") ?: VIDEO_PATH.find(path)?.groupValues?.get(1))?.takeIf(VIDEO_ID::matches)
            if (video != null) return TvLink(Service.YOUTUBE, listOf("youtube://www.youtube.com/watch?v=$video", "youtube://watch/$video"))
            // A playlist or a channel.
            return TvLink(Service.YOUTUBE, listOf("youtube://www.youtube.com$path" + if (query.isEmpty()) "" else "?$query"))
        }

        /** An item on the user's own Plex server, from Plex's web address or either of the forms made here. */
        private fun plexItem(link: String, scheme: String, host: String, path: String, query: String, fragment: String): TvLink? {
            val own = PLEX_LIBRARY.find(link)
            val web = PLEX_WEB.find(fragment)
            val (server, key) = when {
                own != null -> own.groupValues[1] to own.groupValues[2]
                scheme.equals("plex", ignoreCase = true) && host == "play" && path.length <= 1 -> parameter(query, "server") to parameter(query, "metadataKey")
                web != null -> web.groupValues[1] to web.groupValues[2]
                else -> return null
            }
            val item = key?.let(::decode)?.let(PLEX_ITEM::find)?.groupValues?.get(1)
            if (server == null || item == null) return null
            val encoded = URLEncoder.encode("/library/metadata/$item", "UTF-8")
            return TvLink(Service.PLEX, listOf("plex://libraries/$server/unmatched/$encoded", "plex://play/?metadataKey=$encoded&server=$server"))
        }

        private fun parameter(query: String, name: String): String? = query.split('&').firstOrNull { it.startsWith("$name=") }?.substringAfter('=')?.takeIf { it.isNotEmpty() }

        private fun decode(text: String): String? = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrNull()

        private val WATCH_ON = Regex("""^Watch ["“](.+)["”] on YouTube$""")
        private val SITE_SUFFIX = Regex("""\s+[-–|]\s+(?:YouTube|Plex)$""")

        /** A name for the title from what the sharing app says besides the link, or null when it says nothing. */
        fun nameFrom(subject: String?, text: String?): String? = sequenceOf(subject, text?.replace(LINK, " "))
            .filterNotNull()
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .map { WATCH_ON.find(it)?.groupValues?.get(1) ?: it }
            .map { it.replace(SITE_SUFFIX, "").trim(' ', ':', '-', '"') }
            .firstOrNull { it.isNotEmpty() && !it.equals("YouTube", ignoreCase = true) && !it.equals("Plex", ignoreCase = true) }
            ?.take(80)
    }
}

enum class LinkResult { OPENED, REFUSED, UNREACHABLE }
