package com.seulgae.odyssey.app.reward.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.reward.RewardCalculator
import com.seulgae.odyssey.app.reward.RewardSetting
import com.seulgae.odyssey.app.reward.Spend
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.YearMonth

/** 시각을 바꿀 수 있는 테스트용 시계. */
private class MutableClock(var instant: Instant, private val zone: ZoneId) : Clock() {
    override fun getZone(): ZoneId = zone
    override fun withZone(zone: ZoneId): Clock = MutableClock(instant, zone)
    override fun instant(): Instant = instant
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 SQLite 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class RewardRepositoryTest {
    private val zone = ZoneOffset.UTC
    private val dec = YearMonth.of(2026, 12)
    private lateinit var db: AppDatabase
    private lateinit var clock: MutableClock
    private lateinit var repo: RewardRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        clock = MutableClock(Instant.parse("2026-12-14T01:00:00Z"), zone)
        repo = RewardRepository(db.rewardDao(), clock)
    }

    @After
    fun tearDown() = db.close()

    private fun at(text: String) {
        clock.instant = Instant.parse(text)
    }

    private fun assertRejects(message: String, block: suspend () -> Unit) {
        try {
            runBlocking { block() }
            fail("예외가 나야 해요: $message")
        } catch (e: IllegalArgumentException) {
            assertEquals(message, e.message)
        }
    }

    private suspend fun summary(completedCount: Int) = RewardCalculator.summarize(
        dec, dec, RewardCalculator.settingFor(dec, repo.observeSettings().first())!!,
        List(completedCount) { Instant.parse("2026-12-10T03:00:00Z") },
        repo.observeSpends(dec).first(), zone,
    )

    @Test
    fun `설정을 저장하면 이번 달로 기록되고 같은 달에 다시 저장하면 덮어쓴다`() = runBlocking {
        repo.saveSetting(3, 5_000)
        repo.saveSetting(2, 4_000)
        assertEquals(listOf(RewardSetting(dec, 2, 4_000)), repo.observeSettings().first())
    }

    @Test
    fun `설정을 저장하면 엔티티의 월 한도 칸에는 250000이 들어간다`() = runBlocking {
        repo.saveSetting(3, 5_000)
        assertEquals(250_000, db.rewardDao().allSettings().single().monthlyLimit)
    }

    @Test
    fun `달 중간에 설정을 바꾸면 이번 달은 새 설정으로 다시 계산하고 지난 달은 그대로다`() = runBlocking {
        at("2026-11-02T01:00:00Z")
        repo.saveSetting(4, 5_000)
        at("2026-12-01T01:00:00Z")
        repo.saveSetting(3, 5_000)
        at("2026-12-14T01:00:00Z")
        repo.saveSetting(2, 5_000)

        val settings = repo.observeSettings().first()
        assertEquals(2, settings.size) // 12월 설정은 같은 달이라 덮어쓴다
        val completed = List(15) { Instant.parse("2026-12-10T03:00:00Z") }
        val decSetting = RewardCalculator.settingFor(dec, settings)!!
        assertEquals(2, decSetting.completionsPerReward)
        assertEquals(35_000, RewardCalculator.summarize(dec, dec, decSetting, completed, emptyList(), zone).earned)
        assertEquals(4, RewardCalculator.settingFor(YearMonth.of(2026, 11), settings)!!.completionsPerReward)
    }

    @Test
    fun `설정 검증 문구`() {
        assertRejects("적립 건수는 1~100 사이여야 해요") { repo.saveSetting(0, 5_000) }
        assertRejects("적립 건수는 1~100 사이여야 해요") { repo.saveSetting(101, 5_000) }
        assertRejects("적립 금액은 1원 이상, 월 한도 이하여야 해요") { repo.saveSetting(3, 0) }
        assertRejects("적립 금액은 1원 이상, 월 한도 이하여야 해요") { repo.saveSetting(3, 250_001) }
        assertEquals(emptyList<RewardSetting>(), runBlocking { repo.observeSettings().first() })
    }

    @Test
    fun `사용 기록을 더하면 날짜 최신순 그다음 id 최신순으로 나온다`() = runBlocking {
        repo.addSpend(1_000, LocalDate.of(2026, 12, 5), "a", 10_000)
        repo.addSpend(1_000, LocalDate.of(2026, 12, 9), null, 10_000)
        repo.addSpend(1_000, LocalDate.of(2026, 12, 5), "  ", 10_000)
        repo.addSpend(1_000, LocalDate.of(2026, 11, 30), null, 10_000)
        val list = repo.observeSpends(dec).first()
        assertEquals(listOf(2L, 3L, 1L), list.map { it.id })
        assertEquals("a", list.last().memo)
        assertNull(list[1].memo)
    }

    @Test
    fun `사용 기록 검증`() {
        val today = LocalDate.of(2026, 12, 14)
        assertRejects("금액은 1원 이상이어야 해요") { repo.addSpend(0, today, null, 5_000) }
        assertRejects("남은 금액 안에서만 기록할 수 있어요") { repo.addSpend(5_001, today, null, 5_000) }
        assertRejects("사용한 날을 확인해 주세요") { repo.addSpend(100, today.plusDays(1), null, 5_000) }
        assertRejects("메모는 200자 이하로 적어 주세요") { repo.addSpend(100, today, "가".repeat(201), 5_000) }
        runBlocking { repo.addSpend(5_000, today, null, 5_000) }
        assertEquals(1, runBlocking { repo.observeSpends(dec).first() }.size)
    }

    @Test
    fun `수정은 늘어난 금액만 남은 금액 안이어야 하고 날짜는 원래 달 안이어야 한다`() = runBlocking {
        repo.addSpend(3_000, LocalDate.of(2026, 12, 5), null, 10_000)
        val id = repo.observeSpends(dec).first().single().id
        repo.updateSpend(id, 5_000, LocalDate.of(2026, 12, 6), "메모", 2_000, 2_000)
        assertEquals(Spend(id, 5_000, LocalDate.of(2026, 12, 6), "메모"), repo.observeSpends(dec).first().single())
        assertRejects("남은 금액 안에서만 기록할 수 있어요") { repo.updateSpend(id, 7_001, LocalDate.of(2026, 12, 6), null, 2_000, 2_000) }
        assertRejects("사용한 날을 확인해 주세요") { repo.updateSpend(id, 5_000, LocalDate.of(2026, 11, 30), null, 0, 0) }
        assertRejects("사용한 날을 확인해 주세요") { repo.updateSpend(id, 5_000, LocalDate.of(2026, 12, 15), null, 0, 0) }
    }

    @Test
    fun `완료 해제로 적립이 사용보다 적어지면 새 기록은 막히고 줄이기와 삭제는 된다`() = runBlocking {
        repo.saveSetting(3, 5_000)
        repo.addSpend(25_000, LocalDate.of(2026, 12, 5), null, 25_000)
        val id = repo.observeSpends(dec).first().single().id

        val after = summary(completedCount = 12) // 적립 20,000 < 사용 25,000
        assertEquals(0, after.available)
        assertRejects("남은 금액 안에서만 기록할 수 있어요") {
            repo.addSpend(1, LocalDate.of(2026, 12, 6), null, after.available)
        }
        assertRejects("남은 금액 안에서만 기록할 수 있어요") {
            repo.updateSpend(id, 25_001, LocalDate.of(2026, 12, 5), null, after.available, after.budgetRemaining)
        }

        repo.updateSpend(id, 20_000, LocalDate.of(2026, 12, 5), null, after.available, after.budgetRemaining)
        assertEquals(20_000, repo.observeSpends(dec).first().single().amount)
        repo.deleteSpend(id)
        assertEquals(0, repo.observeSpends(dec).first().size)
    }

    @Test
    fun deletingSyncedSpendRecordsDeletion() = runBlocking {
        val now = clock.instant()
        db.rewardDao().insertSpends(
            listOf(
                SpendEntity(1, 1000, LocalDate.of(2026, 12, 2), null, now, serverId = 21),
                SpendEntity(2, 2000, LocalDate.of(2026, 12, 3), null, now),
            ),
        )

        repo.deleteSpend(1)
        repo.deleteSpend(2)

        assertEquals(listOf("SPEND" to 21L), db.syncDao().all().map { it.kind to it.serverId })
        assertEquals(0, db.rewardDao().allSpends().size)
    }

    @Test
    fun 이전_사용액_수정은_남은_금액이_아니라_한도_잔여_안이면_된다() = runBlocking {
        val now = clock.instant()
        db.rewardDao().insertSpends(
            listOf(SpendEntity(1, 10_000, LocalDate.of(2026, 12, 1), null, now, kind = com.seulgae.odyssey.app.reward.SpendKind.PREVIOUS)),
        )
        // 적립이 없어 남은 금액은 0이지만 한도 잔여는 240,000원이다.
        repo.updateSpend(1, 30_000, LocalDate.of(2026, 12, 1), null, available = 0, budgetRemaining = 240_000)
        assertEquals(30_000, db.rewardDao().getSpend(1)!!.amount)
        assertRejects("남은 금액 안에서만 기록할 수 있어요") {
            repo.updateSpend(1, 280_000, LocalDate.of(2026, 12, 1), null, available = 0, budgetRemaining = 220_000)
        }
        // 일반 사용 기록은 그대로 남은 금액 기준이다.
        db.rewardDao().insertSpends(listOf(SpendEntity(2, 1_000, LocalDate.of(2026, 12, 2), null, now)))
        assertRejects("남은 금액 안에서만 기록할 수 있어요") {
            repo.updateSpend(2, 5_000, LocalDate.of(2026, 12, 2), null, available = 0, budgetRemaining = 240_000)
        }
    }
}
