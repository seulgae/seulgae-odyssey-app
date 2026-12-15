package com.seulgae.odyssey.app.backup

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import com.seulgae.odyssey.app.reward.MONTHLY_LIMIT
import java.time.DateTimeException
import java.time.Instant
import java.time.YearMonth

/** 백업 파일을 거절할 때 던진다. [message]는 사용자에게 그대로 보여 줄 문구다. */
class BackupException(message: String) : Exception(message)

/** 백업 JSON을 읽고 쓴다. [decode]는 형식·버전·모든 기록을 검사하고, 하나라도 틀리면 [BackupException]을 던진다. */
object BackupCodec {
    const val NOT_BACKUP = "오디세이 백업 파일이 아니에요"
    const val NEWER_VERSION = "이 앱보다 새 버전에서 만든 파일이에요"

    // 같은 버전 안에서 키가 늘어나도 읽을 수 있도록 모르는 키는 무시한다.
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    fun decode(text: String): BackupFile {
        val root = try {
            json.parseToJsonElement(text.removePrefix("\uFEFF"))
        } catch (e: SerializationException) {
            throw BackupException(NOT_BACKUP)
        } catch (e: IllegalArgumentException) {
            throw BackupException(NOT_BACKUP)
        }
        val obj = root as? JsonObject ?: throw BackupException(NOT_BACKUP)

        val format = (obj["format"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (format != BackupFile.FORMAT) throw BackupException(NOT_BACKUP)
        val version = (obj["version"] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull
            ?: throw BackupException(NOT_BACKUP)
        if (version > BackupFile.VERSION) throw BackupException(NEWER_VERSION)
        if (version < 1) throw BackupException(NOT_BACKUP)

        val file = try {
            json.decodeFromJsonElement(BackupFile.serializer(), obj)
        } catch (e: SerializationException) {
            throw BackupException(NOT_BACKUP)
        } catch (e: IllegalArgumentException) {
            throw BackupException(NOT_BACKUP)
        }
        try {
            validate(file)
        } catch (e: DateTimeException) {
            throw BackupException(NOT_BACKUP)
        } catch (e: IllegalArgumentException) {
            throw BackupException(NOT_BACKUP)
        }
        return file
    }

    /** 규칙에 어긋나면 예외를 던진다. 호출한 쪽이 [BackupException]으로 바꾼다. */
    private fun validate(file: BackupFile) {
        Instant.parse(file.exportedAt)

        require(file.todos.map { it.id }.toSet().size == file.todos.size)
        file.todos.forEach { t ->
            require(t.id >= 1)
            val e = t.toEntity() // 날짜·시각·중요도 해석
            require(e.title.isNotBlank() && e.title.length <= 200)
            require((e.memo?.length ?: 0) <= 2000)
            require((e.holdReason?.length ?: 0) <= 500)
            require((e.completionNote?.length ?: 0) <= 2000)
            require((e.aiFeedback?.length ?: 0) <= 4000)
            // 앱이 항상 지키는 규칙: 완료 시각은 완료한 할 일에만 있고, 완료한 할 일은 보류할 수 없다.
            require(e.completed == (e.completedAt != null))
            require(!(e.completed && e.held))
            // 보류한 할 일에는 사유가 있어야 한다.
            require(!e.held || !e.holdReason.isNullOrBlank())
        }

        require(file.rewardSettings.map { it.month }.toSet().size == file.rewardSettings.size)
        file.rewardSettings.forEach { s ->
            require(YearMonth.parse(s.month).toString() == s.month)
            require(s.completionsPerReward in 1..100)
            require(s.rewardAmount in 1..MONTHLY_LIMIT)
        }

        require(file.spends.map { it.id }.toSet().size == file.spends.size)
        file.spends.forEach { s ->
            require(s.id >= 1)
            val e = s.toEntity()
            require(e.amount >= 1)
            require((e.memo?.length ?: 0) <= 200)
        }

        file.notification.toSettings()
    }
}
