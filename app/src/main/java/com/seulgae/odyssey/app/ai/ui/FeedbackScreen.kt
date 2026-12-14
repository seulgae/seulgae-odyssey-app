package com.seulgae.odyssey.app.ai.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.seulgae.odyssey.app.OdysseyApp
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import kotlinx.coroutines.launch

/**
 * 하루 회고 AI 피드백 화면. 프롬프트를 복사해 AI에 붙여넣고, 받은 답변을 다시 붙여넣어 반영한다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedbackScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as OdysseyApp).container
    val vm: FeedbackViewModel = viewModel(factory = FeedbackViewModel.factory(container))
    val prompt by vm.prompt.collectAsState()
    val result by vm.result.collectAsState()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var input by rememberSaveable { mutableStateOf("") }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshToday() }
    LaunchedEffect(result) {
        val r = result
        if (r is PasteResult.Applied) {
            snackbar.showSnackbar("피드백 ${r.count}개를 반영했어요")
            input = ""
            vm.clearResult()
        }
    }

    Scaffold(
        containerColor = OdysseyTokens.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("AI 피드백") },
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
            val current = prompt
            when {
                current == null -> Unit
                current.prompt.isEmpty() -> Text("피드백할 할 일이 없어요", color = OdysseyTokens.muted)
                else -> {
                    Text("완료 ${current.doneCount}개, 보류 ${current.heldCount}개", color = OdysseyTokens.text)
                    Text(
                        "아래 프롬프트를 복사해 AI에게 보낸 뒤, 받은 답변을 붙여넣어 주세요.",
                        color = OdysseyTokens.muted,
                    )
                    Surface(
                        color = OdysseyTokens.surfaceSoft,
                        shape = RoundedCornerShape(OdysseyTokens.blockRadius),
                        border = BorderStroke(OdysseyTokens.cardBorder, OdysseyTokens.line),
                    ) {
                        Text(
                            current.prompt,
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState()).padding(12.dp),
                            color = OdysseyTokens.text,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                clipboard.setClipEntry(
                                    android.content.ClipData.newPlainText("AI 피드백 프롬프트", current.prompt)
                                        .toClipEntry(),
                                )
                                snackbar.showSnackbar("복사했어요")
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("복사") }

                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("AI 답변 붙여넣기") },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp),
                    )
                    (result as? PasteResult.Failed)?.let { failed ->
                        Surface(
                            color = OdysseyTokens.dangerSoft,
                            shape = RoundedCornerShape(OdysseyTokens.blockRadius),
                            border = BorderStroke(OdysseyTokens.cardBorder, OdysseyTokens.dangerLine),
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                failed.errors.forEach { Text(it, color = OdysseyTokens.danger) }
                            }
                        }
                    }
                    Button(
                        onClick = { vm.apply(input) },
                        enabled = input.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("반영") }
                }
            }
        }
    }
}
