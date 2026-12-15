package com.seulgae.odyssey.app.sync

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.reward.SpendKind
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.reward.data.SpendEntity
import com.seulgae.odyssey.app.sync.data.SyncDeletionEntity
import com.seulgae.odyssey.app.sync.net.ApiError
import com.seulgae.odyssey.app.sync.net.OdysseyApi
import com.seulgae.odyssey.app.sync.net.SessionStore
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.data.TodoEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 SQLite 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class SyncServiceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val now = Instant.parse("2026-12-14T01:00:00Z")
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope
    private lateinit var db: AppDatabase
    private lateinit var state: SyncStateStore
    private lateinit var service: SyncService
    private var currentLogin: String? = "me"

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        server = MockWebServer()
        server.start()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val session = SessionStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "session.preferences_pb") })
        state = SyncStateStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "sync.preferences_pb") })
        val api = OdysseyApi(server.url("/"), OdysseyApi.defaultClient(), session)
        service = SyncService(db, api, state, clock) { currentLogin }
    }

    @After
    fun tearDown() {
        runCatching { server.close() }
        db.close()
        scope.cancel()
    }

    private fun todo(title: String, serverId: Long? = null, due: LocalDate? = null) = TodoEntity(
        title = title, memo = null, dueDate = due, priority = Priority.MEDIUM, completed = false, completedAt = null,
        held = false, holdReason = null, heldAt = null, completionNote = null, aiFeedback = null, aiFeedbackAt = null,
        createdAt = now, updatedAt = now, serverId = serverId,
    )

    private fun csrf() = MockResponse.Builder().code(204).addHeader("Set-Cookie", "XSRF-TOKEN=c1; Path=/").build()
    private fun json(code: Int, body: String) = MockResponse.Builder().code(code)
        .addHeader("Content-Type", "application/json").body(body).build()

    private val snapshotBody = """
        {"serverTime":"2026-12-14T12:00:00+09:00","monthlyLimit":250000,
         "todos":[{"id":11,"title":"서버 할 일","memo":"m","dueDate":"2026-12-20","priority":"HIGH","completed":true,
                   "completedAt":"2026-12-13T05:00:00Z","createdAt":"2026-12-01T00:00:00Z","updatedAt":"2026-12-13T05:00:00Z"}],
         "rewardSettings":[{"month":"2026-12","completionsPerReward":3,"rewardAmount":5000}],
         "spends":[{"id":21,"amount":7000,"spentOn":"2026-12-10","kind":"PREVIOUS","memo":"전달"}]}
    """.trimIndent()

    @Test
    fun `불러오기는 할 일 설정 사용 기록을 교체하고 서버 번호와 종류를 채우며 삭제 기록을 비운다`() = runBlocking {
        db.todoDao().insert(todo("폰 할 일", serverId = 5))
        db.rewardDao().upsertSetting(RewardSettingEntity("2026-11", 250000, 2, 1000))
        db.rewardDao().insertSpend(SpendEntity(amount = 100, spentOn = LocalDate.of(2026, 12, 1), memo = null, createdAt = now))
        db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = SyncDeletionEntity.TODO, serverId = 99)))
        server.enqueue(json(200, snapshotBody))

        val (snapshot, preview) = service.prepareImport()
        assertEquals(1, preview.todos)
        assertEquals(1, preview.localOnlyTodos)
        service.import(snapshot)

        val todos = db.todoDao().all()
        assertEquals(1, todos.size)
        assertEquals("서버 할 일", todos[0].title)
        assertEquals(11L, todos[0].serverId)
        assertEquals(Priority.HIGH, todos[0].priority)
        assertTrue(todos[0].completed)
        assertEquals(LocalDate.of(2026, 12, 20), todos[0].dueDate)
        assertEquals(Instant.parse("2026-12-13T05:00:00Z"), todos[0].completedAt)
        val settings = db.rewardDao().allSettings()
        assertEquals(listOf(RewardSettingEntity("2026-12", 250000, 3, 5000)), settings)
        val spends = db.rewardDao().allSpends()
        assertEquals(1, spends.size)
        assertEquals(21L, spends[0].serverId)
        assertEquals(SpendKind.PREVIOUS, spends[0].kind)
        assertEquals("전달", spends[0].memo)
        assertTrue(db.syncDao().all().isEmpty())
        assertEquals(Instant.parse("2026-12-14T03:00:00Z"), state.lastSyncAt())
        assertEquals("me", state.loginId())
    }

    @Test
    fun `내보내기는 받은 서버 번호를 저장하고 보낸 삭제 기록만 비운다`() = runBlocking {
        val a = db.todoDao().insert(todo("새 할 일"))
        val b = db.todoDao().insert(todo("서버 할 일", serverId = 11))
        val s = db.rewardDao().insertSpend(SpendEntity(amount = 500, spentOn = LocalDate.of(2026, 12, 2), memo = null, createdAt = now))
        db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = SyncDeletionEntity.TODO, serverId = 11 + 100)))
        server.enqueue(json(200, snapshotBody))
        val plan = service.prepareExport()
        // 계획을 만든 뒤 새 삭제 기록이 생겨도 남아야 한다.
        db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = SyncDeletionEntity.SPEND, serverId = 777)))
        server.takeRequest()
        server.enqueue(csrf())
        server.enqueue(json(200, """{"todoIds":{"t:$a":31,"t:$b":11},"spendIds":{"s:$s":41},"serverTime":"2026-12-14T11:00:00+09:00"}"""))

        val result = service.export(plan)

        assertEquals(31L, db.todoDao().get(a)!!.serverId)
        assertEquals(11L, db.todoDao().get(b)!!.serverId)
        assertEquals(41L, db.rewardDao().getSpend(s)!!.serverId)
        assertEquals(listOf(SyncDeletionEntity.SPEND to 777L), db.syncDao().all().map { it.kind to it.serverId })
        assertEquals(Instant.parse("2026-12-14T02:00:00Z"), state.lastSyncAt())
        assertEquals(plan.created, result.created)
        assertEquals(0, result.removedBecauseDeletedOnWeb)
    }

    @Test
    fun `짝지은 할 일에도 받은 서버 번호가 저장된다`() = runBlocking {
        val a = db.todoDao().insert(todo("서버 할 일", due = LocalDate.of(2026, 12, 20)))
        server.enqueue(json(200, snapshotBody))
        val plan = service.prepareExport()
        assertEquals(mapOf("t:$a" to 11L), plan.pairings)
        server.enqueue(csrf())
        server.enqueue(json(200, """{"todoIds":{"t:$a":11},"serverTime":"2026-12-14T11:00:00+09:00"}"""))
        service.export(plan)
        assertEquals(11L, db.todoDao().get(a)!!.serverId)
    }

    @Test
    fun `웹에서 지워진 행은 로컬에서 삭제 기록 없이 지운다`() = runBlocking {
        val a = db.todoDao().insert(todo("웹에서 지움", serverId = 50))
        val keep = db.todoDao().insert(todo("남김", serverId = 11))
        val s = db.rewardDao().insertSpend(SpendEntity(amount = 500, spentOn = LocalDate.of(2026, 12, 2), memo = null, createdAt = now, serverId = 60))
        server.enqueue(json(200, snapshotBody))
        val plan = service.prepareExport()
        server.enqueue(csrf())
        server.enqueue(json(200, """{"todoIds":{"t:$keep":11},"missingTodos":["t:$a"],"missingSpends":["s:$s"],"serverTime":"2026-12-14T11:00:00+09:00"}"""))

        val result = service.export(plan)

        assertNull(db.todoDao().get(a))
        assertEquals(listOf(keep), db.todoDao().all().map { it.id })
        assertNull(db.rewardDao().getSpend(s))
        assertTrue(db.syncDao().all().isEmpty())
        assertEquals(1, result.removedBecauseDeletedOnWeb)
        assertEquals(1, result.removedSpends)
    }

    @Test
    fun `apply가 400이면 로컬은 그대로다`() = runBlocking {
        val a = db.todoDao().insert(todo("새 할 일"))
        db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = SyncDeletionEntity.TODO, serverId = 99)))
        server.enqueue(json(200, snapshotBody))
        val plan = service.prepareExport()
        server.enqueue(csrf())
        server.enqueue(json(400, """{"detail":"월 합계를 넘었어요."}"""))

        try {
            service.export(plan)
            fail()
        } catch (e: ApiError.Rejected) {
            assertEquals("월 합계를 넘었어요.", e.message)
        }
        assertNull(db.todoDao().get(a)!!.serverId)
        assertEquals(1, db.syncDao().all().size)
        assertNull(state.lastSyncAt())
    }

    @Test
    fun `apply가 401이면 Unauthorized가 전파되고 로컬은 그대로다`() = runBlocking {
        val a = db.todoDao().insert(todo("새 할 일"))
        server.enqueue(json(200, snapshotBody))
        val plan = service.prepareExport()
        server.enqueue(csrf())
        server.enqueue(json(401, "{}"))

        try {
            service.export(plan)
            fail()
        } catch (e: ApiError.Unauthorized) {
        }
        assertNull(db.todoDao().get(a)!!.serverId)
        assertNull(state.lastSyncAt())
    }

    @Test
    fun `서버 시각이 깨졌거나 없어도 서버 번호와 삭제 기록은 반영되고 마지막 동기화 시각은 그대로다`() = runBlocking {
        val old = Instant.parse("2026-12-01T00:00:00Z")
        state.setLastSyncAt(old)
        for (body in listOf("""{"todoIds":{"t:%d":31},"serverTime":"엉망"}""", """{"todoIds":{"t:%d":31}}""")) {
            val a = db.todoDao().insert(todo("새 할 일"))
            db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = SyncDeletionEntity.TODO, serverId = 99)))
            server.enqueue(json(200, snapshotBody))
            val plan = service.prepareExport()
            if (body.contains("엉망")) server.enqueue(csrf()) // 쿠키는 한 번만 받는다.
            server.enqueue(json(200, body.format(a)))
            service.export(plan)
            assertEquals(31L, db.todoDao().get(a)!!.serverId)
            assertTrue(db.syncDao().all().isEmpty())
            assertEquals(old, state.lastSyncAt())
            db.todoDao().deleteByIds(listOf(a))
        }
    }

    @Test
    fun `확인 중 폰에서 지운 새 행은 서버 사본을 지우도록 삭제 기록을 남긴다`() = runBlocking {
        val a = db.todoDao().insert(todo("새 할 일"))
        val s = db.rewardDao().insertSpend(SpendEntity(amount = 500, spentOn = LocalDate.of(2026, 12, 2), memo = null, createdAt = now))
        server.enqueue(json(200, snapshotBody))
        val plan = service.prepareExport()
        db.todoDao().deleteRecording(listOf(a)) // serverId가 없어 기록이 남지 않는다.
        db.rewardDao().deleteSpendRecording(s)
        server.enqueue(csrf())
        server.enqueue(json(200, """{"todoIds":{"t:$a":31},"spendIds":{"s:$s":41},"serverTime":"2026-12-14T11:00:00+09:00"}"""))

        service.export(plan)

        assertEquals(
            setOf(SyncDeletionEntity.TODO to 31L, SyncDeletionEntity.SPEND to 41L),
            db.syncDao().all().map { it.kind to it.serverId }.toSet(),
        )
    }

    @Test
    fun 짝지은_할_일이_확인_중_웹에서_지워져도_폰에서는_지우지_않는다() = runBlocking {
        val a = db.todoDao().insert(todo("서버 할 일", due = LocalDate.of(2026, 12, 20)))
        server.enqueue(json(200, snapshotBody))
        val plan = service.prepareExport()
        assertEquals(mapOf("t:$a" to 11L), plan.pairings)
        server.enqueue(csrf())
        server.enqueue(json(200, """{"missingTodos":["t:$a"],"serverTime":"2026-12-14T11:00:00+09:00"}"""))

        val result = service.export(plan)

        assertNull(db.todoDao().get(a)!!.serverId)
        assertEquals(0, result.removedBecauseDeletedOnWeb)
    }

    @Test
    fun 다른_계정으로_로그인하면_서버_번호와_삭제_기록과_마지막_시각을_비운다() = runBlocking {
        state.setLoginId("old")
        state.setLastSyncAt(Instant.parse("2026-12-14T01:00:00Z"))
        val t = db.todoDao().insert(todo("할 일", serverId = 5))
        val s = db.rewardDao().insertSpend(SpendEntity(amount = 500, spentOn = LocalDate.of(2026, 12, 2), memo = null, createdAt = now, serverId = 9))
        db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = SyncDeletionEntity.TODO, serverId = 99)))

        service.onLoggedIn("new")

        assertNull(db.todoDao().get(t)!!.serverId)
        assertNull(db.rewardDao().getSpend(s)!!.serverId)
        assertTrue(db.syncDao().all().isEmpty())
        assertNull(state.lastSyncAt())
        assertEquals("new", state.loginId())
    }

    @Test
    fun 같은_계정이거나_처음_기록하는_로그인은_아무것도_지우지_않는다() = runBlocking {
        val t = db.todoDao().insert(todo("할 일", serverId = 5))
        val at = Instant.parse("2026-12-14T01:00:00Z")
        state.setLastSyncAt(at)

        service.onLoggedIn("a") // 저장된 계정이 없다
        assertEquals(5L, db.todoDao().get(t)!!.serverId)
        assertEquals("a", state.loginId())
        service.onLoggedIn("a")
        assertEquals(5L, db.todoDao().get(t)!!.serverId)
        assertEquals(at, state.lastSyncAt())
    }
}
