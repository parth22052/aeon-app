## Reconciling the two Zepp builds: 10.11.1-play (152032) vs 10.11.2-play (152033)

Two independent static reviews exist and must not be mixed up:

| | Build | Evidence base |
|---|---|---|
| **Ours** | `10.11.1-play`, versionCode **152032**, APK SHA-256 `76f2a4714c97e98579126ecc956be424a52ae0476dc54263a55d3199af87881f` | manifest decoded from the APK with a binary-XML parser; DEX 1–10 decompiled; writer symbols read directly |
| **Codex** | `10.11.2-play`, versionCode **152033** | `docs/WEARABLE_RESEARCH.md` at `09883ef`, REA Android bridge + DEX reference index; permission count via `aapt` |

### The reconciliation result, first

**Attribution.** The slot/watermark rules and the `StepHCPlugin` / `DistanceHCPlugin` producer chains are Codex's findings on 152033. The permission counts, the symbol comparison and the read/write asymmetry are measured here on the 152032 APK. Where the two agree, the table says so.

**Every writer symbol Codex names for 152033 exists under the same obfuscated name in 152032**: `u280` (step plugin), `vza` (distance plugin), `vi6` (distance writer), `cut` (sleep writer), `jwm` (heart-rate plugin), `fs` (energy plugin), all in `defpackage` of DEX 3/4. The builds are one versionCode apart and the exporters are the same classes under the same names.

So the two reviews do not disagree about behaviour; they describe the same writer from two directions. **Same class names, however, do not establish the same method bodies.** Obfuscated names are per-build, and nothing here compares the two builds' bytecode, so method equivalence between 152032 and 152033 is unverified. Nothing in either review establishes a **per-device export cadence** either; both are static reads of one build each.

### Permission counts, settled

**Method (152032):** decode `AndroidManifest.xml` from the APK, read every `<uses-permission android:name>`, then count by prefix. No store listing, no third-party page.

| Count | 152032 (measured) |
|---|---|
| `<uses-permission>` declarations | **100** |
| `android.permission.health.WRITE_*` | **26** |
| `android.permission.health.READ_*` | **3** (`READ_HEALTH_DATA_IN_BACKGROUND`, `READ_WEIGHT`, `READ_NUTRITION`) |
| any `WRITE_*` (health plus platform) | 29 — the extra three are `WRITE_CALENDAR`, `WRITE_EXTERNAL_STORAGE`, `WRITE_SETTINGS` |

An earlier draft of this note said "29 health writes". That was wrong: it counted every `WRITE_*` permission including the three platform ones. **Codex's 26 health writes and 3 health reads on 152033 are correct, and 152032 matches them exactly.**

152033 was **not** independently counted here. It rests on Codex's `aapt` count, which now agrees with the measured 152032 set. If the two builds are to be claimed identical on permissions, the same manifest decode should be run against the 152033 APK and the two lists diffed; that has not been done.

### Per metric, per version: declared, written, confirmed

`Declared` = manifest (152032 measured; 152033 per Codex's `aapt` count). `Writer` = the code path, same symbols in both builds. `Confirmed` = observed end to end, stated generally.

| Metric | Declared | Writer logic | Confirmed |
|---|---|---|---|
| **Steps** | `android.permission.health.WRITE_STEPS` (measured on 152032; 152033 counted only in aggregate) | `StepHCPlugin` → `u280`: the export walks **ten-minute slots from the day's start**, skips empty or negative counts, slots ending at or before the export watermark, and slots whose end is still in the future; the record identifier is the **slot start time**. | In a completed-day comparison, screen totals exceeded exported records for steps while the source-filtered raw sum, the platform aggregate and the importing app agreed at display precision. |
| **Distance** | `android.permission.health.WRITE_DISTANCE`, plus `WRITE_EXERCISE` and `WRITE_EXERCISE_ROUTE` | `DistanceHCPlugin` → `vza` → `vi6`: reads **activity history**, requires positive distance and a valid time span, uses the entry's start and duration, and checks the same export watermark. Not slot-based like steps. | Same comparison: distance covered **fewer hours** than the step records and the screen total was substantially higher than the exported records. |
| **Sleep stages** | `android.permission.health.WRITE_SLEEP` | `cut.q`: constructs a session with start, end, timezone offsets and **stage data**. The writer guarantees a session, not complete stage coverage. | Sleep arrives as sessions. **Stage-level content is unverified**, and on screenless devices in particular should be treated as device-dependent rather than as an export defect. |
| **Heart rate** | `android.permission.health.WRITE_HEART_RATE`, plus `WRITE_HEART_RATE_VARIABILITY` and `WRITE_RESTING_HEART_RATE` | `HeartRateHCPlugin` → `jwm`: the daily path uses **minute offsets** plus a validity check before creating records; gaps are preserved by omission. | The app can read these Health Connect types when present. Coverage depends on the writer. A live BLE reading is a separate observation and does not validate the export. |

### The asymmetry: what is observed, and what is not

**Observed:** on 152032 the app declares **26 health writes and 3 health reads**, and none of the three reads covers steps, distance, sleep or heart rate. The exporter therefore has no declared path to *other* writers' records for the metrics it publishes.

**Not asserted:** that this stops the app from seeing records it inserted itself, or that it causes the observed gaps. An app's ability to read back its own writes is a platform behaviour, and it is not established here either way. The gaps have other candidate causes — slot and watermark rules, history-entry granularity for distance, day boundaries, late sync — and the comparison above cannot separate them.

What the asymmetry supports is narrower: **for these four metrics the app declares no read path for records it did not write.** [Android’s readRecords contract](https://developer.android.com/reference/android/health/connect/HealthConnectManager) lets an app read records it inserted itself while holding the corresponding write permission, so the capability to check its own writes exists at platform level. Whether Zepp exercises it is unverified, and nothing observed here shows it doing so. Do not conclude that verification must come from outside the app; only that this note has not established that it happens inside.

### Delayed export versus permanently absent interval

These look identical in a single snapshot. They are separable by watching the record set, not the total:

1. **Per-record last-modified time.** Record `metadata.lastModifiedTime` per record, not just the aggregate. A delayed export **adds or replaces records with a new modification time**; an interval that is absent from a snapshot leaves the set unchanged up to that read. Read at two times with a stated cutoff, this is the most informative single observation.
2. **Record identity over time.** The step writer keys records on **slot start time**. A slot that later appears with the same start and a newer modification time was delayed. A slot that never appears while later slots do is absent from the export up to that read, which is evidence about the export, not proof about what the device recorded.
3. **Slot closure versus day closure.** A slot whose end is in the future is skipped by design, so a gap in the final slot of a **live** day is explained by that rule. A gap in the final hours of a **completed local day** is not explained by it, which is a reason to look further, not a finding about the cause.
4. **Coverage shape, not totals.** Compare covered slots for steps and for distance. Distance is history-entry based and naturally coarser; steps are ten-minute. Coverage differences are consistent with several causes - boundary handling, overlapping intervals, different writers, different upstream granularity - and **do not identify which one applies**. They narrow where to look, nothing more.
5. **A change log during the window.** Subscribe to platform changes for the day and log every insert and update with its timestamp. Late inserts show the export was still moving while you watched; they say nothing about what happens after you stop.
6. **A stated cutoff, then a backfill test.** Fix a verification cutoff (for example 24 hours after the local day ends), read once at the cutoff, then read again after a deliberate backfill - a forced vendor sync, or a re-read at 48 hours and at 7 days - and diff the record sets. An interval missing at the cutoff **is absent from that snapshot only**. If it appears on the later read, it was delayed; if it is still missing after the backfill window, it was never written for that snapshot range. Even then, absence is scoped to the range and cutoff observed, not to the interval in general.
7. **A second writer's view.** Read the same day through another app or a platform export. If the interval exists at platform level but not in the vendor export, compare source filters and timestamps before attributing the difference; if neither reader finds it, report the absence only for the sources and cutoff examined.

Rule of thumb: **a delayed export is visible as the record set changing; an absent interval is the record set not having changed by the cutoff.** Totals cannot tell them apart, a single read cannot, and a cutoff on its own cannot prove permanence.

### Synthetic completed-day test (step and distance coverage deliberately differ)

Purpose: prove the import handles a day where the two metrics cover different spans, without inventing distance. Run against a test source or a seeded fixture, never against real data.

Fixture for a completed local day `D` (any fixed UTC+05:30 zone), all times local:

| Slot (local) | Steps record | Distance record |
|---|---|---|
| 00:00–00:10 | 0 (skipped by the writer rule) | — |
| 06:00–06:10 | 120 | — |
| 06:10–06:20 | 340 | 06:00–06:20, 410 m |
| 06:20–06:30 | 95 | — |
| 12:30–12:40 | 60 | — |
| 18:00–18:10 | 210 | 17:55–18:15, 300 m |
| 22:50–23:00 | 40 | — |
| 23:50–00:00 | 0 (ends exactly at D's boundary) | — |

Coverage: **steps 06:00–06:30, 12:30–12:40, 18:00–18:10, 22:50–23:00 (four spans); distance 06:00–06:20 and 17:55–18:15 (two spans).** Neither is a superset of the other, and the 17:55–18:15 distance entry crosses a step-slot boundary.

Assertions:

1. Steps for `D` equal the records that **start** within `D`: 120 + 340 + 95 + 60 + 210 + 40 = **865**. The 23:50 slot starts within `D` and ends at its exclusive boundary, and carries zero steps, so it contributes nothing to the total.
2. Distance for `D` is **710 m** from the two distance records, and **is not** derived from step count, step length, height or sex.
3. Coverage is reported **per metric**: four step spans, two distance spans, and the UI must not imply the uncovered hours had no movement.
4. The 17:55–18:15 entry is not split, because it lies wholly inside `D`. Splitting applies only to an interval that crosses `D`'s boundary; see the worked example below.
5. A re-import after a late write of the 22:50 slot with a newer modification time must **replace** that slot, not add to it.
6. Deleting the 12:30 step record and re-importing reduces the step total by exactly 60, leaving distance unchanged.

### Worked example: an interval that really crosses midnight

The fixture above does not cross midnight - its last slot ends exactly at the boundary. The crossing case needs its own example.

One step record of **100 steps, 23:55 to 00:05**, where `D` is the day it starts on and `D+1` the next day. Under proportional raw splitting the record contributes **about 50 to each date**, and the two contributions must sum to **100 in total: the quantity is conserved**. Concretely, 23:55–00:00 is five of the record's ten minutes, so 50 steps to `D` and 50 to `D+1`.

Assertions for this case:

1. The split is **labelled an estimate** in the UI and in any export, because the platform record carries one count over one span and the true within-minute distribution is unknown.
2. The **original record is preserved**; the split is a view, never a rewrite. Nothing is written back to the platform.
3. Totals across `D` and `D+1` conserve: 50 + 50 = 100. A rounding remainder (for example 33/67 on an unequal two-date split) goes entirely to one side, and the pair still sums to the original.
4. Recomputing the same day twice yields the same split; the rule is deterministic, not dependent on read order or on which day is opened first.
5. If the record is later replaced by the writer with a corrected count, both days pick up the new split and the old contributions are removed, not added to.


### Why distance must not come from a stride estimate

The distance writer carries its own distance value and duration per history entry; there is no stride constant in that path. The completed-day comparison also shows the two metrics covering different hours. A single stride estimate would (a) fabricate distance for hours with steps but no distance record, (b) disagree with the platform's own distance records where they exist, and (c) err in one direction only — additive — so a bad day would look like progress. When distance is missing for a span, the correct output is "no distance recorded", not a computed number.

### Open items

1. **152033 permissions were not re-measured here.** 152032 measures 100 / 26 health writes / 3 health reads; 152033 rests on Codex's `aapt` count of 26 and 3, which agrees. A manifest decode of the 152033 APK and a diff of the two permission lists would make that a measurement rather than an agreement.
2. **No per-device cadence** is established for either build; export timing is runtime behaviour and needs the change log described above.
3. **Sleep stage coverage** is unverified at stage level and should be treated as device-dependent.
4. **Whether the 152032→152033 delta touches the exporters at all.** Same symbols, same classes; a DEX diff of the two APKs would confirm it in minutes.
