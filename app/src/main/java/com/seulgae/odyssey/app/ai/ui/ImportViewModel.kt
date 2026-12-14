package com.seulgae.odyssey.app.ai.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.seulgae.odyssey.app.AppContainer
import com.seulgae.odyssey.app.common.userAction
import com.seulgae.odyssey.app.ai.ImportApplier
import com.seulgae.odyssey.app.ai.ImportPlanner
import com.seulgae.odyssey.app.ai.ImportRow
import com.seulgae.odyssey.app.ai.PasteException
import com.seulgae.odyssey.app.todo.data.TodoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 한 번에 넣기 화면의 미리보기 상태. */
sealed interface ImportPreview {
    data class Ready(val rows: List<ImportRow>) : ImportPreview
    data class Failed(val errors: List<String>) : ImportPreview
}

/** 한 번에 넣기 화면의 상태. [prompt]는 assets의 프롬프트 템플릿 본문이다. */
class ImportViewModel(
    private val repo: TodoRepository,
    val prompt: String,
) : ViewModel() {
    private val applier = ImportApplier(repo)

    private val _preview = MutableStateFlow<ImportPreview?>(null)
    val preview: StateFlow<ImportPreview?> = _preview

    private val _applied = MutableStateFlow<Int?>(null)
    val applied: StateFlow<Int?> = _applied

    /** 미리보기·반영이 시작될 때마다 올린다. 낡은 미리보기 결과를 버리는 데 쓴다. */
    private var generation = 0

    private val _applying = MutableStateFlow(false)

    /** 반영 중이면 true. 이 동안 미리보기·반영은 무시한다. */
    val applying: StateFlow<Boolean> = _applying

    /** 붙여넣은 내용이 바뀌면 이전 미리보기는 더 이상 맞지 않는다. */
    fun clearPreview() {
        _preview.value = null
    }

    fun clearApplied() {
        _applied.value = null
    }

    /** [raw]를 기존 할 일과 견줘 미리보기를 만든다. */
    fun preview(raw: String) {
        if (_applying.value) return
        val mine = ++generation
        viewModelScope.launch {
            var failure: List<String>? = null
            val result = userAction({ failure = listOf(it) }) {
                try {
                    ImportPreview.Ready(ImportPlanner.plan(raw, repo.all()))
                } catch (e: PasteException) {
                    ImportPreview.Failed(e.errors)
                }
            } ?: ImportPreview.Failed(failure.orEmpty())
            // 그 사이 새 미리보기나 반영이 시작됐다면 이 결과는 낡았으니 올리지 않는다.
            if (mine == generation && !_applying.value) _preview.value = result
        }
    }

    /**
     * 미리보기를 저장한다. 두 번 눌러도 한 번만 저장하도록 미리보기를 먼저 비운 뒤 시작한다.
     * 그 사이 할 일이 사라졌다면 아무것도 저장하지 않고 오류로 보여 준다.
     */
    fun apply() {
        if (_applying.value) return
        val ready = _preview.value as? ImportPreview.Ready ?: return
        generation++
        _applying.value = true
        _preview.value = null
        viewModelScope.launch {
            try {
                userAction({ _preview.value = ImportPreview.Failed(listOf("$it. 다시 미리보기를 눌러 주세요")) }) {
                    _applied.value = applier.apply(ready.rows)
                }
            } finally {
                _applying.value = false
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val template = container.context.assets.open("prompts/todo.md")
                        .bufferedReader(Charsets.UTF_8).use { it.readText() }
                    return ImportViewModel(container.todoRepository, template) as T
                }
            }
    }
}
