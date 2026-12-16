<img src="docs/logo.svg" width="96" align="right" alt="Kharcha logo">

# Kharcha (खर्च)

**Know where your money goes.**

![Kharcha](docs/banner.png)

An Android app for Nepal that logs your spending automatically from the SMS and notifications your bank and wallets (eSewa, Khalti, Global IME, Garima…) already send you. Each time you pay, it asks what the payment was for, then sorts it into categories (Rent, Groceries, Food, Subscriptions… or your own), and checks your Needs / Wants / Other split against your goal. You can also add cash spending by hand.

- No bank logins. Your data stays on your phone unless you turn on cloud backup (your own Supabase project) or the AI backup reader. Both are off by default.
- Learns from your corrections.
- Light and dark mode.
- Free and open source (GPL-3.0).

## Screenshots

<p>
  <img src="docs/screenshots/home.png" width="32%" alt="Home">
  <img src="docs/screenshots/home-scrolled.png" width="32%" alt="Home: top categories and recent payments">
  <img src="docs/screenshots/home-dark.png" width="32%" alt="Home in dark mode">
</p>

<sub>Screenshots use made-up test payments on an emulator.</sub>

## Features

**Automatic tracking**
- Reads bank SMS (Global IME, Garima Bikas Bank) and app notifications (eSewa, Khalti, Global Smart Plus).
- Asks what each payment was for right when you pay, since bank statements don't show your remarks.
- Same payment seen twice (SMS and app notification) is counted once.
- Money moved between your own accounts is marked as a self transfer and isn't counted as spending.

**Home**
- This month at a glance: saved (money in minus spent), or what's left of your budget.
- Income, expenses, savings rate and daily average.
- Daily spending chart, top categories, a short insight, recent payments.
- Change vs. the same point last month, so the 5th isn't compared with a full month.

**Transactions**
- Search by payee, note or category.
- All / Income / Expense filter, category chips, month by month.
- Grouped by Today, Yesterday and date. Tap any payment to edit it, change its direction or delete it.

**Analytics**
- 1 month, 3 months, 6 months or 1 year.
- Spending trend line, category donut, Needs / Wants / Other vs. your goal, and 6-month spent vs. income bars.
- Tap any bar or point to see the exact amount.

**Budgets**
- One monthly budget with a progress ring and a per-day allowance for the rest of the month.
- Limits per category, with warnings at 80% and when you go over.

**More**
- Savings Goals: save towards a target with an optional deadline; shows how much a month you need.
- My Wealth: bank, wallet, cash, shares, gold, loans and cards you enter yourself, with net worth.
- Calendar: spending by day, no-spend days, and recurring bills expected this month.
- Assistant: ask questions about your money using your own AI key (optional, off until you set one).
- Recurring payments like rent, Netflix or electricity are found from your history and shown as upcoming.
- Tap any payment for full details, including the original SMS or notification.

**Your categories**
- Built in: Rent, Groceries, Bills, Transport, Health, Education, Food, Subscriptions, Shopping, Fun.
- Income: Salary, Business, Freelance, Gift, Refund, Interest.
- Add your own and choose whether each counts as a Need, Want or Other.

## Install

Download the latest `Kharcha-vX.Y.Z.apk` from [Releases](https://github.com/iamgroot400/kharcha/releases) and open it on your Android phone. Play Protect may warn you because the app reads SMS and isn't from the Play Store; tap **More details → Install anyway**. The release build has cloud backup turned off; build it yourself (below) to connect your own Supabase.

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
