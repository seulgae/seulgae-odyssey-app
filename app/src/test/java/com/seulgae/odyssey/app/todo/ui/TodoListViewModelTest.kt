package com.seulgae.odyssey.app.todo.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.todo.Period
import com.seulgae.odyssey.app.todo.PeriodView
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.TodoFilter
import com.seulgae.odyssey.app.todo.data.TodoDraft
import com.seulgae.odyssey.app.todo.data.TodoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** 시각을 바꿀 수 있는 테스트용 시계. */
private class MutableClock(var now: Instant, private val zone: ZoneId = ZoneOffset.UTC) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)
    override fun instant(): Instant = now
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 SQLite 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class TodoListViewModelTest {
    private val monday = LocalDate.of(2026, 12, 14)
    private lateinit var clock: MutableClock
    private lateinit var db: AppDatabase
    private lateinit var repo: TodoRepository

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        clock = MutableClock(Instant.parse("2026-12-14T01:00:00Z"))
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = TodoRepository(db.todoDao(), db, clock)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun add(title: String, due: LocalDate?, priority: Priority = Priority.MEDIUM): Long =
        repo.create(TodoDraft(title, null, due, priority))

    /** 오늘(월) 기준 데이터: 진행 중 2(어제 마감 B, 오늘 마감 A), 보류 1, 오늘 완료 1, 범위 밖 2. */
    private fun seedToday() = runBlocking {
        add("A", monday)
        add("B", monday.minusDays(1))
        val d = add("D", monday)
        repo.setCompleted(d, true)
        val g = add("G", monday)
        repo.hold(g, "기다리는 중")
        add("E", monday.plusDays(1))
        add("F", null)
    }

    private fun newVm(mode: ListMode) = TodoListViewModel(mode, repo, clock)

    private suspend fun TodoListViewModel.await(predicate: (TodoListState) -> Boolean): TodoListState =
        withTimeout(5_000) { state.first(predicate) }

    @Test
    fun `오늘 모드는 오늘 목록에 필터를 적용하고 기본 탭은 진행 중이다`() = runBlocking {
        seedToday()
        val vm = newVm(ListMode.TODAY)
        val s = vm.await { it.counts[TodoFilter.ALL] == 4 }

        assertEquals(TodoFilter.OPEN, s.filter)
        assertEquals(listOf("B", "A"), s.items.map { it.title })
        assertEquals(
            mapOf(
                TodoFilter.OPEN to 2, TodoFilter.HELD to 1, TodoFilter.DONE_TODAY to 1,
                TodoFilter.DONE to 1, TodoFilter.ALL to 4,
            ),
            s.counts,
        )
        assertNull(s.period)
        assertNull(s.selection)

        vm.setFilter(TodoFilter.HELD)
        assertEquals(listOf("G"), vm.await { it.filter == TodoFilter.HELD }.items.map { it.title })
    }

    @Test
    fun `플래너 주간 보기는 이동과 이번 주 복귀가 되고 마감 없는 할 일은 뺀다`() = runBlocking {
        seedToday()
        val prevWeek = add("지난주", monday.minusDays(3))
        val vm = newVm(ListMode.PLANNER)
        vm.await { it.counts[TodoFilter.ALL] == 7 }

        vm.setFilter(TodoFilter.ALL)
        val all = vm.await { it.filter == TodoFilter.ALL }
        assertNull(all.period)
        assertTrue(all.items.any { it.title == "F" })

        vm.setView(PeriodView.WEEK)
        val week = vm.await { it.view == PeriodView.WEEK }
        assertEquals(Period(monday, monday.plusDays(6)), week.period)
        assertTrue(week.items.none { it.title == "F" })
        assertTrue(week.items.none { it.id == prevWeek })

        vm.move(-1)
        val prev = vm.await { it.period?.start == monday.minusDays(7) }
        assertEquals(Period(monday.minusDays(7), monday.minusDays(1)), prev.period)
        assertEquals(setOf("지난주", "B"), prev.items.map { it.title }.toSet())

        vm.goToCurrent()
        assertEquals(monday, vm.await { it.period?.start == monday }.period?.start)
    }

    @Test
    fun `선택 모드에서 현재 탭 전체 선택과 해제와 삭제가 된다`() = runBlocking {
        seedToday()
        val vm = newVm(ListMode.PLANNER)
        vm.await { it.counts[TodoFilter.ALL] == 6 }
        vm.setView(PeriodView.ALL)

        vm.startSelection()
        assertEquals(emptySet<Long>(), vm.await { it.selection != null }.selection)

        vm.toggleSelectVisible()
        val selected = vm.await { it.selection?.isNotEmpty() == true }
        assertEquals(selected.items.map { it.id }.toSet(), selected.selection)
        assertEquals(4, selected.selection?.size) // A, B, E, F

        vm.toggleSelectVisible()
        assertEquals(emptySet<Long>(), vm.await { it.selection?.isEmpty() == true }.selection)

        vm.toggleSelectVisible()
        vm.await { it.selection?.size == 4 }
        vm.deleteSelected().join()
        val after = vm.await { it.counts[TodoFilter.ALL] == 2 }
        assertNull(after.selection)
        assertTrue(after.items.isEmpty())
    }

    @Test
    fun `날짜가 바뀐 뒤 refreshToday 하면 새 날짜로 다시 계산한다`() = runBlocking {
        val a = add("A", monday)
        val x = add("X", monday)
        repo.setCompleted(x, true)
        val y = add("Y", monday.plusDays(1))
        repo.setCompleted(y, true) // 어제(월) 완료, 마감은 화요일
        val vm = newVm(ListMode.TODAY)
        val before = vm.await { it.counts[TodoFilter.ALL] == 2 }
        assertEquals(monday, before.today)
        assertEquals(1, before.counts[TodoFilter.DONE_TODAY])

        clock.now = Instant.parse("2026-12-15T10:00:00Z")
        vm.refreshToday()

        val after = vm.await { it.today == monday.plusDays(1) }
        // 어제 마감한 미완료 A는 그대로 보이고, 어제 완료한 Y는 오늘 완료에서 빠진다.
        assertEquals(listOf(a), after.items.map { it.id })
        assertEquals(0, after.counts[TodoFilter.DONE_TODAY])
        assertEquals(1, after.counts[TodoFilter.DONE])
        assertEquals(1, after.counts[TodoFilter.OPEN])
    }

    @Test
    fun `저장소가 예상 못 한 예외를 던지면 공통 문구를 올리고 성공 콜백은 부르지 않는다`() = runBlocking {
        val vm = TodoListViewModel(ListMode.TODAY, repo, clock)
        db.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_insert BEFORE INSERT ON todos BEGIN SELECT RAISE(ABORT, 'boom'); END",
        )

        vm.create(TodoDraft("A", null, null, Priority.MEDIUM)).join()

        assertEquals(com.seulgae.odyssey.app.common.GENERIC_ERROR, vm.error.value)
        assertEquals(0, repo.all().size)
    }

    @Test
    fun `보류 저장이 실패하면 onDone을 부르지 않고 성공하면 부른다`() = runBlocking {
        val vm = TodoListViewModel(ListMode.TODAY, repo, clock)
        val id = repo.create(TodoDraft("A", null, null, Priority.MEDIUM))
        var done = 0

        vm.hold(id, " ") { done++ }.join() // 빈 사유는 저장소가 거절한다
        assertEquals(0, done)
        assertTrue(vm.error.value != null)

        vm.hold(id, "사유") { done++ }.join()
        assertEquals(1, done)
        assertNull(vm.error.value)
    }
}
