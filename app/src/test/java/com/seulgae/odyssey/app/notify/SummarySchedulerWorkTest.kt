package com.seulgae.odyssey.app.notify

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.seulgae.odyssey.app.settings.NotificationSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@Config(sdk = [35], application = Application::class)
class SummarySchedulerWorkTest {
    private lateinit var context: Context
    private lateinit var wm: WorkManager
    private val clock = Clock.fixed(Instant.parse("2026-12-14T00:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val on = NotificationSettings()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        wm = WorkManager.getInstance(context)
    }

    private fun works() = wm.getWorkInfosForUniqueWork(SummaryScheduler.WORK_NAME).get()

    @Test
    fun `앱 시작 보정은 이미 예약된 작업을 취소하지 않는다`() {
        SummaryScheduler.schedule(context, on, clock)
        val id = works().single().id
        SummaryScheduler.ensureScheduled(context, on, clock)
        val after = works().single()
        assertEquals(id, after.id)
        assertEquals(WorkInfo.State.ENQUEUED, after.state)
    }

    @Test
    fun `예약이 없으면 앱 시작 보정이 새로 예약한다`() {
        SummaryScheduler.ensureScheduled(context, on, clock)
        assertEquals(WorkInfo.State.ENQUEUED, works().single().state)
    }

    @Test
    fun `설정을 바꾸면 기존 작업을 교체한다`() {
        SummaryScheduler.schedule(context, on, clock)
        val id = works().single().id
        SummaryScheduler.schedule(context, on, clock)
        val infos = works()
        val current = infos.single { it.state == WorkInfo.State.ENQUEUED }
        assertNotEquals(id, current.id)
        // 교체된 옛 작업은 더 이상 대기 상태가 아니다(취소되거나 목록에서 지워진다).
        assertEquals(false, infos.any { it.id == id && it.state == WorkInfo.State.ENQUEUED })
    }

    @Test
    fun `꺼짐이면 시작 보정도 설정 변경도 예약을 취소한다`() {
        val off = NotificationSettings(enabled = false)
        SummaryScheduler.schedule(context, on, clock)
        SummaryScheduler.ensureScheduled(context, off, clock)
        assertEquals(WorkInfo.State.CANCELLED, works().single().state)

        SummaryScheduler.schedule(context, on, clock)
        SummaryScheduler.schedule(context, off, clock)
        assertEquals(emptyList<WorkInfo>(), works().filter { it.state == WorkInfo.State.ENQUEUED })
    }
}
