package com.seulgae.odyssey.app.sync.net

/** 서버와 주고받다 생기는 오류. [message]는 그대로 사용자에게 보여 줘도 되는 한국어 문구다. */
sealed class ApiError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** 연결 실패·시간 초과. */
    class Network(cause: Throwable? = null) : ApiError("서버에 연결할 수 없어요. 인터넷 연결을 확인해 주세요.", cause)

    /** 로그인이 필요하거나 세션이 만료됨. */
    class Unauthorized : ApiError("다시 로그인해 주세요.")

    /** 서버가 요청을 거절함(400 등). 서버 `detail`을 보여 준다. */
    class Rejected(message: String) : ApiError(message)

    /** 그 밖의 문제(5xx, 읽을 수 없는 응답 등). */
    class Unknown(cause: Throwable? = null) : ApiError("서버와 주고받는 중 문제가 생겼어요.", cause)

    companion object {
        const val GENERIC_REJECTED = "서버가 요청을 거절했어요."
        private val BANNED_WORDS = listOf("음식", "식비", "배달")

        /** 서버 `detail`을 사용자 문구로 바꾼다. 비었거나 금지어가 있으면 일반 문구. */
        fun rejected(detail: String?): Rejected {
            val text = detail?.trim().orEmpty()
            return Rejected(if (text.isEmpty() || BANNED_WORDS.any { it in text }) GENERIC_REJECTED else text)
        }
    }
}
