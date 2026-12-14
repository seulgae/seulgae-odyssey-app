package com.seulgae.odyssey.app.settings.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.seulgae.odyssey.app.AppContainer
import com.seulgae.odyssey.app.notify.SummaryScheduler
import com.seulgae.odyssey.app.settings.NotificationSettings
import com.seulgae.odyssey.app.settings.SettingsStore
import com.seulgae.odyssey.app.common.userAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalTime

/** 설정 화면 상태. 값을 바꾸면 저장하고 알림 예약도 바로 맞춘다. */
class SettingsViewModel(
    private val store: SettingsStore,
    private val context: Context,
    private val clock: Clock,
) : ViewModel() {
    /** 저장된 값을 읽기 전에는 null. */
    val settings: StateFlow<NotificationSettings?> =
        store.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setEnabled(enabled: Boolean) = change { it.copy(enabled = enabled) }

    fun setTime(time: LocalTime) = change { it.copy(time = time) }

    /** 저장·예약에 실패했을 때 보여 줄 문구. 보여 준 뒤 [clearError]로 지운다. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    fun clearError() {
        _error.value = null
    }

    private fun change(transform: (NotificationSettings) -> NotificationSettings) {
        viewModelScope.launch {
            userAction({ _error.value = it }) {
                val next = transform(store.current())
                store.update(next)
                SummaryScheduler.schedule(context, next, clock)
            }
        }
    }

    companion object {
        fun factory(container: AppContainer) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                SettingsViewModel(container.settingsStore, container.context, container.clock) as T
        }
    }
}
