package com.seulgae.odyssey.app

import android.app.Application

/** 앱 진입점. 의존성은 [AppContainer]가 들고 있다. */
class OdysseyApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
