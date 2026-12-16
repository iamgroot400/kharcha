<img src="docs/logo.svg" width="96" align="right" alt="Kharcha logo">

# Kharcha (खर्च)

**Know where your money goes.**

![Kharcha](docs/banner.png)

An Android app for Nepal that logs your spending automatically from the SMS and notifications your bank and wallets (eSewa, Khalti, Global IME, Garima…) already send you. Each time you pay, it asks what the payment was for, then sorts it into categories (Rent, Groceries, Food, Subscriptions… or your own), and checks your Needs / Wants / Other split against your goal. You can also add cash spending by hand.

- No bank logins. Your data stays on your phone unless you turn on cloud backup (your own Supabase project) or the AI backup reader (your own Anthropic key). Both are off by default.
- Learns from your corrections.
- Free and open source (GPL-3.0).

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
