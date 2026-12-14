package com.seulgae.odyssey.app.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.seulgae.odyssey.app.MainActivity
import com.seulgae.odyssey.app.OdysseyApp
import com.seulgae.odyssey.app.R
import java.time.LocalDate

/** 매일 아침 요약을 만들어 알림으로 띄우고, 끝나면 다음 날로 다시 예약한다. */
class DailySummaryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as OdysseyApp).container
        try {
            val today = LocalDate.now(container.clock)
            val summary = DailySummary.build(container.todoRepository.all(), today)
            if (summary != null) show(summary)
        } finally {
            // 알림 처리에 실패해도 내일 알림은 이어지도록 다시 예약한다.
            // 설정은 미리 읽어 둔다: REPLACE는 지금 실행 중인 이 작업을 취소 표시하므로, 예약이 마지막 동작이어야
            // (그 뒤에 중단 가능한 호출이 없어야) 한다. 새 작업은 같은 트랜잭션에서 등록되어 남는다.
            val settings = container.settingsStore.current()
            SummaryScheduler.schedule(applicationContext, settings, container.clock)
        }
        return Result.success()
    }

    @SuppressLint("MissingPermission") // 아래에서 권한을 직접 확인한다.
    private fun show(summary: SummaryText) {
        val context = applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "아침 요약", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN_TODAY, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_compass)
            .setContentTitle(summary.title)
            .setContentText(summary.body)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL_ID = "daily_summary"
        const val NOTIFICATION_ID = 1001

        /** 알림을 눌러 앱을 열 때 오늘 화면으로 가라는 표시. */
        const val EXTRA_OPEN_TODAY = "open_today"
    }
}
