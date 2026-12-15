package com.seulgae.odyssey.app.sync

import com.seulgae.odyssey.app.reward.MONTHLY_LIMIT
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.reward.data.SpendEntity
import com.seulgae.odyssey.app.sync.data.SyncDeletionEntity
import com.seulgae.odyssey.app.sync.net.SyncApplyRequestJson
import com.seulgae.odyssey.app.sync.net.SyncRewardSettingJson
import com.seulgae.odyssey.app.sync.net.SyncSnapshotJson
import com.seulgae.odyssey.app.sync.net.SyncSpendUpsertJson
import com.seulgae.odyssey.app.sync.net.SyncTodoUpsertJson
import com.seulgae.odyssey.app.todo.data.TodoEntity
import java.time.Instant
import java.time.OffsetDateTime

/**
 * 내보내기 계획. [request]는 서버에 보낼 본문, 나머지는 확인 창에 보일 숫자다.
 * [pairings]는 새로 짝지어진 할 일(제목·마감일이 같음)과 사용 기록(날짜·금액·종류·메모가 같음)의 clientKey → 서버 번호.
 * [merged]는 짝지은 할 일 수, [missingOnWeb]은 서버 번호가 있는데 서버에 없어(웹에서 지워져) 폰에서도 지워질 할 일 수.
 */
data class ExportPlan(
    val request: SyncApplyRequestJson,
    val created: Int,
    val updated: Int,
    val deleted: Int,
    val merged: Int,
    val webChanged: Int,
    val webOnly: Int,
    val firstSync: Boolean,
    val pairings: Map<String, Long>,
    val missingOnWeb: Int = 0,
)

/** 불러오기 확인 창 숫자. */
data class ImportPreview(val todos: Int, val spends: Int, val localOnlyTodos: Int, val pendingDeletions: Int)

/** 내보낼 내용과 확인 창 숫자를 계산하는 순수 함수 모음. */
object SyncPlanner {
    private const val MAX_TITLE = 200
    private const val MAX_MEMO = 2000
    private const val MAX_HOLD_REASON = 500
    private const val MAX_COMPLETION_NOTE = 2000
    private const val MAX_SPEND_MEMO = 200
    private const val MAX_AMOUNT = MONTHLY_LIMIT
    private const val MAX_COMPLETIONS = 100

    fun planExport(
        todos: List<TodoEntity>,
        spends: List<SpendEntity>,
        settings: List<RewardSettingEntity>,
        deletions: List<SyncDeletionEntity>,
        snapshot: SyncSnapshotJson,
        lastSyncAt: Instant?,
    ): ExportPlan {
        todos.forEach(::validate)
        spends.forEach(::validate)

        val serverTodos = snapshot.todos.associateBy { it.id }
        // 이미 서버 번호가 있는 폰 할 일이 쓰는 서버 할 일은 짝짓기 후보에서 뺀다.
        // 폰에서 지운 기록의 서버 할 일도 뺀다. 지우고 같은 제목으로 다시 만든 할 일이 지운 행과 짝지어지면 서버가 거절한다.
        val deletedTodoIds = deletions.filter { it.kind == SyncDeletionEntity.TODO }.map { it.serverId }
        val taken = (todos.mapNotNull { it.serverId } + deletedTodoIds).toMutableSet()
        val candidates = snapshot.todos.sortedBy { it.id }.filter { it.id !in taken }.toMutableList()

        val pairings = linkedMapOf<String, Long>()
        var created = 0
        var updated = 0
        val upserts = todos.map { t ->
            val key = "t:${t.id}"
            val serverId = t.serverId ?: run {
                val match = candidates.firstOrNull { it.title == t.title && it.dueDate == t.dueDate?.toString() }
                if (match != null) {
                    candidates.remove(match)
                    pairings[key] = match.id
                    taken += match.id
                }
                match?.id
            }
            when {
                t.serverId != null -> if (t.serverId in serverTodos) updated++
                serverId == null -> created++
            }
            upsert(key, serverId, t)
        }

        val deletedSpendIds = deletions.filter { it.kind == SyncDeletionEntity.SPEND }.map { it.serverId }
        // 사용 기록도 같은 방식으로 짝짓는다. 파일 복원 뒤나 이미 기록이 있는 계정에 처음 내보낼 때 중복을 막는다.
        val takenSpends = (spends.mapNotNull { it.serverId } + deletedSpendIds).toMutableSet()
        val spendCandidates = snapshot.spends.sortedBy { it.id }.filter { it.id !in takenSpends }.toMutableList()
        val spendUpserts = spends.map { s ->
            val key = "s:${s.id}"
            val serverId = s.serverId ?: run {
                val match = spendCandidates.firstOrNull {
                    it.spentOn == s.spentOn.toString() && it.amount == s.amount && it.kind == s.kind.name &&
                        it.memo.orEmpty() == s.memo.orEmpty()
                }
                if (match != null) {
                    spendCandidates.remove(match)
                    pairings[key] = match.id
                }
                match?.id
            }
            SyncSpendUpsertJson(
                clientKey = key, serverId = serverId, amount = s.amount,
                spentOn = s.spentOn.toString(), kind = s.kind.name, memo = s.memo,
            )
        }

        val deletedTodosInSnapshot = deletedTodoIds.filter { it in serverTodos }
        // created·updated·deleted는 확인 창 문구("할 일 N개")에 맞춰 할 일만 센다.
        val deleted = deletedTodosInSnapshot.size

        // 폰이 고치거나(짝지은 것 포함) 지울 서버 할 일 번호.
        val touched = (upserts.mapNotNull { it.serverId } + deletedTodosInSnapshot).filter { it in serverTodos }.toSet()
        val webChanged = if (lastSyncAt == null) 0 else touched.count { id ->
            val at = serverTodos.getValue(id).updatedAt?.let(::parseInstant)
            at != null && at.isAfter(lastSyncAt)
        }
        val missingOnWeb = todos.count { it.serverId != null && it.serverId !in serverTodos }
        val webOnly = snapshot.todos.count { it.id !in touched && it.id !in taken }

        val request = SyncApplyRequestJson(
            todos = upserts,
            deletedTodoIds = deletedTodoIds,
            // v1에서 만든 설정이 서버 허용 범위를 넘어도 내보내기가 막히지 않게 범위 안으로 맞춘다.
            rewardSettings = settings.map {
                SyncRewardSettingJson(
                    it.month, it.completionsPerReward.coerceIn(1, MAX_COMPLETIONS), it.rewardAmount.coerceIn(1, MAX_AMOUNT),
                )
            },
            spends = spendUpserts,
            deletedSpendIds = deletedSpendIds,
        )
        return ExportPlan(
            request = request, created = created, updated = updated, deleted = deleted,
            merged = pairings.keys.count { it.startsWith("t:") }, webChanged = webChanged, webOnly = webOnly,
            firstSync = lastSyncAt == null, pairings = pairings, missingOnWeb = missingOnWeb,
        )
    }

    /** 불러오기 확인 창에 보일 숫자. 폰에만 있는 할 일은 불러오면 사라진다. */
    fun previewImport(
        todos: List<TodoEntity>,
        deletions: List<SyncDeletionEntity>,
        snapshot: SyncSnapshotJson,
    ): ImportPreview {
        val serverTodoIds = snapshot.todos.map { it.id }.toSet()
        val serverSpendIds = snapshot.spends.map { it.id }.toSet()
        val pending = deletions.count {
            if (it.kind == SyncDeletionEntity.TODO) it.serverId in serverTodoIds else it.serverId in serverSpendIds
        }
        return ImportPreview(
            todos = snapshot.todos.size,
            spends = snapshot.spends.size,
            localOnlyTodos = todos.count { it.serverId == null || it.serverId !in serverTodoIds },
            pendingDeletions = pending,
        )
    }

    /** 완료가 보류보다 우선한다. 서버는 완료이면서 보류인 할 일을 거절한다. */
    private fun upsert(key: String, serverId: Long?, t: TodoEntity): SyncTodoUpsertJson {
        val held = t.held && !t.completed
        return SyncTodoUpsertJson(
            clientKey = key, serverId = serverId, title = t.title, memo = t.memo,
            dueDate = t.dueDate?.toString(), priority = t.priority.name,
            completed = t.completed, completedAt = t.completedAt?.toString(),
            held = held, holdReason = if (held) t.holdReason else null,
            heldAt = if (held) t.heldAt?.toString() else null,
            completionNote = t.completionNote, aiFeedback = t.aiFeedback,
            aiFeedbackAt = t.aiFeedbackAt?.toString(), createdAt = t.createdAt.toString(),
        )
    }

    private fun validate(t: TodoEntity) {
        val tooLong = t.title.length > MAX_TITLE ||
            (t.memo?.length ?: 0) > MAX_MEMO ||
            (t.completionNote?.length ?: 0) > MAX_COMPLETION_NOTE ||
            (t.held && !t.completed && (t.holdReason?.length ?: 0) > MAX_HOLD_REASON)
        if (tooLong) throw IllegalStateException("서버에 보낼 수 없는 긴 내용이 있어요: ${t.title.take(20)}")
        if (t.title.isBlank()) throw IllegalStateException("서버에 보낼 수 없는 빈 제목이 있어요")
        if (t.held && !t.completed && t.holdReason.isNullOrBlank()) {
            throw IllegalStateException("서버에 보낼 수 없는 보류 할 일이 있어요(사유 없음): ${t.title.take(20)}")
        }
    }

    private fun validate(s: SpendEntity) {
        if ((s.memo?.length ?: 0) > MAX_SPEND_MEMO) {
            throw IllegalStateException("서버에 보낼 수 없는 긴 내용이 있어요: ${s.memo!!.take(20)}")
        }
        if (s.amount !in 1..MAX_AMOUNT) {
            throw IllegalStateException("서버에 보낼 수 없는 금액이 있어요: ${s.amount}원")
        }
    }

    private fun parseInstant(text: String): Instant? =
        runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
}
