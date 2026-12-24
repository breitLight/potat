package com.jrs8205.appletvremote.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.jrs8205.appletvremote.protocol.pairing.Credentials
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** The second pairing, which lets the app see what plays. It belongs to one TV and is ignored once another one is paired. */
class AirPlayRepository(private val dataStore: DataStore<Preferences>, cipher: SecretCipher) {

    private val codec = PairedDeviceCodec(cipher)

    val credentials: Flow<Credentials?> = dataStore.data.map { prefs ->
        if (prefs[FOR_TV] == null || prefs[FOR_TV] != prefs[PAIRED_TV]) null else {
            StoredDevice(
                name = "",
                host = "",
                port = 0,
                pairingId = prefs[PAIRING_ID] ?: return@map null,
                displayName = prefs[DISPLAY_NAME] ?: return@map null,
                wrappedSeed = prefs[SEED] ?: return@map null,
                accessoryIdHex = prefs[ACCESSORY_ID] ?: return@map null,
                accessoryPublicKeyHex = prefs[ACCESSORY_KEY] ?: return@map null,
            )
        }
        // Compared before decoding: every other setting saved in the same store emits here too and must not restart the connection.
    }.distinctUntilChanged().map { stored -> stored?.let(codec::decode)?.credentials }

    suspend fun save(credentials: Credentials) {
        val stored = codec.encode(PairedDevice("", "", 0, credentials))
        dataStore.edit { prefs ->
            prefs[FOR_TV] = prefs[PAIRED_TV] ?: return@edit
            prefs[PAIRING_ID] = stored.pairingId
            prefs[DISPLAY_NAME] = stored.displayName
            prefs[SEED] = stored.wrappedSeed
            prefs[ACCESSORY_ID] = stored.accessoryIdHex
            prefs[ACCESSORY_KEY] = stored.accessoryPublicKeyHex
        }
    }

    suspend fun forget() {
        dataStore.edit { prefs -> listOf(FOR_TV, PAIRING_ID, DISPLAY_NAME, SEED, ACCESSORY_ID, ACCESSORY_KEY).forEach { prefs.remove(it) } }
    }

    private companion object {
        /** Written by [DeviceRepository]. */
        val PAIRED_TV = stringPreferencesKey("device_accessory_id")
        val FOR_TV = stringPreferencesKey("airplay_for_tv")
        val PAIRING_ID = stringPreferencesKey("airplay_pairing_id")
        val DISPLAY_NAME = stringPreferencesKey("airplay_display_name")
        val SEED = stringPreferencesKey("airplay_wrapped_seed")
        val ACCESSORY_ID = stringPreferencesKey("airplay_accessory_id")
        val ACCESSORY_KEY = stringPreferencesKey("airplay_accessory_key")
    }
}
