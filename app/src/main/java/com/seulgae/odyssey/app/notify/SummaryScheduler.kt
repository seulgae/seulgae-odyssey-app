package com.seulgae.odyssey.app.notify

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.seulgae.odyssey.app.settings.NotificationSettings
import java.time.Clock
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/** 아침 요약 알림을 WorkManager 일회성 작업으로 예약한다. 작업이 끝나면 다음 날로 다시 예약한다. */
object SummaryScheduler {
    const val WORK_NAME = "daily-summary"

    /** [now] 이후 처음 오는 [time]까지의 시간. 정확히 같은 시각이면 다음 날(24시간 뒤)이다. */
    fun delayUntilNext(now: ZonedDateTime, time: LocalTime): Duration {
        var next = now.with(time)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    /** 켜짐이면 다음 알림 시각으로 예약(기존 예약은 교체)하고, 꺼짐이면 예약을 취소한다. */
    fun schedule(context: Context, settings: NotificationSettings, clock: Clock) {
        if (!settings.enabled) {
            cancel(context)
            return
        }
        val delay = delayUntilNext(ZonedDateTime.now(clock), settings.time)
        val request = OneTimeWorkRequestBuilder<DailySummaryWorker>()
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}
