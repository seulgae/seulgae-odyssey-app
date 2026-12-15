package com.seulgae.odyssey.app.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.seulgae.odyssey.app.reward.data.RewardDao
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.reward.data.SpendEntity
import com.seulgae.odyssey.app.sync.data.SyncDao
import com.seulgae.odyssey.app.sync.data.SyncDeletionEntity
import com.seulgae.odyssey.app.todo.data.TodoDao
import com.seulgae.odyssey.app.todo.data.TodoEntity

/** 앱의 Room 데이터베이스. 버전 2부터 서버 번호·사용 종류·삭제 기록이 있다([MIGRATION_1_2]). */
@Database(
    entities = [TodoEntity::class, RewardSettingEntity::class, SpendEntity::class, SyncDeletionEntity::class],
    version = 2,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun todoDao(): TodoDao

    abstract fun rewardDao(): RewardDao

    abstract fun syncDao(): SyncDao

    companion object {
        const val NAME = "odyssey.db"
    }
}
