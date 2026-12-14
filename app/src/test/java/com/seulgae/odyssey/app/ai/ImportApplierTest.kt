package com.seulgae.odyssey.app.ai

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.todo.Priority
import com.seulgae.odyssey.app.todo.data.TodoDraft
import com.seulgae.odyssey.app.todo.data.TodoRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 SQLite 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class ImportApplierTest {
    private lateinit var db: AppDatabase
    private lateinit var repo: TodoRepository
    private lateinit var applier: ImportApplier

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = TodoRepository(db.todoDao(), db, Clock.fixed(Instant.parse("2026-12-14T01:00:00Z"), ZoneOffset.UTC))
        applier = ImportApplier(repo)
    }

    @After
    fun tearDown() = db.close()

    private fun draft(title: String, memo: String? = null, due: LocalDate? = null, p: Priority = Priority.MEDIUM) =
        TodoDraft(title, memo, due, p)

    private fun create(title: String, completed: Boolean = false) =
        ImportRow(RowKind.CREATE, title, draft(title), completed, null, emptyList())

    @Test
    fun 새로_만듦_수정_변경없음을_한_번에_반영하고_건수를_돌려준다() = runBlocking {
        val a = repo.create(draft("A", "옛 메모", LocalDate.of(2026, 12, 1)))
        val b = repo.create(draft("B"))
        val rows = listOf(
            create("새 일"),
            create("끝낸 일", completed = true),
            ImportRow(
                RowKind.UPDATE, "A", draft("A", "옛 메모", LocalDate.of(2026, 12, 9), Priority.HIGH), true, a,
                emptyList(),
            ),
            ImportRow(RowKind.UNCHANGED, "B", draft("B"), false, b, emptyList()),
        )

        assertEquals(3, applier.apply(rows))

        val all = repo.all().associateBy { it.title }
        assertEquals(4, all.size)
        assertEquals(false, all.getValue("새 일").completed)
        assertEquals(true, all.getValue("끝낸 일").completed)
        assertNotNull(all.getValue("끝낸 일").completedAt)
        val updated = all.getValue("A")
        assertEquals(LocalDate.of(2026, 12, 9), updated.dueDate)
        assertEquals(Priority.HIGH, updated.priority)
        assertEquals(true, updated.completed)
        assertNotNull(updated.completedAt)
        assertEquals(Priority.MEDIUM, all.getValue("B").priority)
    }

    @Test
    fun UPDATE에서_완료를_해제하면_완료_시각이_지워진다() = runBlocking {
        val id = repo.create(draft("A"), completed = true)
        val row = ImportRow(RowKind.UPDATE, "A", draft("A"), false, id, emptyList())
        assertEquals(1, applier.apply(listOf(row)))
        val todo = repo.get(id)!!
        assertEquals(false, todo.completed)
        assertNull(todo.completedAt)
    }

    @Test
    fun 중간에_실패하면_아무것도_저장되지_않는다() = runBlocking {
        val keep = repo.create(draft("기존", "메모"))
        val gone = repo.create(draft("지워질 일"))
        repo.delete(gone)
        val rows = listOf(
            create("먼저 만든 일"),
            ImportRow(RowKind.UPDATE, "기존", draft("기존", "바뀐 메모"), true, keep, emptyList()),
            ImportRow(RowKind.UPDATE, "지워질 일", draft("지워질 일"), false, gone, emptyList()),
        )

        try {
            applier.apply(rows)
            fail("예외가 나야 해요")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.isNotEmpty())
        }

        val all = repo.all()
        assertEquals(listOf("기존"), all.map { it.title })
        assertEquals("메모", all.single().memo)
        assertEquals(false, all.single().completed)
    }

    @Test
    fun 같은_새로_만듦_행을_두_번_반영하면_두_번째는_실패하고_건수가_그대로다() = runBlocking {
        val rows = listOf(create("A"), create("B"))
        assertEquals(2, applier.apply(rows))
        try {
            applier.apply(rows)
            fail("예외가 나야 해요")
        } catch (e: IllegalStateException) {
            assertEquals("미리보기 이후 할 일이 바뀌었어요. 다시 미리보기 해 주세요", e.message)
        }
        assertEquals(2, repo.all().size)
    }
}
