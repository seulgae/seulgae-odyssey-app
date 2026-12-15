package com.seulgae.odyssey.app.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * 1 → 2: 할 일·사용 기록에 서버 번호(serverId)를, 사용 기록에 종류(kind)를 더하고
 * 지운 서버 행을 기록하는 sync_deletions 테이블을 만든다. 기존 행은 그대로 둔다.
 */
val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `todos` ADD COLUMN `serverId` INTEGER")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_todos_serverId` ON `todos` (`serverId`)")
        db.execSQL("ALTER TABLE `reward_spends` ADD COLUMN `serverId` INTEGER")
        db.execSQL("ALTER TABLE `reward_spends` ADD COLUMN `kind` TEXT NOT NULL DEFAULT 'SPEND'")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reward_spends_serverId` ON `reward_spends` (`serverId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `sync_deletions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`kind` TEXT NOT NULL, `serverId` INTEGER NOT NULL)",
        )
    }
}
