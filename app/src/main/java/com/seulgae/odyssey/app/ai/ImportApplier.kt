package com.seulgae.odyssey.app.ai

import com.seulgae.odyssey.app.todo.data.TodoRepository
import java.util.Locale

/** [ImportPlanner]가 만든 행을 한 트랜잭션으로 저장한다. 하나라도 실패하면 아무것도 저장되지 않는다. */
class ImportApplier(private val repo: TodoRepository) {

    /** 반영한 건수(변경 없음 제외)를 돌려준다. 대상 할 일이 사라졌거나
     * 같은 제목의 미완료 할 일이 새로 생겼으면(미리보기가 낡았으면) [IllegalStateException]. */
    suspend fun apply(rows: List<ImportRow>): Int = repo.transaction {
        var count = 0
        // 미리보기 이후 같은 제목의 미완료 할 일이 생겼는지 보려고 제목 키를 모아 둔다.
        val openKeys = repo.all().filter { !it.completed }.map { it.title.trim().lowercase(Locale.ROOT) }.toMutableSet()
        for (row in rows) {
            when (row.kind) {
                RowKind.CREATE -> {
                    val key = row.title.trim().lowercase(Locale.ROOT)
                    check(key !in openKeys) { "미리보기 이후 할 일이 바뀌었어요. 다시 미리보기 해 주세요" }
                    if (!row.completed) openKeys.add(key)
                    repo.create(row.draft, row.completed)
                }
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
