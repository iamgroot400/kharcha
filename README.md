<img src="docs/logo.svg" width="96" align="right" alt="Kharcha logo">

# Kharcha (खर्च)

**Know where your money goes.**

![Kharcha](docs/banner.png)

An Android app for Nepal that logs your spending automatically from the SMS and notifications your bank and wallets (eSewa, Khalti, Global IME, Garima…) already send you. Each time you pay, it asks what the payment was for, then sorts it into categories (Rent, Groceries, Food, Subscriptions… or your own), and checks your Needs / Wants / Other split against your goal. You can also add cash spending by hand.

- No bank logins. Your data stays on your phone unless you turn on cloud backup (your own Supabase project) or the AI backup reader. Both are off by default.
- Learns from your corrections.
- Free and open source (GPL-3.0).

## Install

Download `Kharcha-v0.1.0.apk` from [Releases](https://github.com/iamgroot400/kharcha/releases) and open it on your Android phone. Play Protect may warn you because the app reads SMS and isn't from the Play Store; tap **More details → Install anyway**. The release build has cloud backup turned off; build it yourself (below) to connect your own Supabase.

## AI backup reader (optional)

When Kharcha can't read a message, it can ask an AI. Use **any provider you have a key for**, free or paid: Groq, Google Gemini, OpenRouter, OpenAI, Anthropic Claude, DeepSeek, Mistral, or any OpenAI-compatible API. Pick it in **Settings → AI backup reader**, paste your key, and save. Only unreadable messages are sent, and every answer is checked against the original message before it's saved.

## Build
Open this folder in Android Studio and run on your phone (USB debugging on).

## Cloud backup (optional)
Cloud backup copies your payments to **your own** Supabase project, so you can see them online. Builds without it work fully offline and hide the sign-in.

1. Create a free project at [supabase.com](https://supabase.com).
2. Open **SQL Editor**, paste [`supabase/schema.sql`](supabase/schema.sql) and run it.
3. From **Project Settings → API**, copy the project URL and the publishable key into `local.properties` (it's gitignored, never commit it):
   ```properties
   supabase.url=https\://YOUR-PROJECT.supabase.co
   supabase.key=sb_publishable_...
   ```
4. Rebuild the app, then sign up in **Settings → Cloud backup**.

The publishable key ends up inside your APK; that's expected. Row-level security in the schema is what keeps each person's data private.

## Add your bank
Each bank words its messages differently. To add one, put a redacted sample message (account numbers and balances replaced with XXX) and a test in `app/src/test/.../ParsersTest.kt`, then a parser. PRs welcome.
