package com.seulgae.odyssey.app.todo.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.seulgae.odyssey.app.AppContainer
import com.seulgae.odyssey.app.common.userAction
import com.seulgae.odyssey.app.todo.Period
import com.seulgae.odyssey.app.todo.PeriodView
import com.seulgae.odyssey.app.todo.Todo
import com.seulgae.odyssey.app.todo.TodoFilter
import com.seulgae.odyssey.app.todo.TodoRules
import com.seulgae.odyssey.app.todo.data.TodoDraft
import com.seulgae.odyssey.app.todo.data.TodoRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

/** 같은 화면 구성을 쓰는 두 목록. */
enum class ListMode { TODAY, PLANNER }

/**
 * 목록 화면이 그리는 모든 값.
 * [period]는 플래너의 주간·월간 보기에서만 값이 있고, [selection]은 선택 삭제 모드일 때만 null이 아니다.
 */
data class TodoListState(
    val today: LocalDate,
    val filter: TodoFilter,
    val view: PeriodView,
    val anchor: LocalDate,
    val period: Period?,
    val counts: Map<TodoFilter, Int>,
    val items: List<Todo>,
    val selection: Set<Long>?,
)

/**
 * 오늘·플래너 화면의 상태를 만든다. "오늘"은 항상 [clock]에서 구하며,
 * 화면이 다시 보일 때 [refreshToday]로 갱신해야 날짜가 바뀐 뒤에도 목록이 맞는다.
 */
class TodoListViewModel(
    private val mode: ListMode,
    private val repo: TodoRepository,
    private val clock: Clock,
) : ViewModel() {

    private data class Params(
        val today: LocalDate,
        val filter: TodoFilter = TodoFilter.OPEN,
        val view: PeriodView = PeriodView.ALL,
        val anchor: LocalDate = today,
        /** 기준일이 항상 "오늘"이 속한 기간을 따라가는지(날짜가 바뀌면 같이 넘어간다). */
        val followToday: Boolean = true,
        val selection: Set<Long>? = null,
    )

    private val params = MutableStateFlow(Params(today = LocalDate.now(clock)))

    /** 저장소 변경 오류 등 사용자에게 알릴 문구. 보여 준 뒤 [clearError]로 지운다. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    val state: StateFlow<TodoListState> = combine(repo.observeAll(), params) { todos, p -> build(todos, p) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), build(emptyList(), params.value))

    private fun build(todos: List<Todo>, p: Params): TodoListState {
        val zone = clock.zone
        val period = if (mode == ListMode.PLANNER) TodoRules.periodOf(p.anchor, p.view) else null
        val base = when (mode) {
            ListMode.TODAY -> TodoRules.todayList(todos, p.today)
            ListMode.PLANNER -> TodoRules.inPeriod(todos, period)
        }
        val items = TodoRules.sorted(base.filter { p.filter.matches(it, p.today, zone) })
        return TodoListState(
            today = p.today,
            filter = p.filter,
            view = p.view,
            anchor = p.anchor,
            period = period,
            counts = TodoRules.counts(base, p.today, zone),
            items = items,
            selection = p.selection,
        )
    }

    fun setFilter(f: TodoFilter) = params.update { it.copy(filter = f) }

    fun setView(v: PeriodView) = params.update { withFollow(it.copy(view = v)) }

    /** 보고 있는 주·달을 [offset]만큼 옮긴다. 전체 기간에서는 아무 일도 없다. */
    fun move(offset: Int) = params.update { p ->
        val moved = TodoRules.periodOf(p.anchor, p.view, offset) ?: return@update p
        withFollow(p.copy(anchor = moved.start))
    }

    /** 이번 주·이번 달로 돌아온다. */
    fun goToCurrent() = params.update { it.copy(anchor = it.today, followToday = true) }

    /** 화면이 다시 보일 때 부른다. 날짜가 바뀌었으면 "오늘"을 새로 구한다. */
    fun refreshToday() = params.update { p ->
        val now = LocalDate.now(clock)
        if (now == p.today) p else p.copy(today = now, anchor = if (p.followToday) now else p.anchor)
    }

    private fun withFollow(p: Params): Params = p.copy(
        followToday = TodoRules.periodOf(p.anchor, p.view) == TodoRules.periodOf(p.today, p.view),
    )

    fun toggleComplete(todo: Todo): Job = launchAction { repo.setCompleted(todo.id, !todo.completed) }

    fun startSelection() = params.update { it.copy(selection = emptySet()) }

    fun toggleSelect(id: Long) = params.update { p ->
        val current = p.selection ?: return@update p
        p.copy(selection = if (id in current) current - id else current + id)
    }

    /** 현재 탭에 보이는 항목을 모두 선택하고, 이미 모두 선택돼 있으면 모두 해제한다. */
    fun toggleSelectVisible() {
        val visible = state.value.items.map { it.id }.toSet()
        params.update { p ->
            val current = p.selection ?: return@update p
            p.copy(selection = if (visible.isNotEmpty() && current.containsAll(visible)) current - visible else current + visible)
        }
    }

    fun cancelSelection() = params.update { it.copy(selection = null) }

    fun deleteSelected(): Job {
        val ids = params.value.selection.orEmpty()
        return launchAction {
            repo.deleteAll(ids)
            params.update { it.copy(selection = null) }
        }
    }

    // --- 상세·등록 시트가 쓰는 위임 함수 ---

    /** 시트가 최신 상태를 보여 줄 수 있도록 한 건을 계속 관찰한다. */
    fun observe(id: Long): Flow<Todo?> = repo.observeAll().map { list -> list.firstOrNull { it.id == id } }

    fun create(draft: TodoDraft): Job = launchAction { repo.create(draft) }

    fun update(id: Long, draft: TodoDraft): Job = launchAction { repo.update(id, draft) }

    fun delete(id: Long): Job = launchAction { repo.delete(id) }

    fun hold(id: Long, reason: String, onDone: () -> Unit = {}): Job =
        launchAction(onDone) { repo.hold(id, reason.trim()) }

    fun release(id: Long): Job = launchAction { repo.release(id) }

    fun saveNote(id: Long, note: String, onDone: () -> Unit = {}): Job =
        launchAction(onDone) { repo.saveCompletionNote(id, note) }

    fun clearError() {
        _error.value = null
    }

    /** 성공했을 때만 [onDone]을 부른다. 실패하면 [error]에 문구를 올린다. */
    private fun launchAction(onDone: () -> Unit = {}, block: suspend () -> Unit): Job = viewModelScope.launch {
        _error.value = null
        if (userAction({ _error.value = it }, block) != null) onDone()
    }

    companion object {
        /** [AppContainer]로 ViewModel을 만드는 팩토리. */
        fun factory(mode: ListMode, container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    TodoListViewModel(mode, container.todoRepository, container.clock) as T
            }
    }
}
