# Claude Office — Android App Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A native Android app (Kotlin + Jetpack Compose) that shows the cartoon office of live Claude Code sessions, opens a session detail view (activity stream, tokens, context fill, elapsed time, pending approvals/questions, prompt box + queue), and runs a foreground service with SSE notifications.

**Architecture:** Single-activity Compose app; plain state-based navigation (no navigation library). `Repository` owns the SSE connection and `StateFlow<Snapshot>`; `MonitorService` holds the same stream while backgrounded and posts notifications on pending actions; `Settings` stores server URL + token in SharedPreferences.

**Tech Stack:** Kotlin 2.0.21, Jetpack Compose (BOM 2024.12.01, Material 3), AGP 8.7.3, Gradle 8.9, OkHttp 4.12.0, kotlinx.serialization-json 1.7.3, coroutines-android 1.9.0, activity-compose 1.9.3. compileSdk/targetSdk 35, minSdk 26.

**Spec:** `docs/superpowers/specs/2026-12-25-claude-office-design.md` (server contract: `docs/superpowers/plans/2026-12-25-claude-office-server.md`, Global Constraints)

## Global Constraints

- Project dir `/Users/dev/Projects/claude-code-monitor/android/`, package `com.henry.claudeoffice`.
- Build env: `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools`, `JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home`. `local.properties` has `sdk.dir=/opt/homebrew/share/android-commandlinetools` (git-ignored).
- Default server URL `http://100.x.y.z:8765`; token pasted by user in Settings; sent as `Authorization: Bearer <token>` on every REST and SSE request. Token stored in app-private SharedPreferences, never logged.
- Cleartext HTTP allowed only for host `100.x.y.z` (`network_security_config.xml`).
- Office art is code-drawn in Compose `Canvas` — no image assets.
- Exact JSON contract = Snapshot/Session/Activity/Pending/Question in the server plan's Global Constraints; `Json { ignoreUnknownKeys = true }`.
- Permissions: `INTERNET`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`; service `android:foregroundServiceType="dataSync"`.
- Commit after every task.

## Review Focus

- Snapshot JSON with unknown extra fields or a new `kind` value must decode without crashing (skip unknown).
- Server unreachable or wrong token: app shows error text and keeps retrying/streaming; never crashes or spins.
- Option labels containing quotes, newlines, or unicode must come back byte-identical as answer-map keys/values.
- Multi-select question with zero selections or an empty Other field: Submit disabled until valid.
- Foreground service killed/restarted by the OS reconnects SSE and re-syncs pending notifications.

---

### Task 1: Gradle scaffold that builds an empty Compose app

**Files:**
- Create: `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/.gitignore`, `android/local.properties`
- Create: `android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`, `android/app/src/main/res/xml/network_security_config.xml`, `android/app/src/main/res/values/strings.xml`, `android/app/src/main/res/values/themes.xml`
- Create: `android/app/src/main/java/com/henry/claudeoffice/MainActivity.kt` (shows `Text("Claude Office")`)
- Tool: download Gradle 8.9 to `/tmp` (`curl -L -o /tmp/gradle-8.9-bin.zip https://services.gradle.org/distributions/gradle-8.9-bin.zip && unzip -q ... -d /tmp`), run `/tmp/gradle-8.9/bin/gradle wrapper --gradle-version 8.9` inside `android/` to generate `gradlew` + wrapper jar.

Steps:

- [ ] Write the files: root plugins `com.android.application 8.7.3`, `org.jetbrains.kotlin.android 2.0.21`, `org.jetbrains.kotlin.plugin.compose 2.0.21`, `org.jetbrains.kotlin.plugin.serialization 2.0.21` (apply false); app deps as Tech Stack + `implementation("androidx.core:core-ktx:1.15.0")`; `buildFeatures { compose = true }`; `jvmTarget = "17"`; `testOptions.unitTests.isReturnDefaultValues = true`; junit 4.13.2 test dep. Manifest: application `android:networkSecurityConfig`, activity exported with MAIN/LAUNCHER, no service yet. `network_security_config.xml`: `<domain-config cleartextTrafficPermitted="true"><domain includeSubdomains="false">100.x.y.z</domain></domain-config>` with base `cleartextTrafficPermitted="false"`.
- [ ] Build: `cd android && ANDROID_HOME=... JAVA_HOME=... ./gradlew assembleDebug` → BUILD SUCCESSFUL, APK at `app/build/outputs/apk/debug/app-debug.apk`.
- [ ] Commit `"chore(android): gradle scaffold"`.

---

### Task 2: Models, answer builder, SSE parser (pure Kotlin, unit tested)

**Files:**
- Create: `app/src/main/java/com/henry/claudeoffice/Models.kt`
- Create: `app/src/main/java/com/henry/claudeoffice/Answers.kt`
- Create: `app/src/main/java/com/henry/claudeoffice/Sse.kt`
- Test: `app/src/test/java/com/henry/claudeoffice/ModelsTest.kt`, `AnswersTest.kt`, `SseTest.kt`

**Interfaces:**
- `Models.kt`: `@Serializable data class Snapshot(val sessions: List<Session> = emptyList())`; `Session(id, title="", cwd="", project="", status="idle", waitingFor:String?=null, activity:List<Activity> = emptyList(), usage:Usage = Usage(), context:ContextInfo = ContextInfo(), startedAt:String?=null, turnStartedAt:String?=null, lastActivity:String?=null, pending:List<Pending> = emptyList(), queue:List<QueuedPrompt> = emptyList())`; `Activity(at="", kind="text", text="", tool:String?=null, error:Boolean=false)`; `Usage(input=0L, output=0L, cacheRead=0L, cacheWrite=0L)`; `ContextInfo(tokens=0L, window:Long?=null)`; `Pending` = flat data class with `id, sessionId, kind` (`"permission"`/`"question"`), `toolName:String?=null, toolInput:JsonElement?=null, questions:List<Question> = emptyList(), createdAt="", expiresAt=""`; `Question(question, header="", options:List<Option> = emptyList(), multiSelect=false)`; `Option(label, description="")`; `QueuedPrompt(id, text, createdAt="")`; `ArchiveEntry(id, title="", cwd="", project="", lastActivity:String?=null)`; `ArchiveResponse(sessions: List<ArchiveEntry> = emptyList())`; `val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }`.
- `Answers.kt`: `fun buildAnswers(questions: List<Question>, picks: Map<String, Set<String>>, other: Map<String, String>): Map<String, String>` — for each question keyed by exact `question` text: trimmed non-empty `other[q]` wins; else picks joined `", "` in option order; else question omitted. `fun canSubmit(questions, picks, other): Boolean` = every question yields an entry.
- `Sse.kt`: `class SseReader { fun feed(line: String): SseEvent? ; fun reset() }` — buffers `event:`/`data:` lines until blank line; returns `SseEvent(event, data)`; ignores comment lines starting with `:`; `data:` accumulates with `\n`; `event:` defaults `"message"`.

- [ ] **Step 1: Failing tests:** `ModelsTest` decodes a JSON string with two sessions (one with permission pending containing `toolInput`, one with question pending single + multi-select with label `He said "hi"\n☃`), an unknown field `"extra":1`, an unknown pending `kind:"other"` → decodes, `pending.size==2` valid ones, fields equal. `AnswersTest`: single pick → `"Q1" to "A"`; multi picks option order → `"A, C"`; other overrides pick; empty other ignored; `canSubmit` false when a question has neither. `SseTest`: feeds heartbeat `: ping`, `event: state`, `data: {"a":1}`, blank → event state/`{"a":1}`; two events with one feed call across lines; multi-line data joined with `\n`.
- [ ] **Step 2:** Run `./gradlew testDebugUnitTest` → FAIL (unresolved references).
- [ ] **Step 3:** Implement the three files. `@Serializable` on all models; `JsonElement` from `kotlinx.serialization.json.JsonElement`.
- [ ] **Step 4:** Run `./gradlew testDebugUnitTest` → PASS. Commit `"feat(android): models, answers, sse parser"`.

---

### Task 3: Settings store + Settings screen

**Files:**
- Create: `app/src/main/java/com/henry/claudeoffice/SettingsStore.kt`
- Create: `app/src/main/java/com/henry/claudeoffice/ui/SettingsScreen.kt`
- Test: `app/src/test/java/com/henry/claudeoffice/BaseUrlTest.kt` (URL normalization)

**Interfaces:**
- `class SettingsStore(context: Context)` with `var serverUrl: String` (default `"http://100.x.y.z:8765"`), `var token: String` (default `""`), backed by `context.getSharedPreferences("claude_office", MODE_PRIVATE)`.
- `fun normalizeBaseUrl(input: String): String` — trim, strip trailing `/`, prepend `http://` when no scheme.
- `SettingsScreen(store, onSaved: () -> Unit, onStartService: () -> Unit, onStopService: () -> Unit)`: OutlinedTextFields for URL and token (token masked with show toggle), Save button, "Test connection" button calling `GET /health` with Bearer token → shows "OK" or error text, buttons "Enable monitoring" / "Disable monitoring".

- [ ] **Step 1:** Failing `BaseUrlTest`: `" 100.x.y.z:8765/ "` → `"http://100.x.y.z:8765"`; `"https://x.ts.net/"` → `"https://x.ts.net"`.
- [ ] **Step 2:** Run tests → FAIL.
- [ ] **Step 3:** Implement store, `normalizeBaseUrl`, screen. Commit after tests pass: `"feat(android): settings"`.

---

### Task 4: API client + Repository (SSE + actions)

**Files:**
- Create: `app/src/main/java/com/henry/claudeoffice/Api.kt`
- Create: `app/src/main/java/com/henry/claudeoffice/Repository.kt`
- Test: `app/src/test/java/com/henry/claudeoffice/DecisionBodyTest.kt`

**Interfaces:**
- `class Api(private val baseUrl: () -> String, private val token: () -> String)` using one `OkHttpClient` with 10 s connect / 15 s read for REST and a second client with readTimeout 0 for SSE:
  - `suspend fun health(): Boolean`
  - `suspend fun state(): Snapshot` (parse error body → throw `ApiException(code, message)`)
  - `suspend fun session(id: String): Session`
  - `suspend fun archive(): List<ArchiveEntry>`
  - `suspend fun decision(sessionId: String, actionId: String, decision: String?, answers: Map<String, String>?)` — body JSON via `buildJsonObject` (omit nulls)
  - `suspend fun prompt(sessionId: String, text: String): Boolean` (returns `queued`)
  - `suspend fun deleteQueued(sessionId: String, qid: String)`
  - `fun stream(onSnapshot: (Snapshot) -> Unit, onStatus: (String) -> Unit): Cancellable` — GET `/api/stream` with `Accept: text/event-stream`, Bearer header, read lines, `SseReader`, on `event == "state"` decode Snapshot and call `onSnapshot`; on error/close call `onStatus("reconnecting")` and throw so the caller retries.
- `class Repository(private val api: Api)`:
  - `val snapshot: StateFlow<Snapshot?>`, `val connection: StateFlow<String>` (`"connecting"|"live"|"offline: <msg>"`)
  - `fun start(scope: CoroutineScope)` — loop while active: connect stream; on failure wait 2 s (backoff doubling to 15 s) and retry; `fun stop()`
  - suspend wrappers for decision/prompt/delete/archive/session refresh.

- [ ] **Step 1:** Failing `DecisionBodyTest`: `decisionJson("permission", "allow", null)` → `{"actionId":"a","decision":"allow"}`; question → `{"actionId":"a","answers":{"Q":"A"}}`; never includes null keys. Implement `fun decisionJson(actionId, decision, answers): String` in `Api.kt` top-level (tested directly).
- [ ] **Step 2:** Run tests → FAIL. Implement.
- [ ] **Step 3:** Run tests → PASS. Commit `"feat(android): api and repository"`.

---

### Task 5: Office screen (Canvas cartoon cubicles)

**Files:**
- Create: `app/src/main/java/com/henry/claudeoffice/ui/OfficeScreen.kt`
- Create: `app/src/main/java/com/henry/claudeoffice/ui/Theme.kt` (warm office palette: wall `#F5E6C8`/`#EAD9B8`, cubicle panel `#8FB3D9`, desk `#B07B4F`, Claude orange `#D97757`, dark ink `#2B2A28`)

**Interfaces:**
- `@Composable fun OfficeScreen(snapshot: Snapshot?, connection: String, onOpen: (String) -> Unit, onSettings: () -> Unit)`
- `@Composable fun Cubicle(session: Session, onClick: () -> Unit)` — `Card` with `Canvas` (height ~140.dp): cubicle back panel, desk, monitor rectangle, orange blob (rounded body, two eyes, mouth), computed from `session.status`: `"working"` = vertical bob offset + small typing motion on monitor (animate with `rememberInfiniteTransition`), `"waiting"` = bounce + red badge with `"!"`, `"idle"` = `"z Z"` text above. Below canvas: title (maxLines 1, ellipsis), project, status label, total tokens `input+output` formatted compact (`12.3k`), elapsed since `turnStartedAt`/`lastActivity` updated every second, pending count chip.
- Grid: `LazyVerticalGrid(GridCells.Adaptive(minSize = 160.dp))`; top bar title "Claude Office", connection dot (green live / amber connecting / red offline), settings icon; empty state text "No sessions working right now".

- [ ] **Step 1:** Write Theme + OfficeScreen + Cubicle. No unit test for Canvas; compile check.
- [ ] **Step 2:** `./gradlew compileDebugKotlin` → pass. Commit `"feat(android): office screen"`.

---

### Task 6: Session detail screen

**Files:**
- Create: `app/src/main/java/com/henry/claudeoffice/ui/SessionScreen.kt`

**Interfaces:**
- `@Composable fun SessionScreen(sessionId: String, live: Session?, api: Api, onBack: () -> Unit, onDone: () -> Unit)` — loads `api.session(id)` on open and refreshes on `live` changes; keeps local `detail: Session?`.
- Sections (vertical `LazyColumn`):
  1. Header: title, project path, status chip, elapsed current turn (`turnStartedAt` → now, ticking each second) and session elapsed (`startedAt` → now).
  2. Pending action cards (one per `session.pending`, top priority): permission → tool name, `toolInput` pretty-printed JSON (`Json { prettyPrint = true }`), buttons **Deny** and **Approve** calling `api.decision(id, p.id, "allow"|"deny", null)`; question → for each `Question`: header, question text, options as selectable rows (single: radio, multi: checkbox), "Other" `OutlinedTextField`, Submit calls `api.decision(id, p.id, null, buildAnswers(...))`, disabled per `canSubmit`. Shows "expires in Xs" from `expiresAt`; after responding calls `onDone()` to refresh.
  3. Stats row: Input / Output / Cache R / Cache W compact tokens; context fill `LinearProgressIndicator` when `context.window != null` showing `tokens/window (pct%)`, else `"context: 12.3k tokens"`.
  4. Activity stream: each item as a small card — `text` plain, `thought` italic muted, `tool` monospace with tool name chip, `result` mono muted with red tint when `error`; timestamp `HH:mm:ss`.
  5. Prompt box: `OutlinedTextField` + Send; sends `api.prompt(id, text)`, clears field, shows toast/snackbar "Queued" or "Sent"; helper text "Phone-sent turns run detached — your open terminal won't show them." Queued prompts listed with remove (`api.deleteQueued`).
- Answer state must be `remember(sessionId, pending.id)` so it resets per prompt.

- [ ] **Step 1:** Implement. Compile check passes. Commit `"feat(android): session detail screen"`.

---

### Task 7: Archive + Settings wiring + MainActivity navigation

**Files:**
- Create: `app/src/main/java/com/henry/claudeoffice/ui/ArchiveScreen.kt`
- Modify: `app/src/main/java/com/henry/claudeoffice/MainActivity.kt`

**Interfaces:**
- `ArchiveScreen(api, onOpen: (String) -> Unit, onBack)` — loads `api.archive()` in `LaunchedEffect`, list title/project/lastActivity, tap opens `SessionScreen`.
- `MainActivity`: `sealed interface Screen { object Office; data class Session(id: String); object Archive; object Settings }` in a `rememberSaveable`-backed state; top-level Scaffold with screens; starts `Repository` in `lifecycleScope` when Activity resumes and token non-empty; handles intent extra `"sessionId"` on create/new intent → opens Session. Also refresh-on-resume of pending (SSE already pushes).

- [ ] **Step 1:** Implement; compile. Commit `"feat(android): navigation, archive, settings wiring"`.

---

### Task 8: Foreground MonitorService + notifications

**Files:**
- Create: `app/src/main/java/com/henry/claudeoffice/MonitorService.kt`
- Modify: `app/src/main/AndroidManifest.xml` (declare service `android:foregroundServiceType="dataSync"`, `android:exported="false"`)
- Modify: `MainActivity.kt` (request `POST_NOTIFICATIONS` on API 33+; start/stop service from Settings buttons; pass `"sessionId"` extra when notification tapped)

**Interfaces:**
- `MonitorService : Service()`: `onStartCommand` → `startForeground(1, buildOngoing())` ("Claude Office — monitoring"); starts its own `CoroutineScope(SupervisorJob() + Dispatchers.IO)` with `Repository(api)` loop; on each snapshot: for every session with `pending` non-empty, post/update notification id = `session.id.hashCode()` with title = session title, text = `"Needs approval: ${p.toolName}"` or `"Question waiting"` (count if >1), `PendingIntent` to `MainActivity` with `sessionId` extra and `FLAG_IMMUTABLE or FLAG_UPDATE_CURRENT`; cancel notifications for sessions that no longer have pending. Channel `"pending"` importance HIGH, channel `"ongoing"` LOW. `onDestroy` cancels scope. `START_STICKY`.
- Token/URL read via `SettingsStore` at start; if token empty, `stopSelf()`.

- [ ] **Step 1:** Implement; compile; assembleDebug. Commit `"feat(android): foreground monitor service"`.

---

### Task 9: Build, install, verify on phone

- [ ] `cd android && ANDROID_HOME=/opt/homebrew/share/android-commandlinetools JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home ./gradlew testDebugUnitTest assembleDebug` → tests pass, APK built.
- [ ] Phone on same Wi-Fi or USB with wireless debugging: `adb connect <phone-ip>:<port>` (or USB), `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- [ ] On phone: Tailscale on; open app → Settings → URL `http://100.x.y.z:8765`, paste token from `~/.claude-office/token`, Test connection → OK, Enable monitoring (allow notifications, exempt from battery optimization).
- [ ] With phone on **mobile data + Tailscale**: verify Office shows the live sessions, tapping opens detail, permission prompt from a scratch Claude session → notification arrives → Approve works; AskUserQuestion single + multi-select + Other answered from phone; phone prompt queues and flushes. Commit any fixes.
