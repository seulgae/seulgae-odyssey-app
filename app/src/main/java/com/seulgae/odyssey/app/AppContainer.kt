package com.seulgae.odyssey.app

import kotlinx.coroutines.flow.first
import android.content.Context
import androidx.room.Room
import com.seulgae.odyssey.app.backup.BackupService
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.data.MIGRATION_1_2
import com.seulgae.odyssey.app.notify.SummaryScheduler
import com.seulgae.odyssey.app.reward.data.RewardRepository
import com.seulgae.odyssey.app.settings.SettingsStore
import com.seulgae.odyssey.app.sync.SyncService
import com.seulgae.odyssey.app.sync.SyncStateStore
import com.seulgae.odyssey.app.sync.net.OdysseyApi
import com.seulgae.odyssey.app.sync.net.SessionStore
import com.seulgae.odyssey.app.todo.data.TodoRepository
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.time.Clock

/**
 * 수동 의존성 컨테이너. 이후 작업에서 저장소·스토어를 프로퍼티로 추가한다.
 * "오늘"은 항상 [clock]에서 구한다(테스트에서 고정 가능).
 */
class AppContainer(
    val context: Context,
    val clock: Clock = Clock.systemDefaultZone(),
) {
    val database: AppDatabase by lazy {
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            .addMigrations(MIGRATION_1_2)
            .build()
    }

    val todoRepository: TodoRepository by lazy {
        TodoRepository(database.todoDao(), database, clock)
    }

    val rewardRepository: RewardRepository by lazy {
        RewardRepository(database.rewardDao(), clock)
    }

    val settingsStore: SettingsStore by lazy { SettingsStore(context) }

    val syncStateStore: SyncStateStore by lazy { SyncStateStore(context) }

    val sessionStore: SessionStore by lazy { SessionStore(context) }

    val odysseyApi: OdysseyApi by lazy {
        OdysseyApi(BuildConfig.SERVER_URL.toHttpUrl(), OdysseyApi.defaultClient(), sessionStore)
    }

    val backupService: BackupService by lazy {
        BackupService(database, settingsStore, syncStateStore, clock) { SummaryScheduler.schedule(context, it, clock) }
    }

    val syncService: SyncService by lazy {
        SyncService(database, odysseyApi, syncStateStore, clock) { sessionStore.loginId.first() }
    }
}
