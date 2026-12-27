package com.jrs8205.appletvremote.control

/** One button that can be pressed from outside the app: on the widget, a tile, a notification or an icon shortcut. */
enum class RemoteAction {
    UP, DOWN, LEFT, RIGHT, SELECT,
    BACK, HOME, PLAY_PAUSE,
    SKIP_BACK, SKIP_FORWARD,
    VOLUME_UP, VOLUME_DOWN, MUTE,
    POWER,
    ;

    companion object {
        fun fromName(name: String?): RemoteAction? = entries.firstOrNull { it.name == name }
    }
}
