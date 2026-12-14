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

    /**
     * 설정 변경 때와 작업이 스스로 다음 날을 예약할 때 쓴다. 켜짐이면 다음 알림 시각으로 예약(기존 예약은 교체)하고,
     * 꺼짐이면 예약을 취소한다.
     */
    fun schedule(context: Context, settings: NotificationSettings, clock: Clock) =
        enqueue(context, settings, clock, ExistingWorkPolicy.REPLACE)

    /**
     * 앱 시작 때 예약을 보정한다. 이미 대기·실행 중인 예약은 그대로 둔다(KEEP).
     * 아침 알림 때문에 프로세스가 막 시작된 경우 방금 넘겨진 작업을 교체해 취소하지 않기 위해서다.
     * 꺼짐이면 예약을 취소한다.
     */
    fun ensureScheduled(context: Context, settings: NotificationSettings, clock: Clock) =
        enqueue(context, settings, clock, ExistingWorkPolicy.KEEP)

    private fun enqueue(context: Context, settings: NotificationSettings, clock: Clock, policy: ExistingWorkPolicy) {
        if (!settings.enabled) {
            cancel(context)
            return
        }
        val delay = delayUntilNext(ZonedDateTime.now(clock), settings.time)
        val request = OneTimeWorkRequestBuilder<DailySummaryWorker>()
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_NAME, policy, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }
}
