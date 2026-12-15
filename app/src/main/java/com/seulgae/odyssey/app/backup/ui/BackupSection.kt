package com.seulgae.odyssey.app.backup.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.seulgae.odyssey.app.backup.BackupPreview
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 설정 화면 "데이터" 구역의 내용: 내보내기·불러오기 줄과 확인 창. 결과는 [snackbar]로 알린다. */
@Composable
fun BackupSection(vm: BackupViewModel, snackbar: SnackbarHostState) {
    val busy by vm.busy.collectAsState()
    val pending by vm.pending.collectAsState()

    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    // 위치를 고르지 않고 닫으면 uri가 null이다.
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        if (it != null) vm.export(it)
    }
    // 일부 파일 선택 창은 .json을 application/json이 아닌 형식으로 표시하므로 모두 보여 주고, 내용을 검사해 거른다.
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) vm.inspect(it)
    }

    ActionRow("내보내기", enabled = !busy) { exportLauncher.launch(vm.suggestedFileName()) }
    HorizontalDivider(color = OdysseyTokens.line)
    ActionRow("불러오기", enabled = !busy) { importLauncher.launch(arrayOf("*/*")) }

    pending?.let { p ->
        AlertDialog(
            onDismissRequest = vm::cancelImport,
            containerColor = OdysseyTokens.surface,
            title = { Text("불러오기") },
            text = {
                Text("${summaryLine(p.preview)}\n지금 데이터를 모두 지우고 이 파일로 바꿉니다.\n다음 서버 내보내기 때 모두 새 할 일로 올라가요.")
            },
            confirmButton = {
                TextButton(onClick = vm::confirmImport, enabled = !busy) {
                    Text("바꾸기", color = OdysseyTokens.danger)
                }
            },
            dismissButton = { TextButton(onClick = vm::cancelImport, enabled = !busy) { Text("취소") } },
        )
    }
}

@Composable
private fun ActionRow(label: String, enabled: Boolean, onClick: () -> Unit) {
    Text(
        label,
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        color = if (enabled) OdysseyTokens.text else OdysseyTokens.muted.copy(alpha = 0.6f),
        fontWeight = FontWeight.Medium,
    )
}

private val exportedAtFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

/** `할 일 N개, 사용 기록 M개 (내보낸 시각)`. 시각은 기기 시간대로 보여 준다. */
internal fun summaryLine(p: BackupPreview): String {
    val at = runCatching { exportedAtFormat.format(Instant.parse(p.exportedAt).atZone(ZoneId.systemDefault())) }
        .getOrDefault(p.exportedAt)
    return "할 일 ${p.todoCount}개, 사용 기록 ${p.spendCount}개 ($at)"
}
