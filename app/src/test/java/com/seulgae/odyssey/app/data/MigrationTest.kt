package com.seulgae.odyssey.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 SQLite 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    // 헬퍼가 내부에서 전체 경로로 DB를 여므로 이름도 전체 경로로 넘긴다.
    private val dbName: String =
        ApplicationProvider.getApplicationContext<Context>().getDatabasePath(AppDatabase.NAME).path

    @Test
    fun migrate1To2KeepsRows() {
        helper.createDatabase(dbName, 1).apply {
            execSQL(
                "INSERT INTO todos (id, title, memo, dueDate, priority, completed, completedAt, held, holdReason, " +
                    "heldAt, completionNote, aiFeedback, aiFeedbackAt, createdAt, updatedAt) " +
                    "VALUES (5, '보고서', '메모', '2026-12-20', 'HIGH', 1, 1000, 0, NULL, NULL, '끝', NULL, NULL, 10, 20)",
            )
            execSQL("INSERT INTO reward_settings (month, monthlyLimit, completionsPerReward, rewardAmount) VALUES ('2026-12', 250000, 3, 5000)")
            execSQL("INSERT INTO reward_spends (id, amount, spentOn, memo, createdAt) VALUES (9, 1500, '2026-12-03', '커피', 30)")
            close()
        }

        val db = helper.runMigrationsAndValidate(dbName, 2, true, MIGRATION_1_2)

        db.query("SELECT id, title, memo, dueDate, priority, completed, completedAt, completionNote, createdAt, updatedAt, serverId FROM todos").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(5L, c.getLong(0))
            assertEquals("보고서", c.getString(1))
            assertEquals("메모", c.getString(2))
            assertEquals("2026-12-20", c.getString(3))
            assertEquals("HIGH", c.getString(4))
            assertEquals(1, c.getInt(5))
            assertEquals(1000L, c.getLong(6))
            assertEquals("끝", c.getString(7))
            assertEquals(10L, c.getLong(8))
            assertEquals(20L, c.getLong(9))
            assertTrue(c.isNull(10))
        }
        db.query("SELECT monthlyLimit, completionsPerReward, rewardAmount FROM reward_settings WHERE month = '2026-12'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(250000, c.getInt(0))
            assertEquals(3, c.getInt(1))
            assertEquals(5000, c.getInt(2))
        }
        db.query("SELECT id, amount, spentOn, memo, createdAt, serverId, kind FROM reward_spends").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(9L, c.getLong(0))
            assertEquals(1500, c.getInt(1))
            assertEquals("2026-12-03", c.getString(2))
            assertEquals("커피", c.getString(3))
            assertEquals(30L, c.getLong(4))
            assertTrue(c.isNull(5))
            assertEquals("SPEND", c.getString(6))
        }
        db.query("SELECT COUNT(*) FROM sync_deletions").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
    }
}
