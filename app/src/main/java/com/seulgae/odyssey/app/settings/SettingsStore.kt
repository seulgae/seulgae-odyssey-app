package com.seulgae.odyssey.app.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalTime

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** 알림 설정을 DataStore에 저장한다. 시각은 하루 중 몇 분째인지(0~1439)로 저장한다. */
class SettingsStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.settingsDataStore)

    val settings: Flow<NotificationSettings> = dataStore.data.map { prefs ->
        val default = NotificationSettings()
        NotificationSettings(
            enabled = prefs[ENABLED] ?: default.enabled,
            time = prefs[MINUTE_OF_DAY]?.let { LocalTime.ofSecondOfDay(it.coerceIn(0, 1439) * 60L) } ?: default.time,
        )
    }

    suspend fun update(s: NotificationSettings) {
        dataStore.edit { prefs ->
            prefs[ENABLED] = s.enabled
            prefs[MINUTE_OF_DAY] = s.time.hour * 60 + s.time.minute
        }
    }

    suspend fun current(): NotificationSettings = settings.first()

    private companion object {
        val ENABLED = booleanPreferencesKey("summary_enabled")
        val MINUTE_OF_DAY = intPreferencesKey("summary_minute_of_day")
    }
}
