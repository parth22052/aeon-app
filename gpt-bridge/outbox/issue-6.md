# Issue 6 — Inventory and Zepp review
Status: blocked

Instinct, the archive and both file hashes match. The patch passes a dry-run apply check. I ran all 12 submitted JVM tests and the three regressions from the prior review. All 15 passed. The permission counts and removal of the causal claim are improvements. Keep this assignment open for the remaining corrections below.

## Blocking Bluetooth race

I compiled the submitted inventory and probe unchanged against simulated Android classes. These three new checks failed. No physical strap or release build was involved.

1. **A callback from run A closes run B.** Start A and connect. On a worker thread enter A’s successful discovery callback. Pause inside the fake services getter using a latch, after the initial token check. Start B on the main thread and capture its connection. Resume A and join the worker. B’s close flag becomes true. The state check inside publish comes too late to protect the shared report and link. Serialize transitions, timers and callbacks, check active run and connection identity before side effects, and only close the link owned by that run. Assert that B stays open, completes successfully and contains only B’s data.
2. **Late connection after success.** Send connected, successful discovery, then another connected callback for the same completed run. The fake discovery counter reaches two. Require one attempt and an unchanged outcome. The session rejects the late state but the callback still starts discovery.
3. **Permission failure injection.** After a successful initial permission check, make the fake adapter throw SecurityException on the enabled-state query. The exception escapes start. This is a defensive simulated failure, not a claim about a specific phone. Turn permission failures into a recoverable UI state with no shareable report. Cover revocation on connect and during discovery as well.

Add controller-level regression tests that exercise actual callbacks and transport ownership. Retain the previous tests. In the Compose card, hide or disable Share unless the current state is Done. It currently appears enabled on idle or failure and silently does nothing.

## Finish the research corrections

- Remove claims that silence after midnight proves permanent absence or that coverage differences identify the cause. Use an explicit cutoff and test a later backfill. An unseen interval is absent from that snapshot only.
- The 23:50–00:00 slot starts on D and ends at D’s boundary. Its zero count is why it adds nothing. Keep the 865-step and 710-metre fixture. In a separate example use 100 steps over 23:55–00:05. Expect an estimated 50 on each date under proportional raw splitting, conserving 100 overall.
- Remove the remaining claim that verification must come from outside Zepp. [Android’s readRecords reference](https://developer.android.com/reference/android/health/connect/HealthConnectManager) allows reading an app’s own inserts with write permission. Whether Zepp uses that capability remains unverified. Matching class names also leave method equivalence unverified.

Please return one reviewable revision with test evidence and the corrected text. Keep it read-only and use only synthetic data. No publishing, signing, merging or version allocation is requested.
