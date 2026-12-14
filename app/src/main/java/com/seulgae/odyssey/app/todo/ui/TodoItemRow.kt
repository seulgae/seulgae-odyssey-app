package com.seulgae.odyssey.app.todo.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.seulgae.odyssey.app.todo.DateLabels
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.Todo
import com.seulgae.odyssey.app.todo.Tone
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import java.time.LocalDate
import java.time.ZoneId

/** 보류·D-day·중요 같은 작은 배지. */
@Composable
fun TodoChip(label: String, color: Color, background: Color, border: Color? = null) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = background,
        border = border?.let { BorderStroke(1.dp, it) },
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            color = color,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/**
 * 할 일 한 줄. 일반 모드에서는 완료 체크박스가 오른쪽에, 선택 모드에서는 선택 체크박스가 왼쪽에 있고
 * 선택된 행은 연한 빨강으로 칠한다.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodoItemRow(
    todo: Todo,
    today: LocalDate,
    zone: ZoneId,
    selecting: Boolean,
    selected: Boolean,
    onToggleComplete: () -> Unit,
    onOpen: () -> Unit,
    onToggleSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val heldNow = todo.held && !todo.completed
    val dDay = if (todo.completed) null else DateLabels.dDay(todo.dueDate, today)
    val showImportant = todo.priority == Priority.HIGH && !todo.completed
    val doneAt = if (todo.completed && todo.completedAt != null) {
        DateLabels.doneAt(todo.completedAt, today, zone)
    } else {
        null
    }
    val rowColor = if (selected) OdysseyTokens.dangerSoft else OdysseyTokens.surface
    val borderColor = if (selected) OdysseyTokens.dangerLine else OdysseyTokens.line

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(OdysseyTokens.blockRadius),
        color = rowColor,
        border = BorderStroke(OdysseyTokens.cardBorder, borderColor),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, end = 4.dp)) {
            if (selecting) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.semantics { contentDescription = "${todo.title} 삭제 대상 선택" },
                    colors = CheckboxDefaults.colors(checkedColor = OdysseyTokens.danger),
                )
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = if (selecting) onToggleSelect else onOpen)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    todo.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.Bold,
                    color = if (todo.completed) OdysseyTokens.muted else OdysseyTokens.text,
                    textDecoration = if (todo.completed) TextDecoration.LineThrough else null,
                    style = MaterialTheme.typography.bodyLarge,
                )
                if (!todo.memo.isNullOrBlank()) {
                    Text(
                        todo.memo,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = OdysseyTokens.muted,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (heldNow || dDay != null || doneAt != null || showImportant) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (heldNow) {
                            TodoChip("보류", OdysseyTokens.warning, OdysseyTokens.warningSoft)
                        }
                        if (dDay != null) {
                            when (dDay.tone) {
                                Tone.NORMAL -> TodoChip(dDay.label, OdysseyTokens.muted, OdysseyTokens.surface, OdysseyTokens.line)
                                Tone.WARNING -> TodoChip(dDay.label, OdysseyTokens.warning, OdysseyTokens.warningSoft)
                                Tone.DANGER -> TodoChip(dDay.label, OdysseyTokens.danger, OdysseyTokens.dangerSoft)
                            }
                        }
                        if (heldNow && !todo.holdReason.isNullOrBlank()) {
                            Text(
                                todo.holdReason,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = OdysseyTokens.muted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (doneAt != null) {
                            Text("$doneAt 완료", color = OdysseyTokens.muted, style = MaterialTheme.typography.bodySmall)
                        }
                        if (showImportant) {
                            TodoChip("중요", OdysseyTokens.danger, OdysseyTokens.dangerSoft)
                        }
                    }
                }
            }
            if (!selecting) {
                Checkbox(
                    checked = todo.completed,
                    onCheckedChange = { onToggleComplete() },
                    modifier = Modifier.semantics { contentDescription = "${todo.title} 완료" },
                    colors = CheckboxDefaults.colors(checkedColor = OdysseyTokens.success),
                )
            }
        }
    }
}

