package com.jrs8205.appletvremote.control

import com.jrs8205.appletvremote.protocol.companion.HidButton
import com.jrs8205.appletvremote.protocol.companion.MediaCommand

sealed interface VoiceCommand {
    data class Press(val button: HidButton, val times: Int = 1) : VoiceCommand
    data class SetPlaying(val playing: Boolean) : VoiceCommand
    data class Skip(val seconds: Int) : VoiceCommand
    data class Media(val command: MediaCommand) : VoiceCommand
    data class Open(val app: TvApp) : VoiceCommand
    data class Search(val text: String) : VoiceCommand
    /** A search in [app]'s own search rather than the TV's. */
    data class SearchIn(val app: TvApp, val text: String) : VoiceCommand
    data class TypeText(val text: String) : VoiceCommand
    data object Sleep : VoiceCommand
    data object Wake : VoiceCommand
}

sealed interface VoiceResult {
    data class Understood(val command: VoiceCommand) : VoiceResult
    data class AppNotFound(val name: String) : VoiceResult
    data object NotUnderstood : VoiceResult
}

/** Turns recognised speech into a command. Everything runs on the phone; English only. */
object VoiceCommandParser {

    /** Tries the recogniser's guesses in order of confidence and takes the first one that means something. */
    fun parse(guesses: List<String>, apps: List<TvApp>): VoiceResult {
        val results = guesses.map { parseOne(it, apps) }
        // A clear command among the later guesses beats a catch-all search made from a misheard first guess.
        return results.firstOrNull { it is VoiceResult.Understood && it.command !is VoiceCommand.Search }
            ?: results.firstOrNull { it is VoiceResult.Understood }
            ?: results.firstOrNull { it is VoiceResult.AppNotFound }
            ?: guesses.firstNotNullOfOrNull(::title)?.let { VoiceResult.Understood(VoiceCommand.Search(it)) }
            ?: VoiceResult.NotUnderstood
    }

    private val unfinished = Regex("^(?:(?:the )?volume(?: \\S+)?|open|launch|start|go to|switch to|search|search for|find|look for|look up|type|write|watch|please)$")

    /** What is no command is taken for the name of something to watch, unless it is the beginning of a command. */
    private fun title(spoken: String): String? = tidy(spoken).removePrefix("please ").removePrefix("Please ").takeIf { it.isNotEmpty() && !unfinished.matches(it.lowercase()) }

    private fun tidy(spoken: String): String = spoken.trim().trimEnd('.', '!', '?').replace(Regex("\\s+"), " ")

    private fun parseOne(spoken: String, apps: List<TvApp>): VoiceResult {
        val original = tidy(spoken)
        val text = original.lowercase().removePrefix("please ").removeSuffix(" please").trim()
        if (text.isEmpty()) return VoiceResult.NotUnderstood
        fixed(text)?.let { return VoiceResult.Understood(it) }
        volume(text)?.let { return VoiceResult.Understood(it) }
        skip(text)?.let { return VoiceResult.Understood(it) }
        direction(text)?.let { return VoiceResult.Understood(it) }
        if (unfinished.matches(text)) return VoiceResult.NotUnderstood

        appSearch(original, apps)?.let { return VoiceResult.Understood(it) }
        after(original, "open", "launch", "start", "go to", "switch to")?.let { name ->
            val app = findApp(name, apps) ?: return VoiceResult.AppNotFound(name)
            return VoiceResult.Understood(VoiceCommand.Open(app))
        }
        after(original, "search for", "search", "find", "look for", "look up")?.let { return VoiceResult.Understood(VoiceCommand.Search(it)) }
        after(original, "type", "enter", "write")?.let { return VoiceResult.Understood(VoiceCommand.TypeText(it)) }
        after(original, "play", "watch")?.let { name ->
            val app = findApp(name, apps)
            return VoiceResult.Understood(if (app != null) VoiceCommand.Open(app) else VoiceCommand.Search(name))
        }
        // Just the name of an app opens it, but only on an exact match: "music video" is not a request for Music.
        apps.firstOrNull { squash(it.name) == squash(text) }?.let { return VoiceResult.Understood(VoiceCommand.Open(it)) }
        return VoiceResult.NotUnderstood
    }

    private val inAppFirst = Regex("^(?:please )?search (?:in |on )?(.+?) for (.+)$", RegexOption.IGNORE_CASE)
    private val inAppLast = Regex("^(?:please )?(?:(?:search for|search|find|look for|look up|play|watch) )?(.+) (?:in|on) (.+)$", RegexOption.IGNORE_CASE)

    /** "Search Plex for Bob's Burgers" or "Bob's Burgers on Plex", for the apps that can be searched. */
    private fun appSearch(original: String, apps: List<TvApp>): VoiceCommand? {
        fun searchable(name: String) = findApp(name, apps)?.takeIf(AppSearch::covers)
        inAppFirst.find(original)?.destructured?.let { (name, text) -> searchable(name)?.let { return VoiceCommand.SearchIn(it, text) } }
        inAppLast.find(original)?.destructured?.let { (text, name) -> searchable(name)?.let { return VoiceCommand.SearchIn(it, text) } }
        return null
    }

    private fun fixed(text: String): VoiceCommand? = when (text) {
        "play", "resume", "continue", "unpause", "keep playing" -> VoiceCommand.SetPlaying(true)
        "pause", "stop", "pause it", "hold on", "stop playing" -> VoiceCommand.SetPlaying(false)
        "next", "next episode", "next track", "next song", "skip" -> VoiceCommand.Media(MediaCommand.NEXT)
        "previous", "previous episode", "previous track", "previous song" -> VoiceCommand.Media(MediaCommand.PREVIOUS)
        "home", "go home", "home screen", "go to home", "go to the home screen" -> VoiceCommand.Press(HidButton.HOME)
        "back", "go back", "menu" -> VoiceCommand.Press(HidButton.MENU)
        "select", "ok", "okay", "enter", "click", "press ok" -> VoiceCommand.Press(HidButton.SELECT)
        "mute", "unmute", "mute it" -> VoiceCommand.Press(HidButton.MUTE)
        "turn off", "power off", "sleep", "go to sleep", "turn off the tv", "turn the tv off", "turn off tv", "turn it off" -> VoiceCommand.Sleep
        "turn on", "power on", "wake", "wake up", "turn on the tv", "turn the tv on", "turn on tv", "turn it on" -> VoiceCommand.Wake
        else -> null
    }

    private fun volume(text: String): VoiceCommand? {
        val up = Regex("^(?:turn (?:it|the volume) up|(?:turn up )?(?:the )?volume(?: up)?|louder|turn it louder)(?: by)?(?: (.+))?$")
        val down = Regex("^(?:turn (?:it|the volume) down|turn down (?:the )?volume|(?:the )?volume down|quieter|softer|lower the volume)(?: by)?(?: (.+))?$")
        down.matchEntire(text)?.let { match -> return steps(match.groupValues[1])?.let { VoiceCommand.Press(HidButton.VOLUME_DOWN, it) } }
        // "volume" alone, or "volume 20", names a level the TV cannot be told, so it is left alone.
        if (Regex("^(?:the )?volume(?: \\S+)?$").matches(text) && !text.endsWith("volume up")) return null
        up.matchEntire(text)?.let { match -> return steps(match.groupValues[1])?.let { VoiceCommand.Press(HidButton.VOLUME_UP, it) } }
        return null
    }

    private fun steps(text: String): Int? = if (text.isBlank()) DEFAULT_VOLUME_STEPS else number(text.removeSuffix(" steps").removeSuffix(" step"))?.coerceIn(1, MAX_REPEAT)

    private val skipPattern = Regex(
        "^(skip ahead|skip forward|skip back|skip backward|skip|fast forward|forward|jump ahead|jump forward|jump back|go forward|go back|rewind|back)(?: by)?(?: (.+?) ?(seconds?|secs?|s|minutes?|mins?|m))?$",
    )

    private fun skip(text: String): VoiceCommand? {
        val match = skipPattern.matchEntire(text) ?: return null
        val (verb, amount, unit) = match.destructured
        val magnitude = if (amount.isBlank()) DEFAULT_SKIP_SECONDS else {
            val count = number(amount) ?: return null
            if (unit.startsWith("m")) count * 60 else count
        }
        val backwards = verb.contains("back") || verb == "rewind"
        val seconds = magnitude.coerceIn(1, MAX_SKIP_SECONDS)
        return VoiceCommand.Skip(if (backwards) -seconds else seconds)
    }

    private val directionPattern = Regex("^(?:go |move |scroll )?(up|down|left|right)(?: (.+?))?(?: times)?$")

    private fun direction(text: String): VoiceCommand? {
        val match = directionPattern.matchEntire(text) ?: return null
        val times = if (match.groupValues[2].isBlank()) 1 else number(match.groupValues[2])?.coerceIn(1, MAX_REPEAT) ?: return null
        val button = when (match.groupValues[1]) {
            "up" -> HidButton.UP
            "down" -> HidButton.DOWN
            "left" -> HidButton.LEFT
            else -> HidButton.RIGHT
        }
        return VoiceCommand.Press(button, times)
    }

    /** What follows the first matching verb, in the original capitalisation. */
    private fun after(original: String, vararg verbs: String): String? {
        val text = if (original.startsWith("please ", ignoreCase = true)) original.substring(7) else original
        for (verb in verbs) {
            if (text.startsWith("$verb ", ignoreCase = true)) return text.substring(verb.length + 1).trim().takeIf { it.isNotEmpty() }
        }
        return null
    }

    fun findApp(name: String, apps: List<TvApp>): TvApp? {
        val wanted = squash(name.lowercase().removePrefix("the ").removeSuffix(" app"))
        if (wanted.isEmpty()) return null
        apps.firstOrNull { squash(it.name) == wanted }?.let { return it }
        if (wanted.length < 3) return null
        // "Disney" finds "Disney+", "Prime" finds "Prime Video"; the shortest name is the closest match.
        return apps.filter { squash(it.name).startsWith(wanted) }.minByOrNull { it.name.length }
    }

    /** Lower case letters and digits only, with "+" read as "plus": speech recognisers write names either way. */
    private fun squash(text: String): String = text.lowercase().replace("+", "plus").replace("&", "and").filter { it.isLetterOrDigit() }

    private val units = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    )
    private val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

    /** Whole numbers from digits or English words up to ninety-nine; "a" and "an" count as one. */
    fun number(text: String): Int? {
        val words = text.trim().lowercase().replace('-', ' ').split(' ').filter { it.isNotEmpty() }
        if (words.size == 1) {
            val word = words[0]
            word.toIntOrNull()?.let { return it.takeIf { value -> value > 0 } }
            if (word == "a" || word == "an") return 1
            units.indexOf(word).takeIf { it > 0 }?.let { return it }
            return tens.indexOf(word).takeIf { it >= 0 }?.let { (it + 2) * 10 }
        }
        if (words.size == 2) {
            val ten = tens.indexOf(words[0])
            val unit = units.indexOf(words[1])
            if (ten >= 0 && unit in 1..9) return (ten + 2) * 10 + unit
        }
        return null
    }

    private const val DEFAULT_VOLUME_STEPS = 2
    private const val DEFAULT_SKIP_SECONDS = 30
    private const val MAX_SKIP_SECONDS = 3600
    private const val MAX_REPEAT = 20
}
