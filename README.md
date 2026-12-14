# 슬개 오디세이 안드로이드 앱

서버 없이 휴대폰 안에서만 동작하는 할 일·사용 적립 금액 앱이에요. (Kotlin + Jetpack Compose, 단일 `:app` 모듈)

## 빌드

- JDK 17, Android SDK(platform 36, build-tools 36.0.0)가 필요해요. `local.properties`에 `sdk.dir`를 적어 주세요(커밋하지 않아요).
- 테스트와 디버그 APK: `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug`
- 결과물: `app/build/outputs/apk/debug/app-debug.apk` (직접 설치)

문서: `docs/superpowers/specs/2026-12-14-odyssey-android-app-design.md`
