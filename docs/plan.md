# Kharcha (Spend Tracker) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Android app that turns bank/wallet SMS and notifications into categorized spending totals with targets and a weekly nudge.

**Architecture:** Two inputs (SMS receiver, notification listener) call one `Ingest.handle(source, text, timeMs)`. That function parses the message, drops duplicates, pairs own-account transfers, categorizes, and stores a row in Room. The Compose UI reads Room. All decision logic lives in pure Kotlin functions with JVM unit tests; Android classes stay thin.

**Tech Stack:** Kotlin 2.x, AGP 8.x, Jetpack Compose (Material 3), Room (KSP), WorkManager. minSdk 26, targetSdk 35.

**Spec:** `docs/design.md`

## Global Constraints
- Open source under GPL-3.0 (`LICENSE`). Only open-source dependencies (AndroidX/Kotlin, so it can go on F-Droid), and no Google Play Services. No personal data (names, account numbers, real messages) in code or tests. Samples are redacted.
- No INTERNET permission. Data never leaves the phone.
- Money is stored as `Long` paisa (Rs × 100). Never Float/Double.
- Categories, exactly: `RENT, NECESSITY, ME, OTHER, TRANSFER`.
- Default targets, as a share of the month's spending: RENT+NECESSITY 50%, ME 30%, OTHER 20%. TRANSFER is never counted.
- A message from a known source that can't be parsed is stored with `unreadable = true`, never dropped.
- Package: `np.spend`. Project root: `spend-tracker/`.

## Review Focus
1. One payment reported by both SMS and notification, or a reposted notification → stored once (Task 2 `isDuplicate` tests).
2. Notifications/SMS from unrelated apps that contain "Rs" → ignored (Task 3 `Sources.match` test).
3. Payee written differently ("BHATBHATENI  STORE " vs "Bhatbhateni Store") → hits the same learned rule (Task 2 `normalizePayee` test).
4. Money received (credit) → not counted as spending (Task 2 `monthTotals` test).
5. Nepali digit grouping "Rs. 1,25,000.50" → 12500050 paisa (Task 2 `parseAmount` test).

---

### Task 1: Project scaffold that builds

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`, `app/src/main/java/np/spend/MainActivity.kt` (empty Compose "Hello" screen), `.gitignore`

- [ ] **Step 1:** Write the Gradle files with Compose, Room+KSP, WorkManager, JUnit4. Add the Gradle wrapper (from Android Studio's bundled Gradle, `gradle wrapper`).
- [ ] **Step 2:** Run `./gradlew assembleDebug`. Expected: BUILD SUCCESSFUL, `app/build/outputs/apk/debug/app-debug.apk` exists.
- [ ] **Step 3:** `git init` and commit "scaffold".

### Task 2: Pure logic (money, payees, categories, dedupe, transfers, totals)

**Files:**
- Create: `app/src/main/java/np/spend/Logic.kt`
- Test: `app/src/test/java/np/spend/LogicTest.kt`

**Interfaces — Produces:**
- `enum class Category { RENT, NECESSITY, ME, OTHER, TRANSFER }`
- `data class Parsed(val amountPaisa: Long, val payee: String, val isCredit: Boolean, val isTransfer: Boolean)`
- `fun parseAmount(s: String): Long?`: finds the first `Rs`/`NPR` amount
- `fun normalizePayee(p: String): String`: lowercase, collapse whitespace, trim
- `fun categorize(payee: String, learned: Map<String, Category>): Category`: learned map first (keyed by normalized payee), then `SEED_RULES` keyword contains-match, else OTHER
- `val SEED_RULES: List<Pair<String, Category>>`: e.g. "bhatbhateni"→NECESSITY, "daraz"→ME, "foodmandu"→ME, "nea"/"electricity"→NECESSITY, "ntc"/"ncell"→NECESSITY, "rent"→RENT
- `data class Event(val source: String, val amountPaisa: Long, val isCredit: Boolean, val timeMs: Long)`
- `fun isDuplicate(e: Event, recent: List<Event>): Boolean`: same source, amount and direction within 5 min
- `fun isOwnTransfer(e: Event, recent: List<Event>): Event?`: opposite direction, same amount, **different** source, within 10 min → returns the partner
- `fun monthTotals(rows: List<Pair<Category, Long>>): Map<Category, Long>`: excludes TRANSFER (credits are never passed in)
- `fun overTarget(totals: Map<Category, Long>, targets: Map<Category, Int>): Set<Category>`: target keys are percentages; RENT and NECESSITY are checked together against the RENT key

- [ ] **Step 1: Failing tests** in `LogicTest`:
  - `parseAmount("Rs. 1,25,000.50 debited")` == 12500050; `parseAmount("NPR 500")` == 50000; `parseAmount("no money")` == null
  - `normalizePayee("  BHATBHATENI   Store ")` == "bhatbhateni store"
  - `categorize("Bhatbhateni Store", emptyMap())` == NECESSITY; `categorize("Bhatbhateni Store", mapOf("bhatbhateni store" to ME))` == ME; `categorize("Ram Shrestha", emptyMap())` == OTHER
  - `isDuplicate(Event("esewa",100,false,0), listOf(Event("esewa",100,false,60_000)))` true; same with time 400_000 → false; different amount → false
  - `isOwnTransfer(Event("esewa",5000,true,0), listOf(Event("globalime",5000,false,120_000)))` returns the globalime event; same source → null
  - `monthTotals(listOf(ME to 100, TRANSFER to 999, ME to 50))` == mapOf(ME to 150)
  - `overTarget(mapOf(ME to 60, NECESSITY to 40), mapOf(RENT to 50, ME to 30, OTHER to 20))` == setOf(ME)
- [ ] **Step 2:** `./gradlew testDebugUnitTest`. Expected: FAIL (unresolved references).
- [ ] **Step 3:** Implement `Logic.kt`.
- [ ] **Step 4:** `./gradlew testDebugUnitTest`. Expected: PASS.
- [ ] **Step 5:** Commit "pure logic".

### Task 3: Storage, sources, ingest

**Files:**
- Create: `app/src/main/java/np/spend/Db.kt` (Room), `app/src/main/java/np/spend/Sources.kt`, `app/src/main/java/np/spend/Ingest.kt`
- Test: `app/src/test/java/np/spend/SourcesTest.kt`

**Interfaces:**
- Consumes: everything from Task 2.
- Produces:
  - `@Entity Txn(id: Long autogen, source: String, timeMs: Long, amountPaisa: Long, payee: String, isCredit: Boolean, category: Category, unreadable: Boolean, raw: String, note: String = "", reviewed: Boolean = false)`
  - `handle` returns the inserted `Txn?` (null when it was a duplicate), so the popup (Task 5) can fire for new debits that aren't transfers.
  - `@Entity Rule(payeeKey: String @PrimaryKey, category: Category)`
  - `TxnDao`: `insert(Txn)`, `since(timeMs): Flow<List<Txn>>`, `recent(sinceMs): List<Txn>`, `setCategory(id, Category)`, `update(Txn)`; `RuleDao`: `upsert(Rule)`, `all(): List<Rule>`
  - `object AppDb { fun get(ctx): Db }`
  - `object Sources { fun match(senderOrPackage: String): String? }`: maps an SMS sender or notification package to a source id ("esewa", "khalti", "garima", "globalime"), else null. **The sender/package values are filled from the user's samples in Task 6.** Until then, use the known packages `com.f1soft.esewa` and `com.khalti`.
  - `object Parsers { fun parse(source: String, text: String): Parsed? }`: returns null for every source until Task 6
  - `suspend fun Ingest.handle(ctx, source: String, text: String, timeMs: Long)`: parse → null means store `unreadable=true`; credits are stored (they're needed for transfer pairing) but excluded from totals; duplicates are skipped; an own-transfer marks both rows TRANSFER; otherwise categorize with the learned rules
- [ ] **Step 1: Failing test:** `Sources.match("com.f1soft.esewa")` == "esewa"; `Sources.match("com.whatsapp")` == null.
- [ ] **Step 2:** Run it. Expected: FAIL.
- [ ] **Step 3:** Implement the three files.
- [ ] **Step 4:** `./gradlew testDebugUnitTest assembleDebug`. Expected: PASS + BUILD SUCCESSFUL.
- [ ] **Step 5:** Commit "storage and ingest".

### Task 4: Inputs: SMS receiver and notification listener

**Files:**
- Create: `app/src/main/java/np/spend/SmsReceiver.kt`, `app/src/main/java/np/spend/NotifListener.kt`
- Modify: `AndroidManifest.xml` (RECEIVE_SMS permission, receiver for `SMS_RECEIVED`, service with `BIND_NOTIFICATION_LISTENER_SERVICE`)

**Interfaces:** Consumes `Sources.match` and `Ingest.handle`.
- [ ] **Step 1:** `SmsReceiver` joins the multipart message body and calls `Ingest.handle` via `goAsync()` when the sender matches a source.
- [ ] **Step 2:** `NotifListener.onNotificationPosted`: package matches → `handle(source, title + " " + bigText, postTime)`.
- [ ] **Step 3:** `./gradlew assembleDebug`. Expected: BUILD SUCCESSFUL. Manual check on the phone happens in Task 6.
- [ ] **Step 4:** Commit "inputs".

### Task 5a: Payment popup

**Files:**
- Create: `app/src/main/java/np/spend/PaymentPrompt.kt` (posts the notification), `app/src/main/java/np/spend/NoteActivity.kt` (dialog-themed activity)
- Modify: `AndroidManifest.xml` (NoteActivity with `Theme.Material.Light.Dialog`, `excludeFromRecents`), `Ingest.kt` (calls `PaymentPrompt.show(ctx, txn)` for a new debit that isn't a transfer)

**Interfaces:** Consumes `Txn`, `TxnDao.update`, `RuleDao.upsert`, `normalizePayee`.
- [ ] **Step 1:** `PaymentPrompt.show(ctx, txn)`: a high-importance channel "Payment check-ins" (heads-up), text "Rs X to PAYEE — what was this?", with a PendingIntent to `NoteActivity` carrying the txn id. Notification id = txn id.
- [ ] **Step 2:** `NoteActivity`: amount + payee header, note TextField (autofocus), category chips (RENT, NECESSITY, ME, OTHER) with the current guess selected, and a Save button. Save → `update(txn.copy(note, category, reviewed = true))`, `upsert(Rule(...))`, cancel the notification, finish. Back/Cancel leaves `reviewed = false`.
- [ ] **Step 3:** `./gradlew assembleDebug`. Expected: BUILD SUCCESSFUL. Commit "payment popup".
- Background apps can't open screens on their own (an Android restriction), so the popup is a heads-up notification and one tap opens the dialog.

### Task 5: UI and weekly nudge

**Files:**
- Modify: `MainActivity.kt`
- Create: `app/src/main/java/np/spend/WeeklyWorker.kt`

**Interfaces:** Consumes `TxnDao.since`, `monthTotals`, `overTarget`, `RuleDao.upsert`, `TxnDao.setCategory`.
- [ ] **Step 1:** Home: one bar per bucket (Rent+Necessity, Me, Other) showing Rs spent and % of target, red when the bucket is in `overTarget`. Below it, this month's list. Tapping a row opens a category picker, which calls `setCategory` and `upsert(Rule(normalizePayee(payee), cat))`. An "Unreadable (n)" row opens the raw texts. A "Needs a note (n)" row lists unreviewed debits, and tapping one opens `NoteActivity`.
- [ ] **Step 1b:** History screen: a month picker, the bucket totals for that month, and every payment with its note. A search box filters by note or payee (`TxnDao.search(q): Flow<List<Txn>>` using `LIKE`).
- [ ] **Step 2:** First-run banner with buttons that request RECEIVE_SMS and open notification-access settings.
- [ ] **Step 3:** `WeeklyWorker` (a periodic 7-day WorkManager job, enqueued with KEEP) posts "This week: Rs X spent; top bucket Y (±Z% vs last week)". Requires POST_NOTIFICATIONS on API 33+.
- [ ] **Step 4:** `./gradlew assembleDebug`, install with `adb install -r`, and check that the screen opens with no crash. Commit "ui".

### Task 6: Real parsers (needs the user's samples)

**Files:**
- Modify: `Parsers` in `Ingest.kt` or split into `Parsers.kt`, plus `Sources.kt`
- Test: `app/src/test/java/np/spend/ParsersTest.kt`, one test per sample, using the redacted sample text verbatim

- [ ] **Step 1:** For each sample, add a test asserting the full `Parsed(...)` value.
- [ ] **Step 2:** Run it. Expected: FAIL.
- [ ] **Step 3:** Write one regex parser per source. Mark loads and own-account transfers as `isTransfer = true`.
- [ ] **Step 4:** Run tests. Expected: PASS. Install on the phone, make one real small payment, and confirm it appears.
- [ ] **Step 5:** Commit "parsers".
