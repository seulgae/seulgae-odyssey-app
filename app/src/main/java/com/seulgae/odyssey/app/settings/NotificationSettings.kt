package com.seulgae.odyssey.app.settings

import java.time.LocalTime

/** 아침 요약 알림 설정. 기본은 켜짐, 08:00. */
data class NotificationSettings(
    val enabled: Boolean = true,
    val time: LocalTime = LocalTime.of(8, 0),
)
