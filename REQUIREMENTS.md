# Aeon requirements

## What it does
- Shows sleep, readiness, strain, body age (estimate) and a health check ("signs of strain, not a diagnosis") from data Zepp writes to Health Connect.
- Home screen widgets: body age, health check, rings, illness detail. They read the local database only.
- No sample numbers on a real launch. If Health Connect has nothing, the screen shows an honest empty state with the cause and the fix. Sample data exists for the demo and screenshot path only, where it is invoked explicitly (decided 10 Dec 2026, overrides the earlier labelled-sample behaviour).
- Local error log with view, share and clear.

## Non-goals
No backend, accounts, subscriptions or analytics. No other devices. No iOS. No Bluetooth to the strap. No network upload of anything, including crash reports.

## Targets
- Cold start to first screen under 2 s (screens read the local database; skeleton shows until it loads).
- Fresh data under 30 s after opening the app (sync on open, plus manual refresh). No background sync.

## Health Connect data types
| Type | Why |
|---|---|
| Resting heart rate | Baseline for health check, readiness, body age |
| Heart rate (samples) | Strain from minutes at high effort |
| HRV (RMSSD) | Readiness; supports the health check |
| Sleep sessions | Sleep, sleep debt, consistency, body age |
| Steps | Daily steps shown on Today |
| Oxygen saturation | Shown only, not scored |
| Respiratory rate | Health check and readiness, only if Zepp provides it |
Skin temperature is not read. Zepp is not known to write it.

Metrics Zepp computes and never publishes (BioCharge, stress, PAI, sleep score, training load) cannot
arrive this way at all. `docs/DEFERRED.md` has each one, why it is unavailable, and what it would
take.

## Data states
Every read ends as Found, Empty, Unavailable, No permission or Failed. A failed or empty read never replaces stored data and never shows as zeros. Missing metrics show "not provided".
