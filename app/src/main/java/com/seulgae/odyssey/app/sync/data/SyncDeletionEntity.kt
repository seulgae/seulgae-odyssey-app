package com.seulgae.odyssey.app.sync.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 폰에서 지웠지만 서버에는 아직 남은 행의 기록. 다음 내보내기 때 서버에 삭제를 알리고 비운다.
 * 서버 번호가 있던 행만 기록한다.
 */
@Entity(tableName = "sync_deletions")
data class SyncDeletionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** [TODO] 또는 [SPEND]. */
    val kind: String,
    val serverId: Long,
) {
    companion object {
        const val TODO = "TODO"
        const val SPEND = "SPEND"
    }
}
