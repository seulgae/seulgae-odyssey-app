package com.seulgae.odyssey.app.todo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.seulgae.odyssey.app.todo.DateLabels
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 마감일 표시용: 2026년 12월 14일 (월) */
internal val DueDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", Locale.KOREAN)

private fun statusLabel(todo: Todo, today: LocalDate, zone: ZoneId): String = when {
    todo.completed -> todo.completedAt?.let { "완료 (${DateLabels.doneAt(it, today, zone)})" } ?: "완료"
    todo.held -> todo.heldAt?.let { "보류 (${DateLabels.doneAt(it, today, zone)}부터)" } ?: "보류"
    else -> "진행 중"
}

/**
 * 할 일 상세. 진행 중이면 사유를 적고 보류, 보류 중이면 해제, 완료면 완료 내용을 기록한다.
 * 삭제 확인은 호출한 쪽이 맡는다([onDelete]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoDetailSheet(
    todo: Todo,
    today: LocalDate,
    zone: ZoneId,
    onClose: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onHold: (String, onDone: () -> Unit) -> Unit,
    onRelease: () -> Unit,
    onSaveNote: (String, onDone: () -> Unit) -> Unit,
    /** 마지막 동작이 실패했을 때 시트 안에 보여 줄 문구. */
    error: String? = null,
) {
    var holding by rememberSaveable(todo.id) { mutableStateOf(false) }
    var reason by rememberSaveable(todo.id) { mutableStateOf("") }
    var note by rememberSaveable(todo.id) { mutableStateOf(todo.completionNote.orEmpty()) }
    var noteSaved by rememberSaveable(todo.id) { mutableStateOf(false) }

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
            Text("할 일 상세", style = MaterialTheme.typography.labelLarge, color = OdysseyTokens.muted)
            Text(todo.title, style = MaterialTheme.typography.titleLarge)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DetailRow("상태", statusLabel(todo, today, zone))
                if (todo.held && !todo.completed) DetailRow("보류 사유", todo.holdReason.orEmpty())
                DetailRow("마감일", todo.dueDate?.format(DueDateFormat) ?: "없음")
                DetailRow("중요도", todo.priority.label)
                DetailRow("메모", todo.memo?.takeIf { it.isNotBlank() } ?: "없음")
            }

            if (!todo.completed && !todo.held && !holding) {
                OutlinedButton(onClick = { holding = true }) { Text("보류하기") }
            }
            if (!todo.completed && !todo.held && holding) {
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it.take(500) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("보류 사유") },
                    placeholder = { Text("예: 로그인 개편이랑 같이 해야 해서 보류") },
                    minLines = 2,
                    supportingText = { Text("${reason.length}/500") },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { holding = false }) { Text("취소") }
                    Button(
                        onClick = {
                            onHold(reason.trim()) {
                                holding = false
                                reason = ""
                            }
                        },
                        enabled = reason.isNotBlank(),
                    ) { Text("보류") }
                }
            }
            if (!todo.completed && todo.held) {
                OutlinedButton(onClick = onRelease) { Text("보류 해제") }
            }

            if (todo.completed) {
                OutlinedTextField(
                    value = note,
                    onValueChange = {
                        note = it.take(2000)
                        noteSaved = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("완료 내용") },
                    placeholder = { Text("무엇을 어떻게 했는지, 막혔던 점이나 배운 점을 적어 두면 AI 피드백에 쓰여요.") },
                    minLines = 3,
                    maxLines = 10,
                    supportingText = { Text("${note.length}/2000") },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (noteSaved) {
                        Text("저장했어요", color = OdysseyTokens.accent, style = MaterialTheme.typography.bodySmall)
                        Box(Modifier.width(8.dp))
                    }
                    Button(
                        onClick = {
                            onSaveNote(note) { noteSaved = true }
                        },
                        enabled = note != todo.completionNote.orEmpty(),
                    ) { Text("완료 내용 저장") }
                }
            }

            if (!todo.aiFeedback.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(OdysseyTokens.accentSoft, RoundedCornerShape(OdysseyTokens.blockRadius))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("AI 피드백", color = OdysseyTokens.accentInk, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                    Text(todo.aiFeedback, style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (error != null) {
                Text(error, color = OdysseyTokens.danger, style = MaterialTheme.typography.bodyMedium)
            }

            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.textButtonColors(contentColor = OdysseyTokens.danger),
                ) { Text("삭제") }
                Box(Modifier.weight(1f))
                TextButton(onClick = onClose) { Text("닫기") }
                Button(onClick = onEdit) { Text("수정") }
            }
        }
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, modifier = Modifier.width(64.dp), color = OdysseyTokens.muted, style = MaterialTheme.typography.bodyMedium)
        Text(value, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

/** 중요도 선택에 쓰는 순서. */
internal val PriorityOrder = listOf(Priority.LOW, Priority.MEDIUM, Priority.HIGH)
