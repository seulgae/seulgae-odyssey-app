package com.seulgae.odyssey.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.seulgae.odyssey.app.notify.DailySummaryWorker
import com.seulgae.odyssey.app.ui.OdysseyNavHost
import com.seulgae.odyssey.app.ui.theme.OdysseyTheme

class MainActivity : ComponentActivity() {
    /** 아침 요약 알림에서 들어왔는지(오늘 화면으로 이동할 때까지 true). */
    private var openToday by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 화면 회전 등으로 다시 만들어질 때는 이미 처리한 알림 요청을 반복하지 않는다.
        if (savedInstanceState == null) openToday = intent.getBooleanExtra(DailySummaryWorker.EXTRA_OPEN_TODAY, false)
        setContent {
            OdysseyTheme {
                OdysseyNavHost(openToday = openToday, onOpenTodayHandled = { openToday = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(DailySummaryWorker.EXTRA_OPEN_TODAY, false)) openToday = true
    }
}
