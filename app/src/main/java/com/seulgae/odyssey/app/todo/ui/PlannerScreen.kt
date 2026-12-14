package com.seulgae.odyssey.app.todo.ui

import androidx.compose.runtime.Composable

/** 일정 플래너 화면. 전체 기간·주간·월간 보기와 선택 삭제를 쓸 수 있다. */
@Composable
fun PlannerScreen(
    onOpenSettings: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenImport: () -> Unit,
) = TodoListScreen(ListMode.PLANNER, onOpenSettings, onOpenFeedback, onOpenImport)
