package com.seulgae.odyssey.app.sync.ui

import com.seulgae.odyssey.app.sync.ExportPlan
import com.seulgae.odyssey.app.sync.ExportResult
import com.seulgae.odyssey.app.sync.ImportPreview
import com.seulgae.odyssey.app.sync.net.ApiError
import com.seulgae.odyssey.app.sync.net.SyncApplyRequestJson
import com.seulgae.odyssey.app.sync.net.SyncSnapshotJson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ServerSyncViewModelTest {
    private val snapshot = SyncSnapshotJson(serverTime = "2026-12-15T01:00:00Z", monthlyLimit = 250000)
    private val preview = ImportPreview(todos = 3, spends = 2, localOnlyTodos = 0, pendingDeletions = 0)

    private fun plan(
        created: Int = 1, updated: Int = 2, deleted: Int = 3, merged: Int = 0,
        webChanged: Int = 0, webOnly: Int = 0, firstSync: Boolean = false, missingOnWeb: Int = 0,
    ) = ExportPlan(
        request = SyncApplyRequestJson(), created = created, updated = updated, deleted = deleted, merged = merged,
        webChanged = webChanged, webOnly = webOnly, firstSync = firstSync, pairings = emptyMap(), missingOnWeb = missingOnWeb,
    )

    private class Fake : ServerSync {
        val id = MutableStateFlow<String?>(null)
        override val loginId = id
        var last: Instant? = null
        var loginError: Throwable? = null
        var prepareExportError: Throwable? = null
        var exportError: Throwable? = null
        var exportPlan: ExportPlan? = null
        var importPreview: ImportPreview? = null
        var exportGate: CompletableDeferred<Unit>? = null
        var exportCalls = 0
        var prepareExportCalls = 0
        var importCalls = 0
        var loginCalls = 0
        var exportResult = ExportResult(1, 2, 3, 0)
        lateinit var snap: SyncSnapshotJson

        override suspend fun lastSyncAt() = last
        override suspend fun login(loginId: String, password: String) {
            loginCalls++
            loginError?.let { throw it }
            id.value = loginId
        }
        override suspend fun logout() { id.value = null }
        override suspend fun prepareImport() = snap to importPreview!!
        override suspend fun import(snapshot: SyncSnapshotJson) { importCalls++ }
        override suspend fun prepareExport(): ExportPlan {
            prepareExportCalls++
            prepareExportError?.let { throw it }
            return exportPlan!!
        }
        override suspend fun export(plan: ExportPlan): ExportResult {
            exportCalls++
            exportGate?.await()
            exportError?.let { throw it }
            return exportResult
        }
    }

    private lateinit var fake: Fake
    private lateinit var vm: ServerSyncViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        fake = Fake().also { it.snap = snapshot; it.importPreview = preview; it.exportPlan = plan() }
        vm = ServerSyncViewModel(fake)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun 로그인_성공하면_아이디가_보이고_메시지가_온다() = runTest {
        vm.login(" seulgae ", "pw")
        assertEquals("seulgae", vm.loginId.value)
        assertEquals("로그인했어요", vm.messages.first())
        assertFalse(vm.busy.value)
    }

    @Test
    fun 로그인_실패하면_서버_메시지를_보이고_로그아웃_상태다() = runTest {
        fake.loginError = ApiError.Rejected("아이디 또는 비밀번호가 올바르지 않아요.")
        vm.login("a", "bad")
        assertNull(vm.loginId.value)
        assertEquals("아이디 또는 비밀번호가 올바르지 않아요.", vm.messages.first())
        assertFalse(vm.busy.value)
    }

    @Test
    fun 내보내기_확인_창은_조건에_따라_줄이_붙는다() {
        assertEquals("새로 올릴 할 일 1개, 고칠 할 일 2개, 서버에서 지울 할 일 3개", exportConfirmText(plan()))
        val full = exportConfirmText(plan(merged = 4, webChanged = 5, webOnly = 6, firstSync = true)).lines()
        assertEquals(
            listOf(
                "새로 올릴 할 일 1개, 고칠 할 일 2개, 서버에서 지울 할 일 3개",
                "같은 할 일로 보고 합친 것 4개",
                "웹에서 바뀐 할 일 5개가 폰 내용으로 덮이거나 지워져요.",
                "웹에만 있는 할 일 6개는 그대로 두고, 불러오기를 하면 폰에도 들어와요.",
                "처음이라면 먼저 서버에서 불러오기를 권해요.",
            ),
            full,
        )
    }

    @Test
    fun 불러오기_확인_창은_조건에_따라_줄이_붙는다() {
        assertEquals("서버의 할 일 3개, 사용 기록 2개로 폰 데이터를 바꿔요.", importConfirmText(preview))
        assertEquals(
            listOf(
                "서버의 할 일 3개, 사용 기록 2개로 폰 데이터를 바꿔요.",
                "아직 내보내지 않은 폰 할 일 7개는 사라져요.",
                "폰에서 지운 기록 8개도 취소돼요.",
            ),
            importConfirmText(ImportPreview(3, 2, 7, 8)).lines(),
        )
    }

    @Test
    fun 내보내기는_확인_뒤에만_실행되고_취소하면_버린다() = runTest {
        vm.requestExport()
        assertEquals(PendingSync.Export(fake.exportPlan!!), vm.pending.value)
        assertEquals(0, fake.exportCalls)
        vm.cancel()
        assertNull(vm.pending.value)
        vm.confirm()
        assertEquals(0, fake.exportCalls)

        vm.requestExport()
        fake.last = Instant.parse("2026-12-15T01:00:00Z")
        vm.confirm()
        assertEquals(1, fake.exportCalls)
        assertNull(vm.pending.value)
        assertEquals("내보냈어요. 새로 1개, 고침 2개, 지움 3개", vm.messages.first())
        assertEquals(fake.last, vm.lastSyncAt.value)
    }

    @Test
    fun 웹에서_지워진_행이_있으면_결과_메시지에_알린다() {
        assertTrue(exportResultText(ExportResult(0, 1, 0, 2)).endsWith("웹에서 지워진 할 일 2개는 폰에서도 지웠어요."))
        assertFalse(exportResultText(ExportResult(0, 1, 0, 0)).contains("웹에서"))
    }

    @Test
    fun 불러오기도_확인_뒤에만_바꾼다() = runTest {
        vm.requestImport()
        assertEquals(PendingSync.Import(snapshot, preview), vm.pending.value)
        assertEquals(0, fake.importCalls)
        vm.confirm()
        assertEquals(1, fake.importCalls)
        assertEquals("불러왔어요", vm.messages.first())
    }

    @Test
    fun 진행_중_두_번째_내보내기_요청은_무시된다() = runTest {
        vm.requestExport()
        fake.exportGate = CompletableDeferred()
        vm.confirm()
        assertTrue(vm.busy.value)
        vm.confirm()
        vm.requestExport()
        vm.requestImport()
        vm.login("a", "b")
        vm.logout()
        assertEquals(1, fake.exportCalls)
        assertEquals(1, fake.prepareExportCalls)
        assertEquals(0, fake.loginCalls)
        fake.exportGate!!.complete(Unit)
        assertFalse(vm.busy.value)
        assertEquals(1, fake.exportCalls)
    }

    @Test
    fun 만료된_세션이면_로그아웃_상태와_다시_로그인_안내가_나온다() = runTest {
        fake.id.value = "seulgae"
        fake.prepareExportError = ApiError.Unauthorized().also { fake.id.value = null }
        vm.requestExport()
        assertNull(vm.loginId.value)
        assertNull(vm.pending.value)
        assertEquals("다시 로그인해 주세요.", vm.messages.first())
        assertFalse(vm.busy.value)
    }

    @Test
    fun 확인_뒤_실행이_401이면_확인_창도_닫힌다() = runTest {
        fake.id.value = "seulgae"
        vm.requestExport()
        fake.exportError = ApiError.Unauthorized()
        vm.confirm()
        assertNull(vm.pending.value)
        assertEquals("다시 로그인해 주세요.", vm.messages.first())
        assertFalse(vm.busy.value)
    }

    @Test
    fun 계획_검사에서_나온_규칙_위반_메시지를_그대로_보인다() = runTest {
        fake.prepareExportError = IllegalArgumentException("제목이 너무 길어요")
        vm.requestExport()
        assertNull(vm.pending.value)
        assertEquals("제목이 너무 길어요", vm.messages.first())
        assertFalse(vm.busy.value)
    }

    @Test
    fun 로그아웃하면_확인_창을_버린다() = runTest {
        fake.id.value = "seulgae"
        vm.requestExport()
        vm.logout()
        assertNull(vm.pending.value)
        assertNull(vm.loginId.value)
    }

    @Test
    fun 웹에서_지워진_할_일이_있으면_확인_창이_폰에서도_지워진다고_알린다() {
        assertFalse(exportConfirmText(plan()).contains("폰에서도 지워져요"))
        assertTrue(exportConfirmText(plan(missingOnWeb = 4)).lines().contains("웹에서 지워진 할 일 4개는 폰에서도 지워져요."))
    }

    @Test
    fun 내보내기가_네트워크_오류면_불러오기_안내가_붙는다() = runTest {
        vm.requestExport()
        fake.exportError = ApiError.Network()
        vm.confirm()
        assertEquals(
            "서버에 연결할 수 없어요. 인터넷 연결을 확인해 주세요. 다시 내보내기 전에 서버에서 불러오기를 해 주세요.",
            vm.messages.first(),
        )
    }
}
