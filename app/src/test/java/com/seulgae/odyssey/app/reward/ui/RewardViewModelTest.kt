package com.seulgae.odyssey.app.reward.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.reward.data.RewardRepository
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.data.TodoDraft
import com.seulgae.odyssey.app.todo.data.TodoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 SQLite 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class RewardViewModelTest {
    private lateinit var db: AppDatabase
    private lateinit var rewards: RewardRepository
    private lateinit var todos: TodoRepository
    private lateinit var vm: RewardViewModel
    private val dec = YearMonth.of(2026, 12)

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val clock = Clock.fixed(Instant.parse("2026-12-14T01:00:00Z"), ZoneOffset.UTC)
        rewards = RewardRepository(db.rewardDao(), clock)
        todos = TodoRepository(db.todoDao(), db, clock)
        vm = RewardViewModel(rewards, todos, clock)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    private suspend fun awaitSummary(predicate: (com.seulgae.odyssey.app.reward.RewardSummary) -> Boolean) =
        withTimeout(10_000) { vm.state.first { it.summary?.let(predicate) == true }.summary!! }

    @Test
    fun 설정이_없으면_요약이_없고_저장_연타는_한_번만_처리된다() = runBlocking {
        assertNull(vm.state.first { it.loaded }.summary)

        assertNotNull(vm.saveSetting(100_000, 3, 5_000) {})
        assertNull(vm.saveSetting(1, 1, 1) {})
        awaitSummary { true }
        withTimeout(10_000) { while (vm.state.value.busy) delay(10) }
        assertEquals(100_000, vm.state.value.setting?.monthlyLimit)
    }

    @Test
    fun 사용_기록_연타는_한_번만_저장되고_남은_금액을_넘으면_오류를_올린다() = runBlocking {
        rewards.saveSetting(100_000, 3, 5_000)
        repeat(3) { todos.create(TodoDraft("할 일 $it", null, null, Priority.MEDIUM), completed = true) }
        awaitSummary { it.available == 5_000 }

        val day = LocalDate.of(2026, 12, 14)
        assertNotNull(vm.addSpend(2_000, day, null) {})
        assertNull(vm.addSpend(2_000, day, null) {})
        val after = awaitSummary { it.spent == 2_000 }
        assertEquals(1, after.spends.size)
        withTimeout(10_000) { while (vm.state.value.busy) delay(10) }

        vm.addSpend(3_001, day, null) {}
        withTimeout(10_000) { while (vm.error.value == null) delay(10) }
        assertEquals("남은 금액 안에서만 기록할 수 있어요", vm.error.value)
    }

    @Test
    fun 월_이동은_처음_설정한_달부터_이번_달까지만_되고_이번_달로_돌아오면_따라간다() = runBlocking {
        db.rewardDao().upsertSetting(RewardSettingEntity("2026-10", 100_000, 3, 5_000))
        db.rewardDao().upsertSetting(RewardSettingEntity("2026-12", 100_000, 2, 5_000))
        awaitSummary { true }
        assertEquals(true, vm.state.value.canGoPrevious)
        assertEquals(false, vm.state.value.canGoNext)

        vm.previousMonth()
        awaitMonth(YearMonth.of(2026, 11))
        assertEquals(3, vm.state.value.summary!!.setting.completionsPerReward) // 11월은 10월 설정
        vm.previousMonth()
        awaitMonth(YearMonth.of(2026, 10))
        assertEquals(false, vm.state.value.canGoPrevious)
        vm.previousMonth() // 더 거슬러 가지 않는다
        assertEquals(YearMonth.of(2026, 10), vm.state.value.month)

        vm.nextMonth()
        awaitMonth(YearMonth.of(2026, 11))
        vm.nextMonth()
        awaitMonth(dec)
        assertEquals(false, vm.state.value.canGoNext)
        vm.nextMonth() // 이번 달 다음은 없다
        assertEquals(dec, vm.state.value.month)
    }

    @Test
    fun 완료를_해제해_적립이_사용보다_적어지면_남은_금액_0이고_새_기록은_막힌다() = runBlocking {
        rewards.saveSetting(100_000, 3, 5_000)
        val ids = List(6) { todos.create(TodoDraft("할 일 $it", null, null, Priority.MEDIUM), completed = true) }
        awaitSummary { it.available == 10_000 }
        val day = LocalDate.of(2026, 12, 14)
        vm.addSpend(10_000, day, null) {}
        awaitSummary { it.spent == 10_000 }
        withTimeout(10_000) { while (vm.state.value.busy) delay(10) }

        todos.setCompleted(ids[0], false)
        todos.setCompleted(ids[1], false)
        val after = awaitSummary { it.completed == 4 }
        assertEquals(5_000, after.earned)
        assertEquals(0, after.available)

        vm.addSpend(1, day, null) {}
        withTimeout(10_000) { while (vm.error.value == null) delay(10) }
        assertEquals("남은 금액 안에서만 기록할 수 있어요", vm.error.value)
    }

    private suspend fun awaitMonth(month: YearMonth) =
        withTimeout(10_000) { vm.state.first { it.month == month && it.summary?.month == month } }
}
