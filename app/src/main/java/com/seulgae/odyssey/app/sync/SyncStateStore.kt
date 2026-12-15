package com.seulgae.odyssey.app.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.time.Instant

private val Context.syncDataStore: DataStore<Preferences> by preferencesDataStore(name = "sync_state")

/** 마지막으로 서버와 맞춘 시각을 DataStore에 저장한다. 한 번도 안 맞췄으면 null. */
open class SyncStateStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.syncDataStore)

    suspend fun lastSyncAt(): Instant? =
        dataStore.data.first()[LAST_SYNC_AT]?.let(Instant::ofEpochMilli)

    suspend fun setLastSyncAt(at: Instant) {
        dataStore.edit { it[LAST_SYNC_AT] = at.toEpochMilli() }
    }

    open suspend fun clear() {
        dataStore.edit { it.remove(LAST_SYNC_AT) }
    }

    private companion object {
        val LAST_SYNC_AT = longPreferencesKey("sync_last_sync_at")
    }
}
