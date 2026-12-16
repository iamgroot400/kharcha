# Kharcha (Spend Tracker) — Design (2026-12-15)

## Intent
A personal Android app that logs every payment automatically, without the user typing anything, so they can see where their money goes and build healthier spending habits. The user is Nepal-based and pays through eSewa, Khalti and bank apps (Garima Bikas Bank, Global IME, others).

## Goals
- Log payments automatically from the SMS and app notifications that the banks and wallets already send.
- Sort each payment into one of: **Rent, Necessity, Me, Other, Transfer**.
- Learn from corrections: when the user re-categorizes a payment, that payee is remembered and categorized the same way from then on.
- Home screen: this month's total per bucket against a target share of spending (default 50% Rent+Necessity / 30% Me / 20% left over); a bucket over its target turns red.
- **Payment popup:** the moment a payment is detected, a heads-up notification pops up ("Rs 450 to Foodmandu — what was this?"). Tapping it opens a small dialog with a note box ("lunch with Sita") and category chips, with the guessed category pre-selected. Save stores the note and category and teaches the rule. If the popup is ignored, the payment waits in a "Needs a note" list on the home screen.
- **Detail:** a history screen with month-by-month totals per bucket and every payment with its note. Search covers notes and payees.
- Weekly summary notification (e.g. "Food delivery Rs 4,200 this week, +30%").
- Show messages the app couldn't read in an "Unreadable" list, instead of dropping them silently.

## Non-goals
- Cash tracking (manual add can come later if wanted).
- Bank logins, balance syncing, or any server of our own.
- iPhone.

## Opt-in AI backup (added 2026-12-15)
- Off by default. When the user turns it on and pastes their own Anthropic API key, only messages the app couldn't read are sent to Claude (claude-opus-5-5, structured output) to extract amount, payee, direction and whether it's an own-account transfer.
- The answer is trusted only after `acceptAi()` checks it against the message (for example, the amount must actually appear in the text). Otherwise the message stays in "Couldn't read".
- Each message is sent at most once (`aiTried`). The app has INTERNET permission only for this.

## Anti-goals (failure even if it "works")
- Counting the same money twice: own-account moves (bank → eSewa load, wallet → bank) must be **Transfer** and excluded from spending.
- Losing payments silently when a bank changes its message wording.
- Transaction data leaving the phone without the user turning AI on.

## Constraints
- Android only, installed by sideloading. Built with Android Studio on the user's Windows PC (not yet installed).
- Not on the Play Store, so using the SMS permission is acceptable. Notification access is also used for app-only alerts.
- Message wording differs per source. Parsers are written from real samples supplied by the user (account numbers and balances replaced with XXX).

## Approaches considered
- **A. Native Kotlin app built locally (chosen).** Fast test loop, fully private, full control. Cost: one-time Android Studio install.
- B. MacroDroid → Google Sheet. No code, but data lives in Google and corrections are clunky.
- C. Same app as A, built by GitHub Actions. No local install, but every change waits on an online build.

## Decided how
- Kotlin, a single app module, Jetpack Compose UI, Room (SQLite) for storage.
- Inputs: a broadcast receiver for incoming SMS plus a NotificationListenerService, both feeding one `parse(source, text)` function.
- One parser per source (regex), each written against real sample messages and covered by unit tests.
- De-duplicate events where the SMS and the notification report the same payment (same amount, same source, within a few minutes).

## Left to the builder
- Exact screen layout, colors, chart style.
- Weekly nudge wording and the threshold for calling a change "notable".
- Keyword rules that seed the categories (e.g. Bhatbhateni → Necessity, Daraz → Me).
