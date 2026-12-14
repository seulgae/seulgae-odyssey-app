package com.seulgae.odyssey.app.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.LocalTime

class SettingsStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var scope: CoroutineScope
    private lateinit var store: SettingsStore

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { java.io.File(tmp.root, "s.preferences_pb") })
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `기본값은 켜짐과 08시다`() = runBlocking {
        assertEquals(NotificationSettings(enabled = true, time = LocalTime.of(8, 0)), store.current())
        assertEquals(NotificationSettings(), store.settings.first())
    }

    @Test
    fun `저장한 값을 다시 읽는다`() = runBlocking {
        val saved = NotificationSettings(enabled = false, time = LocalTime.of(6, 45))
        store.update(saved)
        assertEquals(saved, store.current())
        assertEquals(saved, store.settings.first())
    }
}
