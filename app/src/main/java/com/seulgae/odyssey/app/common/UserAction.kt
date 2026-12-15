package com.seulgae.odyssey.app.common

import com.seulgae.odyssey.app.ai.PasteException
import com.seulgae.odyssey.app.sync.net.ApiError
import kotlin.coroutines.cancellation.CancellationException

/** 알 수 없는 오류를 사용자에게 보여 줄 때 쓰는 공통 문구. */
const val GENERIC_ERROR = "처리하지 못했어요. 잠시 후 다시 시도해 주세요"

/**
 * 사용자 동작을 실행하고, 실패하면 앱이 죽는 대신 [onError]로 문구를 넘긴다.
 * 취소는 그대로 다시 던지고, 서버 오류(ApiError)는 자기 문구를, 규칙 위반(IllegalState/IllegalArgument/Paste)은 메시지를,
 * 그 밖의 예외(DB·입출력 등)는 [GENERIC_ERROR]를 넘긴다. 실패하면 null을 돌려준다.
 */
suspend fun <T> userAction(onError: (String) -> Unit, block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: ApiError) {
    onError(e.message ?: GENERIC_ERROR)
    null
} catch (e: PasteException) {
    onError(e.errors.joinToString("\n").ifBlank { GENERIC_ERROR })
    null
} catch (e: IllegalStateException) {
    onError(e.message ?: GENERIC_ERROR)
    null
} catch (e: IllegalArgumentException) {
    onError(e.message ?: GENERIC_ERROR)
    null
} catch (e: Exception) {
    onError(GENERIC_ERROR)
    null
}
