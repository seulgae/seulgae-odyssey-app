package com.seulgae.odyssey.app.reward.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.seulgae.odyssey.app.AppContainer
import com.seulgae.odyssey.app.reward.RewardCalculator
import com.seulgae.odyssey.app.reward.RewardSetting
import com.seulgae.odyssey.app.reward.RewardSummary
import com.seulgae.odyssey.app.reward.Spend
import com.seulgae.odyssey.app.reward.data.RewardRepository
import com.seulgae.odyssey.app.todo.Todo
import com.seulgae.odyssey.app.todo.data.TodoRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

/**
 * 적립 화면이 그리는 값. [summary]는 보고 있는 달에 적용할 설정이 없으면 null이다(설정 안내부터 보여 준다).
 * [setting]은 이번 달 기준 설정으로, 설정 폼의 초기값이다.
 */
data class RewardUiState(
    val loaded: Boolean,
    val today: LocalDate,
    val currentMonth: YearMonth,
    val month: YearMonth,
    val setting: RewardSetting?,
    val summary: RewardSummary?,
    val canGoPrevious: Boolean,
    val canGoNext: Boolean,
    /** 기록·저장이 진행 중이면 true. 이 동안 버튼을 막는다. */
    val busy: Boolean,
)

/**
 * 적립 탭의 상태와 동작. 완료 건수는 할 일 저장소에서, 설정·사용 기록은 적립 저장소에서 구한다.
 * "오늘"은 [clock]에서 구하며 화면이 다시 보일 때 [refreshToday]로 갱신한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RewardViewModel(
    private val rewards: RewardRepository,
    private val todos: TodoRepository,
    private val clock: Clock,
) : ViewModel() {

    private val today = MutableStateFlow(LocalDate.now(clock))

    /** 사용자가 고른 달. null이면 이번 달을 따라간다. */
    private val selected = MutableStateFlow<YearMonth?>(null)
    private val busy = MutableStateFlow(false)

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private val initial = today.value.let {
        RewardUiState(false, it, YearMonth.from(it), YearMonth.from(it), null, null, false, false, false)
    }

    val state: StateFlow<RewardUiState> = combine(today, selected) { day, sel ->
        val current = YearMonth.from(day)
        Triple(day, current, sel ?: current)
    }.flatMapLatest { (day, current, month) ->
        combine(rewards.observeSettings(), todos.observeAll(), rewards.observeSpends(month), busy) { settings, all, spends, isBusy ->
            build(day, current, month, settings, all, spends, isBusy)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private fun build(
        day: LocalDate,
        current: YearMonth,
        month: YearMonth,
        settings: List<RewardSetting>,
        all: List<Todo>,
        spends: List<Spend>,
        isBusy: Boolean,
    ): RewardUiState {
        val first = RewardCalculator.firstBrowsableMonth(settings)
        val setting = RewardCalculator.settingFor(month, settings)
        val summary = setting?.let {
            RewardCalculator.summarize(month, current, it, all.mapNotNull { t -> t.completedAt.takeIf { t.completed } }, spends, clock.zone)
        }
        return RewardUiState(
            loaded = true,
            today = day,
            currentMonth = current,
            month = month,
            setting = RewardCalculator.settingFor(current, settings),
            summary = summary,
            canGoPrevious = first != null && month > first,
            canGoNext = month < current,
            busy = isBusy,
        )
    }

    /** 화면이 다시 보일 때 부른다. 날짜가 바뀌었으면 "오늘"과 "이번 달"을 새로 구한다. */
    fun refreshToday() = today.update { LocalDate.now(clock) }

    fun previousMonth() = move(-1)

    fun nextMonth() = move(1)

    private fun move(offset: Long) {
        val s = state.value
        if (offset < 0 && !s.canGoPrevious || offset > 0 && !s.canGoNext) return
        val target = s.month.plusMonths(offset)
        selected.value = if (target == s.currentMonth) null else target
    }

    fun clearError() {
        _error.value = null
    }

    /**
     * 사용 기록을 더한다. 진행 중이면 무시한다. 성공하면 [onDone]을 부른다.
     * 남은 금액과 보고 있는 달은 지금 화면 상태에서 가져온다.
     */
    fun addSpend(amount: Int, spentOn: LocalDate, memo: String?, onDone: () -> Unit): Job? {
        val s = state.value
        val summary = s.summary ?: return null
        return guarded(onDone) {
            require(YearMonth.from(spentOn) == summary.month) { "사용한 날을 확인해 주세요" }
            rewards.addSpend(amount, spentOn, memo, summary.available)
        }
    }

    fun updateSpend(id: Long, amount: Int, spentOn: LocalDate, memo: String?, onDone: () -> Unit): Job? {
        val summary = state.value.summary ?: return null
        return guarded(onDone) { rewards.updateSpend(id, amount, spentOn, memo, summary.available) }
    }

    fun deleteSpend(id: Long): Job? = guarded {
        rewards.deleteSpend(id)
    }

    fun saveSetting(monthlyLimit: Int, completionsPerReward: Int, rewardAmount: Int, onDone: () -> Unit): Job? =
        guarded(onDone) { rewards.saveSetting(monthlyLimit, completionsPerReward, rewardAmount) }

    /** busy 표시를 동기적으로 먼저 올려 연타로 두 번 실행되는 것을 막는다. */
    private fun guarded(onDone: () -> Unit = {}, block: suspend () -> Unit): Job? {
        if (!busy.compareAndSet(expect = false, update = true)) return null
        return viewModelScope.launch {
            try {
                block()
                onDone()
            } catch (e: IllegalArgumentException) {
                _error.value = e.message ?: "처리하지 못했어요"
            } catch (e: IllegalStateException) {
                _error.value = e.message ?: "처리하지 못했어요"
            } finally {
                busy.value = false
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                RewardViewModel(container.rewardRepository, container.todoRepository, container.clock) as T
        }
    }
}
