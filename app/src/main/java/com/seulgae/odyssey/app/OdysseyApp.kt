package com.seulgae.odyssey.app

import android.app.Application
import com.seulgae.odyssey.app.notify.SummaryScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 앱 진입점. 의존성은 [AppContainer]가 들고 있다. */
class OdysseyApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // 시작할 때마다 저장된 설정대로 예약을 맞춘다(메인 스레드를 막지 않는다).
        appScope.launch {
            SummaryScheduler.ensureScheduled(this@OdysseyApp, container.settingsStore.current(), container.clock)
        }
    }
}
