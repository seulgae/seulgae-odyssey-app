package com.seulgae.odyssey.app.todo.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.seulgae.odyssey.app.data.AppDatabase
import com.seulgae.odyssey.app.todo.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class TodoRepositoryTest {
    private val now = Instant.parse("2026-12-14T01:00:00Z")
    private lateinit var db: AppDatabase
    private lateinit var repo: TodoRepository

    private fun draft(title: String = "보고서 쓰기") = TodoDraft(
        title = title,
        memo = "초안부터",
        dueDate = LocalDate.of(2026, 12, 20),
        priority = Priority.HIGH,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = TodoRepository(db.todoDao(), db, Clock.fixed(now, ZoneOffset.UTC))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun `create 후 get 하면 모든 필드가 그대로 돌아온다`() = runBlocking {
        val id = repo.create(draft())
        val todo = repo.get(id)!!
        assertEquals(id, todo.id)
        assertEquals("보고서 쓰기", todo.title)
        assertEquals("초안부터", todo.memo)
        assertEquals(LocalDate.of(2026, 12, 20), todo.dueDate)
        assertEquals(Priority.HIGH, todo.priority)
        assertFalse(todo.completed)
        assertNull(todo.completedAt)
        assertFalse(todo.held)
        assertNull(todo.holdReason)
        assertNull(todo.heldAt)
        assertNull(todo.completionNote)
        assertNull(todo.aiFeedback)
        assertNull(todo.aiFeedbackAt)
        assertEquals(now, todo.createdAt)
        assertEquals(now, todo.updatedAt)
    }

    @Test
    fun `completed true 로 만들면 완료 시각이 기록된다`() = runBlocking {
        val todo = repo.get(repo.create(draft(), completed = true))!!
        assertTrue(todo.completed)
        assertEquals(now, todo.completedAt)
    }

    @Test
    fun `update 는 내용만 바꾸고 상태는 유지한다`() = runBlocking {
        val id = repo.create(draft())
        repo.update(id, TodoDraft("새 제목", null, null, Priority.LOW))
        val todo = repo.get(id)!!
        assertEquals("새 제목", todo.title)
        assertNull(todo.memo)
        assertNull(todo.dueDate)
        assertEquals(Priority.LOW, todo.priority)
    }

    @Test
    fun `setCompleted true 는 보류를 풀고 완료 시각을 기록한다`() = runBlocking {
        val id = repo.create(draft())
        repo.hold(id, "자료 기다리는 중")
        repo.setCompleted(id, true)
        val todo = repo.get(id)!!
        assertTrue(todo.completed)
        assertEquals(now, todo.completedAt)
        assertFalse(todo.held)
        assertNull(todo.holdReason)
        assertNull(todo.heldAt)
    }

    @Test
    fun `setCompleted false 는 완료 시각을 지운다`() = runBlocking {
        val id = repo.create(draft(), completed = true)
        repo.setCompleted(id, false)
        val todo = repo.get(id)!!
        assertFalse(todo.completed)
        assertNull(todo.completedAt)
    }

    @Test
    fun `완료된 할 일을 보류하면 IllegalStateException`() = runBlocking {
        val id = repo.create(draft(), completed = true)
        try {
            repo.hold(id, "사유")
            fail("예외가 나야 해요")
        } catch (_: IllegalStateException) {
        }
    }

    @Test
    fun `보류 사유가 공백이면 IllegalArgumentException`() = runBlocking {
        val id = repo.create(draft())
        try {
            repo.hold(id, "  ")
            fail("예외가 나야 해요")
        } catch (_: IllegalArgumentException) {
        }
    }

    @Test
    fun `hold 후 release 하면 보류가 풀린다`() = runBlocking {
        val id = repo.create(draft())
        repo.hold(id, "자료 기다리는 중")
        val held = repo.get(id)!!
        assertTrue(held.held)
        assertEquals("자료 기다리는 중", held.holdReason)
        assertEquals(now, held.heldAt)
        repo.release(id)
        val released = repo.get(id)!!
        assertFalse(released.held)
        assertNull(released.holdReason)
        assertNull(released.heldAt)
    }

    @Test
    fun `없는 id 를 hold 해도 예외가 없다`() = runBlocking {
        repo.hold(999L, "사유")
        assertNull(repo.get(999L))
    }

    @Test
    fun `saveCompletionNote 는 공백이면 null 로 저장한다`() = runBlocking {
        val id = repo.create(draft(), completed = true)
        repo.saveCompletionNote(id, "잘 끝냈어요")
        assertEquals("잘 끝냈어요", repo.get(id)!!.completionNote)
        repo.saveCompletionNote(id, "   ")
        assertNull(repo.get(id)!!.completionNote)
    }

    @Test
    fun `saveFeedbacks 는 두 건을 한 번에 반영한다`() = runBlocking {
        val a = repo.create(draft("a"))
        val b = repo.create(draft("b"))
        repo.saveFeedbacks(mapOf(a to "피드백 A", b to "피드백 B"))
        assertEquals("피드백 A", repo.get(a)!!.aiFeedback)
        assertEquals("피드백 B", repo.get(b)!!.aiFeedback)
        assertEquals(now, repo.get(a)!!.aiFeedbackAt)
        assertEquals(now, repo.get(b)!!.aiFeedbackAt)
    }

    @Test
    fun `delete 와 deleteAll`() = runBlocking {
        val a = repo.create(draft("a"))
        val b = repo.create(draft("b"))
        val c = repo.create(draft("c"))
        repo.delete(a)
        assertNull(repo.get(a))
        repo.deleteAll(listOf(b, c))
        assertTrue(repo.all().isEmpty())
    }

    @Test
    fun `deleteAll 은 999개가 넘는 id도 나눠서 지운다`() = runBlocking {
        val ids = (1..1200).map { repo.create(draft("t$it")) }
        val keep = repo.create(draft("남김"))
        repo.deleteAll(ids)
        assertEquals(listOf(keep), repo.all().map { it.id })
    }

    @Test
    fun `observeAll 은 변경 후 같은 구독으로 새 목록을 내보낸다`() = runBlocking {
        val emissions = Channel<List<String>>(Channel.UNLIMITED)
        val job = launch(Dispatchers.Default) {
            repo.observeAll().collect { list -> emissions.send(list.map { it.title }) }
        }
        try {
            assertEquals(emptyList<String>(), withTimeout(5_000) { emissions.receive() })
            repo.create(draft("a"))
            assertEquals(listOf("a"), withTimeout(5_000) { emissions.receive() })
        } finally {
            job.cancel()
        }
    }

    @Test
    fun `transaction 안에서 예외가 나면 모두 되돌린다`() = runBlocking {
        try {
            repo.transaction {
                repo.create(draft("a"))
                error("실패")
            }
        } catch (_: IllegalStateException) {
        }
        assertTrue(repo.all().isEmpty())
    }

    @Test
    fun deletingSyncedTodoRecordsDeletion() = runBlocking {
        val synced = repo.create(draft("서버 것"))
        val local = repo.create(draft("로컬 것"))
        db.todoDao().update(db.todoDao().get(synced)!!.copy(serverId = 7))

        repo.delete(synced)
        repo.delete(local)

        assertEquals(listOf("TODO" to 7L), db.syncDao().all().map { it.kind to it.serverId })
    }

    @Test
    fun deleteAllRecordsDeletionOnlyForSyncedTodos() = runBlocking {
        val a = repo.create(draft("a"))
        val b = repo.create(draft("b"))
        val c = repo.create(draft("c"))
        db.todoDao().update(db.todoDao().get(a)!!.copy(serverId = 11))
        db.todoDao().update(db.todoDao().get(c)!!.copy(serverId = 12))

        repo.deleteAll(listOf(a, b, c))

        assertEquals(listOf(11L, 12L), db.syncDao().all().map { it.serverId }.sorted())
        assertTrue(db.syncDao().all().all { it.kind == "TODO" })
    }
}
