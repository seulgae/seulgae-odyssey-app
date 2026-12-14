package com.seulgae.odyssey.app.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.seulgae.odyssey.app.reward.data.RewardDao
import com.seulgae.odyssey.app.reward.data.RewardSettingEntity
import com.seulgae.odyssey.app.reward.data.SpendEntity
import com.seulgae.odyssey.app.todo.data.TodoDao
import com.seulgae.odyssey.app.todo.data.TodoEntity

/** 앱의 Room 데이터베이스. 배포 전이라 이후 엔티티를 더해도 version 1을 유지한다. */
@Database(entities = [TodoEntity::class, RewardSettingEntity::class, SpendEntity::class], version = 1, exportSchema = true)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun todoDao(): TodoDao

    abstract fun rewardDao(): RewardDao

    companion object {
        const val NAME = "odyssey.db"
    }
}
