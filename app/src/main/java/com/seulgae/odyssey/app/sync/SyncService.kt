package com.seulgae.odyssey.app.sync

import androidx.room.withTransaction
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.reward.MONTHLY_LIMIT
import com.seulgae.odyssey.app.reward.SpendKind
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.reward.data.SpendEntity
import com.seulgae.odyssey.app.sync.data.SyncDeletionEntity
import com.seulgae.odyssey.app.sync.net.OdysseyApi
import com.seulgae.odyssey.app.sync.net.SyncSnapshotJson
import com.seulgae.odyssey.app.sync.net.SyncSpendJson
import com.seulgae.odyssey.app.sync.net.SyncTodoJson
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.data.TodoEntity
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

/** 내보내기 결과 숫자. [removedBecauseDeletedOnWeb]은 웹에서 이미 지워져 폰에서도 지운 할 일 수, [removedSpends]는 사용 기록 수. */
data class ExportResult(
    val created: Int,
    val updated: Int,
    val deleted: Int,
    val removedBecauseDeletedOnWeb: Int,
    val removedSpends: Int = 0,
)

/**
 * 서버와 맞추는 실행부. 불러오기는 로컬을 서버 내용으로 통째로 바꾸고, 내보내기는 [SyncPlanner]가 만든 계획을 서버에 적용한다.
 * 서버 호출이 실패하면(400·401·네트워크) 로컬은 아무것도 바뀌지 않는다. 예외는 [com.seulgae.odyssey.app.sync.net.ApiError]로 전파된다.
 * 서버 반영으로 생기는 로컬 삭제는 삭제 기록을 남기지 않는다(남기면 다음 내보내기 때 서버에 되돌려 알리게 된다).
 * [currentLoginId]는 지금 로그인한 아이디(불러오기·내보내기 뒤 동기화 상태가 속한 계정으로 기록한다).
 */
class SyncService(
    private val db: AppDatabase,
    private val api: OdysseyApi,
    private val state: SyncStateStore,
    private val clock: Clock,
    private val currentLoginId: suspend () -> String? = { null },
) {
    /**
     * 로그인에 성공한 뒤 부른다. 저장된 계정이 있는데 다른 계정이면 서버 번호는 이 계정 것이 아니므로
     * 서버 번호·삭제 기록·마지막 동기화 시각을 한 번에 비우고(안 비우면 내보낼 때 폰 행이 "웹에서 지워짐"으로 지워진다), 새 아이디를 기록한다.
     */
    suspend fun onLoggedIn(loginId: String) {
        val stored = state.loginId()
        if (stored != null && stored != loginId) {
            db.withTransaction {
                db.todoDao().clearServerIds()
                db.rewardDao().clearServerIds()
                db.syncDao().clear()
            }
            state.clear()
        }
        state.setLoginId(loginId)
    }

    /** 서버 내용을 받아 확인 창 숫자를 계산한다. 로컬은 바꾸지 않는다. */
    suspend fun prepareImport(): Pair<SyncSnapshotJson, ImportPreview> {
        val snapshot = api.snapshot()
        val (todos, deletions) = db.withTransaction { db.todoDao().all() to db.syncDao().all() }
        return snapshot to SyncPlanner.previewImport(todos, deletions, snapshot)
    }

    /**
     * 할 일·보상 설정·사용 기록을 한 트랜잭션으로 [snapshot] 내용으로 바꾸고 삭제 기록을 비운 뒤 마지막 동기화 시각을 서버 시각으로 한다.
     * 알림 설정은 건드리지 않는다. 날짜를 읽을 수 없으면 아무것도 바꾸기 전에 예외가 난다.
     */
    suspend fun import(snapshot: SyncSnapshotJson) {
        val serverTime = parseInstant(snapshot.serverTime)
        val todos = snapshot.todos.map(::toEntity)
        val settings = snapshot.rewardSettings.map {
            RewardSettingEntity(it.month, MONTHLY_LIMIT, it.completionsPerReward, it.rewardAmount)
        }
        val spends = snapshot.spends.map(::toEntity)

        val todoDao = db.todoDao()
        val rewardDao = db.rewardDao()
        db.withTransaction {
            todoDao.clear()
            rewardDao.clearSettings()
            rewardDao.clearSpends()
            db.syncDao().clear()
            todoDao.insertAll(todos)
            rewardDao.insertSettings(settings)
            rewardDao.insertSpends(spends)
        }
        state.setLastSyncAt(serverTime)
        currentLoginId()?.let { state.setLoginId(it) }
    }

    /** 서버 내용을 받아 로컬과 비교한 내보내기 계획을 만든다. 로컬은 바꾸지 않는다. */
    suspend fun prepareExport(): ExportPlan {
        val snapshot = api.snapshot()
        val lastSyncAt = state.lastSyncAt()
        return db.withTransaction {
            SyncPlanner.planExport(
                todos = db.todoDao().all(),
                spends = db.rewardDao().allSpends(),
                settings = db.rewardDao().allSettings(),
                deletions = db.syncDao().all(),
                snapshot = snapshot,
                lastSyncAt = lastSyncAt,
            )
        }
    }

    /**
     * 계획을 서버에 적용한 뒤 한 트랜잭션으로 로컬에 반영한다: 받은 서버 번호 저장(짝지은 것 포함),
     * 서버에 없다고 한 행 삭제(삭제 기록 없이), 이번 요청에 실은 삭제 기록 제거.
     * 계획을 만든 뒤 새로 생긴 삭제 기록은 요청에 없었으므로 남는다.
     */
    suspend fun export(plan: ExportPlan): ExportResult = withContext(NonCancellable) {
        // 서버에 반영된 뒤에는 화면을 떠나도 로컬 반영이 빠지지 않게 취소되지 않는 문맥에서 끝까지 한다.
        val result = api.apply(plan.request)
        // 서버 시각이 없거나 읽을 수 없어도 로컬 반영을 막지 않는다. 그때는 마지막 동기화 시각을 그대로 둔다.
        val serverTime = result.serverTime?.let { runCatching { parseInstant(it) }.getOrNull() }
        val newTodoKeys = plan.request.todos.filter { it.serverId == null && it.clientKey !in plan.pairings }.map { it.clientKey }.toSet()
        val newSpendKeys = plan.request.spends.filter { it.serverId == null && it.clientKey !in plan.pairings }.map { it.clientKey }.toSet()
        val sentTodoDeletions = plan.request.deletedTodoIds
        val sentSpendDeletions = plan.request.deletedSpendIds
        // 이번에 짝지어 보낸 행은 서버 번호가 없던 행이다. 확인 중 웹에서 지워졌어도 폰에서는 지우지 않고 번호 없이 둔다.
        val missingTodoIds = result.missingTodos.filter { it !in plan.pairings }.mapNotNull(::localId)
        val missingSpendIds = result.missingSpends.filter { it !in plan.pairings }.mapNotNull(::localId)

        val todoDao = db.todoDao()
        val rewardDao = db.rewardDao()
        db.withTransaction {
            for ((key, serverId) in result.todoIds) {
                val id = localId(key) ?: continue
                val row = todoDao.get(id)
                if (row == null) {
                    // 확인 창이 떠 있는 동안 폰에서 지운 새 행. 서버에 생긴 사본은 다음 내보내기 때 지우도록 기록한다.
                    if (key in newTodoKeys) db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = SyncDeletionEntity.TODO, serverId = serverId)))
                    continue
                }
                if (row.serverId != serverId) todoDao.update(row.copy(serverId = serverId))
            }
            for ((key, serverId) in result.spendIds) {
                val id = localId(key) ?: continue
                val row = rewardDao.getSpend(id)
                if (row == null) {
                    if (key in newSpendKeys) db.syncDao().insertAll(listOf(SyncDeletionEntity(kind = SyncDeletionEntity.SPEND, serverId = serverId)))
                    continue
                }
                if (row.serverId != serverId) rewardDao.updateSpend(row.copy(serverId = serverId))
            }
            if (missingTodoIds.isNotEmpty()) todoDao.deleteByIds(missingTodoIds)
            missingSpendIds.forEach { rewardDao.deleteSpend(it) }
            if (sentTodoDeletions.isNotEmpty()) db.syncDao().deleteByKindAndServerIds(SyncDeletionEntity.TODO, sentTodoDeletions)
            if (sentSpendDeletions.isNotEmpty()) db.syncDao().deleteByKindAndServerIds(SyncDeletionEntity.SPEND, sentSpendDeletions)
        }
        if (serverTime != null) state.setLastSyncAt(serverTime)
        currentLoginId()?.let { state.setLoginId(it) }
        ExportResult(
            created = plan.created, updated = plan.updated, deleted = plan.deleted,
            removedBecauseDeletedOnWeb = missingTodoIds.size, removedSpends = missingSpendIds.size,
        )
    }

    /** `t:<번호>`·`s:<번호>` 형태의 clientKey에서 로컬 번호를 꺼낸다. */
    private fun localId(key: String): Long? = key.substringAfter(':', "").toLongOrNull()

    private fun toEntity(t: SyncTodoJson): TodoEntity {
        val createdAt = t.createdAt?.let(::parseInstant) ?: clock.instant()
        return TodoEntity(
            title = t.title, memo = t.memo, dueDate = t.dueDate?.let(LocalDate::parse),
            priority = Priority.valueOf(t.priority), completed = t.completed,
            completedAt = t.completedAt?.let(::parseInstant), held = t.held, holdReason = t.holdReason,
            heldAt = t.heldAt?.let(::parseInstant), completionNote = t.completionNote, aiFeedback = t.aiFeedback,
            aiFeedbackAt = t.aiFeedbackAt?.let(::parseInstant), createdAt = createdAt,
            updatedAt = t.updatedAt?.let(::parseInstant) ?: createdAt, serverId = t.id,
        )
    }

    private fun toEntity(s: SyncSpendJson) = SpendEntity(
        amount = s.amount, spentOn = LocalDate.parse(s.spentOn), memo = s.memo,
        createdAt = clock.instant(), serverId = s.id, kind = SpendKind.valueOf(s.kind),
    )

    private fun parseInstant(text: String): Instant = OffsetDateTime.parse(text).toInstant()
}
