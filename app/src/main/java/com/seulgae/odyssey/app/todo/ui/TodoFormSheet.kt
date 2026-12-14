package com.seulgae.odyssey.app.todo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import com.seulgae.odyssey.app.todo.data.TodoDraft
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 할 일 등록·수정 양식. [todo]가 null이면 등록이며 마감일은 [defaultDueDate]로 시작한다.
 * 등록일 때만 "AI로 한 번에 넣기"([onOpenImport])를 보여 준다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoFormSheet(
    todo: Todo?,
    defaultDueDate: LocalDate?,
    onClose: () -> Unit,
    onSave: (TodoDraft) -> Unit,
    onOpenImport: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf(todo?.title.orEmpty()) }
    var memo by rememberSaveable { mutableStateOf(todo?.memo.orEmpty()) }
    var due by rememberSaveable { mutableStateOf(if (todo != null) todo.dueDate else defaultDueDate) }
    var priority by rememberSaveable { mutableStateOf(todo?.priority ?: Priority.MEDIUM) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = OdysseyTokens.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (todo == null) "할 일 추가" else "할 일 수정",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (todo == null) {
                    OutlinedButton(onClick = onOpenImport) { Text("AI로 한 번에 넣기") }
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(200) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("할 일") },
                singleLine = true,
                supportingText = { Text("${title.length}/200") },
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("마감일", style = MaterialTheme.typography.labelMedium, color = OdysseyTokens.muted)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.weight(1f)) {
                        Text(due?.format(DueDateFormat) ?: "마감일 선택")
                    }
                    if (due != null) TextButton(onClick = { due = null }) { Text("지우기") }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("중요도", style = MaterialTheme.typography.labelMedium, color = OdysseyTokens.muted)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    PriorityOrder.forEachIndexed { index, p ->
                        SegmentedButton(
                            selected = p == priority,
                            onClick = { priority = p },
                            shape = SegmentedButtonDefaults.itemShape(index, PriorityOrder.size),
                        ) { Text(p.label) }
                    }
                }
            }

            OutlinedTextField(
                value = memo,
                onValueChange = { memo = it.take(2000) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("메모") },
                minLines = 3,
                maxLines = 8,
                supportingText = { Text("${memo.length}/2000") },
            )

            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onClose) { Text("취소") }
                Button(
                    onClick = {
                        onSave(
                            TodoDraft(
                                title = title.trim(),
                                memo = memo.takeIf { it.isNotBlank() },
                                dueDate = due,
                                priority = priority,
                            ),
                        )
                    },
                    enabled = title.isNotBlank(),
                ) { Text("저장") }
            }
        }
    }

    if (pickingDate) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = due?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            due = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        }
                        pickingDate = false
                    },
                ) { Text("확인") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("취소") } },
        ) {
            DatePicker(state = pickerState)
        }
    }
}
