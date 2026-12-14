package com.seulgae.odyssey.app.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.seulgae.odyssey.app.AppContainer
import com.seulgae.odyssey.app.common.userAction
import com.seulgae.odyssey.app.ai.FeedbackParser
import com.seulgae.odyssey.app.ai.FeedbackPrompt
import com.seulgae.odyssey.app.ai.FeedbackPromptResult
import com.seulgae.odyssey.app.ai.PasteException
import com.seulgae.odyssey.app.todo.data.TodoRepository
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

/** 붙여넣은 답변을 반영한 결과. */
sealed interface PasteResult {
    data class Applied(val count: Int) : PasteResult
    data class Failed(val errors: List<String>) : PasteResult
}

/**
 * 하루 회고 화면의 상태. [template]은 assets의 프롬프트 템플릿 본문이다.
 * "오늘"은 [clock]에서 구하며 화면이 다시 보일 때 [refreshToday]로 갱신한다.
 */
class FeedbackViewModel(
    private val repo: TodoRepository,
    private val clock: Clock,
    private val template: String,
) : ViewModel() {

    private val today = MutableStateFlow(LocalDate.now(clock))

    /** 지금 보여 줄 프롬프트와 대상 건수. */
    val prompt: StateFlow<FeedbackPromptResult?> =
        combine(repo.observeAll(), today) { todos, day ->
            FeedbackPrompt.build(template, todos, day, clock.zone)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _result = MutableStateFlow<PasteResult?>(null)
    val result: StateFlow<PasteResult?> = _result

    fun refreshToday() = today.update { LocalDate.now(clock) }

    fun clearResult() {
        _result.value = null
    }

    /** [raw]를 검증해 맞으면 피드백을 저장하고, 아니면 오류 목록을 [result]에 올린다. */
    fun apply(raw: String) {
        viewModelScope.launch {
            var failure: List<String>? = null
            val applied = userAction({ failure = listOf(it) }) {
                try {
                    val ids = repo.all().map { it.id }.toSet()
                    val feedbacks = FeedbackParser.parse(raw, ids)
                    repo.saveFeedbacks(feedbacks)
                    PasteResult.Applied(feedbacks.size)
                } catch (e: PasteException) {
                    PasteResult.Failed(e.errors)
                }
            }
            _result.value = applied ?: PasteResult.Failed(failure.orEmpty())
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val template = container.context.assets.open("prompts/todo-feedback.md")
                        .bufferedReader(Charsets.UTF_8).use { it.readText() }
                    return FeedbackViewModel(container.todoRepository, container.clock, template) as T
                }
            }
    }
}
