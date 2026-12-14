# 슬개 오디세이 안드로이드 앱 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 서버 없이 휴대폰 안에서만 동작하는 할 일·사용 적립 금액 안드로이드 앱을 만든다.

**Architecture:** 단일 `:app` 모듈. 규칙(날짜·필터·AI 해석·적립 계산·백업 형식)은 안드로이드에 의존하지 않는 순수 Kotlin 객체로 두고 JVM 단위 테스트로 검증한다. 저장은 Room(할 일·적립)과 DataStore(알림 설정), 화면은 Compose + ViewModel, 의존성은 `Application`이 들고 있는 수동 `AppContainer`로 주입한다. 아침 알림은 WorkManager 일회성 작업을 매일 다시 예약한다.

**Tech Stack:** Kotlin(AGP 9 내장 Kotlin), Jetpack Compose(Material 3, Compose BOM), Navigation Compose, Room + KSP, DataStore Preferences, WorkManager, kotlinx.serialization(JSON), JUnit4 + Robolectric + kotlinx-coroutines-test.

**Spec:** `docs/superpowers/specs/2026-12-14-odyssey-android-app-design.md` (기능 목록: `docs/requirements/01-odyssey-feature-inventory.md`, 웹 참고 원본: `C:\IdeaProjects\seulgae-odyssey`)

## Global Constraints

- 안드로이드 전용, APK 직접 설치. 플레이 스토어·iOS 없음.
- `INTERNET` 권한을 선언하지 않는다. 서버·로그인·동기화 코드 없음.
- 버전: AGP 9.6.x(작업 시점 최신 9.x 안정판), Gradle은 그 AGP의 최소 버전 이상, JDK 17(`C:\Users\r1605\.jdks\corretto-17.0.21`), KGP는 AGP 기본값, Compose 컴파일러 플러그인 `org.jetbrains.kotlin.plugin.compose`는 KGP와 같은 버전, KSP 2.3.x 이상. compileSdk/targetSdk 36, minSdk 26. 고른 버전은 `gradle/libs.versions.toml`에만 적는다.
- 패키지: `com.seulgae.odyssey.app`, 앱 이름 "Odyssey", 런처 아이콘은 웹 나침반 아이콘.
- 시간: 기기 시간대 기준. 모든 "오늘·이번 달"은 주입한 `java.time.Clock`에서 구한다(테스트에서 고정).
- 문구는 한국어 "~해요" 체. "음식·식비·배달"이라는 말은 쓰지 않는다.
- 코드 주석·KDoc은 한국어.
- 길이 제한: 할 일 제목 200, 메모 2000, 보류 사유 500, 완료 내용 2000, AI 피드백 4000.
- 디자인 토큰(웹 `frontend/src/app/theme.js`): bg `#f3f6f9`, surface `#ffffff`, surfaceSoft `#f5f8fb`, line `#dde6ee`, text `#1b2b3a`, muted `#5f7282`, accent `#2b6cb0`, accentInk `#1f4e80`, accentSoft `#e8f0f9`, danger `#c2453d`, dangerSoft `#fbefee`, dangerLine `#f1d6d3`, success `#2f8a5b`, successSoft `#eaf5ee`, warning `#b7791f`, warningSoft `#fbf3e4`; 카드 모서리 16dp, 블록 12dp, 카드 테두리 1dp; 글꼴 Pretendard. 다크 모드 없음.

## Review Focus

1. **앱을 켜 둔 채 날짜가 바뀜** — 다음 날 앱으로 돌아오면 오늘 목록·D-day·"오늘 완료" 탭이 새 날짜로 다시 계산돼야 한다. (Task 4: 화면 재개 시 `today` 갱신 테스트)
2. **완료 해제로 적립이 사용보다 적어짐** — 남은 금액은 0으로 보이고(음수 아님), 새 사용 기록은 막히고, 기존 기록 수정·삭제는 된다. (Task 7)
3. **엉뚱한 파일 불러오기** — 다른 JSON, 빈 파일, 앞으로의 버전(`version` 2), 잘린 파일은 거절하고 기존 데이터는 그대로다. (Task 9)
4. **AI 답변에 설명 문장·CRLF·```json 블록 바깥 글이 섞임** — 블록 안을 읽거나 가장 바깥 `{…}`를 읽어야 한다. (Task 5 공용 추출기 테스트)
5. **달 중간에 적립 설정 변경** — 이번 달은 이미 완료한 건수까지 새 설정으로 다시 계산되고, 지난 달은 그 달 설정 그대로다. (Task 7)

---

### Task 1: 빌드 환경과 앱 뼈대

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `gradlew`, `gradlew.bat`, `gradle/wrapper/*`, `.gitignore`, `README.md`
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/backup_rules.xml`, `app/src/main/res/xml/data_extraction_rules.xml`
- Create: `app/src/main/java/com/seulgae/odyssey/app/OdysseyApp.kt`, `AppContainer.kt`, `MainActivity.kt`
- Create: `app/src/main/java/com/seulgae/odyssey/app/ui/theme/{Tokens.kt,Theme.kt,Type.kt}`, `app/src/main/res/font/pretendard_*.ttf`
- Create: `app/src/main/java/com/seulgae/odyssey/app/ui/OdysseyNavHost.kt`
- Create: `app/src/main/res/mipmap-*/ic_launcher*` (웹 `frontend/public/icons` 나침반에서 생성)
- Test: `app/src/test/java/com/seulgae/odyssey/app/ui/theme/TokensTest.kt`

**Interfaces:**
- Produces: `class OdysseyApp : Application { val container: AppContainer }`; `class AppContainer(context: Context, clock: Clock = Clock.systemDefaultZone())` — 이후 작업이 저장소·스토어를 여기에 프로퍼티로 추가한다.
- Produces: `object OdysseyTokens { val bg: Color; … }`(Global Constraints의 이름 그대로), `@Composable fun OdysseyTheme(content: @Composable () -> Unit)`
- Produces: 경로 상수 `object Routes { const val TODAY = "today"; const val PLANNER = "planner"; const val REWARD = "reward"; const val SETTINGS = "settings" }`, 하단 탭 "오늘 / 플래너 / 적립", 각 화면 상단 오른쪽 ⚙ → `SETTINGS`.

- [ ] **Step 1: 안드로이드 SDK 준비 (사용자 확인 후)** — 이 PC에는 SDK가 없다. 사용자에게 Android Studio 설치 또는 command-line tools 설치를 확인받고 `platforms;android-36`, `build-tools;36.0.0`, `platform-tools`를 설치한다. `local.properties`에 `sdk.dir`를 쓴다(커밋 안 함).
- [ ] **Step 2: git 저장소 초기화** — `git init -b main`, `git remote add origin https://github.com/seulgae/seulgae-odyssey-app.git`. `.gitignore`에 `local.properties`, `keystore.properties`, `*.jks`, `.gradle/`, `build/`, `.idea/`, `.kotlin/` 포함. 이미 있는 `docs/`는 첫 커밋에 넣는다. push는 하지 않는다.
- [ ] **Step 3: Gradle 프로젝트 생성** — 버전 카탈로그, wrapper, `:app` 모듈. Manifest: `android:allowBackup="true"`, `fullBackupContent`/`dataExtractionRules`가 Room DB·DataStore를 포함하도록 설정, `INTERNET` 권한 없음.
- [ ] **Step 4: 실패하는 테스트 작성** — `TokensTest`: `OdysseyTokens.accent == Color(0xFF2B6CB0)`, `OdysseyTokens.danger == Color(0xFFC2453D)`, `OdysseyTokens.success == Color(0xFF2F8A5B)`, `OdysseyTokens.warning == Color(0xFFB7791F)`.
- [ ] **Step 5: 실행해 실패 확인** — `./gradlew.bat :app:testDebugUnitTest` → 컴파일 실패(`OdysseyTokens` 없음).
- [ ] **Step 6: 테마·내비게이션 구현** — Tokens/Theme(Material 3 colorScheme에 토큰 매핑, Pretendard Typography, 카드 shape 16dp)와 탭 3개 + 설정 화면 자리(빈 Scaffold, 화면 제목만).
- [ ] **Step 7: 테스트·빌드 통과 확인** — `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug` → BUILD SUCCESSFUL, `app/build/outputs/apk/debug/app-debug.apk` 생성.
- [ ] **Step 8: 커밋** — `git add -A && git commit -m "chore: 안드로이드 앱 뼈대와 오디세이 테마"`

---

### Task 2: 할 일 모델과 날짜 규칙

**Files:**
- Create: `app/src/main/java/com/seulgae/odyssey/app/todo/Todo.kt`, `todo/TodoRules.kt`, `todo/DateLabels.kt`
- Test: `app/src/test/java/com/seulgae/odyssey/app/todo/TodoRulesTest.kt`, `todo/DateLabelsTest.kt`

**Interfaces:**
- Produces:
  - `enum class Priority(val label: String) { LOW("낮음"), MEDIUM("보통"), HIGH("중요") }`
  - `data class Todo(val id: Long, val title: String, val memo: String?, val dueDate: LocalDate?, val priority: Priority, val completed: Boolean, val completedAt: Instant?, val held: Boolean, val holdReason: String?, val heldAt: Instant?, val completionNote: String?, val aiFeedback: String?, val aiFeedbackAt: Instant?, val createdAt: Instant, val updatedAt: Instant)`
  - `enum class TodoFilter(val label: String) { OPEN("진행 중"), HELD("보류"), DONE_TODAY("오늘 완료"), DONE("완료"), ALL("전체"); fun matches(todo: Todo, today: LocalDate, zone: ZoneId): Boolean }`
  - `enum class PeriodView { ALL, WEEK, MONTH }`, `data class Period(val start: LocalDate, val end: LocalDate)`
  - `object TodoRules { fun todayList(todos: List<Todo>, today: LocalDate): List<Todo>; fun periodOf(anchor: LocalDate, view: PeriodView, offset: Int = 0): Period?; fun inPeriod(todos: List<Todo>, period: Period?): List<Todo>; fun sorted(todos: List<Todo>): List<Todo>; fun counts(todos: List<Todo>, today: LocalDate, zone: ZoneId): Map<TodoFilter, Int> }`
  - `enum class Tone { NORMAL, WARNING, DANGER }`, `data class DDay(val label: String, val tone: Tone)`, `object DateLabels { fun dDay(due: LocalDate?, today: LocalDate): DDay?; fun doneAt(at: Instant, today: LocalDate, zone: ZoneId): String }`

- [ ] **Step 1: 실패하는 테스트 작성** — 기준일 2026-12-14(월), zone Asia/Seoul.
  - `todayList`: 마감 오늘(완료 포함) 포함, 마감 어제·미완료 포함, 마감 어제·완료 제외, 마감 내일 제외, 마감 없음 제외.
  - `TodoFilter`: OPEN = 미완료·미보류, HELD = 미완료·보류, DONE_TODAY = 완료 시각의 날짜가 오늘(마감일 무관; 어제 23:59 KST 완료는 제외), DONE = 완료, ALL = 전체.
  - `periodOf(2026-12-17, WEEK)` = 2026-12-14..2026-12-20, offset -1 = 2026-12-07..2026-12-13; `periodOf(2026-12-17, MONTH)` = 2026-12-01..2026-12-31, offset 1 = 2027-01-01..2027-01-31; `ALL` → null.
  - `inPeriod`: 기간이 있으면 마감일 없는 할 일 제외, 경계일 포함.
  - `sorted`: 미완료 먼저 → 마감일 오름차순, 마감 없음은 뒤 → id 오름차순.
  - `dDay`: 오늘 → `D-day`/WARNING, +3 → `D-3`/WARNING, +4 → `D-4`/NORMAL, -2 → `D+2`/DANGER, null → null.
  - `doneAt`: 오늘 14:05 → `오늘 14:05`, 어제 → `어제 09:00`, 그 전 → `12월 10일 (수) 18:30`.
- [ ] **Step 2: 실행해 실패 확인** — `./gradlew.bat :app:testDebugUnitTest --tests "*todo.TodoRulesTest" --tests "*todo.DateLabelsTest"` → 컴파일 실패.
- [ ] **Step 3: 구현** — 위 시그니처대로.
- [ ] **Step 4: 통과 확인** — 같은 명령 → PASS.
- [ ] **Step 5: 커밋** — `git commit -m "feat(todo): 할 일 모델과 날짜·필터 규칙"`

---

### Task 3: 할 일 저장소 (Room)

**Files:**
- Create: `app/src/main/java/com/seulgae/odyssey/app/data/AppDatabase.kt`, `data/Converters.kt`
- Create: `app/src/main/java/com/seulgae/odyssey/app/todo/data/{TodoEntity.kt,TodoDao.kt,TodoRepository.kt}`
- Modify: `AppContainer.kt` (`val database`, `val todoRepository`)
- Test: `app/src/test/java/com/seulgae/odyssey/app/todo/data/TodoRepositoryTest.kt` (Robolectric, in-memory DB)

**Interfaces:**
- Consumes: `Todo`, `Priority` (Task 2)
- Produces:
  - `data class TodoDraft(val title: String, val memo: String?, val dueDate: LocalDate?, val priority: Priority)`
  - `class TodoRepository(private val dao: TodoDao, private val db: AppDatabase, private val clock: Clock)`:
    - `fun observeAll(): Flow<List<Todo>>`, `suspend fun all(): List<Todo>`, `suspend fun get(id: Long): Todo?`
    - `suspend fun create(draft: TodoDraft, completed: Boolean = false): Long`, `suspend fun update(id: Long, draft: TodoDraft)`
    - `suspend fun setCompleted(id: Long, completed: Boolean)` — 완료 시 `completedAt=now`, 보류 해제(held=false, holdReason·heldAt null); 해제 시 `completedAt=null`
    - `suspend fun hold(id: Long, reason: String)` — 완료된 할 일이면 `IllegalStateException`; 사유 공백이면 `IllegalArgumentException`
    - `suspend fun release(id: Long)`, `suspend fun saveCompletionNote(id: Long, note: String?)`
    - `suspend fun saveFeedbacks(feedbacks: Map<Long, String>)` — 한 트랜잭션, `aiFeedbackAt=now`
    - `suspend fun delete(id: Long)`, `suspend fun deleteAll(ids: Collection<Long>)`
    - `suspend fun <T> transaction(block: suspend () -> T): T` (Task 6·9가 사용)
  - `AppDatabase`는 version 1, `exportSchema = true`(스키마 JSON을 `app/schemas/`에 커밋). 이후 Task 7이 엔티티를 추가할 때도 아직 배포 전이므로 version 1을 유지한다.

- [ ] **Step 1: 실패하는 테스트 작성** — 고정 Clock. create→get 왕복(모든 필드), setCompleted(true)가 보류를 풀고 completedAt 기록, setCompleted(false)가 completedAt 지움, 완료된 할 일 hold → 예외, hold("") → 예외, release, saveFeedbacks 두 건 반영, deleteAll, observeAll이 변경 후 새 목록을 내보냄.
- [ ] **Step 2: 실패 확인** — `./gradlew.bat :app:testDebugUnitTest --tests "*TodoRepositoryTest"` → 컴파일 실패.
- [ ] **Step 3: 구현** — Instant/LocalDate는 epoch millis/ISO 문자열 컨버터.
- [ ] **Step 4: 통과 확인** — 같은 명령 → PASS.
- [ ] **Step 5: 커밋** — `git commit -m "feat(todo): Room 할 일 저장소"`

---

### Task 4: 오늘·플래너 화면, 상세·등록

**Files:**
- Create: `app/src/main/java/com/seulgae/odyssey/app/todo/ui/{TodoListViewModel.kt,TodayScreen.kt,PlannerScreen.kt,TodoItemRow.kt,TodoDetailSheet.kt,TodoFormSheet.kt,StatusTabs.kt}`
- Modify: `ui/OdysseyNavHost.kt`
- Test: `app/src/test/java/com/seulgae/odyssey/app/todo/ui/TodoListViewModelTest.kt`

**Interfaces:**
- Consumes: `TodoRepository`, `TodoRules`, `TodoFilter`, `DateLabels`
- Produces:
  - `enum class ListMode { TODAY, PLANNER }`
  - `data class TodoListState(val today: LocalDate, val filter: TodoFilter, val view: PeriodView, val anchor: LocalDate, val period: Period?, val counts: Map<TodoFilter, Int>, val items: List<Todo>, val selection: Set<Long>?)`
  - `class TodoListViewModel(mode: ListMode, repo: TodoRepository, clock: Clock) : ViewModel { val state: StateFlow<TodoListState>; fun setFilter(f: TodoFilter); fun setView(v: PeriodView); fun move(offset: Int); fun goToCurrent(); fun refreshToday(); fun toggleComplete(todo: Todo); fun startSelection(); fun toggleSelect(id: Long); fun toggleSelectVisible(); fun cancelSelection(); fun deleteSelected() }`
  - 상세·등록 시트는 `TodoRepository`를 직접 쓰는 `TodoDetailViewModel(id, repo)` 없이, 목록 ViewModel에 `create/update/delete/hold/release/saveNote` 위임 함수를 둔다.

- [ ] **Step 1: 실패하는 테스트 작성** — 가짜 Clock(변경 가능)과 in-memory 저장소.
  - TODAY 모드: 항목 = `todayList` 후 필터 적용, 기본 필터 OPEN, 개수 맵이 탭별로 맞음.
  - PLANNER 모드: WEEK에서 `move(-1)` 후 period가 전 주, `goToCurrent()`로 이번 주. 기간 보기에서 마감 없는 할 일 제외.
  - 선택: `startSelection` → `toggleSelectVisible`이 현재 탭 항목 전부 선택, 다시 호출 시 해제, `deleteSelected` 후 selection null·항목 삭제.
  - **Review Focus 1**: Clock을 다음 날로 옮기고 `refreshToday()` → `state.today`가 바뀌고 어제 마감·미완료 항목이 여전히 보이며, 어제 완료한 항목은 DONE_TODAY에서 빠짐.
- [ ] **Step 2: 실패 확인** — `./gradlew.bat :app:testDebugUnitTest --tests "*TodoListViewModelTest"` → 컴파일 실패.
- [ ] **Step 3: ViewModel 구현**
- [ ] **Step 4: 화면 구현** — 스펙 5-1~5-5 그대로. `TodayScreen`/`PlannerScreen`은 `LifecycleEventEffect(ON_RESUME) { vm.refreshToday() }`. 항목 행: 제목 2줄, 메모 1줄, 칩(보류 warning / D-day tone / 미완료 HIGH면 "중요" danger), 완료면 회색 취소선 + "`doneAt` 완료", 오른쪽 완료 체크박스(선택 모드면 왼쪽 선택 체크박스, 선택 행은 dangerSoft). 빈 문구: 오늘 "오늘 해야 할 일이 없어요", 기간 "이 기간에 해당하는 할 일이 없어요", 보류 "보류한 할 일이 없어요", 오늘 완료 "오늘 완료한 할 일이 없어요", 완료 "완료한 할 일이 없어요", 기본 "할 일이 없어요". 삭제 확인: "'{제목}' 할 일을 삭제할까요? 되돌릴 수 없어요." / "선택한 할 일 {n}개를 삭제할까요? 되돌릴 수 없어요." 오늘 화면에서 추가하면 마감일 기본값 오늘. 상세 시트는 상태 문구 "진행 중" / "보류 ({doneAt}부터)" / "완료 ({doneAt})", AI 피드백이 있으면 강조 상자로 표시, 하단 삭제·닫기·수정. 보류 사유 예시 "예: 로그인 개편이랑 같이 해야 해서 보류", 완료 내용 안내 "무엇을 어떻게 했는지, 막혔던 점이나 배운 점을 적어 두면 AI 피드백에 쓰여요."
- [ ] **Step 5: 통과·빌드 확인** — `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug` → PASS / BUILD SUCCESSFUL.
- [ ] **Step 6: 커밋** — `git commit -m "feat(todo): 오늘·플래너 화면과 할 일 상세·등록"`

---

### Task 5: AI 피드백 (하루 회고)

**Files:**
- Create: `app/src/main/assets/prompts/todo-feedback.md` (웹 `backend/src/main/resources/prompts/todo-feedback.md` 복사, "Seulgae Odyssey 앱" 표현 유지)
- Create: `app/src/main/java/com/seulgae/odyssey/app/ai/{JsonBlock.kt,PasteError.kt,FeedbackPrompt.kt,FeedbackParser.kt}`
- Create: `app/src/main/java/com/seulgae/odyssey/app/ai/ui/FeedbackScreen.kt`
- Test: `app/src/test/java/com/seulgae/odyssey/app/ai/{JsonBlockTest.kt,FeedbackPromptTest.kt,FeedbackParserTest.kt}`

**Interfaces:**
- Consumes: `Todo`, `TodoRepository.saveFeedbacks`
- Produces:
  - `object JsonBlock { fun extract(raw: String): String? }` — CRLF→LF, ```` ```json ```` 또는 ```` ``` ```` 블록이 있으면 첫 블록 안, 없으면 첫 `{`부터 마지막 `}`까지, 없으면 null. (Task 6도 사용)
  - `class PasteException(val errors: List<String>) : Exception()`
  - `object FeedbackPrompt { fun build(template: String, todos: List<Todo>, today: LocalDate, zone: ZoneId): FeedbackPromptResult }`, `data class FeedbackPromptResult(val prompt: String, val doneCount: Int, val heldCount: Int)` — 대상 없음이면 prompt "".
  - `object FeedbackParser { fun parse(raw: String, existingIds: Set<Long>): Map<Long, String> }` — 오류 있으면 `PasteException`.

- [ ] **Step 1: 실패하는 테스트 작성**
  - `JsonBlock`: 설명 문장 + ```json 블록 + 뒷말 → 블록 안; 블록 없이 앞뒤 문장 + `{…}` → 바깥 중괄호; CRLF 입력 처리; 중괄호 없음 → null. (**Review Focus 4**)
  - `FeedbackPrompt`: 템플릿의 `{{TODAY}}`/`{{DONE}}`/`{{HELD}}` 치환. 완료 항목 블록은 웹과 같은 형식: `"\n---\n\"todoId\": 7\n할 일: 이력서 수정\n마감일: 2026-12-14\n메모: …\n완료 시각: 14:05\n완료 내용: (적지 않음)\n"`; 보류 항목은 `보류 사유:` 줄. 완료 0건이면 `"\n(오늘 완료한 할 일이 없다.)\n"`, 보류 0건이면 `"\n(보류 중인 할 일이 없다.)\n"`. 둘 다 0이면 prompt "". 어제 완료는 제외, 완료된 할 일의 예전 보류 기록은 보류로 세지 않음.
  - `FeedbackParser` 오류 문구(웹과 같음): `JSON을 찾을 수 없습니다. AI 답변의 ```json 블록을 그대로 붙여넣어 주세요`, `JSON 형식 오류 (쉼표·따옴표·괄호를 확인하세요)`, `feedbacks 배열이 필요합니다`, `feedbacks가 비어 있습니다`, `피드백 #1: todoId가 필요합니다`, `피드백 #2: todoId 99는 앱에 없는 할 일입니다`, `피드백 #3: todoId 7가 두 번 나옵니다`, `피드백 #1: feedback이 필요합니다`, `피드백 #1: feedback은 4000자 이하여야 합니다`. 오류가 여럿이면 모두 모으고, 하나라도 있으면 예외. 정상 → 맵. `feedback`이 문자열이 아니면 JSON 문자열로 저장(웹과 같음).
- [ ] **Step 2: 실패 확인** — `./gradlew.bat :app:testDebugUnitTest --tests "*ai.*"` → 컴파일 실패.
- [ ] **Step 3: 구현** — kotlinx.serialization `JsonElement` 파싱.
- [ ] **Step 4: 화면 구현** — 오늘·플래너의 "AI 피드백" 버튼 → `FeedbackScreen`: 대상 수 표시("완료 n개, 보류 m개"), 프롬프트 미리보기와 **복사** 버튼(클립보드), 붙여넣기 입력, "반영" → 오류 목록 표시 또는 "피드백 n개를 반영했어요". 대상이 없으면 "피드백할 할 일이 없어요".
- [ ] **Step 5: 통과·빌드 확인** — `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug`.
- [ ] **Step 6: 커밋** — `git commit -m "feat(ai): 하루 회고 AI 피드백"`

---

### Task 6: AI로 할 일 한 번에 넣기

**Files:**
- Create: `app/src/main/assets/prompts/todo.md` (웹 `prompts/todo.md` 복사, 규칙 5의 "학습 진도, 회사 지원 등"을 "할 일이 아닌 내용"으로 다듬음)
- Create: `app/src/main/java/com/seulgae/odyssey/app/ai/{ImportPlanner.kt,ImportApplier.kt}`, `ai/ui/ImportScreen.kt`
- Modify: `todo/ui/TodoFormSheet.kt` (등록 화면에 "AI로 한 번에 넣기" 진입점)
- Test: `app/src/test/java/com/seulgae/odyssey/app/ai/ImportPlannerTest.kt`, `ai/ImportApplierTest.kt` (Robolectric)

**Interfaces:**
- Consumes: `JsonBlock`, `PasteException`, `Todo`, `TodoDraft`, `TodoRepository.create/update/setCompleted/transaction`
- Produces:
  - `enum class RowKind(val label: String) { CREATE("새로 만듦"), UPDATE("수정"), UNCHANGED("변경 없음") }`
  - `data class FieldChange(val field: String, val before: String?, val after: String?)`
  - `data class ImportRow(val kind: RowKind, val title: String, val draft: TodoDraft, val completed: Boolean, val targetId: Long?, val changes: List<FieldChange>)`
  - `object ImportPlanner { fun plan(raw: String, existing: List<Todo>): List<ImportRow> }` — 오류는 `PasteException`
  - `class ImportApplier(repo: TodoRepository) { suspend fun apply(rows: List<ImportRow>): Int }` — 한 트랜잭션, 반영한 건수(UNCHANGED 제외)

- [ ] **Step 1: 실패하는 테스트 작성**
  - 형식 `{"version":1,"todos":[…]}`. 같은 제목(공백 trim·대소문자 무시)의 **미완료** 할 일 → UPDATE, null 값은 기존 유지(`dueDate`, `priority`, `memo`, `completed` 모두), 바뀐 필드만 `changes`; 바뀐 게 없으면 UNCHANGED. 같은 제목의 **완료된** 할 일만 있으면 CREATE.
  - CREATE의 중요도 기본 MEDIUM, `completed` 없으면 false.
  - 오류 문구: `할 일 #1: title이 필요합니다`, `할 일 #2: title은 200자 이하여야 합니다`, `할 일 #1: dueDate는 YYYY-MM-DD 형식이어야 합니다`, `할 일 #1: priority는 LOW, MEDIUM, HIGH 중 하나여야 합니다`, `할 일 #1: memo는 2000자 이하여야 합니다`, `할 일 #3: 같은 title 이 두 번 나옵니다: 이력서 수정`, `todos 배열이 필요합니다`. 오류가 하나라도 있으면 예외.
  - `ImportApplier`: CREATE 2 + UPDATE 1 + UNCHANGED 1 → 3 반환, 저장 결과 확인. 중간에 실패하면 아무것도 저장되지 않음(트랜잭션).
- [ ] **Step 2: 실패 확인** — `./gradlew.bat :app:testDebugUnitTest --tests "*Import*"`.
- [ ] **Step 3: 구현**
- [ ] **Step 4: 화면 구현** — 프롬프트 복사 → 붙여넣기 → "미리보기"(행마다 종류 칩과 바뀐 필드) → 오류 없을 때만 "반영" 활성 → "할 일 n개를 반영했어요".
- [ ] **Step 5: 통과·빌드 확인** — `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug`.
- [ ] **Step 6: 커밋** — `git commit -m "feat(ai): 붙여넣기로 할 일 한 번에 넣기"`

---

### Task 7: 사용 적립 금액

**Files:**
- Create: `app/src/main/java/com/seulgae/odyssey/app/reward/{RewardCalculator.kt,RewardModels.kt}`, `reward/data/{RewardSettingEntity.kt,SpendEntity.kt,RewardDao.kt,RewardRepository.kt}`, `reward/ui/{RewardViewModel.kt,RewardScreen.kt}`
- Modify: `data/AppDatabase.kt`, `AppContainer.kt`, `ui/OdysseyNavHost.kt`
- Test: `app/src/test/java/com/seulgae/odyssey/app/reward/RewardCalculatorTest.kt`, `reward/data/RewardRepositoryTest.kt`

**Interfaces:**
- Consumes: `TodoRepository.observeAll()`
- Produces:
  - `data class RewardSetting(val effectiveMonth: YearMonth, val monthlyLimit: Int, val completionsPerReward: Int, val rewardAmount: Int)`
  - `data class Spend(val id: Long, val amount: Int, val spentOn: LocalDate, val memo: String?)`
  - `data class RewardSummary(val month: YearMonth, val isCurrentMonth: Boolean, val setting: RewardSetting, val completed: Int, val earned: Int, val spent: Int, val available: Int, val toNextReward: Int, val progress: Float, val spends: List<Spend>)`
  - `object RewardCalculator { fun settingFor(month: YearMonth, settings: List<RewardSetting>): RewardSetting?; fun summarize(month: YearMonth, current: YearMonth, setting: RewardSetting, completedAts: List<Instant>, spends: List<Spend>, zone: ZoneId): RewardSummary; fun firstBrowsableMonth(settings: List<RewardSetting>): YearMonth? }`
  - `class RewardRepository(dao: RewardDao, clock: Clock) { fun observeSettings(): Flow<List<RewardSetting>>; suspend fun saveSetting(monthlyLimit: Int, completionsPerReward: Int, rewardAmount: Int); fun observeSpends(month: YearMonth): Flow<List<Spend>>; suspend fun addSpend(amount: Int, spentOn: LocalDate, memo: String?, available: Int); suspend fun updateSpend(id: Long, amount: Int, spentOn: LocalDate, memo: String?, available: Int); suspend fun deleteSpend(id: Long) }`
  - 검증 실패는 `IllegalArgumentException(사용자 문구)`.

- [ ] **Step 1: 실패하는 테스트 작성** — zone Asia/Seoul, 이번 달 2026-12.
  - 계산: 한도 100,000, N=3, X=5,000. 완료 15건 → earned 25,000, 사용 10,000 → available 15,000, toNextReward 3, progress 0.0. 완료 16건 → toNextReward 2, progress 1/3. 완료 70건 → earned 100,000(한도). 완료 2건 → earned 0.
  - 월 경계: 2026-11-30 23:59 KST 완료는 11월, 2026-12-01 00:00 KST는 12월.
  - **Review Focus 2**: 완료 15건, 사용 25,000 뒤 완료가 12건으로 줄어 earned 20,000 → available 0(음수 아님); 이때 `addSpend` 1원 → 예외 "남은 금액 안에서만 기록할 수 있어요"; 기존 기록 금액을 줄이는 `updateSpend`와 `deleteSpend`는 성공.
  - **Review Focus 5**: 12-01에 (N=3, X=5,000), 12-14에 (N=2, X=5,000) 저장 → 12월은 N=2로 이미 완료한 15건 기준 earned 35,000; 11월 설정 (N=4)은 11월 계산에 그대로. 같은 달에 다시 저장하면 그 달 설정을 덮어씀.
  - `settingFor`: 해당 월 이하에서 가장 최근 effectiveMonth. 없으면 null. `firstBrowsableMonth` = 가장 이른 effectiveMonth.
  - 사용 기록 검증: 금액 ≥ 1, 날짜는 그 달 안이고 오늘 이후가 아님("사용한 날을 확인해 주세요"), 수정 시 늘어난 만큼만 available 안이어야 함. 설정 검증: 한도 ≥ 1, N 1~100, X ≥ 1이고 X ≤ 한도.
- [ ] **Step 2: 실패 확인** — `./gradlew.bat :app:testDebugUnitTest --tests "*reward.*"`.
- [ ] **Step 3: 구현** — 엔티티 추가(DB version 1 유지, 스키마 JSON 갱신).
- [ ] **Step 4: 화면 구현** — 스펙 5-8. 설정이 없으면 설정 안내 카드("월 한도와 적립 규칙을 먼저 정해 주세요")와 설정 폼. 요약 카드: "{y}년 {m}월 사용 적립 금액", 남은 금액 크게, "적립 {earned} · 사용 {spent}", "한도 {limit}", 진행 막대와 "이달 할 일 {n}건 완료 · 다음 적립까지 {k}건", "{N}건마다 {X}원". 사용 기록 입력(금액, 날짜 기본 오늘, 메모), 목록 날짜 최신순·수정·삭제("{날짜} {금액}원 사용 기록을 삭제할까요?"). 월 이동: 이전은 `firstBrowsableMonth`까지, 다음은 이번 달까지. 설정 버튼은 이번 달일 때만. 금액 표기 `25,000원`.
- [ ] **Step 5: 통과·빌드 확인** — `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug`.
- [ ] **Step 6: 커밋** — `git commit -m "feat(reward): 사용 적립 금액"`

---

### Task 8: 설정과 아침 요약 알림

**Files:**
- Create: `app/src/main/java/com/seulgae/odyssey/app/settings/{NotificationSettings.kt,SettingsStore.kt}`, `settings/ui/SettingsScreen.kt`
- Create: `app/src/main/java/com/seulgae/odyssey/app/notify/{DailySummary.kt,SummaryScheduler.kt,DailySummaryWorker.kt}`
- Modify: `AndroidManifest.xml` (`POST_NOTIFICATIONS`), `AppContainer.kt`, `OdysseyApp.kt`(시작 시 예약 보정), `MainActivity.kt`(알림 클릭 → `Routes.TODAY`)
- Test: `app/src/test/java/com/seulgae/odyssey/app/notify/{DailySummaryTest.kt,SummarySchedulerTest.kt}`, `settings/SettingsStoreTest.kt`

**Interfaces:**
- Consumes: `TodoRepository.all()`
- Produces:
  - `data class NotificationSettings(val enabled: Boolean = true, val time: LocalTime = LocalTime.of(8, 0))`
  - `class SettingsStore(context: Context) { val settings: Flow<NotificationSettings>; suspend fun update(s: NotificationSettings); suspend fun current(): NotificationSettings }` (Task 9가 읽고 씀)
  - `data class SummaryText(val title: String, val body: String)`, `object DailySummary { fun build(todos: List<Todo>, today: LocalDate): SummaryText? }`
  - `object SummaryScheduler { fun delayUntilNext(now: ZonedDateTime, time: LocalTime): Duration; fun schedule(context: Context, settings: NotificationSettings, clock: Clock); fun cancel(context: Context) }` — 고유 작업 이름 `"daily-summary"`, `ExistingWorkPolicy.REPLACE`.
  - `DailySummaryWorker`: 요약을 만들고(null이면 표시 안 함) 알림 채널 `"daily_summary"`("아침 요약")로 표시, 끝나면 다음 날로 다시 `schedule`.

- [ ] **Step 1: 실패하는 테스트 작성**
  - `DailySummary`: 오늘 마감 미완료 3 + 밀린 미완료 1 → title "오늘의 할 일", body "오늘 할 일 3개, 밀린 할 일 1개"; 오늘 2 + 밀린 0 → "오늘 할 일 2개"; 오늘 0 + 밀린 1 → "밀린 할 일 1개"; 오늘 마감이라도 완료된 할 일은 세지 않음; 둘 다 0 → null.
  - `delayUntilNext`: 07:00에 08:00 → 1시간, 08:00 정각 → 24시간, 09:00에 08:00 → 23시간.
  - `SettingsStore`: 기본값(켜짐, 08:00), 저장 후 읽기.
- [ ] **Step 2: 실패 확인** — `./gradlew.bat :app:testDebugUnitTest --tests "*notify.*" --tests "*SettingsStoreTest"`.
- [ ] **Step 3: 구현** — 재부팅은 WorkManager가 예약을 유지한다. 앱 시작 시와 설정 변경 시 켜짐이면 `schedule`, 꺼짐이면 `cancel`.
- [ ] **Step 4: 설정 화면 구현** — 아침 요약 켜기·끄기 스위치, 시각 선택(TimePicker), 알림 권한 요청(API 33+). 권한 거부 상태면 "알림 권한이 꺼져 있어요"와 앱 알림 설정으로 가는 버튼. 데이터 내보내기·불러오기 자리(Task 9), 앱 버전.
- [ ] **Step 5: 통과·빌드 확인** — `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug`.
- [ ] **Step 6: 커밋** — `git commit -m "feat(notify): 설정 화면과 아침 요약 알림"`

---

### Task 9: 데이터 내보내기·불러오기

**Files:**
- Create: `app/src/main/java/com/seulgae/odyssey/app/backup/{BackupModels.kt,BackupCodec.kt,BackupService.kt}`, `backup/ui/BackupSection.kt`
- Modify: `settings/ui/SettingsScreen.kt`, `AppContainer.kt`
- Test: `app/src/test/java/com/seulgae/odyssey/app/backup/BackupCodecTest.kt`, `backup/BackupServiceTest.kt` (Robolectric)

**Interfaces:**
- Consumes: `TodoRepository`, `RewardRepository`/`RewardDao`, `SettingsStore`, `AppDatabase`
- Produces:
  - `@Serializable data class BackupFile(val format: String = "seulgae-odyssey-app-backup", val version: Int = 1, val exportedAt: String, val todos: List<TodoBackup>, val rewardSettings: List<RewardSettingBackup>, val spends: List<SpendBackup>, val notification: NotificationBackup)` (각 Backup 타입은 엔티티 필드 그대로, 날짜·시각은 ISO 문자열)
  - `object BackupCodec { fun encode(file: BackupFile): String; fun decode(text: String): BackupFile }` — 거절 시 `BackupException(message)`
  - `data class BackupPreview(val todoCount: Int, val spendCount: Int, val exportedAt: String)`
  - `class BackupService(...) { suspend fun export(): String; suspend fun inspect(text: String): BackupPreview; suspend fun replaceAll(text: String) }` — `replaceAll`은 decode 성공 후 한 트랜잭션으로 모든 테이블 비우고 넣기, 그다음 알림 설정 저장과 `SummaryScheduler` 재예약.
  - 파일 이름 `odyssey-backup-{yyyy-MM-dd}.json`

- [ ] **Step 1: 실패하는 테스트 작성**
  - 왕복: 할 일(모든 필드, null 포함)·적립 설정·사용 기록·알림 설정을 export → 빈 DB에 replaceAll → 내용 같음.
  - **Review Focus 3** 거절(데이터 그대로): 빈 문자열, `{}`, 다른 `format`, `version: 2`("이 앱보다 새 버전에서 만든 파일이에요"), 잘린 JSON, 필수 필드 누락. 거절 문구 기본 "오디세이 백업 파일이 아니에요".
  - `inspect`가 개수와 exportedAt을 돌려줌. replaceAll 도중 예외 시 기존 데이터 유지.
- [ ] **Step 2: 실패 확인** — `./gradlew.bat :app:testDebugUnitTest --tests "*backup.*"`.
- [ ] **Step 3: 구현**
- [ ] **Step 4: 화면 구현** — 설정의 "내보내기": `ActivityResultContracts.CreateDocument("application/json")`로 위치 선택 → 쓰기 → "내보냈어요". "불러오기": `OpenDocument` → `inspect` → 확인 창 "할 일 {n}개, 사용 기록 {m}개 ({exportedAt})\n지금 데이터를 모두 지우고 이 파일로 바꿉니다." [취소]/[바꾸기] → `replaceAll` → "불러왔어요". 실패는 거절 문구 표시.
- [ ] **Step 5: 통과·빌드 확인** — `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug`.
- [ ] **Step 6: 커밋** — `git commit -m "feat(backup): 데이터 내보내기·불러오기"`

---

### Task 10: 릴리스 APK와 설치 안내

**Files:**
- Modify: `app/build.gradle.kts` (release 서명: 루트 `keystore.properties`가 있으면 사용, 없으면 release 서명 생략), `README.md`
- Create: `keystore.properties.example`

**Interfaces:**
- Consumes: 전체 앱

- [ ] **Step 1: 서명 설정** — `keystore.properties`(storeFile, storePassword, keyAlias, keyPassword)를 읽는 signingConfig. 키 파일과 비밀번호는 커밋하지 않는다. 키 생성은 사용자가 직접(`keytool -genkeypair -v -keystore odyssey-release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias odyssey`) — README에 명령과 "키를 잃어버리면 업데이트 설치가 안 되니 따로 보관" 안내.
- [ ] **Step 2: README 작성** — 앱 소개(서버 없음, 기기 저장), 빌드 명령, 폰 설치 방법(APK 전송 → "출처를 알 수 없는 앱" 허용 → 설치, 또는 `adb install -r`), 업데이트는 같은 키로 서명해 덮어쓰기 설치해야 데이터가 유지된다는 점(**실패 기준: 업데이트 시 기록 유지**), 백업 권장.
- [ ] **Step 3: 전체 검증** — `./gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` → 전부 통과. `aapt2`/`apkanalyzer manifest print`로 `INTERNET` 권한이 없는지 확인.
- [ ] **Step 4: 실기기 확인 (사용자와 함께)** — 디버그 APK 설치 후: 할 일 추가·완료·보류, 오늘/플래너 이동, AI 피드백·넣기 붙여넣기, 적립 설정·사용 기록, 알림 시각을 2분 뒤로 바꿔 알림 수신, 내보내기 → 앱 데이터 삭제 → 불러오기 복원, 비행기 모드에서 모든 화면 동작.
- [ ] **Step 5: 커밋** — `git commit -m "chore: 릴리스 서명과 설치 안내"`
