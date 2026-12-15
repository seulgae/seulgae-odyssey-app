package com.seulgae.odyssey.app.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.time.Instant

private val Context.syncDataStore: DataStore<Preferences> by preferencesDataStore(name = "sync_state")

/**
 * 마지막으로 서버와 맞춘 시각과, 그 서버 번호들이 속한 계정(아이디)을 DataStore에 저장한다.
 * 시각은 서버의 마이크로초 정밀도를 그대로 보존하려고 ISO 문자열로 둔다(예전 밀리초 값도 읽는다).
 */
open class SyncStateStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.syncDataStore)

    suspend fun lastSyncAt(): Instant? {
        val prefs = dataStore.data.first()
        prefs[LAST_SYNC_AT_ISO]?.let { text -> runCatching { Instant.parse(text) }.getOrNull()?.let { return it } }
        return prefs[LAST_SYNC_AT_MILLIS]?.let(Instant::ofEpochMilli)
    }

    suspend fun setLastSyncAt(at: Instant) {
        dataStore.edit {
            it[LAST_SYNC_AT_ISO] = at.toString()
            it.remove(LAST_SYNC_AT_MILLIS)
        }
    }

    /** 지금 서버 번호들이 속한 계정의 아이디. 기록이 없으면 null. */
    suspend fun loginId(): String? = dataStore.data.first()[LOGIN_ID]

    suspend fun setLoginId(id: String) {
        dataStore.edit { it[LOGIN_ID] = id }
    }

    open suspend fun clear() {
        dataStore.edit {
            it.remove(LAST_SYNC_AT_ISO)
            it.remove(LAST_SYNC_AT_MILLIS)
            it.remove(LOGIN_ID)
        }
    }

    private companion object {
        val LAST_SYNC_AT_ISO = stringPreferencesKey("sync_last_sync_at_iso")
        val LAST_SYNC_AT_MILLIS = longPreferencesKey("sync_last_sync_at")
        val LOGIN_ID = stringPreferencesKey("sync_login_id")
    }
}
