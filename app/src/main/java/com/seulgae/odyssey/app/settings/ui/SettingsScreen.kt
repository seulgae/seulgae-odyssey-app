package com.seulgae.odyssey.app.settings.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.seulgae.odyssey.app.BuildConfig
import com.seulgae.odyssey.app.OdysseyApp
import com.seulgae.odyssey.app.backup.ui.BackupSection
import com.seulgae.odyssey.app.backup.ui.BackupViewModel
import com.seulgae.odyssey.app.sync.ui.ServerSyncSection
import com.seulgae.odyssey.app.sync.ui.ServerSyncViewModel
import com.seulgae.odyssey.app.ui.theme.OdysseyTokens
import java.time.LocalTime

/** 알림 권한을 따로 요청해야 하는 기기(API 33+)인지. */
private val needsPermissionRequest get() = Build.VERSION.SDK_INT >= 33

private fun hasNotificationPermission(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

/** 설정 화면: 아침 요약 알림, 데이터 내보내기·불러오기, 앱 정보. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val container = (context.applicationContext as OdysseyApp).container
    val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))
    val settings by vm.settings.collectAsState()
    val backupVm: BackupViewModel = viewModel(factory = BackupViewModel.factory(container))
    val syncVm: ServerSyncViewModel = viewModel(factory = ServerSyncViewModel.factory(container))
    val snackbar = remember { SnackbarHostState() }
    val error by vm.error.collectAsState()
    LaunchedEffect(error) {
        error?.let {
            snackbar.showSnackbar(it)
            vm.clearError()
        }
    }

    var permissionGranted by remember { mutableStateOf(hasNotificationPermission(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionGranted = it
    }
    // 설정 앱에서 돌아왔을 때 권한 상태를 다시 읽는다.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionGranted = hasNotificationPermission(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 알림이 켜진 채로 처음 열렸는데 권한이 없으면 한 번만 요청한다.
    var asked by rememberSaveable { mutableStateOf(false) }
    val enabled = settings?.enabled
    LaunchedEffect(enabled, permissionGranted) {
        if (enabled == true && !permissionGranted && !asked && needsPermissionRequest) {
            asked = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    var showTimePicker by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = OdysseyTokens.bg,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("설정") },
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val current = settings
            Section("아침 요약 알림") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("매일 아침 요약 받기", fontWeight = FontWeight.Medium)
                        Text("오늘 할 일과 밀린 할 일 개수를 알려 줘요", fontSize = 13.sp, color = OdysseyTokens.muted)
                    }
                    Switch(
                        checked = current?.enabled ?: false,
                        enabled = current != null,
                        onCheckedChange = { on ->
                            vm.setEnabled(on)
                            if (on && !permissionGranted && needsPermissionRequest) {
                                launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    )
                }
                Divider()
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = current != null) { showTimePicker = true }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("알림 시각", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text(
                        current?.time?.let { "%02d:%02d".format(it.hour, it.minute) } ?: "",
                        color = OdysseyTokens.accentInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (current?.enabled == true && !permissionGranted) {
                    Divider()
                    Column(
                        Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("알림 권한이 꺼져 있어요", color = OdysseyTokens.danger, fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        }) { Text("알림 설정 열기") }
                    }
                }
            }

            Section("서버 연결") {
                ServerSyncSection(syncVm, snackbar)
            }

            Section("데이터") {
                BackupSection(backupVm, snackbar)
            }

            Section("앱 정보") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("버전", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                    Text(BuildConfig.VERSION_NAME, color = OdysseyTokens.muted)
                }
            }
        }
    }

    val timeNow = settings?.time
    if (showTimePicker && timeNow != null) {
        TimePickerDialog(
            initial = timeNow,
            onDismiss = { showTimePicker = false },
            onConfirm = {
                vm.setTime(it)
                showTimePicker = false
            },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = OdysseyTokens.muted)
        Surface(
            shape = RoundedCornerShape(OdysseyTokens.cardRadius),
            color = OdysseyTokens.surface,
            border = BorderStroke(OdysseyTokens.cardBorder, OdysseyTokens.line),
            modifier = Modifier.fillMaxWidth(),
        ) { Column { content() } }
    }
}

@Composable
private fun Divider() {
    androidx.compose.material3.HorizontalDivider(color = OdysseyTokens.line)
}

/** 24시간제 시각 선택 대화상자. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(initial: LocalTime, onDismiss: () -> Unit, onConfirm: (LocalTime) -> Unit) {
    val state = rememberTimePickerState(initial.hour, initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OdysseyTokens.surface,
        title = { Text("알림 시각") },
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onConfirm(LocalTime.of(state.hour, state.minute)) }) { Text("확인") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
