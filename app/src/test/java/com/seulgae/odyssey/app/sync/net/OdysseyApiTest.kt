package com.seulgae.odyssey.app.sync.net

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File

// DataStore 파일 이동이 안드로이드 API를 쓰므로 Robolectric으로 돌린다.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
// 네이티브 런타임 DLL은 Windows 애플리케이션 제어 정책에 막히므로 LEGACY 모드로 돌린다.
@SQLiteMode(SQLiteMode.Mode.LEGACY)
class OdysseyApiTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: MockWebServer
    private lateinit var scope: CoroutineScope
    private lateinit var session: SessionStore
    private lateinit var api: OdysseyApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        session = SessionStore(PreferenceDataStoreFactory.create(scope = scope) { File(tmp.root, "session.preferences_pb") })
        api = OdysseyApi(server.url("/"), OdysseyApi.defaultClient(), session)
    }

    @After
    fun tearDown() {
        runCatching { server.close() }
        scope.cancel()
    }

    private fun csrfResponse(token: String = "csrf1") =
        MockResponse.Builder().code(204).addHeader("Set-Cookie", "XSRF-TOKEN=$token; Path=/").build()

    private fun loginResponse(sid: String = "sess1") =
        MockResponse.Builder().code(200).addHeader("Set-Cookie", "SESSION=$sid; Path=/; HttpOnly").body("{}").build()

    private fun problem(code: Int, detail: String) = MockResponse.Builder().code(code)
        .addHeader("Content-Type", "application/problem+json")
        .body("""{"type":"about:blank","title":"x","status":$code,"detail":"$detail"}""").build()

    private fun login() = runBlocking {
        server.enqueue(csrfResponse())
        server.enqueue(loginResponse())
        api.login("seulgae", "pw-1234")
    }

    @Test
    fun `로그인은 csrf를 받은 뒤 토큰 헤더와 쿠키로 보내고 세션과 아이디를 저장한다`() {
        login()
        val csrf = server.takeRequest()
        assertEquals("GET", csrf.method)
        assertEquals("/api/v1/auth/csrf", csrf.url.encodedPath)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/v1/auth/login", req.url.encodedPath)
        assertEquals("csrf1", req.headers["X-XSRF-TOKEN"])
        assertTrue(req.headers["Cookie"]!!.contains("XSRF-TOKEN=csrf1"))
        assertEquals("""{"loginId":"seulgae","password":"pw-1234"}""", req.body!!.utf8())
        runBlocking {
            assertEquals("sess1", session.cookie("SESSION"))
            assertEquals("csrf1", session.cookie("XSRF-TOKEN"))
            assertEquals("seulgae", session.loginId.first())
        }
    }

    @Test
    fun `비밀번호는 세션 저장소에 남지 않는다`() {
        login()
        runBlocking {
            val dump = File(tmp.root, "session.preferences_pb").readBytes().toString(Charsets.ISO_8859_1)
            assertTrue(!dump.contains("pw-1234"))
        }
    }

    @Test
    fun `로그인 뒤 요청에는 세션 쿠키가 붙는다`() {
        login()
        server.takeRequest(); server.takeRequest()
        server.enqueue(MockResponse.Builder().code(200).body(SNAPSHOT).build())
        runBlocking { api.snapshot() }
        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/api/v1/sync/snapshot", req.url.encodedPath)
        val cookie = req.headers["Cookie"]!!
        assertTrue(cookie.contains("SESSION=sess1"))
        assertTrue(cookie.contains("XSRF-TOKEN=csrf1"))
    }

    @Test
    fun `snapshot은 모르는 필드를 무시하고 파싱한다`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(200).body(SNAPSHOT).build())
        val s = api.snapshot()
        assertEquals(250000, s.monthlyLimit)
        assertEquals("2026-12-15T10:00:00+09:00", s.serverTime)
        val t = s.todos.single()
        assertEquals(7L, t.id)
        assertEquals("제목", t.title)
        assertNull(t.memo)
        assertEquals("HIGH", t.priority)
        assertEquals("2026-12-20", t.dueDate)
        assertEquals(false, t.completed)
        assertEquals(5, s.rewardSettings.single().completionsPerReward)
        val spend = s.spends.single()
        assertEquals(3L, spend.id)
        assertEquals("PREVIOUS", spend.kind)
    }

    @Test
    fun `apply 요청 본문은 서버 필드명을 쓰고 기본값 필드도 항상 보낸다`() {
        login()
        server.takeRequest(); server.takeRequest()
        server.enqueue(
            MockResponse.Builder().code(200)
                .body("""{"todoIds":{"t1":11},"spendIds":{"s1":21},"missingTodos":[],"missingSpends":["s9"],"serverTime":"2026-12-15T10:00:00+09:00"}""").build(),
        )
        val result = runBlocking {
            api.apply(
                SyncApplyRequestJson(
                    todos = listOf(SyncTodoUpsertJson(clientKey = "t1", title = "할 일", priority = "LOW")),
                    deletedTodoIds = listOf(4),
                    rewardSettings = listOf(SyncRewardSettingJson("2026-12", 5, 1000)),
                    spends = listOf(SyncSpendUpsertJson(clientKey = "s1", amount = 1500, spentOn = "2026-12-10", kind = "SPEND")),
                    deletedSpendIds = listOf(8),
                ),
            )
        }
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/v1/sync/apply", req.url.encodedPath)
        assertEquals("csrf1", req.headers["X-XSRF-TOKEN"])
        val body = req.body!!.utf8()
        assertTrue(body, body.contains("\"completed\":false"))
        assertTrue(body, body.contains("\"held\":false"))
        for (name in listOf("todos", "deletedTodoIds", "rewardSettings", "spends", "deletedSpendIds", "clientKey", "serverId", "completionsPerReward", "rewardAmount", "spentOn", "kind", "amount")) {
            assertTrue("$name 없음: $body", body.contains("\"$name\""))
        }
        assertEquals(mapOf("t1" to 11L), result.todoIds)
        assertEquals(mapOf("s1" to 21L), result.spendIds)
        assertEquals(listOf("s9"), result.missingSpends)
    }

    @Test
    fun `apply 전에 xsrf 쿠키가 없으면 csrf를 먼저 받는다`() = runBlocking {
        server.enqueue(csrfResponse("fresh"))
        server.enqueue(MockResponse.Builder().code(200).body("{}").build())
        api.apply(SyncApplyRequestJson())
        assertEquals("/api/v1/auth/csrf", server.takeRequest().url.encodedPath)
        val apply = server.takeRequest()
        assertEquals("/api/v1/sync/apply", apply.url.encodedPath)
        assertEquals("fresh", apply.headers["X-XSRF-TOKEN"])
    }

    @Test
    fun `401이면 세션을 비우고 Unauthorized`() {
        login()
        server.enqueue(problem(401, "Unauthorized"))
        try {
            runBlocking { api.snapshot() }
            fail()
        } catch (e: ApiError.Unauthorized) {
            assertEquals("다시 로그인해 주세요.", e.message)
        }
        runBlocking {
            assertNull(session.loginId.first())
            assertNull(session.cookie("SESSION"))
        }
    }

    @Test
    fun `로그인 401은 detail을 담은 Rejected이고 세션은 저장되지 않는다`() {
        server.enqueue(csrfResponse())
        server.enqueue(problem(401, "아이디 또는 비밀번호가 올바르지 않습니다."))
        try {
            runBlocking { api.login("seulgae", "bad") }
            fail()
        } catch (e: ApiError.Rejected) {
            assertEquals("아이디 또는 비밀번호가 올바르지 않습니다.", e.message)
        }
        runBlocking {
            assertNull(session.loginId.first())
            assertNull(session.cookie("SESSION"))
        }
    }

    @Test
    fun `로그인 401에 detail이 없으면 기본 문구`() {
        server.enqueue(csrfResponse())
        server.enqueue(MockResponse.Builder().code(401).build())
        try {
            runBlocking { api.login("seulgae", "bad") }
            fail()
        } catch (e: ApiError.Rejected) {
            assertEquals("아이디 또는 비밀번호를 확인해 주세요.", e.message)
        }
    }

    @Test
    fun `400 ProblemDetail은 detail을 담은 Rejected`() {
        server.enqueue(problem(400, "월 한도를 넘었어요."))
        try {
            runBlocking { api.snapshot() }
            fail()
        } catch (e: ApiError.Rejected) {
            assertEquals("월 한도를 넘었어요.", e.message)
        }
    }

    @Test
    fun `금지어가 든 detail은 일반 문구로 바꾼다`() {
        for (word in listOf("음식", "식비", "배달")) {
            server.enqueue(problem(400, "$word 항목이 잘못됐어요"))
            try {
                runBlocking { api.snapshot() }
                fail()
            } catch (e: ApiError.Rejected) {
                assertEquals("서버가 요청을 거절했어요.", e.message)
            }
        }
    }

    @Test
    fun `서버 오류와 읽을 수 없는 응답은 Unknown`() {
        server.enqueue(MockResponse.Builder().code(500).body("oops").build())
        server.enqueue(MockResponse.Builder().code(200).body("not json").build())
        repeat(2) {
            try {
                runBlocking { api.snapshot() }
                fail()
            } catch (e: ApiError.Unknown) {
                assertEquals("서버와 주고받는 중 문제가 생겼어요.", e.message)
            }
        }
    }

    @Test
    fun `서버가 꺼져 있으면 Network`() {
        server.close()
        try {
            runBlocking { api.snapshot() }
            fail()
        } catch (e: ApiError.Network) {
            assertEquals("서버에 연결할 수 없어요. 인터넷 연결을 확인해 주세요.", e.message)
        }
    }

    @Test
    fun `로그아웃은 서버가 실패해도 세션을 비운다`() {
        login()
        server.enqueue(MockResponse.Builder().code(500).build())
        runBlocking { api.logout() }
        runBlocking {
            assertNull(session.loginId.first())
            assertNull(session.cookie("SESSION"))
            assertNull(session.cookie("XSRF-TOKEN"))
        }
        server.takeRequest(); server.takeRequest()
        val out = server.takeRequest()
        assertEquals("/api/v1/auth/logout", out.url.encodedPath)
        assertEquals("csrf1", out.headers["X-XSRF-TOKEN"])
    }

    @Test
    fun `로그아웃은 서버에 닿지 않아도 세션을 비운다`() {
        login()
        server.close()
        runBlocking { api.logout() }
        runBlocking { assertNull(session.loginId.first()) }
    }

    private companion object {
        const val SNAPSHOT = """{"serverTime":"2026-12-15T10:00:00+09:00","monthlyLimit":250000,"unknown":1,
            "todos":[{"id":7,"title":"제목","memo":null,"dueDate":"2026-12-20","priority":"HIGH","completed":false,"completedAt":null,
              "held":false,"holdReason":null,"heldAt":null,"completionNote":null,"aiFeedback":null,"aiFeedbackAt":null,
              "createdAt":"2026-12-01T09:00:00+09:00","updatedAt":"2026-12-02T09:00:00+09:00","extra":"x"}],
            "rewardSettings":[{"month":"2026-12","completionsPerReward":5,"rewardAmount":1000}],
            "spends":[{"id":3,"amount":1500,"spentOn":"2026-12-10","kind":"PREVIOUS","memo":null}]}"""
    }
}
