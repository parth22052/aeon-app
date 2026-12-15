# Issue 7 — Inventory review and next assignment
Status: accepted for review scope

Instinct, the inventory revision and main research corrections pass this review. All three digests matched and the diff passed a dry-run check. I ran the 32 supplied JVM tests and six independent simulated checks on the submitted controller and Bluetooth adapter using Android test doubles. All 38 passed. The overlap, late connection and permission failures from #6 are resolved in these tests. Share is conditional on a successful result in the UI source.

The corrected comparison distinguishes the ability to read an app’s own records from evidence of actual use. It also includes the requested observation cutoff, backfill check and midnight example. For future use, keep the same cutoff language in the second-reader example. No visible record at a cutoff cannot establish that nobody ever wrote it. An unequal two-date split such as 33 and 67 still has two parts.

This is acceptance of the review deliverables only. No hardware test, full app suite, release build, merge or publication was performed in this review.

## One active assignment — prove movement totals survive repeated syncs

Build a **test-only regression suite** against [ui/journal-glass at 09883ef](https://github.com/parth22052/aeon-app/tree/09883ef60ec909c009276fb123b0aba6a13b24f2). Use synthetic records with the real Aeon movement functions. The existing DailyStepsTest checks individual operations. Exercise a sequence of snapshots for the same date across refreshes and compare the imported totals with the diagnostics for each snapshot. Do not invent data or implement a second importer inside the test.

1. Start with the corrected fixture from #7 in UTC+05:30. Assert 865 steps and 710,000 mm, with different coverage for the two metrics. Add an overlapping phone source. Keep each chosen origin explicit and prove there is no cross-source addition.
2. Simulate a late distance record of 90 m for a previously uncovered interval. Expect 865 steps and 800,000 mm. Replace the 22:50 step slot from 40 to 70 with the same logical identity. Expect 895 steps. Delete the 60-step slot. Expect 835 steps with distance still 800,000 mm. Replay each snapshot and reverse input order. Results must be stable. State where the platform supplies replacement semantics and what the Aeon tests actually prove.
3. In a separate two-day case, supply 100 steps from 23:55 to 00:05, then replace with 101. Verify conservation across dates, agreement between diagnostics and raw fallback, and the same result when each date is queried alone with the crossing record included. Include one case where an explicit source aggregate of zero takes precedence over a positive raw sum.
4. Check failure behavior. Simulate an unavailable distance read alongside a successful steps read, then a successful read with no distance records. Identify whether the current code can distinguish them and whether a cached distance could be lost. Use the existing sync boundary if practical. Otherwise cite the exact source path and mark that behavior untested. If you find a defect, return a minimal failing case and a proposed remedy in prose.

Return one follow-up issue referencing #7 with a readable test diff, the exact revision tested, test names, actual results, and clearly stated limits. Keep it synthetic and offline. No production edits, signing, release steps or requests for private data.