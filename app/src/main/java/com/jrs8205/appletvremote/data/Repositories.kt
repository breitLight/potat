package com.jrs8205.appletvremote.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import java.util.UUID

val Context.appDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

enum class NavigationMode { TOUCHPAD, SWIPE, DPAD }

/** The apps in a row on the remote: the starred ones, with well-known ones in the places left over, only the starred ones, or none. */
enum class AppButtons { SUGGESTED, STARRED, OFF }

data class Settings(
    val navigationMode: NavigationMode = NavigationMode.TOUCHPAD,
    val useHardwareVolumeButtons: Boolean = true,
    val skipForwardSeconds: Int = 10,
    val skipBackwardSeconds: Int = 10,
    val hapticStrength: HapticStrength = HapticStrength.LIGHT,
    /** Whether an OK follows a link, for the question tvOS asks before it opens another app. */
    val answerPrompt: Boolean = true,
    val mediaNotificationEnabled: Boolean = true,
    val onboardingSeen: Boolean = false,
    /** How long the connection stays open after the last press on the widget, a tile or a shortcut. */
    val readyMinutes: Int = 10,
    val notificationsAsked: Boolean = false,
    val colorWay: ColorWay = ColorWay.DEFAULT,
    /** The widget's own look; null follows [colorWay]. */
    val widgetColorWay: ColorWay? = null,
    /** How solid the widget's background is, in percent. */
    val widgetOpacity: Int = 100,
    /** Whether the widget shows the title and cover while something plays. */
    val widgetShowsPlaying: Boolean = true,
    /** Whether the now playing widget takes on a hint of the cover's colour. */
    val widgetArtTint: Boolean = false,
    /** What the widgets offer to open, by identifier and in this order; null follows [appButtons]. */
    val widgetApps: List<String>? = null,
    val nowPlayingOfferDismissed: Boolean = false,
    /** Whether covers may be fetched from the web address an app on the TV names; null until the user has been asked. */
    val coverDownloads: Boolean? = null,
    val appButtons: AppButtons = AppButtons.SUGGESTED,
    /** Whether the centre of the d-pad has been pressed once, after which it no longer says what it does. */
    val padCenterUsed: Boolean = false,
) {
    val hapticsEnabled: Boolean get() = hapticStrength != HapticStrength.OFF
}

class SettingsRepository(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<Settings> = dataStore.data.map { prefs ->
        Settings(
            navigationMode = prefs[NAVIGATION_MODE]?.let { runCatching { NavigationMode.valueOf(it) }.getOrNull() } ?: NavigationMode.TOUCHPAD,
            useHardwareVolumeButtons = prefs[HARDWARE_VOLUME] ?: true,
            skipForwardSeconds = prefs[SKIP_FORWARD] ?: 10,
            skipBackwardSeconds = prefs[SKIP_BACKWARD] ?: 10,
            // Up to 1.5 there was only a switch.
            hapticStrength = prefs[HAPTIC_STRENGTH]?.let { name -> HapticStrength.entries.firstOrNull { it.name == name } } ?: if (prefs[HAPTICS] == false) HapticStrength.OFF else HapticStrength.LIGHT,
            answerPrompt = prefs[ANSWER_PROMPT] ?: true,
            mediaNotificationEnabled = prefs[MEDIA_NOTIFICATION] ?: true,
            onboardingSeen = prefs[ONBOARDING_SEEN] ?: false,
            readyMinutes = prefs[READY_MINUTES] ?: 10,
            notificationsAsked = prefs[NOTIFICATIONS_ASKED] ?: false,
            colorWay = ColorWay.fromName(prefs[COLOR_WAY]),
            widgetColorWay = prefs[WIDGET_COLOR_WAY]?.let(ColorWay::fromName),
            widgetOpacity = (prefs[WIDGET_OPACITY] ?: 100).coerceIn(0, 100),
            widgetShowsPlaying = prefs[WIDGET_SHOWS_PLAYING] ?: true,
            widgetArtTint = prefs[WIDGET_ART_TINT] ?: false,
            widgetApps = prefs[WIDGET_APPS]?.let { text -> runCatching { JSONArray(text).let { array -> List(array.length(), array::getString) } }.getOrNull() },
            nowPlayingOfferDismissed = prefs[NOW_PLAYING_OFFER_DISMISSED] ?: false,
            coverDownloads = prefs[COVER_DOWNLOADS],
            appButtons = AppButtons.entries.firstOrNull { it.name == prefs[APP_BUTTONS] } ?: AppButtons.SUGGESTED,
            padCenterUsed = prefs[PAD_CENTER_USED] ?: false,
        )
    }

    suspend fun setNavigationMode(mode: NavigationMode) = dataStore.edit { it[NAVIGATION_MODE] = mode.name }
    suspend fun setUseHardwareVolumeButtons(enabled: Boolean) = dataStore.edit { it[HARDWARE_VOLUME] = enabled }
    suspend fun setSkipForwardSeconds(seconds: Int) = dataStore.edit { it[SKIP_FORWARD] = seconds }
    suspend fun setSkipBackwardSeconds(seconds: Int) = dataStore.edit { it[SKIP_BACKWARD] = seconds }
    suspend fun setHapticStrength(strength: HapticStrength) = dataStore.edit { it[HAPTIC_STRENGTH] = strength.name }
    suspend fun setAppButtons(which: AppButtons) = dataStore.edit { it[APP_BUTTONS] = which.name }
    suspend fun setAnswerPrompt(enabled: Boolean) = dataStore.edit { it[ANSWER_PROMPT] = enabled }
    suspend fun setMediaNotificationEnabled(enabled: Boolean) = dataStore.edit { it[MEDIA_NOTIFICATION] = enabled }
    suspend fun setOnboardingSeen() = dataStore.edit { it[ONBOARDING_SEEN] = true }
    suspend fun setReadyMinutes(minutes: Int) = dataStore.edit { it[READY_MINUTES] = minutes }
    suspend fun setColorWay(colorWay: ColorWay) = dataStore.edit { it[COLOR_WAY] = colorWay.name }
    suspend fun setWidgetColorWay(colorWay: ColorWay?) = dataStore.edit { if (colorWay == null) it.remove(WIDGET_COLOR_WAY) else it[WIDGET_COLOR_WAY] = colorWay.name }
    suspend fun setWidgetOpacity(percent: Int) = dataStore.edit { it[WIDGET_OPACITY] = percent }
    suspend fun setWidgetArtTint(enabled: Boolean) = dataStore.edit { it[WIDGET_ART_TINT] = enabled }
    suspend fun setWidgetShowsPlaying(enabled: Boolean) = dataStore.edit { it[WIDGET_SHOWS_PLAYING] = enabled }
    suspend fun setWidgetApps(ids: List<String>?) = dataStore.edit { if (ids == null) it.remove(WIDGET_APPS) else it[WIDGET_APPS] = JSONArray(ids).toString() }
    suspend fun setNowPlayingOfferDismissed() = dataStore.edit { it[NOW_PLAYING_OFFER_DISMISSED] = true }
    suspend fun setPadCenterUsed() = dataStore.edit { it[PAD_CENTER_USED] = true }
    suspend fun setCoverDownloads(allowed: Boolean) = dataStore.edit { it[COVER_DOWNLOADS] = allowed }

    /** Up to 1.2 the app could store an LG TV's address and access key; nothing uses them any more. */
    suspend fun removeRetiredData() = dataStore.edit { prefs -> prefs.asMap().keys.filter { it.name.startsWith("lg_") }.forEach { prefs.remove(it) } }
    suspend fun setNotificationsAsked() = dataStore.edit { it[NOTIFICATIONS_ASKED] = true }

    private companion object {
        val NAVIGATION_MODE = stringPreferencesKey("navigation_mode")
        val HARDWARE_VOLUME = booleanPreferencesKey("use_hardware_volume_buttons")
        val SKIP_FORWARD = intPreferencesKey("skip_forward_seconds")
        val SKIP_BACKWARD = intPreferencesKey("skip_backward_seconds")
        val HAPTIC_STRENGTH = stringPreferencesKey("haptic_strength")
        val APP_BUTTONS = stringPreferencesKey("app_buttons")
        val ANSWER_PROMPT = booleanPreferencesKey("answer_prompt")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val MEDIA_NOTIFICATION = booleanPreferencesKey("media_notification_enabled")
        val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
        val READY_MINUTES = intPreferencesKey("ready_minutes")
        val COLOR_WAY = stringPreferencesKey("color_way")
        val WIDGET_COLOR_WAY = stringPreferencesKey("widget_color_way")
        val WIDGET_OPACITY = intPreferencesKey("widget_opacity")
        val WIDGET_ART_TINT = booleanPreferencesKey("widget_art_tint")
        val WIDGET_SHOWS_PLAYING = booleanPreferencesKey("widget_shows_playing")
        val WIDGET_APPS = stringPreferencesKey("widget_apps")
        val NOW_PLAYING_OFFER_DISMISSED = booleanPreferencesKey("now_playing_offer_dismissed")
        val PAD_CENTER_USED = booleanPreferencesKey("pad_center_used")
        val COVER_DOWNLOADS = booleanPreferencesKey("cover_downloads")
        val NOTIFICATIONS_ASKED = booleanPreferencesKey("notifications_asked")
    }
}

/** One paired Apple TV at a time, the same as the reference app. */
class DeviceRepository(private val dataStore: DataStore<Preferences>, cipher: SecretCipher) {

    private val codec = PairedDeviceCodec(cipher)

    val device: Flow<PairedDevice?> = dataStore.data.map { prefs ->
        val stored = StoredDevice(
            name = prefs[NAME] ?: return@map null,
            host = prefs[HOST] ?: return@map null,
            port = prefs[PORT] ?: return@map null,
            pairingId = prefs[PAIRING_ID] ?: return@map null,
            displayName = prefs[DISPLAY_NAME] ?: return@map null,
            wrappedSeed = prefs[SEED] ?: return@map null,
            accessoryIdHex = prefs[ACCESSORY_ID] ?: return@map null,
            accessoryPublicKeyHex = prefs[ACCESSORY_KEY] ?: return@map null,
        )
        codec.decode(stored)
    }

    suspend fun save(device: PairedDevice) {
        val stored = codec.encode(device)
        dataStore.edit { prefs ->
            prefs[NAME] = stored.name
            prefs[HOST] = stored.host
            prefs[PORT] = stored.port
            prefs[PAIRING_ID] = stored.pairingId
            prefs[DISPLAY_NAME] = stored.displayName
            prefs[SEED] = stored.wrappedSeed
            prefs[ACCESSORY_ID] = stored.accessoryIdHex
            prefs[ACCESSORY_KEY] = stored.accessoryPublicKeyHex
        }
    }

    suspend fun updateAddress(host: String, port: Int) {
        dataStore.edit { prefs ->
            prefs[HOST] = host
            prefs[PORT] = port
        }
    }

    suspend fun forget() {
        dataStore.edit { prefs ->
            prefs.remove(NAME)
            prefs.remove(HOST)
            prefs.remove(PORT)
            prefs.remove(PAIRING_ID)
            prefs.remove(DISPLAY_NAME)
            prefs.remove(SEED)
            prefs.remove(ACCESSORY_ID)
            prefs.remove(ACCESSORY_KEY)
        }
    }

    private companion object {
        val NAME = stringPreferencesKey("device_name")
        val HOST = stringPreferencesKey("device_host")
        val PORT = intPreferencesKey("device_port")
        val PAIRING_ID = stringPreferencesKey("device_pairing_id")
        val DISPLAY_NAME = stringPreferencesKey("device_display_name")
        val SEED = stringPreferencesKey("device_wrapped_seed")
        val ACCESSORY_ID = stringPreferencesKey("device_accessory_id")
        val ACCESSORY_KEY = stringPreferencesKey("device_accessory_key")
    }
}

/** The random identifier this phone reports as `_pubID`; created once and kept. */
class IdentityRepository(private val dataStore: DataStore<Preferences>) {

    suspend fun publicId(): String {
        dataStore.data.first()[PUBLIC_ID]?.let { return it }
        val created = UUID.randomUUID().toString()
        dataStore.edit { prefs -> if (prefs[PUBLIC_ID] == null) prefs[PUBLIC_ID] = created }
        return dataStore.data.first()[PUBLIC_ID] ?: created
    }

    private companion object {
        val PUBLIC_ID = stringPreferencesKey("public_id")
    }
}
