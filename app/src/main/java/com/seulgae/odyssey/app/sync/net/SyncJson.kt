package com.seulgae.odyssey.app.sync.net

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 서버 `SyncDtos`와 같은 필드명이다. 날짜는 ISO 문자열(`2026-12-14`), 시각은 오프셋 있는 ISO-8601,
 * 우선순위는 LOW|MEDIUM|HIGH, 사용 종류는 SPEND|PREVIOUS.
 * 서버가 기본값 없는 원시 필드(completed, held, amount, 정수)를 빠뜨리면 거절하므로 요청은 [REQUEST_JSON]으로 기본값까지 모두 보낸다.
 */
val REQUEST_JSON: Json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

/** 응답 파싱용. 모르는 필드는 무시한다. */
val RESPONSE_JSON: Json = Json { ignoreUnknownKeys = true }

@Serializable
data class SyncTodoJson(
    val id: Long,
    val title: String,
    val memo: String? = null,
    val dueDate: String? = null,
    val priority: String,
    val completed: Boolean = false,
    val completedAt: String? = null,
    val held: Boolean = false,
    val holdReason: String? = null,
    val heldAt: String? = null,
    val completionNote: String? = null,
    val aiFeedback: String? = null,
    val aiFeedbackAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

@Serializable
data class SyncRewardSettingJson(
    /** 적용 시작 월 `YYYY-MM`. */
    val month: String,
    val completionsPerReward: Int,
    val rewardAmount: Int,
)

@Serializable
data class SyncSpendJson(
    val id: Long,
    val amount: Int,
    val spentOn: String,
    val kind: String,
    val memo: String? = null,
)

@Serializable
data class SyncSnapshotJson(
    val serverTime: String,
    val monthlyLimit: Int,
    val todos: List<SyncTodoJson> = emptyList(),
    val rewardSettings: List<SyncRewardSettingJson> = emptyList(),
    val spends: List<SyncSpendJson> = emptyList(),
)

@Serializable
data class SyncTodoUpsertJson(
    val clientKey: String,
    val serverId: Long? = null,
    val title: String,
    val memo: String? = null,
    val dueDate: String? = null,
    val priority: String,
    val completed: Boolean = false,
    val completedAt: String? = null,
    val held: Boolean = false,
    val holdReason: String? = null,
    val heldAt: String? = null,
    val completionNote: String? = null,
    val aiFeedback: String? = null,
    val aiFeedbackAt: String? = null,
    val createdAt: String? = null,
)

@Serializable
data class SyncSpendUpsertJson(
    val clientKey: String,
    val serverId: Long? = null,
    val amount: Int,
    val spentOn: String,
    val kind: String,
    val memo: String? = null,
)

@Serializable
data class SyncApplyRequestJson(
    val todos: List<SyncTodoUpsertJson> = emptyList(),
    val deletedTodoIds: List<Long> = emptyList(),
    val rewardSettings: List<SyncRewardSettingJson> = emptyList(),
    val spends: List<SyncSpendUpsertJson> = emptyList(),
    val deletedSpendIds: List<Long> = emptyList(),
)

/** clientKey → 서버 번호. 새로 만든 행뿐 아니라 수정된 행도 들어 있을 수 있다. */
@Serializable
data class SyncApplyResultJson(
    val todoIds: Map<String, Long> = emptyMap(),
    val spendIds: Map<String, Long> = emptyMap(),
    val missingTodos: List<String> = emptyList(),
    val missingSpends: List<String> = emptyList(),
    val serverTime: String? = null,
)

/** 서버 오류 응답(ProblemDetail)에서 쓰는 부분. */
@Serializable
internal data class ProblemJson(val detail: String? = null)

/** 로그인 요청 본문. 비밀번호는 보내는 순간에만 메모리에 있다. */
@Serializable
internal data class LoginJson(val loginId: String, val password: String)
