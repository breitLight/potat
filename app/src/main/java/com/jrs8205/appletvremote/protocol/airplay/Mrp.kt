package com.jrs8205.appletvremote.protocol.airplay

import java.util.UUID

/** The media remote messages this app sends, and the numbers of those it reads. Field numbers as documented by pyatv. */
internal object Mrp {
    const val TYPE = 1
    const val IDENTIFIER = 2

    const val SEND_COMMAND = 1
    const val SET_STATE = 4
    const val DEVICE_INFO = 15
    const val CLIENT_UPDATES_CONFIG = 16
    const val GET_KEYBOARD_SESSION = 24
    const val PLAYBACK_QUEUE_REQUEST = 32
    const val SET_CONNECTION_STATE = 38
    const val SET_NOW_PLAYING_CLIENT = 46
    const val SET_NOW_PLAYING_PLAYER = 47
    const val REMOVE_CLIENT = 53
    const val REMOVE_PLAYER = 54
    const val UPDATE_CLIENT = 55
    const val UPDATE_CONTENT_ITEM = 56
    const val SET_DEFAULT_COMMANDS = 72
    const val DEFAULT_COMMANDS_FIELD = 75

    const val COMMAND_SEEK = 45

    fun message(type: Int, identifier: String? = null, content: ProtoWriter.() -> Unit = {}): ByteArray = ProtoWriter().apply {
        int(TYPE, type)
        identifier?.let { string(IDENTIFIER, it) }
        int(4, 0)
        content()
        string(85, UUID.randomUUID().toString().uppercase())
    }.toByteArray()

    fun deviceInfo(identifier: String, name: String, uniqueId: String) = message(DEVICE_INFO, identifier) {
        message(20) {
            string(1, uniqueId)
            string(2, name)
            string(3, "iPhone")
            string(4, OS_BUILD)
            string(5, "com.apple.TVRemote")
            string(6, "344.28")
            int(7, 1)
            int(8, 108)
            bool(9, true)
            bool(10, true)
            string(12, "com.apple.TVMusic")
            bool(13, true)
            bool(14, true)
            bool(15, true)
            int(17, 2)
            int(21, 1)
            int(22, 1)
        }
    }

    fun connected() = message(SET_CONNECTION_STATE) { message(42) { int(1, 2) } }

    fun subscribe(identifier: String) = message(CLIENT_UPDATES_CONFIG, identifier) {
        message(21) {
            bool(1, true)
            bool(2, false)
            bool(3, true)
            bool(4, true)
            bool(5, true)
        }
    }

    fun keyboardSession(identifier: String) = message(GET_KEYBOARD_SESSION, identifier)

    fun artworkRequest(identifier: String, location: Int, height: Int) = message(PLAYBACK_QUEUE_REQUEST, identifier) {
        message(37) {
            int(1, location)
            int(2, 1)
            // The width follows from the picture's own shape.
            double(4, -1.0)
            double(5, height.toDouble())
            bool(13, true)
        }
    }

    fun seek(identifier: String, seconds: Double) = message(SEND_COMMAND, identifier) {
        message(6) {
            int(1, COMMAND_SEEK)
            message(2) { double(9, seconds) }
        }
    }

    const val OS_BUILD = "18G82"
}
