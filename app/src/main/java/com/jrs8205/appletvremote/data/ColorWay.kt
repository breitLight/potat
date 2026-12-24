package com.jrs8205.appletvremote.data

/**
 * The looks the user can pick, shared by the app and the widget. Colours are opaque RGB; a null
 * [palette] follows the phone's wallpaper colours and its light or dark setting.
 */
enum class ColorWay(val palette: Palette?) {
    DUSK(Palette(dark = true, top = 0x231C2D, bottom = 0x0E0B13, pad = 0x2A2336, button = 0x332A42, text = 0xF6F1F8, muted = 0xAFA4BB, accent = 0xFFB57D, onAccent = 0x331A08)),
    GRAPHITE(Palette(dark = true, top = 0x1B1D21, bottom = 0x0D0E10, pad = 0x24272C, button = 0x2A2D33, text = 0xF1F2F4, muted = 0x9A9EA6, accent = 0xE9EAEC, onAccent = 0x15171A)),
    MIDNIGHT(Palette(dark = true, top = 0x16203A, bottom = 0x090D1A, pad = 0x1D2947, button = 0x233154, text = 0xEEF2FC, muted = 0x94A2C3, accent = 0x8DB2FF, onAccent = 0x0A1833)),
    EMBER(Palette(dark = true, top = 0x2A1C17, bottom = 0x120C0A, pad = 0x33241E, button = 0x3D2B24, text = 0xFBF1EC, muted = 0xBBA196, accent = 0xFF9A66, onAccent = 0x331405)),
    PINE(Palette(dark = true, top = 0x16261F, bottom = 0x09110E, pad = 0x1D3129, button = 0x243C32, text = 0xEDF7F2, muted = 0x93AEA2, accent = 0x7EDDB0, onAccent = 0x05291A)),
    PORCELAIN(Palette(dark = false, top = 0xFBFAF7, bottom = 0xECE9E2, pad = 0xFFFFFF, button = 0xFFFFFF, text = 0x1D1E22, muted = 0x64666E, accent = 0x2F52D6, onAccent = 0xFFFFFF)),
    /** Silver metal with black buttons, after the remote that comes with the TV. */
    ALUMINUM(Palette(dark = false, top = 0xDDDFE2, bottom = 0xBEC1C6, pad = 0x202124, button = 0x1C1D1F, text = 0x17181A, muted = 0x43464C, accent = 0x111214, onAccent = 0xF7F8F9, onButton = 0xF2F3F5, onButtonMuted = 0xA9ACB3, highlight = 0xF2F3F5, metal = true)),
    SPACE_BLACK(Palette(dark = true, top = 0x3E4045, bottom = 0x26272B, pad = 0x121315, button = 0x0F1012, text = 0xF3F4F6, muted = 0xB9BCC3, accent = 0xE4E6EA, onAccent = 0x141518, metal = true)),
    CHAMPAGNE(Palette(dark = false, top = 0xF0E3D0, bottom = 0xD6C2A6, pad = 0x2A231B, button = 0x251F18, text = 0x241C12, muted = 0x54452F, accent = 0x1D1710, onAccent = 0xF8EBD6, onButton = 0xF8EBD6, onButtonMuted = 0xBBA98E, highlight = 0xF0C98C, metal = true)),
    NOIR(Palette(dark = true, top = 0x000000, bottom = 0x000000, pad = 0x141414, button = 0x1A1A1A, text = 0xF5F5F5, muted = 0x9C9C9C, accent = 0xFF6B5E, onAccent = 0x2B0502)),
    LAGOON(Palette(dark = true, top = 0x10262B, bottom = 0x071215, pad = 0x173239, button = 0x1C3C44, text = 0xEAF7F9, muted = 0x8FB0B7, accent = 0x5FD6E3, onAccent = 0x04262B)),
    BERRY(Palette(dark = true, top = 0x2B1524, bottom = 0x13080F, pad = 0x361C2E, button = 0x412338, text = 0xFCEFF6, muted = 0xC09BB0, accent = 0xFF86BB, onAccent = 0x3A0720)),
    SAGE(Palette(dark = false, top = 0xF3F6EE, bottom = 0xDCE4D2, pad = 0xFCFDF9, button = 0xFCFDF9, text = 0x1B2118, muted = 0x55604D, accent = 0x3C6B3A, onAccent = 0xFFFFFF)),
    LILAC(Palette(dark = false, top = 0xF8F4FC, bottom = 0xE5DCF1, pad = 0xFFFFFF, button = 0xFFFFFF, text = 0x201A29, muted = 0x635873, accent = 0x6B44B8, onAccent = 0xFFFFFF)),
    PHONE(null),
    ;

    data class Palette(
        val dark: Boolean,
        /** The background runs from [top] to [bottom]. */
        val top: Int,
        val bottom: Int,
        val pad: Int,
        val button: Int,
        val text: Int,
        val muted: Int,
        val accent: Int,
        val onAccent: Int,
        /** Text and icons on [button] and [pad], where those differ from the ones on the background. */
        val onButton: Int = text,
        val onButtonMuted: Int = muted,
        /** What stands out on [button] and [pad]. */
        val highlight: Int = accent,
        /** Draws the background with a metal sheen and the buttons with a soft gloss. */
        val metal: Boolean = false,
    )

    companion object {
        val DEFAULT = DUSK

        fun fromName(name: String?): ColorWay = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}
