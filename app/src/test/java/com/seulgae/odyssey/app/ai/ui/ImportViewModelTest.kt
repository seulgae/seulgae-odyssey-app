package com.seulgae.odyssey.app.ai.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.common.GENERIC_ERROR
import com.seulgae.odyssey.app.data.AppDatabase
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
class ImportViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TodoRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = TodoRepository(db.todoDao(), db, Clock.fixed(Instant.parse("2026-12-14T01:00:00Z"), ZoneOffset.UTC))
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun 반영을_연달아_두_번_눌러도_한_번만_저장된다() = runBlocking {
        val vm = ImportViewModel(repo, "")
        vm.preview("""{"todos":[{"title":"A"},{"title":"B"}]}""")
        withTimeout(10_000) { while (vm.preview.value == null) delay(10) }

        vm.apply()
        vm.apply()
        withTimeout(10_000) { while (vm.applied.value == null) delay(10) }
        delay(200)

        assertEquals(2, repo.all().size)
        assertEquals(2, vm.applied.value)
    }

    @Test
    fun 저장소가_예상_못_한_예외를_던지면_공통_문구로_보여_주고_앱은_죽지_않는다() = runBlocking {
        val vm = ImportViewModel(repo, "")
        vm.preview("""{"todos":[{"title":"A"}]}""")
        withTimeout(10_000) { while (vm.preview.value == null) delay(10) }
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_insert BEFORE INSERT ON todos BEGIN SELECT RAISE(ABORT, 'boom'); END",
        )

        vm.apply()
        withTimeout(10_000) { while (vm.preview.value == null) delay(10) }

        val failed = vm.preview.value as ImportPreview.Failed
        assertEquals("$GENERIC_ERROR. 다시 미리보기를 눌러 주세요", failed.errors.single())
        assertEquals(false, vm.applying.value)
        assertEquals(0, repo.all().size)
    }

    @Test
    fun 반영_중에_미리보기와_반영을_다시_눌러도_중복_저장되지_않는다() = runBlocking {
        val vm = ImportViewModel(repo, "")
        val raw = """{"todos":[{"title":"A"},{"title":"B"}]}"""
        vm.preview(raw)
        withTimeout(10_000) { while (vm.preview.value == null) delay(10) }

        vm.apply()
        vm.preview(raw)
        vm.apply()
        withTimeout(10_000) { while (vm.applied.value == null) delay(10) }
        delay(200)

        assertEquals(2, repo.all().size)
        assertEquals(false, vm.applying.value)
    }

    @Test
    fun 진행_중이던_미리보기는_반영이_시작되면_결과를_올리지_않는다() = runBlocking {
        val vm = ImportViewModel(repo, "")
        val raw = """{"todos":[{"title":"A"},{"title":"B"}]}"""
        vm.preview(raw)
        withTimeout(10_000) { while (vm.preview.value == null) delay(10) }

        vm.preview(raw) // 아직 끝나지 않은 미리보기
        vm.apply()
        withTimeout(10_000) { while (vm.applied.value == null) delay(10) }
        delay(300)

        assertEquals(null, vm.preview.value)
        assertEquals(2, repo.all().size)
    }
}
