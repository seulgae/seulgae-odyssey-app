package com.seulgae.odyssey.app.todo.ui

import androidx.compose.runtime.Composable

/** 오늘 To-do 화면. 오늘 마감이거나 밀린 할 일을 보여 준다. */
@Composable
fun TodayScreen(
    onOpenSettings: () -> Unit,
    onOpenFeedback: () -> Unit,
    onOpenImport: () -> Unit,
) = TodoListScreen(ListMode.TODAY, onOpenSettings, onOpenFeedback, onOpenImport)
