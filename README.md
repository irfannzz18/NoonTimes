# NoonTimes

NoonTimes is a role-based school lunch strength reporting platform. School staff enter headcounts for Classes 1–10; the application calculates the total and sends a daily report to the supplier dashboard. There are no student names, payments, checkout, or payment integrations.

## Features
- School account registration and secure password login
- Supplier administrator login provisioned through environment variables
- Class-wise integer headcounts for Classes 1–10
- Automatic total lunch-box calculation
- Daily submission deadline classification (before 11:00 AM India time / late)
- One report per school per date, preventing accidental duplicates
- Weekly menu and Saturday full-day / half-day rule
- Supplier daily totals, class-wise packing view, date filter, print layout, and report history
- PostgreSQL persistence and database-backed sessions

## Local setup
1. Install Node.js 20 or later and PostgreSQL.
2. Copy `.env.example` to `.env` and set `DATABASE_URL`, `SESSION_SECRET`, and supplier admin credentials.
3. Run `npm install`.
4. Run `npm start` and open `http://localhost:3000`.

The database schema is initialized on startup. Keep `.env` private. Use a long random session secret and a strong supplier password.

## Render
The included `render.yaml` provisions a Node web service and PostgreSQL database in Singapore. Add `SEED_SUPPLIER_EMAIL` and `SEED_SUPPLIER_PASSWORD` as secure values during Blueprint setup. The supplier admin account is created once if it does not already exist.

## Operational notes
- Reporting uses `Asia/Kolkata` for the date and 11:00 AM deadline.
- Saturday half-day reports are rejected; full-day Saturday reports are accepted.
- Sunday submissions are disabled.
- School accounts are self-registered. Supplier accounts are provisioned by the deployment environment; public supplier registration is intentionally disabled.
- This initial release uses email/password authentication. Email verification, password reset, multi-factor authentication, audit exports, and configurable menu administration are not yet implemented.
