package com.seulgae.odyssey.app.ai

import com.seulgae.odyssey.app.todo.data.TodoRepository

/** [ImportPlanner]가 만든 행을 한 트랜잭션으로 저장한다. 하나라도 실패하면 아무것도 저장되지 않는다. */
class ImportApplier(private val repo: TodoRepository) {

    /** 반영한 건수(변경 없음 제외)를 돌려준다. 대상 할 일이 사라졌으면 [IllegalStateException]. */
    suspend fun apply(rows: List<ImportRow>): Int = repo.transaction {
        var count = 0
        for (row in rows) {
            when (row.kind) {
                RowKind.CREATE -> repo.create(row.draft, row.completed)
                RowKind.UPDATE -> {
                    val id = checkNotNull(row.targetId) { "수정할 할 일이 지정되지 않았어요" }
                    val current = checkNotNull(repo.get(id)) { "'${row.title}' 할 일이 사라졌어요" }
                    repo.update(id, row.draft)
                    // 완료 상태가 바뀔 때만 setCompleted를 거쳐 완료 시각·보류 규칙을 따른다.
                    if (current.completed != row.completed) repo.setCompleted(id, row.completed)
                }
                RowKind.UNCHANGED -> continue
            }
            count++
        }
        count
    }
}
