package com.seulgae.odyssey.app.sync.net

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** 별도 파일. 자동 백업·기기 이전에서 제외한다(backup_rules.xml, data_extraction_rules.xml). */
private val Context.sessionDataStore: DataStore<Preferences> by preferencesDataStore(name = "server_session")

/** 서버 세션 쿠키(SESSION, XSRF-TOKEN)와 로그인한 아이디를 저장한다. 비밀번호는 저장하지 않는다. */
class SessionStore(private val dataStore: DataStore<Preferences>) {
    constructor(context: Context) : this(context.applicationContext.sessionDataStore)

    /** 로그인한 아이디. 로그아웃 상태면 null. */
    val loginId: Flow<String?> = dataStore.data.map { it[LOGIN_ID] }

    suspend fun cookie(name: String): String? = dataStore.data.first()[key(name)]

    suspend fun setCookie(name: String, value: String) {
        dataStore.edit { it[key(name)] = value }
    }

    suspend fun removeCookie(name: String) {
        dataStore.edit { it.remove(key(name)) }
    }

    suspend fun setLoginId(id: String) {
        dataStore.edit { it[LOGIN_ID] = id }
    }

    /** 쿠키와 아이디를 모두 지운다(로그아웃·세션 만료). */
    suspend fun clear() {
        dataStore.edit { it.clear() }
    }

    private fun key(name: String) = stringPreferencesKey("cookie_$name")

    private companion object {
        val LOGIN_ID = stringPreferencesKey("login_id")
    }
}
