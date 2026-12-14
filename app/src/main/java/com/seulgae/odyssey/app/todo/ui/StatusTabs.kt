package com.seulgae.odyssey.app.todo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.seulgae.odyssey.app.todo.TodoFilter
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens

/** 진행 중 / 보류 / 오늘 완료 / 완료 / 전체 탭. 각 탭에 개수를 함께 보여 준다. */
@Composable
fun StatusTabs(
    filter: TodoFilter,
    counts: Map<TodoFilter, Int>,
    onSelect: (TodoFilter) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TodoFilter.entries.forEach { f ->
            val selected = f == filter
            Row(
                modifier = Modifier
                    .heightIn(min = 42.dp)
                    .clip(RoundedCornerShape(OdysseyTokens.blockRadius))
                    .background(if (selected) OdysseyTokens.accentSoft else androidx.compose.ui.graphics.Color.Transparent)
                    .selectable(selected = selected, enabled = enabled, role = Role.Tab) { onSelect(f) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    f.label,
                    color = if (selected) OdysseyTokens.accentInk else OdysseyTokens.muted,
                    fontWeight = FontWeight.SemiBold,
                    style = androidx.compose.material3.MaterialTheme.typography.labelLarge,
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    (counts[f] ?: 0).toString(),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(OdysseyTokens.surfaceSoft)
                        .padding(horizontal = 5.dp),
                    color = if (selected) OdysseyTokens.accentInk else OdysseyTokens.muted,
                    fontWeight = FontWeight.Bold,
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}
