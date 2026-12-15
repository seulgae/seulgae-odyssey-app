package com.seulgae.odyssey.app.sync

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File
import java.time.Instant

// 다른 DataStore 테스트와 같이 Robolectric으로 돌린다(맨 JVM에서는 윈도우 파일 이름 바꾸기가 막힌다).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class SyncStateStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "sync.preferences_pb") }
    private val store = SyncStateStore(dataStore)

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun 마지막_동기화_시각은_마이크로초까지_보존한다() = runBlocking {
        val at = Instant.parse("2026-12-14T01:00:00.123456Z")
        store.setLastSyncAt(at)
        assertEquals(at, store.lastSyncAt())
    }

    @Test
    fun 예전_밀리초_값도_읽는다() = runBlocking {
        dataStore.edit { it[longPreferencesKey("sync_last_sync_at")] = 1_700_000_000_123L }
        assertEquals(Instant.ofEpochMilli(1_700_000_000_123L), store.lastSyncAt())
    }

    @Test
    fun 지우면_시각과_계정이_모두_사라진다() = runBlocking {
        store.setLastSyncAt(Instant.parse("2026-12-14T01:00:00Z"))
        store.setLoginId("a")
        assertEquals("a", store.loginId())
        store.clear()
        assertNull(store.lastSyncAt())
        assertNull(store.loginId())
    }
}
