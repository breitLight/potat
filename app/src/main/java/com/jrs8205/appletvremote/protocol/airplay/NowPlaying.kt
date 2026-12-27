package com.jrs8205.appletvremote.protocol.airplay

enum class PlaybackStatus { PLAYING, PAUSED, STOPPED, LOADING, SEEKING }

/** What the TV reports about the item it plays. Apps fill in as much of this as they like, often only the title. */
data class NowPlaying(
    val appId: String?,
    val appName: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val series: String?,
    val season: Int?,
    val episode: Int?,
    val status: PlaybackStatus,
    val durationSeconds: Double?,
    /** The position at [elapsedAtMs], from which it runs on at [rate] while playing. */
    val elapsedSeconds: Double?,
    val elapsedAtMs: Long,
    val rate: Double,
    val canSeek: Boolean,
    val artworkId: String?,
    /** Whether the app says that there is a cover. Not all that have one do. */
    val artworkAnnounced: Boolean,
    val artworkUrl: String?,
    /** What the app says about its cover, for the log: no title and no full address. */
    val artworkNote: String,
) {
    /** The line to show first: the programme if there is one, as its episode titles rarely say much alone. */
    val headline: String? get() = series ?: title ?: album

    val detail: String? get() {
        val number = if (season != null && episode != null) "S$season E$episode" else episode?.let { "Episode $it" }
        val parts = if (series != null) listOfNotNull(number, title?.takeIf { it != series }) else listOfNotNull(artist, album?.takeIf { it != title && title != null })
        return parts.joinToString(" · ").ifEmpty { null }
    }

    fun positionSeconds(nowMs: Long): Double? {
        val start = elapsedSeconds ?: return null
        val moving = if (status == PlaybackStatus.PLAYING) (nowMs - elapsedAtMs).coerceAtLeast(0) / 1000.0 * rate else 0.0
        return (start + moving).coerceIn(0.0, durationSeconds ?: Double.MAX_VALUE)
    }

    /** Equal for two reports that would look the same on a surface without a clock, such as the widget. */
    val appearance: List<Any?> get() = listOf(headline, detail, appName, status, artworkId)
}
