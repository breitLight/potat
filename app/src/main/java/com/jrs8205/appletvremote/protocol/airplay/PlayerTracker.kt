package com.jrs8205.appletvremote.protocol.airplay

import java.net.URI

/**
 * Follows the TV's players. Every app has a client with one or more players, each with its own queue;
 * the messages name the player they are about, and separate ones say which client and player are in front.
 */
internal class PlayerTracker(private val clock: () -> Long = System::currentTimeMillis) {

    private class Item(val id: String?, var metadata: ProtoMessage, var updatedAtMs: Long)

    private class Player {
        var status: Int? = null
        var items: List<Item> = emptyList()
        var location = 0
        var commands: List<ProtoMessage> = emptyList()
        val current: Item? get() = items.getOrNull(location) ?: items.singleOrNull()
    }

    private class Client {
        var name: String? = null
        var activePlayer: String? = null
        var commands: List<ProtoMessage> = emptyList()
        val players = HashMap<String, Player>()
        val current: Player? get() = activePlayer?.let(players::get) ?: players[DEFAULT_PLAYER] ?: players.values.singleOrNull()
    }

    private val clients = HashMap<String, Client>()
    private var activeClient: String? = null

    /** Where in the queue the current item is; artwork is asked for by this position. */
    val location: Int get() = activeClient?.let(clients::get)?.current?.location ?: 0

    fun handle(message: ProtoMessage) {
        when (message.int(Mrp.TYPE)) {
            Mrp.SET_STATE -> message.message(9)?.let(::setState)
            Mrp.UPDATE_CONTENT_ITEM -> message.message(60)?.let { update ->
                val player = player(update.message(2)) ?: return
                for (changed in update.messages(1)) {
                    val item = player.items.firstOrNull { it.id != null && it.id == changed.string(1) } ?: continue
                    item.metadata = item.metadata.mergedWith(changed.message(2) ?: continue)
                    item.updatedAtMs = clock()
                }
            }
            Mrp.SET_NOW_PLAYING_CLIENT -> {
                val named = message.message(50)?.message(1)
                activeClient = named?.string(2)?.ifEmpty { null }
                named?.let(::client)
            }
            Mrp.SET_NOW_PLAYING_PLAYER -> message.message(51)?.message(1)?.let { path ->
                player(path)
                path.message(2)?.let(::client)?.activePlayer = path.message(3)?.string(1)?.ifEmpty { null }
            }
            Mrp.UPDATE_CLIENT -> message.message(59)?.message(1)?.let(::client)
            Mrp.REMOVE_CLIENT -> message.message(57)?.message(1)?.string(2)?.let { id ->
                clients.remove(id)
                if (activeClient == id) activeClient = null
            }
            Mrp.REMOVE_PLAYER -> message.message(58)?.message(1)?.let { path ->
                val client = path.message(2)?.let(::client) ?: return
                val id = path.message(3)?.string(1) ?: return
                client.players.remove(id)
                if (client.activePlayer == id) client.activePlayer = null
            }
            Mrp.SET_DEFAULT_COMMANDS -> message.message(Mrp.DEFAULT_COMMANDS_FIELD)?.let { defaults ->
                val client = defaults.message(9)?.message(2)?.let(::client) ?: return
                client.commands = defaults.message(2)?.messages(1).orEmpty()
            }
        }
    }

    private fun setState(state: ProtoMessage) {
        val player = player(state.message(9)) ?: return
        state.int(6)?.let { player.status = it }
        state.message(2)?.let { player.commands = it.messages(1) }
        state.message(3)?.let { queue ->
            player.items = queue.messages(2).map { Item(it.string(1), it.message(2) ?: ProtoMessage.EMPTY, clock()) }
            player.location = queue.int(1) ?: 0
        }
    }

    private fun client(named: ProtoMessage): Client? {
        val id = named.string(2)?.ifEmpty { null } ?: return null
        return clients.getOrPut(id, ::Client).also { client -> named.string(7)?.ifEmpty { null }?.let { client.name = it } }
    }

    private fun player(path: ProtoMessage?): Player? {
        val client = path?.message(2)?.let(::client) ?: return null
        return client.players.getOrPut(path.message(3)?.string(1)?.ifEmpty { null } ?: DEFAULT_PLAYER, ::Player)
    }

    fun nowPlaying(): NowPlaying? {
        val id = activeClient ?: return null
        val client = clients[id] ?: return null
        val player = client.current ?: return null
        val item = player.current ?: return null
        val data = item.metadata
        fun text(field: Int) = data.string(field)?.trim()?.ifEmpty { null }
        val rate = data.float(39)?.toDouble()
        val status = when (player.status) {
            1 -> if (rate != null && rate != 0.0 && rate != 1.0) PlaybackStatus.SEEKING else PlaybackStatus.PLAYING
            2 -> PlaybackStatus.PAUSED
            4 -> PlaybackStatus.LOADING
            5 -> PlaybackStatus.SEEKING
            else -> PlaybackStatus.STOPPED
        }
        val (idKind, artworkId) = listOf("cover" to text(80), "content" to text(44), "item" to item.id, "title" to text(1)).firstOrNull { it.second != null } ?: ("none" to null)
        val address = text(70)
        val web = when {
            address == null -> "none"
            !address.startsWith("https://") -> "not https"
            else -> runCatching { URI(address).host }.getOrNull() ?: "unreadable"
        }
        val playing = NowPlaying(
            appId = id,
            appName = client.name,
            title = text(1),
            artist = text(7),
            album = text(6),
            series = text(63),
            season = data.int(10)?.takeIf { it > 0 },
            episode = data.int(11)?.takeIf { it > 0 },
            status = status,
            durationSeconds = data.double(14)?.takeIf { it.isFinite() && it > 0 },
            elapsedSeconds = data.double(35)?.takeIf { it.isFinite() && it >= 0 },
            elapsedAtMs = data.double(74)?.takeIf { it.isFinite() && it > 0 }?.let { ((it + COCOA_EPOCH_SECONDS) * 1000).toLong() } ?: item.updatedAtMs,
            rate = rate?.takeIf { it != 0.0 } ?: 1.0,
            canSeek = (player.commands + client.commands).any { it.int(1) == Mrp.COMMAND_SEEK && it.bool(2) == true },
            artworkId = artworkId,
            artworkAnnounced = data.bool(19) == true || address != null,
            artworkUrl = address?.takeIf { it.startsWith("https://") },
            artworkNote = "$id says cover=${data.bool(19) ?: "nothing"}, web=$web, id=$idKind ${artworkId?.let(::coverTag)}",
        )
        return playing.takeIf { status != PlaybackStatus.STOPPED && it.headline != null }
    }

    private companion object {
        const val DEFAULT_PLAYER = "MediaRemote-DefaultPlayer"
        /** Apple counts seconds from 2001. */
        const val COCOA_EPOCH_SECONDS = 978_307_200.0
    }
}

/** Tells covers apart in the log without naming what plays; an id can hold the title. */
internal fun coverTag(id: String): String = "%04x".format(id.hashCode() and 0xFFFF)
