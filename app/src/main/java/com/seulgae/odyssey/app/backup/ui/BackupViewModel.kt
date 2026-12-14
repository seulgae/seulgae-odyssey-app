package com.seulgae.odyssey.app.backup.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.seulgae.odyssey.app.AppContainer
import com.seulgae.odyssey.app.backup.BackupException
import com.seulgae.odyssey.app.backup.BackupPreview
import com.seulgae.odyssey.app.backup.BackupService
import com.seulgae.odyssey.app.backup.ReplaceResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** 확인을 기다리는 불러오기. 확인하면 [text]로 바꾼다. */
data class PendingImport(val text: String, val preview: BackupPreview)

/** 설정 화면의 내보내기·불러오기 상태. 한 번에 한 작업만 한다. */
class BackupViewModel(
    private val service: BackupService,
    private val io: BackupFileIo,
) : ViewModel() {
    private val _busy = MutableStateFlow(false)

    /** 내보내기·검사·교체 중이면 true. 이 동안 새 작업은 무시한다. */
    val busy: StateFlow<Boolean> = _busy

    private val _pending = MutableStateFlow<PendingImport?>(null)
    val pending: StateFlow<PendingImport?> = _pending

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** 스낵바로 보여 줄 결과 문구. */
    val messages: Flow<String> = _messages.receiveAsFlow()

    fun suggestedFileName(): String = service.suggestedFileName()

    /** 한 번에 한 작업만 허용한다. 동기적으로 표시해 연속 호출도 막는다. */
    private fun begin(): Boolean = _busy.compareAndSet(false, true)

    fun export(uri: Uri) {
        if (!begin()) return
        viewModelScope.launch {
            try {
                io.write(uri, service.export())
                _messages.trySend("내보냈어요")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _messages.trySend("내보내지 못했어요")
            } finally {
                _busy.value = false
            }
        }
    }

    /** 고른 파일을 검사해 확인 창을 띄운다. 거절되면 문구만 보여 주고 아무것도 바꾸지 않는다. */
    fun inspect(uri: Uri) {
        if (!begin()) return
        viewModelScope.launch {
            try {
                val text = io.read(uri)
                _pending.value = PendingImport(text, service.inspect(text))
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                _messages.trySend(e.message ?: READ_FAILED)
            } catch (e: Exception) {
                _messages.trySend(READ_FAILED)
            } catch (e: OutOfMemoryError) {
                _messages.trySend(READ_FAILED)
            } finally {
                _busy.value = false
            }
        }
    }

    fun cancelImport() {
        if (!_busy.value) _pending.value = null
    }

    fun confirmImport() {
        val target = _pending.value ?: return
        if (!begin()) return
        viewModelScope.launch {
            try {
                val result = service.replaceAll(target.text)
                _pending.value = null
                _messages.trySend(
                    when (result) {
                        ReplaceResult.COMPLETE -> "불러왔어요"
                        ReplaceResult.NOTIFICATION_FAILED -> "불러왔어요. 알림 설정은 설정 화면에서 다시 확인해 주세요"
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: BackupException) {
                _pending.value = null
                _messages.trySend(e.message ?: READ_FAILED)
            } catch (e: Exception) {
                _pending.value = null
                _messages.trySend("불러오지 못했어요")
            } finally {
                _busy.value = false
            }
        }
    }

    companion object {
        private const val READ_FAILED = "파일을 읽을 수 없어요"

        fun factory(container: AppContainer) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                BackupViewModel(container.backupService, BackupFileIo(container.context.contentResolver)) as T
        }
    }
}
