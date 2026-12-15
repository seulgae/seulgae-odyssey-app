package com.seulgae.odyssey.app.backup

import com.seulgae.odyssey.app.reward.MONTHLY_LIMIT
import com.seulgae.odyssey.app.reward.SpendKind
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.reward.data.SpendEntity
import com.seulgae.odyssey.app.settings.NotificationSettings
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.data.TodoEntity
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/** 백업 파일 전체(형식 버전 2, v1도 읽는다). 서버 번호는 파일에 쓰지 않는다. 날짜·시각은 ISO 문자열이다(날짜 `2026-12-14`, 시각 `2026-12-14T01:00:00Z`, 알림 시각 `08:00`). */
@Serializable
data class BackupFile(
    val format: String = FORMAT,
    val version: Int = VERSION,
    val exportedAt: String,
    val todos: List<TodoBackup>,
    val rewardSettings: List<RewardSettingBackup>,
    val spends: List<SpendBackup>,
    val notification: NotificationBackup,
) {
    companion object {
        const val FORMAT = "seulgae-odyssey-app-backup"

        /** 이 앱이 읽고 쓰는 파일 형식 버전. */
        const val VERSION = 2
    }
}

/** 할 일 한 건. 선택 값은 파일에서 빠져 있어도 null로 읽는다. */
@Serializable
data class TodoBackup(
    val id: Long,
    val title: String,
    val memo: String? = null,
    val dueDate: String? = null,
    val priority: String,
    val completed: Boolean,
    val completedAt: String? = null,
    val held: Boolean,
    val holdReason: String? = null,
    val heldAt: String? = null,
    val completionNote: String? = null,
    val aiFeedback: String? = null,
    val aiFeedbackAt: String? = null,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class RewardSettingBackup(
    /** 적용 시작 월 `YYYY-MM`. */
    val month: String,
    val completionsPerReward: Int,
    val rewardAmount: Int,
)

@Serializable
data class SpendBackup(
    val id: Long,
    val amount: Int,
    val spentOn: String,
    val memo: String? = null,
    val createdAt: String,
    /** `SPEND` 또는 `PREVIOUS`. v1 파일에는 없어 `SPEND`로 읽는다. */
    val kind: String = "SPEND",
)

@Serializable
data class NotificationBackup(
    val enabled: Boolean,
    /** `HH:mm` */
    val time: String,
)

/** 불러오기 전 확인 창에 보여 줄 요약. [exportedAt]은 파일에 적힌 ISO 시각 문자열 그대로다. */
data class BackupPreview(val todoCount: Int, val spendCount: Int, val exportedAt: String)

internal fun TodoEntity.toBackup() = TodoBackup(
    id = id, title = title, memo = memo, dueDate = dueDate?.toString(), priority = priority.name,
    completed = completed, completedAt = completedAt?.toString(), held = held, holdReason = holdReason,
    heldAt = heldAt?.toString(), completionNote = completionNote, aiFeedback = aiFeedback,
    aiFeedbackAt = aiFeedbackAt?.toString(), createdAt = createdAt.toString(), updatedAt = updatedAt.toString(),
)

/** 문자열을 해석하지 못하면 [java.time.DateTimeException] 또는 [IllegalArgumentException]을 던진다. */
internal fun TodoBackup.toEntity() = TodoEntity(
    id = id, title = title, memo = memo, dueDate = dueDate?.let(LocalDate::parse),
    priority = Priority.valueOf(priority), completed = completed, completedAt = completedAt?.let(Instant::parse),
    held = held, holdReason = holdReason, heldAt = heldAt?.let(Instant::parse), completionNote = completionNote,
    aiFeedback = aiFeedback, aiFeedbackAt = aiFeedbackAt?.let(Instant::parse),
    createdAt = Instant.parse(createdAt), updatedAt = Instant.parse(updatedAt),
)

internal fun RewardSettingEntity.toBackup() = RewardSettingBackup(month, completionsPerReward, rewardAmount)

internal fun RewardSettingBackup.toEntity() = RewardSettingEntity(month, MONTHLY_LIMIT, completionsPerReward, rewardAmount)

internal fun SpendEntity.toBackup() = SpendBackup(id, amount, spentOn.toString(), memo, createdAt.toString(), kind.name)

internal fun SpendBackup.toEntity() =
    SpendEntity(
        id = id, amount = amount, spentOn = LocalDate.parse(spentOn), memo = memo,
        createdAt = Instant.parse(createdAt), kind = SpendKind.valueOf(kind),
    )

internal fun NotificationSettings.toBackup() = NotificationBackup(enabled, "%02d:%02d".format(Locale.ROOT, time.hour, time.minute))

internal fun NotificationBackup.toSettings() = NotificationSettings(enabled, LocalTime.parse(time))
