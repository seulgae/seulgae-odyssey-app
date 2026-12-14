package com.seulgae.odyssey.app.ai.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.seulgae.odyssey.app.OdysseyApp
import com.seulgae.odyssey.app.ai.ImportRow
import com.seulgae.odyssey.app.ai.RowKind
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import kotlinx.coroutines.launch

/** AI로 할 일 한 번에 넣기 화면. 프롬프트 복사 → 답변 붙여넣기 → 미리보기 → 반영. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as OdysseyApp).container
    val vm: ImportViewModel = viewModel(factory = ImportViewModel.factory(container))
    val preview by vm.preview.collectAsState()
    val applied by vm.applied.collectAsState()
    val applying by vm.applying.collectAsState()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var input by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(applied) {
        applied?.let {
            snackbar.showSnackbar("할 일 ${it}개를 반영했어요")
            input = ""
            vm.clearApplied()
        }
    }

    Scaffold(
        containerColor = OdysseyTokens.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("AI로 한 번에 넣기") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "아래 프롬프트를 복사해 AI에게 보내고, 할 일을 말로 적은 뒤 받은 답변을 붙여넣어 주세요.",
                color = OdysseyTokens.muted,
            )
            Surface(
                color = OdysseyTokens.surfaceSoft,
                shape = RoundedCornerShape(OdysseyTokens.blockRadius),
                border = BorderStroke(OdysseyTokens.cardBorder, OdysseyTokens.line),
            ) {
                Text(
                    vm.prompt,
                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState()).padding(12.dp),
                    color = OdysseyTokens.text,
                )
            }
            OutlinedButton(
                onClick = {
                    scope.launch {
                        clipboard.setClipEntry(
                            android.content.ClipData.newPlainText("할 일 입력 프롬프트", vm.prompt).toClipEntry(),
                        )
                        snackbar.showSnackbar("복사했어요")
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("복사") }

            OutlinedTextField(
                value = input,
                onValueChange = {
                    input = it
                    vm.clearPreview()
                },
                label = { Text("AI 답변 붙여넣기") },
                enabled = !applying,
                modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
            )
            Button(
                onClick = { vm.preview(input) },
                enabled = input.isNotBlank() && !applying,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("미리보기") }

            when (val p = preview) {
                null -> Unit
                is ImportPreview.Failed -> Surface(
                    color = OdysseyTokens.dangerSoft,
                    shape = RoundedCornerShape(OdysseyTokens.blockRadius),
                    border = BorderStroke(OdysseyTokens.cardBorder, OdysseyTokens.dangerLine),
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        p.errors.forEach { Text(it, color = OdysseyTokens.danger) }
                    }
                }
                is ImportPreview.Ready -> {
                    p.rows.forEach { PreviewRow(it) }
                    Button(
                        onClick = { vm.apply() },
                        // 오류가 없을 때만 미리보기가 만들어지므로 여기서는 바꿀 것이 있는지만 본다.
                        enabled = !applying && p.rows.any { it.kind != RowKind.UNCHANGED },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("반영") }
                }
            }
        }
    }
}

@Composable
private fun PreviewRow(row: ImportRow) {
    Surface(
        color = OdysseyTokens.surface,
        shape = RoundedCornerShape(OdysseyTokens.cardRadius),
        border = BorderStroke(OdysseyTokens.cardBorder, OdysseyTokens.line),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KindChip(row.kind)
                Text(row.title, modifier = Modifier.weight(1f), color = OdysseyTokens.text)
            }
            when (row.kind) {
                RowKind.CREATE -> Text(
                    buildList {
                        row.draft.dueDate?.let { add("마감 $it") }
                        add("중요도 ${row.draft.priority.label}")
                        if (row.completed) add("완료")
                        row.draft.memo?.let { add("메모 $it") }
                    }.joinToString(" · "),
                    color = OdysseyTokens.muted,
                )
                else -> row.changes.forEach {
                    Text("${it.field}: ${it.before ?: "없음"} → ${it.after ?: "없음"}", color = OdysseyTokens.muted)
                }
            }
        }
    }
}

@Composable
private fun KindChip(kind: RowKind) {
    val (bg: Color, fg: Color) = when (kind) {
        RowKind.CREATE -> OdysseyTokens.successSoft to OdysseyTokens.success
        RowKind.UPDATE -> OdysseyTokens.accentSoft to OdysseyTokens.accentInk
        RowKind.UNCHANGED -> OdysseyTokens.surfaceSoft to OdysseyTokens.muted
    }
    Surface(color = bg, shape = RoundedCornerShape(OdysseyTokens.blockRadius)) {
        Text(kind.label, color = fg, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
    }
}
