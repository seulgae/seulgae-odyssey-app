package com.seulgae.odyssey.app.ai.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.common.GENERIC_ERROR
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.data.TodoDraft
import com.seulgae.odyssey.app.todo.data.TodoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 SQLite 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class FeedbackViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TodoRepository
    private val clock = Clock.fixed(Instant.parse("2026-12-14T01:00:00Z"), ZoneOffset.UTC)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = TodoRepository(db.todoDao(), db, clock)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun 저장소가_예상_못_한_예외를_던지면_공통_문구를_결과로_올린다() = runBlocking {
        val id = repo.create(TodoDraft("A", null, null, Priority.MEDIUM))
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_update BEFORE UPDATE ON todos BEGIN SELECT RAISE(ABORT, 'boom'); END",
        )
        val vm = FeedbackViewModel(repo, clock, "")

        vm.apply("""{"feedbacks":[{"todoId":$id,"feedback":"잘했어요"}]}""")
        withTimeout(10_000) { while (vm.result.value == null) delay(10) }

        val result = vm.result.value
        assertEquals(PasteResult.Failed(listOf(GENERIC_ERROR)), result)
    }
}
