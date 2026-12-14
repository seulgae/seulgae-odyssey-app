package com.seulgae.odyssey.app.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BackupCodecTest {
    private fun todo(id: Long = 1, title: String = "할 일") = TodoBackup(
        id = id, title = title, priority = "MEDIUM", completed = false, held = false,
        createdAt = "2026-12-14T01:00:00Z", updatedAt = "2026-12-14T01:00:00Z",
    )

    private fun file(
        todos: List<TodoBackup> = listOf(todo()),
        settings: List<RewardSettingBackup> = listOf(RewardSettingBackup("2026-12", 30000, 5, 1000)),
        spends: List<SpendBackup> = listOf(SpendBackup(1, 500, "2026-12-10", "메모", "2026-12-10T03:00:00Z")),
    ) = BackupFile(
        exportedAt = "2026-12-14T02:00:00Z", todos = todos, rewardSettings = settings, spends = spends,
        notification = NotificationBackup(true, "08:00"),
    )

    private fun rejects(text: String, message: String = BackupCodec.NOT_BACKUP) {
        try {
            BackupCodec.decode(text)
            fail("거절돼야 해요: $text")
        } catch (e: BackupException) {
            assertEquals(message, e.message)
        }
    }

    @Test
    fun `encode 후 decode 하면 같다`() {
        val f = file(todos = listOf(todo(), todo(2, "두 번째").copy(memo = "메모", dueDate = "2026-12-20", held = true, holdReason = "사유", heldAt = "2026-12-14T01:30:00Z")))
        assertEquals(f, BackupCodec.decode(BackupCodec.encode(f)))
    }

    @Test
    fun `인코딩에 format과 version이 들어간다`() {
        val text = BackupCodec.encode(file())
        assertTrue(text.contains("\"format\": \"seulgae-odyssey-app-backup\""))
        assertTrue(text.contains("\"version\": 1"))
    }

    @Test
    fun `모르는 키는 무시한다`() {
        val text = BackupCodec.encode(file()).replaceFirst("{", "{\"future\": {\"a\": 1},")
        assertEquals(file(), BackupCodec.decode(text))
    }

    @Test
    fun `빈 문자열 빈 객체 다른 형식 잘린 JSON은 거절한다`() {
        rejects("")
        rejects("   ")
        rejects("{}")
        rejects("[]")
        rejects("null")
        rejects("{\"format\": \"other\", \"version\": 1}")
        rejects("{\"todos\": []}")
        rejects(BackupCodec.encode(file()).dropLast(40))
    }

    @Test
    fun `앞으로의 버전은 새 버전 문구로 거절한다`() {
        val text = BackupCodec.encode(file()).replace("\"version\": 1", "\"version\": 2")
        rejects(text, BackupCodec.NEWER_VERSION)
    }

    @Test
    fun `버전이 이상하면 거절한다`() {
        rejects(BackupCodec.encode(file()).replace("\"version\": 1", "\"version\": 0"))
        rejects(BackupCodec.encode(file()).replace("\"version\": 1", "\"version\": \"1\""))
    }

    @Test
    fun `필수 필드가 없으면 거절한다`() {
        rejects(BackupCodec.encode(file()).replace("\"exportedAt\"", "\"x\""))
        rejects(BackupCodec.encode(file()).replace("\"notification\"", "\"x\""))
        rejects(BackupCodec.encode(file()).replace("\"title\"", "\"x\""))
        rejects(BackupCodec.encode(file()).replace("\"monthlyLimit\"", "\"x\""))
    }

    @Test
    fun `값이 규칙에 어긋나면 거절한다`() {
        rejects(BackupCodec.encode(file(todos = listOf(todo(), todo()))))
        rejects(BackupCodec.encode(file(todos = listOf(todo(0)))))
        rejects(BackupCodec.encode(file(todos = listOf(todo(title = " ")))))
        rejects(BackupCodec.encode(file(todos = listOf(todo(title = "가".repeat(201))))))
        rejects(BackupCodec.encode(file(todos = listOf(todo().copy(priority = "URGENT")))))
        rejects(BackupCodec.encode(file(todos = listOf(todo().copy(dueDate = "내일")))))
        rejects(BackupCodec.encode(file(todos = listOf(todo().copy(createdAt = "어제")))))
        rejects(BackupCodec.encode(file(todos = listOf(todo().copy(completed = true)))))
        rejects(BackupCodec.encode(file(todos = listOf(todo().copy(completed = true, completedAt = "2026-12-14T01:00:00Z", held = true)))))
        rejects(BackupCodec.encode(file(settings = listOf(RewardSettingBackup("2026-13", 1000, 5, 100)))))
        rejects(BackupCodec.encode(file(settings = listOf(RewardSettingBackup("2026-12", 1000, 5, 2000)))))
        rejects(BackupCodec.encode(file(settings = listOf(RewardSettingBackup("2026-12", 1000, 0, 100)))))
        rejects(BackupCodec.encode(file(spends = listOf(SpendBackup(1, 0, "2026-12-10", null, "2026-12-10T03:00:00Z")))))
        rejects(BackupCodec.encode(file(spends = listOf(SpendBackup(1, 5, "2026-12-32", null, "2026-12-10T03:00:00Z")))))
        rejects(BackupCodec.encode(file()).replace("08:00", "25:99"))
    }

    @Test
    fun `UTF-8 BOM이 붙어 있어도 읽는다`() {
        assertEquals(file(), BackupCodec.decode("\uFEFF" + BackupCodec.encode(file())))
    }
}
