# 슬개 오디세이 앱 ↔ 운영 서버 내보내기·불러오기 설계

## 의도

폰 앱(슬개 오디세이, 이 저장소)은 평소처럼 폰 안에서만 동작한다. 사용자가 **서버로 내보내기**나 **서버에서 불러오기**를 누를 때만
운영 서버(`https://seulgae-lab.tail2fcf41.ts.net:8443/`, 저장소 `seulgae/seulgae-odyssey`)와 데이터를 주고받는다.
내보낸 할 일과 사용 적립 금액은 웹의 일정 플래너·오늘 To-do·보상 화면에 그대로 보여야 하고,
웹에서 쓴 내용은 불러오기로 폰에 들어와야 한다.

## 목표 / 하지 않을 것 / 실패로 보는 것

- 목표: 버튼 한 번으로 폰 → 웹, 웹 → 폰 데이터 옮기기. 같은 할 일이 두 번 생기지 않기.
- 하지 않을 것: 자동·실시간 동기화, 오프라인 편집 대기열, 충돌 병합(마지막에 내보낸 쪽이 남는다),
  카카오 로그인(서버 develop에서 이미 제거됨), 알림 설정 서버 저장, AI 기능의 서버 호출.
- 실패로 보는 것: 내보내기 한 번에 웹에서 만든 할 일이 사라지는 것, 같은 할 일이 중복되는 것,
  확인 없이 데이터가 바뀌는 것, 비밀번호가 폰에 저장되는 것, 앱 화면에 음식·식비·배달이라는 말이 나오는 것.

## 방식 (검토한 것)

1. **서버 우선 + 폰 캐시(실시간 연동)** — 항상 서버 기준이라 충돌은 없지만 앱 전체를 서버 클라이언트로 바꿔야 한다.
2. **오프라인 우선 + 자동 동기화** — 끊긴 곳에서도 편집되지만 충돌 규칙·서버 수정 시각·중복 방지가 필요해 작업량이 가장 크다.
3. **수동 내보내기·불러오기 + 서버 번호 매칭 (채택)** — 사용자가 고른 방식. 앱은 로컬 그대로 두고,
   할 일·사용 기록마다 서버 번호(serverId)를 기억해 내보낼 때 수정/새로 만들기/삭제를 가린다.
   "서버를 폰 데이터로 통째로 대체"는 웹에서 만든 할 일을 지우게 되어 버렸다.

## 서버 (seulgae-odyssey backend, develop 기준 de519f0 이후)

새 패키지 `sync`. 모든 요청은 로그인 세션 필수, 회원 범위(member_id)로만 읽고 쓴다.

### GET `/api/v1/sync/snapshot`

```
{ serverTime, monthlyLimit: 250000,
  todos: [{ id, title, memo, dueDate, priority, completed, completedAt, held, holdReason, heldAt,
            completionNote, aiFeedback, aiFeedbackAt, createdAt, updatedAt }],
  rewardSettings: [{ month: "YYYY-MM", completionsPerReward, rewardAmount }],
  spends: [{ id, amount, spentOn, kind: "SPEND"|"PREVIOUS", memo }] }
```

### POST `/api/v1/sync/apply` (CSRF 헤더 필요)

```
{ todos: [{ clientKey, serverId|null, title, memo, dueDate, priority, completed, completedAt,
            held, holdReason, heldAt, completionNote, aiFeedback, aiFeedbackAt, createdAt }],
  deletedTodoIds: [..], rewardSettings: [{ month, completionsPerReward, rewardAmount }],
  spends: [{ clientKey, serverId|null, amount, spentOn, kind, memo }], deletedSpendIds: [..] }
→ { todoIds: { clientKey: serverId }, spendIds: { clientKey: serverId },
    missingTodos: [clientKey], missingSpends: [clientKey], serverTime }
```

- 한 트랜잭션. 검증 하나라도 실패하면 아무것도 바꾸지 않고 400 + 한국어 메시지.
- serverId가 있으면 그 행을 수정(updated_at 갱신), 없으면 새로 만든다. serverId가 그 회원 것이 아니거나 이미 없으면
  다시 만들지 않고 `missing…`에 담는다(웹에서 지운 것). 삭제 목록의 없는 번호는 조용히 넘어간다.
- 요청에 없는 서버 할 일·사용 기록은 건드리지 않는다.
- 사용 기록 검증은 기존 RewardController 규칙과 같다: 금액 1~250,000, 미래 날짜 금지, 월 합계 250,000 이하
  (적용 후 상태 기준). 폰에서 보낸 사용 기록은 kind=SPEND. 서버의 PREVIOUS 기록은 앱이 수정·삭제할 수 있다.
- 보상 설정은 월별 upsert (기존 settings 저장과 같은 테이블·규칙).
- 할 일 검증은 기존 TodoRequestDTO와 같은 길이 제한, 보류면 사유 필수.
- Flyway 새 마이그레이션: `tb_odsy_reward_spend`에 `memo VARCHAR(200)` 추가 (번호는 그때 최신 다음).
- 테스트: 기존 `dbTest` 방식으로 매칭·누락·검증 실패 롤백·회원 격리를 확인한다.

## 앱 (이 저장소)

- **네트워크**: `INTERNET` 권한 추가. 서버 주소는 BuildConfig 상수. HTTP 클라이언트와 쿠키 저장은 빌더 몫(OkHttp 권장).
- **로그인**: 설정 화면 "서버 연결" 영역. 아이디·비밀번호 입력 → `GET /api/v1/auth/csrf` → `POST /api/v1/auth/login`
  (`X-XSRF-TOKEN` 헤더). 세션 쿠키(`SESSION`)와 XSRF 쿠키만 저장하고 비밀번호는 저장하지 않는다.
  쿠키 저장소는 Auto Backup에서 제외. 401을 받으면 로그아웃 상태로 돌리고 "다시 로그인해 주세요". 로그아웃 버튼 제공.
  세션은 서버 설정상 7일 비활동 시 끝난다.
- **DB 버전 2 (Room Migration 필수)**: todo·spend에 `serverId`(nullable, unique) 추가.
  삭제 기록 테이블(종류, serverId) 추가: serverId가 있는 할 일·사용 기록을 지우면(선택 삭제 포함) 기록을 남긴다.
  마지막 동기화 시각(lastSyncAt)을 저장한다.
- **월 한도 250,000원 고정**: 보상 설정 화면에서 한도 입력을 없애고 계산은 250,000 상수. 저장돼 있던 다른 한도 값은 무시.
- **서버에서 불러오기**: snapshot을 받아 확인 창 →
  "서버의 할 일 N개, 사용 기록 M개로 폰 데이터를 바꿔요. 아직 내보내지 않은 폰 할 일 P개와 지운 기록은 사라져요."
  확인하면 한 트랜잭션으로 폰의 할 일·보상 설정·사용 기록을 교체하고 serverId를 채운다. 삭제 기록을 비우고 lastSyncAt 기록.
  서버의 PREVIOUS 기록은 사용 기록으로 들어온다.
- **서버로 내보내기**: snapshot을 먼저 받아 확인 창 → 새로 만들 것 / 수정할 것 / 서버에서 지울 것 개수,
  "웹에서 lastSyncAt 이후 바뀐 할 일 K개가 폰 내용으로 덮여요"(K>0일 때),
  "웹에만 있는 할 일 S개는 그대로 두고, 불러오기를 하면 폰에도 들어와요"(S>0일 때),
  메모가 200자를 넘는 사용 기록이 있으면 미리 막는다. 확인하면 apply 호출 → 받은 serverId 저장,
  보낸 삭제 기록 비우기, `missing`으로 온 항목(웹에서 지워진 것)은 폰에서도 지우고 결과에 개수 표시, lastSyncAt 기록.
- **파일 내보내기·불러오기는 그대로**. 파일에는 serverId를 넣지 않는다. 파일에서 불러오면 serverId와 삭제 기록이 비워지므로
  확인 창에 "다음 서버 내보내기 때 모두 새 할 일로 올라가요"를 덧붙인다.
- **오류**: 기존 UserAction 방식. 연결 실패·시간 초과·401·400(서버 메시지)·그 밖을 구분한 한국어 메시지.
  서버 메시지를 그대로 보여 주기 전에 금지어(음식·식비·배달)가 없는지 확인하고, 있으면 일반 문구로 바꾼다.
- **테스트**: MockWebServer로 로그인·snapshot·apply·401·연결 실패, Room 1→2 Migration 테스트,
  매칭 계산(새로/수정/삭제/웹에만/덮어쓰기 개수) 단위 테스트.

## 결정된 것 (사용자)

- 웹에도 보이게(서버 테이블에 직접 반영). 평소 앱은 로컬, 버튼을 누를 때만 통신.
- 서버 번호 매칭, 웹에만 있는 것은 건드리지 않음, 폰에서 지운 것만 서버에서 지움, 마지막 내보낸 쪽이 남음.
- 아이디·비밀번호 로그인. 월 한도 250,000 고정, 사용 기록 메모는 서버에 칸을 추가해 보존. 알림 설정·파일 백업은 폰에 그대로.

## 설계 점검 뒤 정한 것 (Claude 판단, 사용자 확인 대상)

1. **사용 기록 종류(kind)**: 앱 사용 기록에도 kind(SPEND/PREVIOUS)를 둔다(DB 버전 2에 컬럼 추가, 기본 SPEND).
   앱 계산을 서버와 똑같이 맞춘다: `available = min(earned − SPEND 합, 250,000 − PREVIOUS 합 − SPEND 합)`.
   apply의 spends에 kind를 실어 보내고, 서버는 받은 kind를 그대로 저장한다. 화면에서 PREVIOUS는 "이전 사용액"으로 표시.
   파일 백업 형식은 버전 2로 올려 kind를 넣고, 버전 1 파일은 kind=SPEND로 읽는다.
2. **처음 짝짓기·중복 방지**: 내보낼 때 serverId 없는 폰 할 일 중 **제목과 마감일이 똑같은** 짝 없는 서버 할 일이 있으면
   새로 만들지 않고 그 서버 할 일과 짝지어 수정한다(한 서버 할 일에는 하나만). 확인 창에 "같은 할 일로 보고 합친 것 N개"를 보여 준다.
   한 번도 동기화하지 않은 상태(lastSyncAt 없음)에서 내보내면 "먼저 서버에서 불러오기를 권해요" 안내를 확인 창에 덧붙인다(막지는 않음).
3. **수정 대상과 덮어쓰기 개수**: serverId가 있는 폰 할 일·사용 기록은 매번 전부 보낸다(개인용 규모).
   K = 폰이 수정하거나 지우게 될 서버 할 일 중 서버 `updatedAt > lastSyncAt`인 것. 지우는 경우도 K에 포함해
   "웹에서 바뀐 할 일 K개가 폰 내용으로 덮이거나 지워져요"로 표시.
   apply 응답에 `serverTime`(트랜잭션 시각)을 추가하고 lastSyncAt은 그 값으로 저장한다(비교는 `>`).
   불러오기의 lastSyncAt은 snapshot의 `serverTime`.
4. **snapshot 범위**: 회원의 할 일 전부(develop에는 일반 할 일만 남아 있음).
5. **사용 기록 검증**: apply는 금액 1~250,000, 미래 날짜 금지, 적용 후 월별 (SPEND+PREVIOUS) 합 ≤ 250,000만 검사한다.
   "적립된 만큼만 사용" 규칙은 앱 화면이 새 사용 기록을 만들 때 이미 지키므로 서버에서 다시 막지 않는다
   (완료를 되돌려 적립이 줄었을 때 내보내기가 막히지 않게). 월을 옮기는 수정도 허용.
6. **같은 번호가 수정과 삭제에 함께 있으면** 잘못된 요청으로 400. 폰은 그런 요청을 만들지 않는다.
7. **월 한도 컬럼**: 폰 DB의 monthlyLimit 컬럼은 남겨 두고 쓰지 않는다(버전 2에서 지우지 않음).
   파일 불러오기는 예전 파일의 한도 값을 무시하고 적립액 ≤ 250,000만 검사한다. 예전 백업 파일도 계속 불러와진다.
8. **연결**: 운영 주소는 Tailscale Funnel로 인터넷에 공개돼 있어 폰이 tailnet에 없어도 된다. 연결 실패는 오류 메시지로만 처리.

## 빌더에게 맡기는 것

- HTTP·쿠키 라이브러리 선택, 화면 배치 세부, 서버 패키지 내부 구조(JdbcTemplate/MyBatis 중 기존 방식 따르기).
- 작업 순서: 서버 API가 운영에 배포돼야 앱이 동작한다. 서버는 웹 저장소 develop에서 브랜치, 앱은 `feat/server-sync`.
  푸시·PR·배포는 사용자가 요청할 때만.
