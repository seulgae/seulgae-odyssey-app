package com.seulgae.odyssey.app.reward.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.seulgae.odyssey.app.OdysseyApp
import com.seulgae.odyssey.app.reward.MONTHLY_LIMIT
import com.seulgae.odyssey.app.reward.RewardSetting
import com.seulgae.odyssey.app.reward.RewardSummary
import com.seulgae.odyssey.app.reward.Spend
import com.seulgae.odyssey.app.reward.SpendKind
import com.seulgae.odyssey.app.reward.data.RewardRepository
import com.seulgae.odyssey.app.reward.formatWon
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MonthDay = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)

/** 사용 기록 양식이 무엇을 다루는지. */
private sealed interface SpendForm {
    data object New : SpendForm
    data class Edit(val spend: Spend) : SpendForm
}

/** 사용 기록 시트의 종류. 화면을 돌려도 유지되도록 숫자·id로 저장하고 내용은 최신 상태에서 다시 구한다. */
private const val SPEND_NONE = 0
private const val SPEND_NEW = 1
private const val SPEND_EDIT = 2

/** 적립 탭. 이번 달 요약, 사용 기록, 월 이동, 설정을 보여 준다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RewardScreen(onOpenSettings: () -> Unit) {
    val container = (LocalContext.current.applicationContext as OdysseyApp).container
    val vm: RewardViewModel = viewModel(factory = RewardViewModel.factory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val error by vm.error.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshToday() }
    var spendKind by rememberSaveable { mutableStateOf(SPEND_NONE) }
    var spendEditId by rememberSaveable { mutableStateOf(0L) }
    var deleteSpendId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingSetting by rememberSaveable { mutableStateOf(false) }
    val spendForm: SpendForm? = when (spendKind) {
        SPEND_NEW -> SpendForm.New
        SPEND_EDIT -> state.summary?.spends?.firstOrNull { it.id == spendEditId }?.let { SpendForm.Edit(it) }
        else -> null
    }
    val deleteTarget: Spend? = deleteSpendId?.let { id -> state.summary?.spends?.firstOrNull { it.id == id } }

    // 시트가 열려 있으면 오류는 시트 안에 보여 주고, 그 밖의 오류만 스낵바로 알린다.
    val sheetOpen = spendKind != SPEND_NONE || editingSetting
    LaunchedEffect(error, sheetOpen) {
        if (!sheetOpen) {
            error?.let {
                snackbar.showSnackbar(it)
                vm.clearError()
            }
        }
    }

    Scaffold(
        containerColor = OdysseyTokens.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("사용 적립 금액") },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "설정")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val summary = state.summary
            if (state.loaded && summary == null) {
                item {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("적립 규칙을 먼저 정해 주세요", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "할 일을 완료한 건수에 따라 매달 금액이 쌓여요.",
                                color = OdysseyTokens.muted,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            SettingForm(initial = null, busy = state.busy, submitLabel = "설정 저장") { n, x ->
                                vm.saveSetting(n, x) {}
                            }
                        }
                    }
                }
            }

            if (summary != null) {
                item {
                    MonthNav(
                        month = summary.month,
                        canPrevious = state.canGoPrevious,
                        canNext = state.canGoNext,
                        onPrevious = vm::previousMonth,
                        onNext = vm::nextMonth,
                    )
                }
                item { SummaryCard(summary, onEditSetting = { editingSetting = true }) }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "사용 기록",
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Button(onClick = { spendKind = SPEND_NEW }, enabled = summary.available > 0 && !state.busy) {
                            Text("사용 기록 추가")
                        }
                    }
                }
                if (summary.available <= 0) {
                    item {
                        Text(
                            "남은 금액이 없어서 새로 기록할 수 없어요.",
                            color = OdysseyTokens.muted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (summary.spends.isEmpty()) {
                    item {
                        Card {
                            Text(
                                "이 달에 기록한 사용 내역이 없어요",
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                textAlign = TextAlign.Center,
                                color = OdysseyTokens.muted,
                            )
                        }
                    }
                } else {
                    items(summary.spends, key = { it.id }) { spend ->
                        SpendRow(
                            spend,
                            busy = state.busy,
                            onEdit = {
                                spendEditId = spend.id
                                spendKind = SPEND_EDIT
                            },
                            onDelete = { deleteSpendId = spend.id },
                        )
                    }
                }
            }
        }
    }

    val summary = state.summary
    spendForm?.let { target ->
        if (summary != null) {
            SpendFormSheet(
                target = target,
                month = (target as? SpendForm.Edit)?.let { YearMonth.from(it.spend.spentOn) } ?: summary.month,
                today = state.today,
                busy = state.busy,
                error = error,
                onEdited = vm::clearError,
                onClose = {
                    spendKind = SPEND_NONE
                    vm.clearError()
                },
                onSubmit = { amount, date, memo ->
                    val done = { spendKind = SPEND_NONE }
                    when (target) {
                        SpendForm.New -> vm.addSpend(amount, date, memo, done)
                        is SpendForm.Edit -> vm.updateSpend(target.spend.id, amount, date, memo, done)
                    }
                },
            )
        }
    }

    deleteTarget?.let { spend ->
        AlertDialog(
            onDismissRequest = { deleteSpendId = null },
            text = { Text("${spend.spentOn.format(MonthDay)} ${formatWon(spend.amount)} 사용 기록을 삭제할까요?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteSpend(spend.id)
                        deleteSpendId = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = OdysseyTokens.danger),
                ) { Text("삭제") }
            },
            dismissButton = { TextButton(onClick = { deleteSpendId = null }) { Text("취소") } },
        )
    }

    if (editingSetting && state.summary?.isCurrentMonth == true) {
        ModalBottomSheet(
            onDismissRequest = {
                editingSetting = false
                vm.clearError()
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = OdysseyTokens.surface,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("적립 규칙 설정", style = MaterialTheme.typography.titleLarge)
                Text(
                    "바꾼 규칙은 이번 달부터 적용돼요. 이미 완료한 건수도 새 규칙으로 다시 계산해요.",
                    color = OdysseyTokens.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                SettingForm(
                    initial = state.setting,
                    busy = state.busy,
                    submitLabel = "저장",
                    error = error,
                    onEdited = vm::clearError,
                ) { n, x ->
                    vm.saveSetting(n, x) { editingSetting = false }
                }
            }
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(OdysseyTokens.cardRadius),
        color = OdysseyTokens.surface,
        border = BorderStroke(OdysseyTokens.cardBorder, OdysseyTokens.line),
        content = content,
    )
}

@Composable
private fun MonthNav(
    month: YearMonth,
    canPrevious: Boolean,
    canNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious, enabled = canPrevious) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "이전 달")
        }
        Text(
            "${month.year}년 ${month.monthValue}월",
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
        )
        IconButton(onClick = onNext, enabled = canNext) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "다음 달")
        }
    }
}

@Composable
private fun SummaryCard(summary: RewardSummary, onEditSetting: () -> Unit) {
    val setting = summary.setting
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${summary.month.year}년 ${summary.month.monthValue}월 사용 적립 금액",
                color = OdysseyTokens.muted,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                formatWon(summary.available),
                color = OdysseyTokens.accentInk,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
            )
            Text("적립 ${formatWon(summary.earned)} · 사용 ${formatWon(summary.spent)}", style = MaterialTheme.typography.bodyMedium)
            if (summary.previousSpent > 0) {
                Text("이전 사용액 ${formatWon(summary.previousSpent)}", style = MaterialTheme.typography.bodyMedium)
            }
            Text("월 한도 ${formatWon(MONTHLY_LIMIT)}", color = OdysseyTokens.muted, style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(
                progress = { summary.progress },
                modifier = Modifier.fillMaxWidth(),
                color = OdysseyTokens.accent,
                trackColor = OdysseyTokens.accentSoft,
            )
            Text(
                "이달 할 일 ${summary.completed}건 완료 · 다음 적립까지 ${summary.toNextReward}건",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${setting.completionsPerReward}건마다 ${formatWon(setting.rewardAmount)}",
                    modifier = Modifier.weight(1f),
                    color = OdysseyTokens.muted,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (summary.isCurrentMonth) {
                    OutlinedButton(onClick = onEditSetting) { Text("설정") }
                }
            }
        }
    }
}

@Composable
private fun SpendRow(spend: Spend, busy: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card {
        Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(formatWon(spend.amount), fontWeight = FontWeight.Bold)
                if (spend.kind == SpendKind.PREVIOUS) {
                    Text("이전 사용액", color = OdysseyTokens.accentInk, style = MaterialTheme.typography.labelMedium)
                }
                Text(
                    spend.spentOn.format(MonthDay) + (spend.memo?.let { " · $it" } ?: ""),
                    color = OdysseyTokens.muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = onEdit, enabled = !busy) { Text("수정") }
            TextButton(
                onClick = onDelete,
                enabled = !busy,
                colors = ButtonDefaults.textButtonColors(contentColor = OdysseyTokens.danger),
            ) { Text("삭제") }
        }
    }
}

/** 숫자만 남기고 9자리까지 받는 입력칸. */
@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, suffix: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter(Char::isDigit).take(9)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        suffix = { Text(suffix) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

/**
 * 적립 건수·적립 금액 입력 폼(월 한도는 고정 표시). 저장 중([busy])에는 버튼을 막는다.
 */
@Composable
private fun SettingForm(
    initial: RewardSetting?,
    busy: Boolean,
    submitLabel: String,
    error: String? = null,
    onEdited: () -> Unit = {},
    onSubmit: (n: Int, x: Int) -> Unit,
) {
    var n by rememberSaveable { mutableStateOf(initial?.completionsPerReward?.toString().orEmpty()) }
    var x by rememberSaveable { mutableStateOf(initial?.rewardAmount?.toString().orEmpty()) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("월 한도 ${formatWon(MONTHLY_LIMIT)}", color = OdysseyTokens.muted, style = MaterialTheme.typography.bodyMedium)
        NumberField(n, { n = it; onEdited() }, "적립에 필요한 완료 건수", "건")
        NumberField(x, { x = it; onEdited() }, "적립 금액", "원")
        ErrorText(error)
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.End) {
            Button(
                onClick = { onSubmit(n.toIntOrNull() ?: 0, x.toIntOrNull() ?: 0) },
                enabled = !busy,
            ) { Text(submitLabel) }
        }
    }
}

/** 사용 기록 입력·수정 시트. 날짜는 [month] 안이며 [today] 이후는 고를 수 없다. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpendFormSheet(
    target: SpendForm,
    month: YearMonth,
    today: LocalDate,
    busy: Boolean,
    error: String?,
    onEdited: () -> Unit,
    onClose: () -> Unit,
    onSubmit: (amount: Int, date: LocalDate, memo: String?) -> Unit,
) {
    val editing = (target as? SpendForm.Edit)?.spend
    var amount by rememberSaveable { mutableStateOf(editing?.amount?.toString().orEmpty()) }
    var date by rememberSaveable {
        mutableStateOf(editing?.spentOn ?: minOf(today, month.atEndOfMonth()))
    }
    var memo by rememberSaveable { mutableStateOf(editing?.memo.orEmpty()) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = OdysseyTokens.surface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (editing == null) "사용 기록 추가" else "사용 기록 수정", style = MaterialTheme.typography.titleLarge)
            NumberField(amount, { amount = it; onEdited() }, "금액", "원")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("사용한 날", style = MaterialTheme.typography.labelMedium, color = OdysseyTokens.muted)
                OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(date.format(DateTimeFormatter.ofPattern("yyyy년 M월 d일", Locale.KOREAN)))
                }
            }
            OutlinedTextField(
                value = memo,
                onValueChange = {
                    memo = it.take(RewardRepository.MEMO_MAX)
                    onEdited()
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("메모 (선택)") },
                supportingText = { Text("${memo.length}/${RewardRepository.MEMO_MAX}") },
            )
            ErrorText(error)
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onClose) { Text("취소") }
                Button(
                    onClick = { onSubmit(amount.toIntOrNull() ?: 0, date, memo.takeIf { it.isNotBlank() }) },
                    enabled = !busy,
                ) { Text(if (editing == null) "기록하기" else "저장") }
            }
        }
    }

    if (pickingDate) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val d = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    return YearMonth.from(d) == month && !d.isAfter(today)
                }
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let {
                            date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                            onEdited()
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

/** 시트 안에 보여 주는 오류 문구. */
@Composable
private fun ErrorText(message: String?) {
    if (message != null) {
        Text(message, color = OdysseyTokens.danger, style = MaterialTheme.typography.bodyMedium)
    }
}
