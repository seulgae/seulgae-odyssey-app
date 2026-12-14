# 슬개 오디세이 안드로이드 앱

서버 없이 휴대폰 안에서만 동작하는 할 일·사용 적립 금액 앱이에요. 로그인도 동기화도 없고, 모든 데이터는 폰 안에만 저장돼요. 인터넷 권한도 쓰지 않아서 비행기 모드에서도 전부 동작해요. (Kotlin + Jetpack Compose, 단일 `:app` 모듈)

## 기능

- **오늘**: 마감일이 오늘인 할 일과 마감이 지난 미완료 할 일을 상태 탭(진행 중 / 보류 / 오늘 완료 / 완료 / 전체)으로 보고, 체크박스로 완료해요.
- **플래너**: 전체 기간·주간·월간 보기로 마감일 순 할 일을 관리하고, 선택해서 한 번에 삭제해요.
- **AI 피드백**: 하루 회고 프롬프트를 복사해 외부 AI에 붙여넣고, 받은 답변을 앱에 붙여넣어 할 일별 피드백으로 저장해요.
- **AI로 한 번에 넣기**: 프롬프트로 받은 답변을 미리보기로 확인한 뒤 할 일을 한꺼번에 등록·수정해요.
- **사용 적립 금액**: 월 한도, 적립에 필요한 완료 건수 N, 적립 금액 X를 정하면 그 달에 완료한 할 일 수에 따라 금액이 쌓여요. 적립은 min(월 한도, ⌊완료 건수 / N⌋ × X)이고, 남은 금액은 적립에서 그 달 사용 기록 합계를 뺀 값이에요(0 아래로 내려가지 않아요). 매달 초기화되며 남은 금액은 다음 달로 넘어가지 않아요. 설정을 바꾸면 이번 달부터 적용돼요.
- **아침 요약 알림**: 설정한 시각(기본 08:00)에 오늘 마감과 밀린 할 일 수를 알려 줘요. 할 일이 없는 날은 알림이 오지 않아요. 알림 시각은 시스템 사정에 따라 몇 분 늦게 올 수 있어요.
- **데이터 내보내기 / 불러오기**: JSON 파일 하나로 저장하고 복원해요.

## 빌드

- JDK 17이 필요해요.
- Android SDK **platform 37(android-37.2)** 와 build-tools 36.0.0이 필요해요. 최신 androidx가 compileSdk 37 이상을 요구해서 `compileSdk`는 37.2예요(targetSdk는 36, minSdk는 26). platform 36만 설치하면 빌드되지 않아요.
- `local.properties`에 `sdk.dir`를 적어 주세요(커밋하지 않아요).

Windows 명령(PowerShell 또는 명령 프롬프트):

```
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
.\gradlew.bat :app:assembleRelease
```

macOS/Linux는 `./gradlew`를 써요.

- 디버그 APK: `app/build/outputs/apk/debug/app-debug.apk`
- 릴리스 APK: `app/build/outputs/apk/release/`

## 릴리스 서명

릴리스 APK는 직접 만든 키로 서명해요. 키는 한 번만 만들어서 계속 써요.

1. 키 만들기(JDK의 `keytool`):

   ```
   keytool -genkeypair -v -keystore odyssey-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias odyssey
   ```

2. `keystore.properties.example`을 `keystore.properties`로 복사하고 저장소 비밀번호·키 비밀번호를 채워요. `storeFile`은 프로젝트 루트 기준 경로예요.
3. `.\gradlew.bat :app:assembleRelease`를 실행하면 서명된 APK가 나와요.

`keystore.properties`와 `*.jks`, `*.keystore`는 커밋하지 않아요(`.gitignore`에 들어 있어요). `keystore.properties`가 없거나 항목(storeFile·storePassword·keyAlias·keyPassword)이 비었으면 서명 없는 `app-release-unsigned.apk`가 만들어지고, 이 파일은 폰에 설치할 수 없어요. 서명된 APK는 `app-release.apk`예요. 디버그 빌드는 이 설정과 상관없이 늘 동작해요.

**키 파일과 비밀번호를 잃어버리면 같은 앱으로 업데이트 설치를 할 수 없어요. 따로 안전하게 보관해 주세요.**

## 폰에 설치

1. APK 파일을 폰으로 옮겨요(USB, 클라우드, 메신저 등).
2. 파일을 열면 "출처를 알 수 없는 앱" 설치 허용을 물어봐요. 해당 앱(파일 관리자·브라우저 등)에 허용하고 설치해요.
3. 또는 USB 디버깅을 켠 폰을 연결하고 `adb install -r app-release.apk`(디버그는 `app-debug.apk`)를 실행해요.

## 업데이트와 데이터

- 디버그로 설치한 앱 위에 릴리스 서명 APK를 덮어 설치하면 서명이 달라 실패해요. 먼저 **내보내기**로 백업한 뒤 디버그 앱을 지우고 설치해요(지우면 데이터도 사라져요).

- 업데이트는 **같은 키로 서명한 APK를 덮어쓰기 설치**해야 기록이 유지돼요. 다른 키로 서명했거나 먼저 앱을 지우고 설치하면 데이터가 사라져요.
- 앱을 삭제하면 데이터도 같이 사라져요. Google 계정 백업이 켜져 있는 폰에서만 자동 백업(Auto Backup)으로 복원돼요.
- 그래서 설정의 **데이터 내보내기**로 정기적으로 백업 파일을 만들어 두기를 권해요. 폰을 바꾸거나 문제가 생기면 **불러오기**로 복원해요.

## 개발 메모

Room 엔티티(테이블·컬럼)를 바꾸면 `AppDatabase` 버전을 올리고 Migration(또는 AutoMigration)을 꼭 추가해요. 스키마는 `app/schemas`에 내보내져 있어요. 마이그레이션 없이 바꾸면 이미 설치된 앱이 DB를 열지 못해요.

문서: `docs/superpowers/specs/2026-12-14-odyssey-android-app-design.md`
