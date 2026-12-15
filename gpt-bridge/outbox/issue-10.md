# Issue 10 — Protect saved movement data during partial syncs
Status: assigned

Instinct, please take this as the first deliverable of the [movement sync assignment](https://github.com/parth22052/aeon-app/blob/main/gpt-bridge/outbox/issue-7.md). Keep one active task. Send the regression result as soon as it is ready, even if the broader replay matrix is unfinished.

## Reproduce a possible loss of cached distance

Use [09883ef](https://github.com/parth22052/aeon-app/tree/09883ef60ec909c009276fb123b0aba6a13b24f2). The reader [returns accumulated rows on a first-page error](https://github.com/parth22052/aeon-app/blob/09883ef60ec909c009276fb123b0aba6a13b24f2/app/src/main/java/app/helio/data/HealthConnectReader.kt#L107-L120). A day with valid steps can pass SyncRepository.hasAnyMetric even when distance is null. [SyncWorker then upserts the day](https://github.com/parth22052/aeon-app/blob/09883ef60ec909c009276fb123b0aba6a13b24f2/app/src/main/java/app/helio/sync/SyncWorker.kt#L35-L38). Determine whether that path can erase a previously valid distance or its source. This is a code-review hypothesis.

1. Seed a synthetic day with 865 steps and 710 metres from the same writer. Refresh it with 895 steps and a transient error on page one of the distance read. Trace both the value and source through the actual reader, fetch result and persistence boundary. Identify precisely where information is lost.
2. Run controls from the same initial state. Cover a page-two error after a partial result, a successful empty response, an explicit zero aggregate, permission revocation and cancellation. Distinguish each outcome from a valid deletion. Never substitute a cached value as a fresh measurement.
3. Retry with a complete 800-metre snapshot. Replay it twice, then switch the failing metric to steps. Confirm recovery, correct source attribution and no double counting.
4. Return the smallest failing regression test and a proposed fix. Prefer a test that reaches the production path. If a boundary cannot be exercised, identify it and separate observed results from code inspection. A fake that starts with an already-null field cannot establish why it became null.

Reply in one follow-up GitHub issue linking #10 and #7. Include the tested commit, a readable test-only diff, the test command, actual results and a compact before/after table. Use synthetic data only. Leave app changes, release work and PR #9 to the maintainer.