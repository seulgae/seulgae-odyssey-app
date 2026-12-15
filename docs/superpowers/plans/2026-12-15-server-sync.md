# 앱 ↔ 운영 서버 내보내기·불러오기 구현 계획

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 폰 앱의 할 일·사용 적립 금액을 버튼으로 운영 서버에 내보내고(웹에 보임), 서버 데이터를 폰으로 불러온다.

**Architecture:** 서버(`C:\IdeaProjects\seulgae-odyssey`, 브랜치 `feat/sync-api` ← `develop`)에 `sync` 패키지로
snapshot·apply API 두 개를 더한다. 앱(`C:\IdeaProjects\seulgae-odyssey-app`, 브랜치 `feat/server-sync`)은 로컬 Room을 그대로 쓰고,
행마다 serverId를 기억하고 지운 서버 행을 기록해 두었다가, 순수 함수(SyncPlanner)로 내보낼 내용과 확인 창 숫자를 계산한다.

**Tech Stack:** 서버 Java 17·Spring Boot 4·JdbcTemplate·Flyway·PostgreSQL / 앱 Kotlin·Compose·Room 2.8.5·DataStore·
kotlinx.serialization·OkHttp 5(+mockwebserver3)·Robolectric.

**Spec:** `docs/superpowers/specs/2026-12-15-server-sync-design.md` (이 저장소). 스펙의 "설계 점검 뒤 정한 것" 1~8이 본문보다 우선한다.

## Global Constraints

- 운영 주소: `https://seulgae-lab.tail2fcf41.ts.net:8443/` (앱 BuildConfig `SERVER_URL`).
- 월 한도 250,000원 고정. 사용 금액 1~250,000. 사용 날짜는 미래 금지.
- 적립·잔액 계산은 서버와 같다: `earned = min(250000, ⌊완료/N⌋×X)`, `budgetRemaining = max(0, 250000 − PREVIOUS합 − SPEND합)`,
  `available = max(0, min(earned − SPEND합, budgetRemaining))`. 완료 월은 Asia/Seoul 기준(서버) — 앱은 기존처럼 기기 zone.
- 사용 기록 kind: `SPEND` | `PREVIOUS`. 앱 화면 표시는 PREVIOUS = "이전 사용액".
- 앱 화면·메시지에 "음식", "식비", "배달"이라는 말을 쓰지 않는다. 서버 오류 메시지에 이 말이 있으면 "서버가 요청을 거절했어요."로 바꾼다.
- 할 일 길이 제한(서버와 같음): 제목 200, 메모 2000, 보류 사유 500(보류면 필수, 공백 불가), 완료 메모 2000. 사용 기록 메모 200.
- 비밀번호는 어디에도 저장하지 않는다. 세션 쿠키 저장소는 Auto Backup·기기 이전에서 제외한다.
- 서버 오류 응답은 ProblemDetail(`detail` 필드)이다. 400 = 검증 실패, 401 = 로그인 필요.
- 앱 DB는 버전 2로 올리며 1→2 Migration이 반드시 있어야 한다(기존 데이터 보존). 앱 문구·주석·커밋은 한국어.
- 푸시·PR·배포는 사용자가 요청할 때만.

## Review Focus

1. 처음 연결해 내보낼 때(serverId 없음) 웹에 이미 같은 제목·마감일 할 일이 있으면 중복이 아니라 짝지어 수정돼야 한다 → Task 6 테스트.
2. 웹에서 지운 할 일을 폰이 수정해 내보내면 다시 생기지 않고 폰에서도 지워진다 → Task 2, 7 테스트.
3. 세션이 만료(401)된 상태에서 버튼을 누르면 앱이 죽지 않고 로그아웃 상태 + "다시 로그인해 주세요" → Task 5, 8 테스트.
4. 서버 검증 실패(월 합계 초과 등) 시 서버도 폰도 아무것도 바뀌지 않는다 → Task 2, 7 테스트.
5. 기존 v1 DB·v1 백업 파일을 가진 사용자가 업데이트해도 데이터가 그대로 남는다 → Task 3, 4 테스트.

---

## 서버 (seulgae-odyssey)

먼저: `git switch develop && git pull --ff-only && git switch -c feat/sync-api`.
테스트는 기존 `DbTestBase`(`@Tag("db")`, `local` 프로필) 방식, 실행은 `backend`에서 `.\gradlew.bat dbTest --tests "*SyncFlowDbTest"`.
DB에 접근할 수 없는 환경이면 `.\gradlew.bat compileTestJava test`까지 돌리고 보고서에 dbTest 미실행을 적는다.

### Task 1: 메모 컬럼과 snapshot API

**Files:**
- Create: `backend/src/main/resources/db/migration/V27__add_reward_spend_memo.sql`
- Create: `backend/src/main/java/com/seulgae/odyssey/sync/SyncController.java`, `sync/SyncService.java`, `sync/SyncDtos.java`
- Test: `backend/src/test/java/com/seulgae/odyssey/SyncFlowDbTest.java`

**Interfaces — Produces:**
- `GET /api/v1/sync/snapshot` → `SyncSnapshot(OffsetDateTime serverTime, int monthlyLimit, List<SyncTodo> todos, List<SyncRewardSetting> rewardSettings, List<SyncSpend> spends)`
- `SyncTodo(long id, String title, String memo, LocalDate dueDate, TodoPriority priority, boolean completed, OffsetDateTime completedAt, boolean held, String holdReason, OffsetDateTime heldAt, String completionNote, String aiFeedback, OffsetDateTime aiFeedbackAt, OffsetDateTime createdAt, OffsetDateTime updatedAt)`
- `SyncRewardSetting(String month /*YYYY-MM*/, int completionsPerReward, int rewardAmount)`
- `SyncSpend(long id, int amount, LocalDate spentOn, String kind, String memo)`
- serverTime = DB `now()` (트랜잭션 시각).

- [ ] **Step 1:** V27: `ALTER TABLE tb_odsy_reward_spend ADD COLUMN memo VARCHAR(200);` + 컬럼 COMMENT. (V26 다음. 이미 V27이 있으면 그다음 번호.)
- [ ] **Step 2: 실패하는 테스트** `snapshotReturnsOnlyMyData`: 회원 A·B 가입, A가 기존 API로 할 일 2개(하나는 완료·보류 해제), 보상 설정 PUT, 사용 기록 POST /spend;
  B도 할 일 1개. A의 snapshot은 todos 2개(필드 값 일치, updatedAt 존재), rewardSettings 1개(month `YYYY-MM`), spends 1개(kind `SPEND`, memo null),
  monthlyLimit 250000, serverTime 존재. 로그인 없이 호출하면 401.
- [ ] **Step 3:** 실행해 실패 확인.
- [ ] **Step 4:** SyncService.snapshot(memberId) — JdbcTemplate으로 세 쿼리(member_id 조건, id 순), 컨트롤러는 `@AuthenticationPrincipal LoginMember`.
- [ ] **Step 5:** 테스트 통과 확인, 기존 `test` 통과 확인.
- [ ] **Step 6:** 커밋 `feat(sync): 앱 내보내기·불러오기용 snapshot API`.

### Task 2: apply API

**Files:** Modify `sync/SyncController.java`, `sync/SyncService.java`, `sync/SyncDtos.java`; Test `SyncFlowDbTest.java`.

**Interfaces — Produces:**
- `POST /api/v1/sync/apply` (CSRF 필요) 요청 `SyncApplyRequest(List<SyncTodoUpsert> todos, List<Long> deletedTodoIds, List<SyncRewardSetting> rewardSettings, List<SyncSpendUpsert> spends, List<Long> deletedSpendIds)`
- `SyncTodoUpsert(String clientKey, Long serverId, String title, String memo, LocalDate dueDate, TodoPriority priority, boolean completed, OffsetDateTime completedAt, boolean held, String holdReason, OffsetDateTime heldAt, String completionNote, String aiFeedback, OffsetDateTime aiFeedbackAt, OffsetDateTime createdAt)`
- `SyncSpendUpsert(String clientKey, Long serverId, int amount, LocalDate spentOn, String kind, String memo)`
- 응답 `SyncApplyResult(Map<String, Long> todoIds, Map<String, Long> spendIds, List<String> missingTodos, List<String> missingSpends, OffsetDateTime serverTime)`

규칙(모두 한 `@Transactional`, 실패 시 `IllegalArgumentException` → 기존 핸들러가 400):
- 순서: 삭제 → 할 일 upsert → 보상 설정 upsert(기존 RewardController와 같은 ON CONFLICT) → 사용 기록 upsert → 월별 검증.
- serverId가 있고 내 것이면 UPDATE(updated_at = now()), 없거나 남의 것이면 만들지 않고 missing에 clientKey. serverId null이면 INSERT(created_at은 요청 값).
- 같은 id가 upsert와 삭제 목록에 함께 있으면 400. clientKey 중복도 400. 삭제 목록의 없는/남의 id는 무시(남의 행은 지우지 않음).
- 할 일 검증은 Global Constraints 길이·보류 사유 규칙, 제목 공백 금지. 사용 기록: 금액 1~250000, kind ∈ {SPEND, PREVIOUS}, spentOn ≤ 오늘(Asia/Seoul), memo ≤ 200.
- 적용 후 바뀐 사용 기록이 속한 모든 월에 대해 (SPEND+PREVIOUS) 합 ≤ 250000, 넘으면 400 "YYYY-MM 사용 합계가 월 한도 250,000원을 넘어요."
- 보상 설정 검증은 RewardController.SettingsRequest와 같은 범위.

- [ ] **Step 1: 실패하는 테스트들**
  - `applyCreatesUpdatesAndDeletes`: 새 할 일 1(serverId null)·기존 할 일 수정 1·삭제 1 → 응답 todoIds에 새 clientKey→id, DB 반영, 요청에 없던 다른 할 일은 그대로, serverTime 존재.
  - `applyReportsMissingInsteadOfRecreating`: 지워진 id로 수정 → missingTodos에 clientKey, 행 수 변화 없음. 사용 기록도 같은 검사.
  - `applyRejectsOverMonthlyLimitAndChangesNothing`: 같은 달 SPEND 200000 + PREVIOUS 60000 → 400, 할 일 upsert도 롤백됨.
  - `applyNeverTouchesOtherMembers`: B의 할 일 id로 수정·삭제 → B 데이터 그대로, missing 처리.
  - `applyRejectsSameIdInUpsertAndDelete`: 400.
  - `applyKeepsKindAndMemo`: PREVIOUS + memo 저장 후 snapshot에 그대로, `GET /api/v1/rewards` 계산에 PREVIOUS 반영.
- [ ] **Step 2:** 실행해 실패 확인.
- [ ] **Step 3:** 구현.
- [ ] **Step 4:** 통과 확인 + `test` 전체.
- [ ] **Step 5:** 커밋 `feat(sync): 앱 데이터를 한 번에 반영하는 apply API`.

서버 작업 끝. 배포는 사용자에게 develop→main PR 여부를 물어서 진행한다(이 계획 밖).

---

## 앱 (seulgae-odyssey-app, 브랜치 feat/server-sync)

검증 명령(저장소 루트): `.\gradlew.bat testDebugUnitTest`, `.\gradlew.bat lintDebug`, `.\gradlew.bat assembleDebug`.
DB 테스트는 기존처럼 `@SQLiteMode(LEGACY)` + `@Config(sdk=[35])`.

### Task 3: DB 버전 2 — serverId, kind, 삭제 기록

**Files:**
- Modify: `data/AppDatabase.kt`, `todo/data/TodoEntity.kt`, `todo/data/TodoDao.kt`, `todo/data/TodoRepository.kt`, `reward/data/SpendEntity.kt`, `reward/data/RewardDao.kt`, `reward/data/RewardRepository.kt`, `reward/RewardModels.kt`, `AppContainer.kt`, `app/build.gradle.kts`, `gradle/libs.versions.toml`
- Create: `data/Migrations.kt`, `sync/data/SyncDeletionEntity.kt`, `sync/data/SyncDao.kt`, `sync/SyncStateStore.kt`
- Test: `test/.../data/MigrationTest.kt`, 기존 `TodoRepositoryTest.kt`, `RewardRepositoryTest.kt`에 추가

**Interfaces — Produces:**
- `TodoEntity.serverId: Long?` (unique index), `SpendEntity.serverId: Long?` (unique index), `SpendEntity.kind: SpendKind` (`enum class SpendKind { SPEND, PREVIOUS }`, 기본 SPEND, Converters에 추가).
- `Spend(id, amount, spentOn, memo, kind: SpendKind = SpendKind.SPEND)`.
- `@Entity("sync_deletions") SyncDeletionEntity(@PrimaryKey(autoGenerate) id, kind: String /*"TODO"|"SPEND"*/, serverId: Long)`.
- `SyncDao`: `all()`, `insertAll`, `deleteByIds(ids)`, `clear()`, 그리고 `todosWithServer()`/`spendsWithServer()`가 필요하면 각 DAO에.
- `val MIGRATION_1_2: Migration` — 컬럼 추가(ALTER TABLE, NULL 허용 / kind는 `NOT NULL DEFAULT 'SPEND'`), unique index 생성, sync_deletions 생성.
  `AppContainer`의 databaseBuilder에 `.addMigrations(MIGRATION_1_2)`.
- `SyncStateStore(dataStore)`: `lastSyncAt(): Instant?`, `setLastSyncAt(Instant)`, `clear()`. 기존 SettingsStore와 같은 DataStore 파일을 써도 된다(백업 제외 대상 아님).
- 삭제 기록: `TodoRepository.delete/deleteAll`, `RewardRepository.deleteSpend`가 같은 트랜잭션에서 serverId 있는 행마다 SyncDeletionEntity를 남긴다.

- [ ] **Step 1: 실패하는 테스트**
  - `MigrationTest.migrate1To2KeepsRows`: `androidx.room:room-testing`(room 버전과 같음) MigrationTestHelper로 v1에 할 일·설정·사용 기록 삽입 → 2로 마이그레이션·검증 → 값 그대로, serverId null, kind SPEND.
  - `TodoRepositoryTest.deletingSyncedTodoRecordsDeletion`: serverId 7인 할 일 삭제 → sync_deletions에 ("TODO", 7). serverId 없는 할 일 삭제 → 기록 없음. deleteAll도 같은 규칙.
  - `RewardRepositoryTest.deletingSyncedSpendRecordsDeletion`: 같은 규칙.
- [ ] **Step 2:** 실패 확인.
- [ ] **Step 3:** 구현. `app/schemas`에 2.json이 생성되는지 확인하고 커밋에 포함.
- [ ] **Step 4:** 전체 단위 테스트 통과.
- [ ] **Step 5:** 커밋 `feat(data): DB 버전 2 — 서버 번호·사용 종류·삭제 기록`.

### Task 4: 월 한도 고정·서버와 같은 적립 계산·백업 형식 2

**Files:**
- Modify: `reward/RewardCalculator.kt`, `reward/RewardModels.kt`, `reward/data/RewardRepository.kt`, `reward/ui/RewardScreen.kt`, `reward/ui/RewardViewModel.kt`, `backup/BackupModels.kt`, `backup/BackupCodec.kt`, `backup/BackupService.kt`, `backup/ui/BackupSection.kt`
- Test: `RewardCalculatorTest.kt`, `RewardRepositoryTest.kt`, `RewardViewModelTest.kt`, `BackupCodecTest.kt`, `BackupServiceTest.kt`

**Interfaces — Produces:**
- `const val MONTHLY_LIMIT = 250_000` (`reward/RewardModels.kt`). `RewardSetting.monthlyLimit` 제거(엔티티 컬럼은 남기고 저장 시 250000).
- `RewardRepository.saveSetting(completionsPerReward: Int, rewardAmount: Int)` (한도 인자 제거).
- `RewardSummary`에 `previousSpent: Int`, `budgetRemaining: Int` 추가, `spent`는 SPEND 합, `available`은 Global Constraints 식.
- 사용 추가·수정의 "남은 금액 넘음" 검사는 새 available 기준. 화면 목록에서 PREVIOUS 행은 "이전 사용액" 라벨.
- 백업 `BackupFile.VERSION = 2`, `SpendBackup.kind: String = "SPEND"`. v1 파일은 kind 없이 읽고, monthlyLimit 값은 무시하고 rewardAmount ≤ 250000만 검사.
  파일에는 serverId를 쓰지 않는다. 파일 복원(replaceAll)은 sync_deletions와 lastSyncAt도 비운다.
  복원 확인 문구에 "다음 서버 내보내기 때 모두 새 할 일로 올라가요." 추가.

- [ ] **Step 1: 실패하는 테스트**
  - 계산: 완료 10, N=5, X=3000 → earned 6000; SPEND 2000, PREVIOUS 249000 → budgetRemaining 0, available 0. PREVIOUS 0이면 available 4000. earned는 250000을 넘지 않는다.
  - 백업: v2 왕복에 kind 보존. v1 파일(monthlyLimit 100000, kind 없음) 읽기 성공·kind SPEND. rewardAmount 260000은 거부. 복원 후 sync_deletions 비어 있음.
  - ViewModel: 설정 저장에 한도 입력이 없다(기존 테스트 수정).
- [ ] **Step 2:** 실패 확인. **Step 3:** 구현(설정 화면에서 한도 입력 칸 삭제, 한도는 "월 한도 250,000원" 고정 표시). **Step 4:** 통과·lint.
- [ ] **Step 5:** 커밋 `feat(reward): 월 한도 250,000원 고정과 서버와 같은 잔액 계산`.

### Task 5: 서버 통신 클라이언트와 로그인 세션

**Files:**
- Modify: `app/src/main/AndroidManifest.xml`(INTERNET), `app/build.gradle.kts`(BuildConfig `SERVER_URL`, OkHttp·mockwebserver3), `gradle/libs.versions.toml`,
  `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`(세션 DataStore 파일 제외), `AppContainer.kt`
- Create: `sync/net/OdysseyApi.kt`, `sync/net/SyncJson.kt`(DTO, 서버 Task 1·2와 같은 필드명), `sync/net/SessionStore.kt`, `sync/net/ApiError.kt`
- Test: `test/.../sync/net/OdysseyApiTest.kt`

**Interfaces — Produces:**
- `sealed class ApiError : Exception { Network, Unauthorized, Rejected(message), Unknown }` — 사용자 메시지:
  Network "서버에 연결할 수 없어요. 인터넷 연결을 확인해 주세요.", Unauthorized "다시 로그인해 주세요.",
  Rejected = 서버 `detail`(금지어 있으면 "서버가 요청을 거절했어요."), Unknown "서버와 주고받는 중 문제가 생겼어요."
  `common/UserAction.kt`가 ApiError를 자기 메시지로 보여 주게 확장.
- `SessionStore`: 별도 DataStore 파일 `server_session`에 쿠키(`SESSION`, `XSRF-TOKEN`)와 loginId 저장. `loginId: Flow<String?>`, `clear()`.
- `class OdysseyApi(baseUrl: HttpUrl, client: OkHttpClient, session: SessionStore)`:
  `suspend fun login(loginId: String, password: String)` — `GET /api/v1/auth/csrf` 후 `POST /api/v1/auth/login`(`X-XSRF-TOKEN`), 성공 시 loginId 저장.
  `suspend fun logout()` — `POST /api/v1/auth/logout` 시도(실패 무시) 후 세션 비우기.
  `suspend fun snapshot(): SyncSnapshotJson`, `suspend fun apply(req: SyncApplyRequestJson): SyncApplyResultJson` — apply 전 XSRF 쿠키가 없으면 csrf 먼저.
  401이면 세션을 비우고 `ApiError.Unauthorized`. 연결·시간 초과(연결 10초, 읽기 30초)는 `Network`.
- JSON은 `ignoreUnknownKeys = true`.

- [ ] **Step 1: 실패하는 테스트 (MockWebServer)**: 로그인 순서·헤더·쿠키 저장, 401→Unauthorized+세션 비움, 400 ProblemDetail→Rejected(detail),
  금지어 포함 detail→일반 문구, 서버 꺼짐→Network, snapshot 파싱(모르는 필드 무시), apply 요청 본문 필드명.
- [ ] **Step 2:** 실패 확인. **Step 3:** 구현. 비밀번호를 저장하거나 로그에 남기지 않는다.
- [ ] **Step 4:** 통과 + `aapt2 dump permissions`로 INTERNET 확인 + lint.
- [ ] **Step 5:** 커밋 `feat(sync): 운영 서버 로그인과 통신 클라이언트`.

### Task 6: SyncPlanner — 내보낼 내용과 확인 창 숫자 계산(순수 함수)

**Files:** Create `sync/SyncPlanner.kt`; Test `test/.../sync/SyncPlannerTest.kt`.

**Interfaces — Produces:**
- `data class ExportPlan(val request: SyncApplyRequestJson, val created: Int, val updated: Int, val deleted: Int, val merged: Int, val webChanged: Int, val webOnly: Int, val firstSync: Boolean, val pairings: Map<String, Long>)`
- `object SyncPlanner { fun planExport(todos: List<TodoEntity>, spends: List<SpendEntity>, settings: List<RewardSettingEntity>, deletions: List<SyncDeletionEntity>, snapshot: SyncSnapshotJson, lastSyncAt: Instant?): ExportPlan }`
- `data class ImportPreview(val todos: Int, val spends: Int, val localOnlyTodos: Int, val pendingDeletions: Int)`; `fun previewImport(todos, deletions, snapshot): ImportPreview`
- clientKey = `"t:<로컬 id>"`, `"s:<로컬 id>"`.

규칙: serverId 있는 행은 전부 보낸다(updated). serverId 없는 할 일은 (제목, 마감일)이 같고 아직 짝 없는 서버 할 일이 있으면 그 serverId로 보낸다(merged, 서버 할 일 하나에 하나, id 작은 순). 나머지는 새로(created).
사용 기록은 매칭 없이 serverId 유무로만. deleted = 삭제 기록 중 snapshot에 있는 것. webChanged = 수정·삭제 대상 서버 할 일 중 `updatedAt > lastSyncAt`(lastSyncAt null이면 0).
webOnly = snapshot 할 일 중 수정·삭제·짝짓기 어디에도 안 걸린 것. firstSync = lastSyncAt == null. rewardSettings는 전부 보낸다.
보내기 전 검사: Global Constraints 길이 제한을 넘는 할 일·사용 기록이 있으면 `IllegalStateException("서버에 보낼 수 없는 긴 내용이 있어요: <제목 앞 20자>")`.

- [ ] **Step 1: 실패하는 테스트**: 위 규칙 각각 한 개씩 + 같은 제목·마감일 할 일이 폰 2개·서버 1개일 때 merged 1·created 1, 마감일 null끼리도 짝지음, 제목은 정확히 같을 때만.
- [ ] **Step 2–4:** 실패 확인 → 구현 → 통과.
- [ ] **Step 5:** 커밋 `feat(sync): 내보내기 계획과 확인 창 숫자 계산`.

### Task 7: SyncService — 불러오기·내보내기 실행

**Files:** Create `sync/SyncService.kt`; Modify `AppContainer.kt`; Test `test/.../sync/SyncServiceTest.kt` (Robolectric DB + MockWebServer).

**Interfaces — Produces:**
- `class SyncService(db: AppDatabase, api: OdysseyApi, state: SyncStateStore, clock: Clock)`
- `suspend fun prepareImport(): Pair<SyncSnapshotJson, ImportPreview>`; `suspend fun import(snapshot: SyncSnapshotJson)` — 한 트랜잭션으로 할 일·설정·사용 기록 교체(serverId·kind·memo 채움, 설정의 monthlyLimit 컬럼은 250000), sync_deletions 비움, lastSyncAt = snapshot.serverTime. 알림 설정은 건드리지 않는다.
- `suspend fun prepareExport(): ExportPlan` (snapshot + planExport); `suspend fun export(plan: ExportPlan): ExportResult` — apply 호출 후 한 트랜잭션으로: 받은 serverId 저장(짝지은 것 포함), missing 행 로컬 삭제(삭제 기록은 남기지 않음), 보낸 삭제 기록 제거, lastSyncAt = result.serverTime.
- `data class ExportResult(val created: Int, val updated: Int, val deleted: Int, val removedBecauseDeletedOnWeb: Int)`
- apply가 실패하면 로컬은 아무것도 바뀌지 않는다.

- [ ] **Step 1: 실패하는 테스트**: 불러오기 교체·serverId·lastSyncAt, 내보내기 후 serverId 저장·삭제 기록 비움, missing 행 로컬 삭제, apply 400이면 로컬 그대로, 401이면 Unauthorized 전파.
- [ ] **Step 2–4:** 실패 확인 → 구현 → 통과.
- [ ] **Step 5:** 커밋 `feat(sync): 서버 불러오기·내보내기 실행`.

### Task 8: 설정 화면 "서버 연결"과 README

**Files:**
- Create: `sync/ui/ServerSyncSection.kt`, `sync/ui/ServerSyncViewModel.kt`
- Modify: `settings/ui/SettingsScreen.kt`, `ui/OdysseyNavHost.kt`(필요 시), `README.md`
- Test: `test/.../sync/ui/ServerSyncViewModelTest.kt`

화면(설정 화면 백업 영역 위):
- 로그아웃 상태: "서버 연결" 제목, 아이디·비밀번호 입력(비밀번호는 rememberSaveable 하지 않음, 가림), [로그인].
- 로그인 상태: "<아이디>로 연결됨", 마지막 주고받은 시각(없으면 "아직 주고받은 적 없음"), [서버로 내보내기] [서버에서 불러오기] [로그아웃].
- 내보내기 확인 창: "새로 올릴 할 일 {created}개, 고칠 할 일 {updated}개, 서버에서 지울 할 일 {deleted}개" +
  merged>0: "같은 할 일로 보고 합친 것 {merged}개" + webChanged>0: "웹에서 바뀐 할 일 {webChanged}개가 폰 내용으로 덮이거나 지워져요." +
  webOnly>0: "웹에만 있는 할 일 {webOnly}개는 그대로 두고, 불러오기를 하면 폰에도 들어와요." + firstSync: "처음이라면 먼저 서버에서 불러오기를 권해요."
- 불러오기 확인 창: "서버의 할 일 {todos}개, 사용 기록 {spends}개로 폰 데이터를 바꿔요." + localOnlyTodos>0: "아직 내보내지 않은 폰 할 일 {n}개는 사라져요." + pendingDeletions>0: "폰에서 지운 기록 {n}개도 취소돼요."
- 진행 중에는 버튼을 막고(두 번 누름 방지), 결과는 스낵바. 오류는 userAction 메시지. Unauthorized면 로그아웃 상태로 전환.

- [ ] **Step 1: 실패하는 테스트**(가짜 SyncService/OdysseyApi): 로그인 성공·실패 메시지, 확인 창 문구 조건, 진행 중 두 번째 요청 무시, 401 → 로그아웃 상태.
- [ ] **Step 2–4:** 실패 확인 → 구현 → 통과, lint, assembleDebug.
- [ ] **Step 5:** README에 "서버 연결" 사용법(로그인, 내보내기·불러오기 규칙, 서버 API가 배포돼 있어야 함) 추가.
- [ ] **Step 6:** 커밋 `feat(sync): 설정 화면 서버 연결`.

### 마무리 (사용자와 함께)

서버 브랜치 배포 후 실제 폰에서: 로그인 → 불러오기(웹 할 일 보임) → 폰에서 수정·추가·삭제 → 내보내기 → 웹에서 확인 → 웹에서 수정 → 불러오기 → 비행기 모드에서 버튼(오류 메시지).
