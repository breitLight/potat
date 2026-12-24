package com.jrs8205.appletvremote.ui.apps

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jrs8205.appletvremote.AppContainer
import com.jrs8205.appletvremote.control.AppLibrary
import com.jrs8205.appletvremote.control.TvApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppsViewModel(private val container: AppContainer) : ViewModel() {

    enum class Status { IDLE, LOADING, FAILED }

    val library: StateFlow<AppLibrary> = container.appsRepository.library
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppLibrary())
    val status = MutableStateFlow(Status.IDLE)

    fun refresh() {
        if (status.value == Status.LOADING) return
        status.value = Status.LOADING
        viewModelScope.launch {
            status.value = try {
                container.refreshApps()
                Status.IDLE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                container.connectionLog.log { "app list failed: $e" }
                Status.FAILED
            }
        }
    }

    fun launch(app: TvApp) = container.open(app.id)

    fun remove(title: TvApp) {
        viewModelScope.launch { container.appsRepository.removeTitle(title.id) }
    }

    fun toggleFavorite(app: TvApp) {
        viewModelScope.launch { container.appsRepository.toggleFavorite(app.id) }
    }
}
