package com.seulgae.odyssey.app.backup

import androidx.room.withTransaction
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.settings.NotificationSettings
import com.seulgae.odyssey.app.settings.SettingsStore
import com.seulgae.odyssey.app.sync.SyncStateStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate

/** [BackupService.replaceAll] 결과. 데이터는 두 경우 모두 교체됐다. */
enum class ReplaceResult { COMPLETE, NOTIFICATION_FAILED }

/**
 * 모든 데이터를 JSON 한 덩어리로 내보내고, 그 JSON으로 통째로 바꾼다.
 * 파일 접근은 하지 않는다(문자열만 다룬다). [rescheduleNotifications]는 바뀐 알림 설정을 예약에 반영한다.
 */
class BackupService(
    private val db: AppDatabase,
    private val settingsStore: SettingsStore,
    private val syncState: SyncStateStore,
    private val clock: Clock,
    private val rescheduleNotifications: (NotificationSettings) -> Unit,
) {
    /** 저장 창에 처음 보여 줄 파일 이름. */
    fun suggestedFileName(): String = "odyssey-backup-${LocalDate.now(clock)}.json"

    /** 지금 데이터 전부를 백업 JSON으로 만든다. DB는 한 트랜잭션에서 읽어 서로 어긋나지 않게 한다. */
    suspend fun export(): String {
        val todoDao = db.todoDao()
        val rewardDao = db.rewardDao()
        val (todos, settings, spends) = db.withTransaction {
            Triple(todoDao.all(), rewardDao.allSettings(), rewardDao.allSpends())
        }
        val file = BackupFile(
            exportedAt = clock.instant().toString(),
            todos = todos.map { it.toBackup() },
            rewardSettings = settings.map { it.toBackup() },
            spends = spends.map { it.toBackup() },
            notification = settingsStore.current().toBackup(),
        )
        return withContext(Dispatchers.Default) { BackupCodec.encode(file) }
    }

    /** 파일을 검사하고 개수를 알려 준다. 거절하면 [BackupException]. 데이터는 건드리지 않는다. */
    suspend fun inspect(text: String): BackupPreview {
        val file = withContext(Dispatchers.Default) { BackupCodec.decode(text) }
        return BackupPreview(file.todos.size, file.spends.size, file.exportedAt)
    }

    /**
     * 파일을 모두 검사한 뒤에만 DB를 건드린다. 한 트랜잭션으로 비우고 넣으므로(서버 삭제 기록도 함께 비운다) 중간에 실패하면 기존 데이터가 그대로다.
     * 알림 설정은 DB 교체가 끝난 뒤 저장하고 예약을 다시 맞춘다(실패하면 [ReplaceResult.NOTIFICATION_FAILED]).
     */
    suspend fun replaceAll(text: String): ReplaceResult {
        val file = withContext(Dispatchers.Default) { BackupCodec.decode(text) }
        val todos = file.todos.map { it.toEntity() }
        val settings = file.rewardSettings.map { it.toEntity() }
        val spends = file.spends.map { it.toEntity() }
        val notification = file.notification.toSettings()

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
        // 이미 교체가 끝났으므로 알림 단계의 실패는 치명적이지 않다. 부분 성공으로 알린다.
        syncState.clear() // 새 데이터는 아직 서버와 짝이 없다. 트랜잭션 밖이라 커밋 뒤에 비운다.
        return try {
            settingsStore.update(notification)
            rescheduleNotifications(notification)
            ReplaceResult.COMPLETE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ReplaceResult.NOTIFICATION_FAILED
        }
    }
}
