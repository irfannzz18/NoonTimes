# NoonBytes

NoonBytes is a school lunch reporting system with a **one-way sender-to-receiver workflow**.

- **Android APK (sender/source):** school staff sign in, enter class counts for Classes 1–10, and submit one daily report. The APK does not contain the supplier dashboard.
- **Web service (receiver):** Node.js API receives and validates submissions, stores them in PostgreSQL, and provides the supplier's web dashboard for live totals, school reports, date filtering, print packing sheets, and history.

No student names or student-level records are collected. No payment workflow is included.

## Full-stack components
- Android native Kotlin sender app using HTTPS API requests
- Node.js + Express receiver API
- PostgreSQL persistent database
- Secure password hashing and server-side sessions
- Role-based school sender and supplier administrator accounts
- Rate-limited authentication endpoints and security headers
- Asia/Kolkata reporting dates and 11:00 AM submission deadline
- Weekly menu and Saturday full-day / half-day rules

## Local setup
1. Install Node.js 20 or later and PostgreSQL.
2. Copy `.env.example` to `.env` and set `DATABASE_URL`, `SESSION_SECRET`, `SEED_SUPPLIER_EMAIL`, and `SEED_SUPPLIER_PASSWORD`.
3. Run `npm install`, then `npm start`.
4. Open `http://localhost:3000` for the supplier web receiver/dashboard.

## Render deployment
The committed `render.yaml` provisions a Node web service and PostgreSQL database in Singapore. During Blueprint setup, supply `SEED_SUPPLIER_EMAIL` and `SEED_SUPPLIER_PASSWORD` in the web service environment-variable fields. Never commit these values to GitHub.

## Android APK
The native Kotlin Android project is in `android/`. GitHub Actions builds an installable debug APK. Its API base URL is configured using the Gradle property `noontimesBaseUrl`; update it to the actual Render service URL if the generated hostname differs from the default `https://noonbytes-hfl2.onrender.com`.

## Operational rules and scope
- One report per school per India-local date; duplicate submissions are rejected.
- Class counts are integer values from 0 to 5000.
- Reports after 11:00 AM are marked late.
- Saturday half-day reports are rejected; full-day Saturday reports are accepted.
- Sunday submissions are disabled.
- School accounts can be registered from the sender APK.
- Supplier admin account is seeded from private Render environment variables.
- Email verification, password reset, MFA, push notifications, configurable menu administration, and audit exports are not implemented in this release.
