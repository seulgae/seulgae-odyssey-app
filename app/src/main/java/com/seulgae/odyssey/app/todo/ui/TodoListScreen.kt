package com.seulgae.odyssey.app.todo.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.seulgae.odyssey.app.OdysseyApp
import com.seulgae.odyssey.app.todo.PeriodView
import com.seulgae.odyssey.app.todo.Todo
import com.seulgae.odyssey.app.todo.TodoFilter
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 등록·수정 시트가 무엇을 다루는지. 화면을 돌려도 유지되도록 [FORM_NONE]·[FORM_NEW]·[FORM_EDIT] 숫자로 저장한다. */
private const val FORM_NONE = 0
private const val FORM_NEW = 1
private const val FORM_EDIT = 2

private val MonthDay = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)

/**
 * 오늘·플래너가 함께 쓰는 목록 화면. [mode]에 따라 제목과 기간 보기, 선택 삭제가 달라진다.
 * 화면이 다시 보일 때마다 "오늘"을 새로 구해 날짜가 바뀐 뒤에도 목록이 맞는다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoListScreen(
    mode: ListMode,
    onOpenSettings: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenImport: () -> Unit,
) {
    val container = (LocalContext.current.applicationContext as OdysseyApp).container
    val vm: TodoListViewModel = viewModel(
        key = mode.name,
        factory = TodoListViewModel.factory(mode, container),
    )
    val state by vm.state.collectAsStateWithLifecycle()
    val error by vm.error.collectAsState()
    val zone = container.clock.zone
    val snackbar = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshToday() }
    var detailId by rememberSaveable { mutableStateOf<Long?>(null) }
    var form by rememberSaveable { mutableStateOf(FORM_NONE) }
    // 상세 시트가 열려 있으면 오류는 시트 안에 보여 주고, 그 밖의 오류만 스낵바로 알린다.
    val detailOpen = detailId != null && form == FORM_NONE
    LaunchedEffect(error, detailOpen) {
        if (!detailOpen) {
            error?.let {
                snackbar.showSnackbar(it)
                vm.clearError()
            }
        }
    }
    // 수정·삭제 대상은 상세 시트의 할 일(detailId)이므로 종류만 저장하고 내용은 최신 상태에서 다시 구한다.
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmDeleteSelected by rememberSaveable { mutableStateOf(false) }

    val selection = state.selection
    val selecting = selection != null

    Scaffold(
        containerColor = OdysseyTokens.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(if (mode == ListMode.TODAY) "오늘 To-do List" else "일정 플래너") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "설정")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onOpenFeedback, modifier = Modifier.weight(1f)) { Text("AI 피드백") }
                    Button(onClick = { form = FORM_NEW }, modifier = Modifier.weight(1f)) { Text("할 일 추가") }
                }
            }

            if (mode == ListMode.PLANNER) {
                item {
                    PeriodCard(
                        view = state.view,
                        periodLabel = periodLabel(state),
                        enabled = !selecting,
                        onView = vm::setView,
                        onMove = vm::move,
                        onCurrent = vm::goToCurrent,
                    )
                }
            }

            item {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(6.dp)) {
                        StatusTabs(
                            filter = state.filter,
                            counts = state.counts,
                            onSelect = vm::setFilter,
                            modifier = Modifier.weight(1f),
                        )
                        if (mode == ListMode.PLANNER && !selecting) {
                            TextButton(
                                onClick = vm::startSelection,
                                enabled = (state.counts[TodoFilter.ALL] ?: 0) > 0,
                            ) { Text("선택 삭제") }
                        }
                    }
                }
            }

            if (selection != null) {
                item {
                    val allSelected = state.items.isNotEmpty() && selection.containsAll(state.items.map { it.id })
                    SelectionBar(
                        count = selection.size,
                        allSelected = allSelected,
                        hasVisible = state.items.isNotEmpty(),
                        canDelete = selection.isNotEmpty(),
                        onToggleVisible = vm::toggleSelectVisible,
                        onCancel = vm::cancelSelection,
                        onDelete = { confirmDeleteSelected = true },
                    )
                }
            }

            if (state.items.isEmpty()) {
                item { EmptyCard(mode, state.period != null, state.filter) }
            } else {
                items(state.items, key = { it.id }) { todo ->
                    TodoItemRow(
                        todo = todo,
                        today = state.today,
                        zone = zone,
                        selecting = selecting,
                        selected = selection?.contains(todo.id) == true,
                        onToggleComplete = { vm.toggleComplete(todo) },
                        onOpen = { detailId = todo.id },
                        onToggleSelect = { vm.toggleSelect(todo.id) },
                    )
                }
            }
        }
    }

    val detail by remember(detailId) {
        detailId?.let { vm.observe(it) } ?: kotlinx.coroutines.flow.flowOf(null)
    }.collectAsStateWithLifecycle(initialValue = null)

    detail?.let { todo ->
        if (form == FORM_NONE) {
            TodoDetailSheet(
                todo = todo,
                today = state.today,
                zone = zone,
                onClose = {
                    detailId = null
                    vm.clearError()
                },
                onEdit = { form = FORM_EDIT },
                onDelete = { confirmDelete = true },
                onHold = { reason, done -> vm.hold(todo.id, reason, done) },
                onRelease = { vm.release(todo.id) },
                onSaveNote = { note, done -> vm.saveNote(todo.id, note, done) },
                error = error,
            )
        }
    }

    val formTodo = detail
    if (form == FORM_NEW || (form == FORM_EDIT && formTodo != null)) {
        TodoFormSheet(
            todo = if (form == FORM_EDIT) formTodo else null,
            // 오늘 화면에서 추가하면 마감일 기본값은 오늘이다.
            defaultDueDate = if (mode == ListMode.TODAY) state.today else null,
            onClose = { form = FORM_NONE },
            onSave = { draft ->
                if (form == FORM_EDIT && formTodo != null) vm.update(formTodo.id, draft) else vm.create(draft)
                form = FORM_NONE
            },
            onOpenImport = {
                form = FORM_NONE
                onOpenImport()
            },
        )
    }

    val deleteTarget = detail
    if (confirmDelete && deleteTarget != null) {
        ConfirmDeleteDialog(
            message = "'${deleteTarget.title}' 할 일을 삭제할까요? 되돌릴 수 없어요.",
            onConfirm = {
                vm.delete(deleteTarget.id)
                confirmDelete = false
                detailId = null
            },
            onDismiss = { confirmDelete = false },
        )
    }

    if (confirmDeleteSelected) {
        ConfirmDeleteDialog(
            message = "선택한 할 일 ${selection?.size ?: 0}개를 삭제할까요? 되돌릴 수 없어요.",
            onConfirm = {
                vm.deleteSelected()
                confirmDeleteSelected = false
            },
            onDismiss = { confirmDeleteSelected = false },
        )
    }
}

private fun periodLabel(state: TodoListState): String? {
    val period = state.period ?: return null
    return when (state.view) {
        PeriodView.WEEK ->
            "${period.start.year}년 ${period.start.format(MonthDay)} ~ ${period.end.format(MonthDay)}"
        PeriodView.MONTH -> "${period.start.year}년 ${period.start.monthValue}월"
        PeriodView.ALL -> null
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(OdysseyTokens.cardRadius),
        color = OdysseyTokens.surface,
        border = BorderStroke(OdysseyTokens.cardBorder, OdysseyTokens.line),
        content = content,
    )
}

@Composable
private fun PeriodCard(
    view: PeriodView,
    periodLabel: String?,
    enabled: Boolean,
    onView: (PeriodView) -> Unit,
    onMove: (Int) -> Unit,
    onCurrent: () -> Unit,
) {
    Card {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val options = listOf(PeriodView.ALL to "전체 기간", PeriodView.WEEK to "주간", PeriodView.MONTH to "월간")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (v, label) ->
                    SegmentedButton(
                        selected = v == view,
                        onClick = { onView(v) },
                        enabled = enabled,
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                    ) { Text(label) }
                }
            }
            if (periodLabel != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onMove(-1) }, enabled = enabled) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "이전 기간")
                    }
                    Text(
                        periodLabel,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    IconButton(onClick = { onMove(1) }, enabled = enabled) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "다음 기간")
                    }
                    TextButton(onClick = onCurrent, enabled = enabled) {
                        Text(if (view == PeriodView.WEEK) "이번 주" else "이번 달")
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    allSelected: Boolean,
    hasVisible: Boolean,
    canDelete: Boolean,
    onToggleVisible: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(OdysseyTokens.blockRadius),
        color = OdysseyTokens.dangerSoft,
        border = BorderStroke(1.dp, OdysseyTokens.dangerLine),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${count}개 선택됨", color = OdysseyTokens.danger, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onToggleVisible, enabled = hasVisible) {
                    Text(if (allSelected) "현재 탭 선택 해제" else "현재 탭 전체 선택")
                }
                TextButton(onClick = onCancel) { Text("취소") }
                Button(
                    onClick = onDelete,
                    enabled = canDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = OdysseyTokens.danger),
                ) { Text("삭제") }
            }
        }
    }
}

@Composable
private fun EmptyCard(mode: ListMode, hasPeriod: Boolean, filter: TodoFilter) {
    val title = when {
        mode == ListMode.TODAY -> "오늘 해야 할 일이 없어요"
        hasPeriod -> "이 기간에 해당하는 할 일이 없어요"
        filter == TodoFilter.HELD -> "보류한 할 일이 없어요"
        filter == TodoFilter.DONE_TODAY -> "오늘 완료한 할 일이 없어요"
        filter == TodoFilter.DONE -> "완료한 할 일이 없어요"
        else -> "할 일이 없어요"
    }
    Card {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
            if (mode == ListMode.PLANNER && hasPeriod) {
                Text(
                    "주간·월간 보기에는 마감일이 있는 할 일이 표시돼요.",
                    color = OdysseyTokens.muted,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun ConfirmDeleteDialog(message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = OdysseyTokens.danger),
            ) { Text("삭제") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
        containerColor = OdysseyTokens.surface,
    )
}
