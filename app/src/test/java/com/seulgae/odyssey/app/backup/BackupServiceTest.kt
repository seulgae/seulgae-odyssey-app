package com.seulgae.odyssey.app.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.reward.data.SpendEntity
import com.seulgae.odyssey.app.settings.NotificationSettings
import com.seulgae.odyssey.app.settings.SettingsStore
import com.seulgae.odyssey.app.sync.SyncStateStore
import com.seulgae.odyssey.app.sync.data.SyncDeletionEntity
import com.seulgae.odyssey.app.reward.SpendKind
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.data.TodoEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 SQLite 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class BackupServiceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val now = Instant.parse("2026-12-14T01:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private lateinit var scope: CoroutineScope
    private lateinit var db: AppDatabase
    private lateinit var store: SettingsStore
    private lateinit var syncState: SyncStateStore
    private lateinit var service: BackupService
    private val scheduled = mutableListOf<NotificationSettings>()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = SettingsStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "s.preferences_pb") })
        syncState = SyncStateStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "sync.preferences_pb") })
        service = BackupService(db, store, syncState, clock) { scheduled += it }
    }

    @After
    fun tearDown() {
        db.close()
        scope.cancel()
    }

    private fun todo(id: Long, title: String, block: (TodoEntity) -> TodoEntity = { it }) = block(
        TodoEntity(
            id = id, title = title, memo = null, dueDate = null, priority = Priority.MEDIUM, completed = false,
            completedAt = null, held = false, holdReason = null, heldAt = null, completionNote = null,
            aiFeedback = null, aiFeedbackAt = null, createdAt = now, updatedAt = now,
        ),
    )

    private val todos = listOf(
        todo(1, "모든 필드 null"),
        todo(5, "보류") {
            it.copy(
                memo = "메모", dueDate = LocalDate.of(2026, 12, 20), priority = Priority.HIGH, held = true,
                holdReason = "사유", heldAt = now.plusSeconds(60),
            )
        },
        todo(9, "완료") {
            it.copy(
                completed = true, completedAt = now.plusMillis(1234), completionNote = "내용\n여러 줄 \"따옴표\" 한글",
                aiFeedback = "피드백", aiFeedbackAt = now.plusSeconds(5), updatedAt = now.plusSeconds(9),
            )
        },
    )
    private val settings = listOf(
        RewardSettingEntity("2026-10", 250000, 5, 1000),
        RewardSettingEntity("2026-12", 250000, 3, 2000),
    )
    private val spends = listOf(
        SpendEntity(3, 1500, LocalDate.of(2026, 10, 3), "메모", now),
        SpendEntity(7, 500, LocalDate.of(2026, 12, 1), null, now.plusSeconds(1), kind = SpendKind.PREVIOUS),
    )

    private suspend fun populate() {
        db.todoDao().insertAll(todos)
        db.rewardDao().insertSettings(settings)
        db.rewardDao().insertSpends(spends)
        store.update(NotificationSettings(enabled = false, time = LocalTime.of(6, 45)))
    }

    private suspend fun wipe() {
        db.todoDao().clear()
        db.rewardDao().clearSettings()
        db.rewardDao().clearSpends()
        store.update(NotificationSettings())
    }

    @Test
    fun `내보내기 후 비우고 불러오면 모든 내용이 같다`() = runBlocking {
        populate()
        val text = service.export()
        wipe()
        service.replaceAll(text)

        assertEquals(todos, db.todoDao().all())
        assertEquals(settings, db.rewardDao().allSettings())
        assertEquals(spends, db.rewardDao().allSpends())
        assertEquals(NotificationSettings(false, LocalTime.of(6, 45)), store.current())
        assertEquals(listOf(NotificationSettings(false, LocalTime.of(6, 45))), scheduled)
    }

    @Test
    fun `불러오면 기존 데이터는 모두 사라지고 파일 내용으로 바뀐다`() = runBlocking {
        populate()
        val text = service.export()
        db.todoDao().insertAll(listOf(todo(100, "나중에 추가")))
        db.rewardDao().insertSpends(listOf(SpendEntity(50, 1, LocalDate.of(2026, 12, 2), null, now)))
        service.replaceAll(text)

        assertEquals(todos, db.todoDao().all())
        assertEquals(spends, db.rewardDao().allSpends())
    }

    @Test
    fun `빈 데이터도 왕복한다`() = runBlocking {
        val text = service.export()
        populate()
        service.replaceAll(text)
        assertTrue(db.todoDao().all().isEmpty())
        assertTrue(db.rewardDao().allSettings().isEmpty())
        assertTrue(db.rewardDao().allSpends().isEmpty())
        assertEquals(NotificationSettings(), store.current())
    }

    @Test
    fun `inspect는 개수와 exportedAt을 돌려준다`() = runBlocking {
        populate()
        assertEquals(BackupPreview(3, 2, "2026-12-14T01:00:00Z"), service.inspect(service.export()))
    }

    @Test
    fun `거절되는 파일은 기존 데이터와 알림 설정을 그대로 둔다`() = runBlocking {
        populate()
        val good = service.export()
        val bad = listOf(
            "", "{}", "{\"format\":\"x\"}", good.replace("\"version\": 2", "\"version\": 3"), good.dropLast(30),
            good.replace("\"title\"", "\"x\""),
        )
        for (text in bad) {
            try {
                service.replaceAll(text)
                fail("거절돼야 해요: $text")
            } catch (_: BackupException) {
            }
            try {
                service.inspect(text)
                fail("거절돼야 해요: $text")
            } catch (_: BackupException) {
            }
        }
        assertEquals(todos, db.todoDao().all())
        assertEquals(settings, db.rewardDao().allSettings())
        assertEquals(spends, db.rewardDao().allSpends())
        assertEquals(NotificationSettings(false, LocalTime.of(6, 45)), store.current())
        assertTrue(scheduled.isEmpty())
    }

    @Test
    fun `바꾸는 도중 예외가 나면 기존 데이터가 그대로다`() = runBlocking {
        populate()
        val text = service.export()
        // 사용 기록을 넣는 마지막 단계에서 실패하게 만든다. 앞서 비우고 넣은 것도 모두 되돌아가야 한다.
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_spend BEFORE INSERT ON reward_spends BEGIN SELECT RAISE(ABORT, 'boom'); END",
        )
        store.update(NotificationSettings(true, LocalTime.of(9, 0)))
        try {
            service.replaceAll(text)
            fail("예외가 나야 해요")
        } catch (e: Exception) {
            assertTrue(e !is BackupException)
        }
        assertEquals(todos, db.todoDao().all())
        assertEquals(settings, db.rewardDao().allSettings())
        assertEquals(spends, db.rewardDao().allSpends())
        assertEquals(NotificationSettings(true, LocalTime.of(9, 0)), store.current())
        assertTrue(scheduled.isEmpty())
    }

    @Test
    fun `커밋 뒤 알림 단계가 실패하면 데이터는 바뀌고 부분 성공을 알린다`() = runBlocking {
        populate()
        val text = service.export()
        wipe()
        val failing = BackupService(db, store, syncState, clock) { throw IllegalStateException("예약 실패") }
        assertEquals(ReplaceResult.NOTIFICATION_FAILED, failing.replaceAll(text))
        assertEquals(todos, db.todoDao().all())
        assertEquals(settings, db.rewardDao().allSettings())
        assertEquals(spends, db.rewardDao().allSpends())
        assertEquals(ReplaceResult.COMPLETE, service.replaceAll(text))
    }

    @Test
    fun `커밋 뒤 동기화 시각 초기화가 실패해도 복원은 성공으로 남고 부분 성공을 알린다`() = runBlocking {
        populate()
        val text = service.export()
        wipe()
        val brokenDataStore = PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "broken.preferences_pb") }
        val broken = object : SyncStateStore(brokenDataStore) {
            override suspend fun clear() = throw java.io.IOException("디스크 오류")
        }
        assertEquals(ReplaceResult.NOTIFICATION_FAILED, BackupService(db, store, broken, clock) { scheduled += it }.replaceAll(text))
        assertEquals(todos, db.todoDao().all())
        assertEquals(spends, db.rewardDao().allSpends())
        // 동기화 시각 단계가 실패해도 알림 설정은 적용된다.
        assertEquals(NotificationSettings(enabled = false, time = LocalTime.of(6, 45)), store.current())
        assertEquals(1, scheduled.size)
    }

    @Test
    fun `내보낸 파일에는 serverId가 없고 복원하면 서버 번호가 비워진다`() = runBlocking {
        populate()
        db.rewardDao().clearSpends()
        db.rewardDao().insertSpends(listOf(SpendEntity(3, 1500, LocalDate.of(2026, 10, 3), "메모", now, serverId = 99)))
        val text = service.export()
        assertTrue(!text.contains("serverId"))
        service.replaceAll(text)
        assertEquals(null, db.rewardDao().allSpends().single().serverId)
    }

    @Test
    fun `복원하면 삭제 기록과 마지막 동기화 시각이 비워진다`() = runBlocking {
        populate()
        val text = service.export()
        db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = "TODO", serverId = 5)))
        syncState.setLastSyncAt(now)
        service.replaceAll(text)
        assertTrue(db.syncDao().all().isEmpty())
        assertEquals(null, syncState.lastSyncAt())
    }

    @Test
    fun `v1 파일도 복원되고 사용 기록은 SPEND 로 들어간다`() = runBlocking {
        val v1 = """
            {"format": "seulgae-odyssey-app-backup", "version": 1, "exportedAt": "2026-12-14T02:00:00Z",
             "todos": [],
             "rewardSettings": [{"month": "2026-12", "monthlyLimit": 100000, "completionsPerReward": 5, "rewardAmount": 1000}],
             "spends": [{"id": 1, "amount": 500, "spentOn": "2026-12-10", "createdAt": "2026-12-10T03:00:00Z"}],
             "notification": {"enabled": true, "time": "08:00"}}
        """.trimIndent()
        service.replaceAll(v1)
        assertEquals(SpendKind.SPEND, db.rewardDao().allSpends().single().kind)
        assertEquals(250000, db.rewardDao().allSettings().single().monthlyLimit)
    }

    @Test
    fun `파일 이름은 시계의 날짜를 쓴다`() {
        assertEquals("odyssey-backup-2026-12-14.json", service.suggestedFileName())
    }
}
