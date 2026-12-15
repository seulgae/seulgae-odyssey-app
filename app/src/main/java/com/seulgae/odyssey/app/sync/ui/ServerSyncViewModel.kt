package com.seulgae.odyssey.app.sync.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.seulgae.odyssey.app.AppContainer
import com.seulgae.odyssey.app.common.userAction
import com.seulgae.odyssey.app.sync.ExportPlan
import com.seulgae.odyssey.app.sync.ExportResult
import com.seulgae.odyssey.app.sync.ImportPreview
import com.seulgae.odyssey.app.sync.SyncService
import com.seulgae.odyssey.app.sync.SyncStateStore
import com.seulgae.odyssey.app.sync.net.ApiError
import com.seulgae.odyssey.app.sync.net.OdysseyApi
import com.seulgae.odyssey.app.sync.net.SessionStore
import com.seulgae.odyssey.app.sync.net.SyncSnapshotJson
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant

/** 화면이 서버와 주고받는 일. 실제 구현은 [SyncGateway], 테스트는 가짜로 바꾼다. */
interface ServerSync {
    /** 로그인한 아이디. 로그아웃 상태(세션 만료 포함)면 null. */
    val loginId: Flow<String?>
    suspend fun lastSyncAt(): Instant?
    suspend fun login(loginId: String, password: String)
    suspend fun logout()
    suspend fun prepareImport(): Pair<SyncSnapshotJson, ImportPreview>
    suspend fun import(snapshot: SyncSnapshotJson)
    suspend fun prepareExport(): ExportPlan
    suspend fun export(plan: ExportPlan): ExportResult
}

class SyncGateway(
    private val api: OdysseyApi,
    private val session: SessionStore,
    private val service: SyncService,
    private val state: SyncStateStore,
) : ServerSync {
    override val loginId: Flow<String?> = session.loginId
    override suspend fun lastSyncAt(): Instant? = state.lastSyncAt()
    override suspend fun login(loginId: String, password: String) {
        api.login(loginId, password)
        service.onLoggedIn(loginId)
    }
    override suspend fun logout() = api.logout()
    override suspend fun prepareImport() = service.prepareImport()
    override suspend fun import(snapshot: SyncSnapshotJson) = service.import(snapshot)
    override suspend fun prepareExport() = service.prepareExport()
    override suspend fun export(plan: ExportPlan) = service.export(plan)
}

/** 확인 창을 기다리는, 이미 계산해 둔 작업. 취소하면 버린다. */
sealed interface PendingSync {
    data class Export(val plan: ExportPlan) : PendingSync
    data class Import(val snapshot: SyncSnapshotJson, val preview: ImportPreview) : PendingSync
}

/** 내보내기 확인 창 본문. 숫자가 0이면 해당 줄은 빼고, 처음 내보내기면 불러오기를 권한다. */
internal fun exportConfirmText(plan: ExportPlan): String = buildList {
    add("새로 올릴 할 일 ${plan.created}개, 고칠 할 일 ${plan.updated}개, 서버에서 지울 할 일 ${plan.deleted}개")
    if (plan.merged > 0) add("같은 할 일로 보고 합친 것 ${plan.merged}개")
    if (plan.webChanged > 0) add("웹에서 바뀐 할 일 ${plan.webChanged}개가 폰 내용으로 덮이거나 지워져요.")
    if (plan.missingOnWeb > 0) add("웹에서 지워진 할 일 ${plan.missingOnWeb}개는 폰에서도 지워져요.")
    if (plan.webOnly > 0) add("웹에만 있는 할 일 ${plan.webOnly}개는 그대로 두고, 불러오기를 하면 폰에도 들어와요.")
    if (plan.firstSync) add("처음이라면 먼저 서버에서 불러오기를 권해요.")
}.joinToString("\n")

internal fun importConfirmText(p: ImportPreview): String = buildList {
    add("서버의 할 일 ${p.todos}개, 사용 기록 ${p.spends}개로 폰 데이터를 바꿔요.")
    if (p.localOnlyTodos > 0) add("아직 내보내지 않은 폰 할 일 ${p.localOnlyTodos}개는 사라져요.")
    if (p.pendingDeletions > 0) add("폰에서 지운 기록 ${p.pendingDeletions}개도 취소돼요.")
}.joinToString("\n")

internal fun exportResultText(r: ExportResult): String {
    val base = "내보냈어요. 새로 ${r.created}개, 고침 ${r.updated}개, 지움 ${r.deleted}개"
    return if (r.removedBecauseDeletedOnWeb > 0) "$base. 웹에서 지워진 할 일 ${r.removedBecauseDeletedOnWeb}개는 폰에서도 지웠어요." else base
}

/** 설정 화면 "서버 연결" 상태. 로그인·준비·실행 중에는 새 요청을 무시한다. */
class ServerSyncViewModel(private val sync: ServerSync) : ViewModel() {
    val loginId: StateFlow<String?> = sync.loginId.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _lastSyncAt = MutableStateFlow<Instant?>(null)
    val lastSyncAt: StateFlow<Instant?> = _lastSyncAt

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    private val _pending = MutableStateFlow<PendingSync?>(null)
    val pending: StateFlow<PendingSync?> = _pending

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        viewModelScope.launch { refreshLastSync() }
    }

    private fun begin(): Boolean = _busy.compareAndSet(false, true)

    private suspend fun refreshLastSync() {
        _lastSyncAt.value = runCatching { sync.lastSyncAt() }.getOrNull()
    }

    /** 실행하고, 실패하면 userAction 문구를 스낵바로 보낸다. 401이면 확인 창도 닫는다(세션은 이미 비워졌다). */
    private suspend fun <T> act(block: suspend () -> T): T? = userAction(onError = { _messages.trySend(it) }) {
        try {
            block()
        } catch (e: ApiError.Unauthorized) {
            _pending.value = null
            throw e
        }
    }

    /** 비밀번호는 이 호출 안에서만 쓰고 어디에도 보관하지 않는다. */
    fun login(id: String, password: String) {
        if (!begin()) return
        viewModelScope.launch {
            try {
                if (act { sync.login(id.trim(), password) } != null) {
                    _messages.trySend("로그인했어요")
                    refreshLastSync()
                }
            } finally {
                _busy.value = false
            }
        }
    }

    fun logout() {
        if (!begin()) return
        viewModelScope.launch {
            try {
                _pending.value = null
                act { sync.logout() }
            } finally {
                _busy.value = false
            }
        }
    }

    fun requestExport() {
        if (!begin()) return
        viewModelScope.launch {
            try {
                act { sync.prepareExport() }?.let { _pending.value = PendingSync.Export(it) }
            } finally {
                _busy.value = false
            }
        }
    }

    fun requestImport() {
        if (!begin()) return
        viewModelScope.launch {
            try {
                act { sync.prepareImport() }?.let { (snapshot, preview) -> _pending.value = PendingSync.Import(snapshot, preview) }
            } finally {
                _busy.value = false
            }
        }
    }

    /** 실행 중에는 닫지 않는다. */
    fun cancel() {
        if (!_busy.value) _pending.value = null
    }

    fun confirm() {
        val target = _pending.value ?: return
        if (!begin()) return
        viewModelScope.launch {
            try {
                val message = act {
                    when (target) {
                        is PendingSync.Export -> try {
                            exportResultText(sync.export(target.plan))
                        } catch (e: ApiError.Network) {
                            throw ApiError.Rejected("${e.message} $RETRY_HINT")
                        }
                        is PendingSync.Import -> {
                            sync.import(target.snapshot)
                            "불러왔어요"
                        }
                    }
                }
                _pending.value = null
                if (message != null) {
                    _messages.trySend(message)
                    refreshLastSync()
                }
            } finally {
                _busy.value = false
            }
        }
    }

    companion object {
        private const val RETRY_HINT = "다시 내보내기 전에 서버에서 불러오기를 해 주세요."

        fun factory(container: AppContainer) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ServerSyncViewModel(
                SyncGateway(container.odysseyApi, container.sessionStore, container.syncService, container.syncStateStore),
            ) as T
        }
    }
}
