package com.seulgae.odyssey.app.sync.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 설정 화면 "서버 연결" 구역: 로그인 폼 또는 내보내기·불러오기 줄과 확인 창. 결과는 [snackbar]로 알린다. */
@Composable
fun ServerSyncSection(vm: ServerSyncViewModel, snackbar: SnackbarHostState) {
    val loginId by vm.loginId.collectAsState()
    val lastSyncAt by vm.lastSyncAt.collectAsState()
    val busy by vm.busy.collectAsState()
    val pending by vm.pending.collectAsState()

    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val id = loginId
    if (id == null) {
        LoginForm(busy, onLogin = vm::login)
    } else {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${id}로 연결됨", fontWeight = FontWeight.Medium)
            Text(
                lastSyncAt?.let { "마지막 주고받은 시각 ${formatLastSync(it)}" } ?: "아직 주고받은 적 없음",
                fontSize = 13.sp,
                color = OdysseyTokens.muted,
            )
        }
        HorizontalDivider(color = OdysseyTokens.line)
        ActionRow("서버로 내보내기", enabled = !busy, onClick = vm::requestExport)
        HorizontalDivider(color = OdysseyTokens.line)
        ActionRow("서버에서 불러오기", enabled = !busy, onClick = vm::requestImport)
        HorizontalDivider(color = OdysseyTokens.line)
        ActionRow("로그아웃", enabled = !busy, onClick = vm::logout)
    }

    pending?.let { p ->
        val (title, body, confirmLabel) = when (p) {
            is PendingSync.Export -> Triple("서버로 내보내기", exportConfirmText(p.plan), "내보내기")
            is PendingSync.Import -> Triple("서버에서 불러오기", importConfirmText(p.preview), "바꾸기")
        }
        AlertDialog(
            onDismissRequest = vm::cancel,
            containerColor = OdysseyTokens.surface,
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                TextButton(onClick = vm::confirm, enabled = !busy) {
                    Text(confirmLabel, color = if (p is PendingSync.Import) OdysseyTokens.danger else OdysseyTokens.accentInk)
                }
            },
            dismissButton = { TextButton(onClick = vm::cancel, enabled = !busy) { Text("취소") } },
        )
    }
}

@Composable
private fun LoginForm(busy: Boolean, onLogin: (String, String) -> Unit) {
    var loginId by rememberSaveable { mutableStateOf("") }
    // 비밀번호는 저장 상태(화면 회전·프로세스 복원)에 남기지 않는다.
    var password by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = loginId, onValueChange = { loginId = it }, label = { Text("아이디") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it }, label = { Text("비밀번호") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        OutlinedButton(
            enabled = !busy && loginId.isNotBlank() && password.isNotEmpty(),
            onClick = {
                onLogin(loginId, password)
                password = ""
            },
        ) { Text("로그인") }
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

private val lastSyncFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)

/** 기기 시간대로 보여 준다. */
internal fun formatLastSync(at: Instant): String = lastSyncFormat.format(at.atZone(ZoneId.systemDefault()))
