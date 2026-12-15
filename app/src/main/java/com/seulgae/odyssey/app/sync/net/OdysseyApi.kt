package com.seulgae.odyssey.app.sync.net

import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 운영 서버 통신. 쿠키는 [SessionStore]에 직접 저장하고 요청마다 `Cookie` 헤더로 붙인다(리다이렉트는 따라가지 않는다).
 * 실패는 모두 [ApiError]로 던진다. 비밀번호는 로그인 요청 본문에만 쓰고 저장·기록하지 않는다.
 */
class OdysseyApi(
    private val baseUrl: HttpUrl,
    private val client: OkHttpClient,
    private val session: SessionStore,
) {
    suspend fun login(loginId: String, password: String) {
        fetchCsrf()
        val body = REQUEST_JSON.encodeToString(LoginJson(loginId, password))
        send(post("api/v1/auth/login", body), clearOnUnauthorized = false, loginRequest = true)
        session.setLoginId(loginId)
    }

    /** 서버 로그아웃을 시도하되 실패는 무시하고, 어떤 경우에도 세션을 비운다. */
    suspend fun logout() {
        try {
            ensureCsrf()
            send(post("api/v1/auth/logout", null), clearOnUnauthorized = false)
        } catch (e: ApiError) {
            // 서버에 닿지 않아도 이 기기의 로그인은 끝낸다.
        } finally {
            session.clear()
        }
    }

    suspend fun snapshot(): SyncSnapshotJson {
        val text = send(get("api/v1/sync/snapshot"), clearOnUnauthorized = true)
        return parse(text)
    }

    suspend fun apply(req: SyncApplyRequestJson): SyncApplyResultJson {
        ensureCsrf()
        val text = send(post("api/v1/sync/apply", REQUEST_JSON.encodeToString(req)), clearOnUnauthorized = true)
        return parse(text)
    }

    private inline fun <reified T> parse(text: String): T = try {
        RESPONSE_JSON.decodeFromString<T>(text)
    } catch (e: SerializationException) {
        throw ApiError.Unknown(e)
    } catch (e: IllegalArgumentException) {
        throw ApiError.Unknown(e)
    }

    private suspend fun ensureCsrf() {
        if (session.cookie(XSRF_COOKIE).isNullOrEmpty()) fetchCsrf()
    }

    private suspend fun fetchCsrf() {
        send(get("api/v1/auth/csrf"), clearOnUnauthorized = false)
    }

    private fun get(path: String) = Request.Builder().url(baseUrl.resolve(path)!!).get()

    private fun post(path: String, json: String?): Request.Builder {
        val body = (json ?: "").toRequestBody(JSON_TYPE)
        return Request.Builder().url(baseUrl.resolve(path)!!).post(body)
    }

    /** 요청을 보내 본문을 돌려준다. 쿠키·XSRF 헤더를 붙이고 응답의 쿠키를 저장한다. */
    private suspend fun send(builder: Request.Builder, clearOnUnauthorized: Boolean, loginRequest: Boolean = false): String {
        val cookies = COOKIE_NAMES.mapNotNull { name -> session.cookie(name)?.let { "$name=$it" } }
        if (cookies.isNotEmpty()) builder.header("Cookie", cookies.joinToString("; "))
        session.cookie(XSRF_COOKIE)?.let { builder.header("X-XSRF-TOKEN", it) }
        builder.header("Accept", "application/json")
        val request = builder.build()

        val reply = try {
            execute(request).use { response ->
                Reply(response.code, response.body.string(), response.request.url, response.headers)
            }
        } catch (e: IOException) {
            throw ApiError.Network(e)
        }
        storeCookies(reply.url, reply.headers)
        val code = reply.code
        val text = reply.body
        return when {
            code in 200..299 -> text
            // 로그인 요청의 401은 세션 만료가 아니라 아이디·비밀번호 오류다.
            code == 401 && loginRequest ->
                throw ApiError.rejected(detailOf(text) ?: "아이디 또는 비밀번호를 확인해 주세요.")
            code == 401 -> {
                if (clearOnUnauthorized) session.clear()
                throw ApiError.Unauthorized()
            }
            code in 400..499 -> throw ApiError.rejected(detailOf(text))
            else -> throw ApiError.Unknown()
        }
    }

    private suspend fun storeCookies(url: HttpUrl, headers: Headers) {
        for (cookie in Cookie.parseAll(url, headers)) {
            if (cookie.name !in COOKIE_NAMES) continue
            if (cookie.value.isEmpty() || cookie.expiresAt < System.currentTimeMillis()) {
                session.removeCookie(cookie.name)
            } else {
                session.setCookie(cookie.name, cookie.value)
            }
        }
    }

    private fun detailOf(text: String): String? = try {
        RESPONSE_JSON.decodeFromString<ProblemJson>(text).detail
    } catch (e: SerializationException) {
        null
    } catch (e: IllegalArgumentException) {
        null
    }

    private suspend fun execute(request: Request): Response = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) { response.close() } else response.close()
            }
        })
    }

    private class Reply(val code: Int, val body: String, val url: HttpUrl, val headers: Headers)

    companion object {
        const val SESSION_COOKIE = "SESSION"
        const val XSRF_COOKIE = "XSRF-TOKEN"
        private val COOKIE_NAMES = listOf(SESSION_COOKIE, XSRF_COOKIE)
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

        /** 연결 10초, 읽기 30초. 리다이렉트는 따라가지 않는다(쿠키를 직접 붙이므로). */
        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
