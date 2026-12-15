package com.seulgae.odyssey.app.sync

import com.seulgae.odyssey.app.reward.SpendKind
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.reward.data.SpendEntity
import com.seulgae.odyssey.app.sync.data.SyncDeletionEntity
import com.seulgae.odyssey.app.sync.net.SyncSnapshotJson
import com.seulgae.odyssey.app.sync.net.SyncSpendJson
import com.seulgae.odyssey.app.sync.net.SyncTodoJson
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.data.TodoEntity
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPlannerTest {
    private val now = Instant.parse("2026-12-15T00:00:00Z")
    private val due = LocalDate.of(2026, 12, 20)

    private fun todo(
        id: Long, title: String = "할 일$id", due: LocalDate? = this.due, serverId: Long? = null,
        completed: Boolean = false, held: Boolean = false, holdReason: String? = null,
        memo: String? = null, completionNote: String? = null,
    ) = TodoEntity(
        id = id, title = title, memo = memo, dueDate = due, priority = Priority.MEDIUM,
        completed = completed, completedAt = if (completed) now else null,
        held = held, holdReason = holdReason, heldAt = if (held) now else null,
        completionNote = completionNote, aiFeedback = null, aiFeedbackAt = null,
        createdAt = now, updatedAt = now, serverId = serverId,
    )

    private fun sTodo(id: Long, title: String = "할 일", due: String? = "2026-12-20", updatedAt: String? = "2026-12-14T00:00:00Z") =
        SyncTodoJson(id = id, title = title, dueDate = due, priority = "MEDIUM", updatedAt = updatedAt)

    private fun snap(todos: List<SyncTodoJson> = emptyList(), spends: List<SyncSpendJson> = emptyList()) =
        SyncSnapshotJson(serverTime = "2026-12-15T00:00:00Z", monthlyLimit = 250000, todos = todos, spends = spends)

    private fun spend(id: Long, serverId: Long? = null, amount: Int = 1000, memo: String? = null, kind: SpendKind = SpendKind.SPEND) =
        SpendEntity(id = id, amount = amount, spentOn = due, memo = memo, createdAt = now, serverId = serverId, kind = kind)

    private fun plan(
        todos: List<TodoEntity> = emptyList(), spends: List<SpendEntity> = emptyList(),
        settings: List<RewardSettingEntity> = emptyList(), deletions: List<SyncDeletionEntity> = emptyList(),
        snapshot: SyncSnapshotJson = snap(), last: Instant? = null,
    ) = SyncPlanner.planExport(todos, spends, settings, deletions, snapshot, last)

    @Test
    fun serverId가_있으면_수정으로_보낸다() {
        val p = plan(todos = listOf(todo(1, serverId = 7)), snapshot = snap(listOf(sTodo(7))))
        assertEquals(1, p.updated)
        assertEquals(0, p.created)
        assertEquals(7L, p.request.todos.single().serverId)
        assertEquals("t:1", p.request.todos.single().clientKey)
    }

    @Test
    fun serverId가_없고_짝도_없으면_새로_만든다() {
        val p = plan(todos = listOf(todo(1)), snapshot = snap(listOf(sTodo(7, title = "다른"))))
        assertEquals(1, p.created)
        assertEquals(0, p.merged)
        assertNull(p.request.todos.single().serverId)
        assertEquals(1, p.webOnly)
    }

    @Test
    fun 제목과_마감일이_같으면_짝지어_보낸다() {
        val p = plan(todos = listOf(todo(1, title = "A")), snapshot = snap(listOf(sTodo(7, title = "A"))))
        assertEquals(1, p.merged)
        assertEquals(0, p.created)
        assertEquals(7L, p.request.todos.single().serverId)
        assertEquals(mapOf("t:1" to 7L), p.pairings)
        assertEquals(0, p.webOnly)
    }

    @Test
    fun 같은_제목이_폰_2개_서버_1개면_하나만_짝짓고_하나는_새로() {
        val p = plan(
            todos = listOf(todo(1, title = "A"), todo(2, title = "A")),
            snapshot = snap(listOf(sTodo(7, title = "A"))),
        )
        assertEquals(1, p.merged)
        assertEquals(1, p.created)
        assertEquals(7L, p.request.todos.first { it.clientKey == "t:1" }.serverId)
        assertNull(p.request.todos.first { it.clientKey == "t:2" }.serverId)
    }

    @Test
    fun 서버_할일이_여럿이면_id_작은_순으로_짝짓는다() {
        val p = plan(
            todos = listOf(todo(1, title = "A"), todo(2, title = "A")),
            snapshot = snap(listOf(sTodo(9, title = "A"), sTodo(5, title = "A"))),
        )
        assertEquals(mapOf("t:1" to 5L, "t:2" to 9L), p.pairings)
        assertEquals(2, p.merged)
    }

    @Test
    fun 마감일_null끼리도_짝짓는다() {
        val p = plan(todos = listOf(todo(1, title = "A", due = null)), snapshot = snap(listOf(sTodo(7, title = "A", due = null))))
        assertEquals(1, p.merged)
    }

    @Test
    fun 마감일이_다르면_짝짓지_않는다() {
        val p = plan(todos = listOf(todo(1, title = "A", due = null)), snapshot = snap(listOf(sTodo(7, title = "A"))))
        assertEquals(0, p.merged)
        assertEquals(1, p.created)
    }

    @Test
    fun 제목은_정확히_같을_때만_짝짓는다() {
        val p = plan(todos = listOf(todo(1, title = "A")), snapshot = snap(listOf(sTodo(7, title = "a"), sTodo(8, title = "A "))))
        assertEquals(0, p.merged)
        assertEquals(1, p.created)
    }

    @Test
    fun 이미_수정_대상인_서버_할일에는_짝짓지_않는다() {
        val p = plan(
            todos = listOf(todo(1, title = "A", serverId = 7), todo(2, title = "A")),
            snapshot = snap(listOf(sTodo(7, title = "A"))),
        )
        assertEquals(1, p.updated)
        assertEquals(0, p.merged)
        assertEquals(1, p.created)
    }

    @Test
    fun 사용_기록은_serverId_유무로만_나눈다() {
        val p = plan(
            spends = listOf(spend(1, serverId = 3), spend(2, kind = SpendKind.PREVIOUS)),
            snapshot = snap(spends = listOf(SyncSpendJson(3, 1000, "2026-12-20", "SPEND"))),
        )
        assertEquals(0, p.updated)
        assertEquals(0, p.created)
        assertEquals(3L, p.request.spends.first { it.clientKey == "s:1" }.serverId)
        assertEquals("PREVIOUS", p.request.spends.first { it.clientKey == "s:2" }.kind)
        assertEquals("2026-12-20", p.request.spends[0].spentOn)
    }

    @Test
    fun 삭제는_서버에_있는_것만_세고_기록은_모두_보낸다() {
        val p = plan(
            deletions = listOf(
                SyncDeletionEntity(1, SyncDeletionEntity.TODO, 7),
                SyncDeletionEntity(2, SyncDeletionEntity.TODO, 99),
                SyncDeletionEntity(3, SyncDeletionEntity.SPEND, 3),
            ),
            snapshot = snap(listOf(sTodo(7)), listOf(SyncSpendJson(3, 1000, "2026-12-20", "SPEND"))),
        )
        assertEquals(1, p.deleted)
        assertEquals(listOf(7L, 99L), p.request.deletedTodoIds)
        assertEquals(listOf(3L), p.request.deletedSpendIds)
        assertEquals(0, p.webOnly)
    }

    @Test
    fun 웹에서_바뀐_개수는_마지막_동기화_뒤_수정된_수정_삭제_대상만_센다() {
        val snapshot = snap(
            listOf(
                sTodo(1, updatedAt = "2026-12-14T12:00:00Z"),
                sTodo(2, updatedAt = "2026-12-13T00:00:00Z"),
                sTodo(3, updatedAt = "2026-12-14T12:00:00Z"),
                sTodo(4, updatedAt = "2026-12-14T12:00:00Z"),
            ),
        )
        val last = Instant.parse("2026-12-14T00:00:00Z")
        val p = plan(
            todos = listOf(todo(10, serverId = 1), todo(11, serverId = 2)),
            deletions = listOf(SyncDeletionEntity(1, SyncDeletionEntity.TODO, 3)),
            snapshot = snapshot, last = last,
        )
        assertEquals(2, p.webChanged)
        assertEquals(1, p.webOnly)
        assertFalse(p.firstSync)
    }

    @Test
    fun 짝지은_서버_할일도_웹에서_바뀐_개수에_센다() {
        val p = plan(
            todos = listOf(todo(1, title = "A")),
            snapshot = snap(listOf(sTodo(7, title = "A", updatedAt = "2026-12-14T12:00:00Z"))),
            last = Instant.parse("2026-12-14T00:00:00Z"),
        )
        assertEquals(1, p.merged)
        assertEquals(1, p.webChanged)
    }

    @Test
    fun 지운_기록의_서버_할일에는_같은_제목_새_할일을_짝짓지_않는다() {
        val p = plan(
            todos = listOf(todo(1, title = "A")),
            deletions = listOf(SyncDeletionEntity(1, SyncDeletionEntity.TODO, 7)),
            snapshot = snap(listOf(sTodo(7, title = "A"))),
        )
        assertEquals(0, p.merged)
        assertEquals(1, p.created)
        assertNull(p.request.todos.single().serverId)
        assertEquals(listOf(7L), p.request.deletedTodoIds)
    }

    @Test
    fun 서버에_없는_serverId는_고칠_개수에_세지_않는다() {
        val p = plan(todos = listOf(todo(1, serverId = 99)), snapshot = snap(listOf(sTodo(7, title = "다른"))))
        assertEquals(0, p.updated)
        assertEquals(0, p.created)
    }

    @Test
    fun 처음_동기화면_webChanged는_0이고_firstSync다() {
        val p = plan(todos = listOf(todo(1, serverId = 1)), snapshot = snap(listOf(sTodo(1))))
        assertEquals(0, p.webChanged)
        assertTrue(p.firstSync)
    }

    @Test
    fun 보상_설정은_모두_보낸다() {
        val p = plan(settings = listOf(RewardSettingEntity("2026-12", 999, 5, 1000), RewardSettingEntity("2027-01", 999, 4, 2000)))
        assertEquals(listOf("2026-12", "2027-01"), p.request.rewardSettings.map { it.month })
        assertEquals(4, p.request.rewardSettings[1].completionsPerReward)
        assertEquals(2000, p.request.rewardSettings[1].rewardAmount)
    }

    @Test
    fun 완료된_할일은_보류를_풀어_보낸다() {
        val p = plan(todos = listOf(todo(1, completed = true, held = true, holdReason = "사유")))
        val u = p.request.todos.single()
        assertTrue(u.completed)
        assertFalse(u.held)
        assertNull(u.holdReason)
        assertNull(u.heldAt)
        assertEquals(now.toString(), u.completedAt)
    }

    @Test
    fun 보류_할일은_사유와_시각을_보낸다() {
        val u = plan(todos = listOf(todo(1, held = true, holdReason = "사유"))).request.todos.single()
        assertTrue(u.held)
        assertEquals("사유", u.holdReason)
        assertEquals(now.toString(), u.heldAt)
        assertEquals("2026-12-20", u.dueDate)
        assertEquals("MEDIUM", u.priority)
    }

    @Test
    fun 긴_제목은_거절한다() {
        val e = assertThrows(IllegalStateException::class.java) { plan(todos = listOf(todo(1, title = "가".repeat(201)))) }
        assertEquals("서버에 보낼 수 없는 긴 내용이 있어요: " + "가".repeat(20), e.message)
    }

    @Test
    fun 길이_경계값은_통과한다() {
        plan(
            todos = listOf(todo(1, title = "a".repeat(200), memo = "m".repeat(2000), completionNote = "n".repeat(2000))),
            spends = listOf(spend(1, memo = "x".repeat(200), amount = 250000)),
        )
    }

    @Test
    fun 긴_메모_완료메모_보류사유_사용메모는_거절한다() {
        assertThrows(IllegalStateException::class.java) { plan(todos = listOf(todo(1, memo = "m".repeat(2001)))) }
        assertThrows(IllegalStateException::class.java) { plan(todos = listOf(todo(1, completionNote = "n".repeat(2001)))) }
        assertThrows(IllegalStateException::class.java) { plan(todos = listOf(todo(1, held = true, holdReason = "r".repeat(501)))) }
        assertThrows(IllegalStateException::class.java) { plan(spends = listOf(spend(1, memo = "x".repeat(201)))) }
    }

    @Test
    fun 빈_제목_사유없는_보류_범위밖_금액은_거절한다() {
        assertThrows(IllegalStateException::class.java) { plan(todos = listOf(todo(1, title = "  "))) }
        assertThrows(IllegalStateException::class.java) { plan(todos = listOf(todo(1, held = true, holdReason = " "))) }
        assertThrows(IllegalStateException::class.java) { plan(todos = listOf(todo(1, held = true, holdReason = null))) }
        assertThrows(IllegalStateException::class.java) { plan(spends = listOf(spend(1, amount = 0))) }
        assertThrows(IllegalStateException::class.java) { plan(spends = listOf(spend(1, amount = 250001))) }
    }

    @Test
    fun 완료된_보류는_사유가_없어도_통과한다() {
        plan(todos = listOf(todo(1, completed = true, held = true, holdReason = null)))
    }

    @Test
    fun 불러오기_미리보기() {
        val pv = SyncPlanner.previewImport(
            todos = listOf(todo(1, serverId = 7), todo(2), todo(3, serverId = 50)),
            deletions = listOf(SyncDeletionEntity(1, SyncDeletionEntity.TODO, 8), SyncDeletionEntity(2, SyncDeletionEntity.SPEND, 3)),
            snapshot = snap(listOf(sTodo(7), sTodo(8)), listOf(SyncSpendJson(3, 1000, "2026-12-20", "SPEND"))),
        )
        assertEquals(2, pv.todos)
        assertEquals(1, pv.spends)
        assertEquals(2, pv.localOnlyTodos)
        assertEquals(2, pv.pendingDeletions)
    }

    @Test
    fun 마이크로초까지_같은_서버_시각은_웹에서_바뀐_것으로_세지_않는다() {
        val last = Instant.parse("2026-12-14T01:00:00.123456Z")
        val same = plan(
            todos = listOf(todo(1, serverId = 7)),
            snapshot = snap(listOf(sTodo(7, updatedAt = "2026-12-14T01:00:00.123456+00:00"))), last = last,
        )
        assertEquals(0, same.webChanged)
        val later = plan(
            todos = listOf(todo(1, serverId = 7)),
            snapshot = snap(listOf(sTodo(7, updatedAt = "2026-12-14T01:00:00.123457Z"))), last = last,
        )
        assertEquals(1, later.webChanged)
    }

    @Test
    fun 서버_스냅샷에_없는_서버번호_할_일_수를_센다() {
        val p = plan(
            todos = listOf(todo(1, serverId = 7), todo(2, serverId = 8), todo(3)),
            snapshot = snap(listOf(sTodo(7))),
        )
        assertEquals(1, p.missingOnWeb)
    }

    private fun sSpend(id: Long, amount: Int = 1000, memo: String? = null, kind: String = "SPEND", on: String = "2026-12-20") =
        SyncSpendJson(id, amount, on, kind, memo)

    @Test
    fun 사용_기록도_날짜_금액_종류_메모가_같으면_낮은_서버번호부터_하나씩_짝짓는다() {
        val p = plan(
            spends = listOf(spend(1, memo = "점심"), spend(2, memo = "점심"), spend(3, memo = "다름")),
            snapshot = snap(spends = listOf(sSpend(30, memo = "점심"), sSpend(20, memo = "점심"), sSpend(40, memo = "점심"))),
        )
        assertEquals(mapOf("s:1" to 20L, "s:2" to 30L), p.pairings)
        assertEquals(listOf<Long?>(20, 30, null), p.request.spends.map { it.serverId })
        assertEquals(0, p.merged) // 합친 개수는 할 일만 센다
    }

    @Test
    fun 종류나_금액이_다른_사용_기록은_짝짓지_않는다() {
        val p = plan(
            spends = listOf(spend(1, kind = SpendKind.PREVIOUS), spend(2, amount = 2000)),
            snapshot = snap(spends = listOf(sSpend(30), sSpend(31, amount = 3000))),
        )
        assertTrue(p.pairings.isEmpty())
    }

    @Test
    fun 이미_쓰이거나_지운_기록인_서버_사용_기록은_짝짓지_않는다() {
        val p = plan(
            spends = listOf(spend(1, serverId = 30), spend(2), spend(3)),
            deletions = listOf(SyncDeletionEntity(1, SyncDeletionEntity.SPEND, 31)),
            snapshot = snap(spends = listOf(sSpend(30), sSpend(31), sSpend(32))),
        )
        assertEquals(mapOf("s:2" to 32L), p.pairings)
        assertNull(p.request.spends.last().serverId)
    }

    @Test
    fun 보상_설정은_서버_허용_범위로_맞춰_보낸다() {
        val p = plan(
            settings = listOf(
                RewardSettingEntity("2026-11", 250000, 500, 300_000),
                RewardSettingEntity("2026-12", 250000, 3, 5000),
            ),
        )
        assertEquals(100, p.request.rewardSettings[0].completionsPerReward)
        assertEquals(250_000, p.request.rewardSettings[0].rewardAmount)
        assertEquals(3, p.request.rewardSettings[1].completionsPerReward)
        assertEquals(5000, p.request.rewardSettings[1].rewardAmount)
    }
}
