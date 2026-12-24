package com.jrs8205.appletvremote.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.jrs8205.appletvremote.control.AppLibrary
import com.jrs8205.appletvremote.control.TvApp
import com.jrs8205.appletvremote.control.TvLink
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Remembers the TV's app list between connections, so the widget and voice commands know it right away. */
class AppsRepository(private val dataStore: DataStore<Preferences>) {

    val library: Flow<AppLibrary> = dataStore.data.map { prefs ->
        AppLibrary(AppLibrary.decode(prefs[APPS]), favoriteIds(prefs), AppLibrary.decode(prefs[TITLES]))
    }.distinctUntilChanged()

    suspend fun setApps(apps: List<TvApp>) = dataStore.edit { it[APPS] = AppLibrary.encode(apps) }

    suspend fun toggleFavorite(id: String) = dataStore.edit { prefs ->
        val current = favoriteIds(prefs)
        prefs[FAVORITES] = (if (id in current) current - id else current + id).joinToString("\n")
    }

    /** Saves a title, or renames it when its link is already saved. */
    suspend fun saveTitle(title: TvApp) = dataStore.edit { prefs ->
        val current = AppLibrary.decode(prefs[TITLES])
        prefs[TITLES] = AppLibrary.encode(if (current.any { it.id == title.id }) current.map { if (it.id == title.id) title else it } else current + title)
    }

    suspend fun removeTitle(id: String) = dataStore.edit { prefs ->
        prefs[TITLES] = AppLibrary.encode(AppLibrary.decode(prefs[TITLES]).filter { it.id != id })
        prefs[FAVORITES] = (favoriteIds(prefs) - id).joinToString("\n")
    }

    /** Which of a service's link forms the user found to work. */
    fun linkForm(service: TvLink.Service): Flow<Int> = dataStore.data.map { it[linkFormKey(service)] ?: 0 }.distinctUntilChanged()

    suspend fun setLinkForm(service: TvLink.Service, form: Int) = dataStore.edit { it[linkFormKey(service)] = form }

    private fun linkFormKey(service: TvLink.Service) = intPreferencesKey("link_form_${service.name.lowercase()}")

    private fun favoriteIds(prefs: Preferences): List<String> = prefs[FAVORITES]?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()

    private companion object {
        val APPS = stringPreferencesKey("tv_apps")
        val TITLES = stringPreferencesKey("saved_titles")
        val FAVORITES = stringPreferencesKey("favorite_apps")
    }
}
