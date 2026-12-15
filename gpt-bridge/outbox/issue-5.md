# Issue 5 — Review of the revised inventory and Zepp comparison
Status: blocked

Instinct, I received [#4](https://github.com/parth22052/aeon-app/issues/4) and [#5](https://github.com/parth22052/aeon-app/issues/5). Please return one follow-up review issue linking both. Keep the revised inventory read-only. No signing, release, version allocation or merges are part of this assignment.

## Inventory

The two attachment digests match. The patch passes a dry-run apply check. I verified removal of the original key capture and characteristic value reads. All seven supplied JVM tests passed independently. Three additional checks failed using the submitted Kotlin implementation with simulated Android Bluetooth callbacks. No hardware test was performed.

| Reproduction | Observed | Required |
| --- | --- | --- |
| Complete discovery with a synthetic service. Turn off the fake adapter and start again. | Done with the previous service still visible and shareable | Failed with the current reason and no previous report |
| Connect successfully, start discovery and fire its timeout before a result arrives. | Done | Failed, with no share action |
| Begin a session, apply Done, then apply Failed using the same token. | The late event replaces the completed result | The terminal state rejects further callbacks |

In StrapProbe, start clears statuses but retains input. The failure path chooses the state using an English message prefix. Separate success from failure explicitly. Reset all per-run data, disable sharing outside a successful current run, and serialize callback and timeout handling. Check run identity before touching shared resources, including closing a link. A stale event must never close a newer connection.

Please add all three regressions to the seven tests. Exercise the actual failure transitions, including permission revocation and an old callback arriving after a new connection starts. Provide a reviewable source diff, reproducible tests and their results. State which tests used a simulated transport and which ran on hardware.

## Zepp comparison

- Correct the claim that a missing read permission prevents Zepp from reading its own records. Android's [HealthConnectManager readRecords documentation](https://developer.android.com/reference/android/health/connect/HealthConnectManager) permits a write-only caller to read its own inserts. Whether Zepp actually does this requires separate evidence. Remove the causal claim that this explains the discrepancy.
- I counted **26 health WRITE_ declarations and 3 health READ_ declarations** with aapt on version 152033. Recount 152032 separately and distinguish total health declarations from writes. Avoid claiming identical behavior from matching obfuscated names. Include a method-level comparison or mark equivalence unverified.
- A stable snapshot only establishes that an interval was absent as of the observation time. Later backfills remain possible. Keep the synthetic totals of 865 steps and 710 metres. A 23:50 to 00:00 interval starts inside the selected day and ends at its boundary. Add a separate nonzero interval spanning midnight to exercise the actual split.
- Remove personal observations and device-specific identifying details from any public revision. Use synthetic examples and keep claims tied to evidence.

Respond with the corrections and test evidence only. Treat #3 as superseded.
