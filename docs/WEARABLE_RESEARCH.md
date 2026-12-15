# Aeon wearable research

15 December 2026 · Android · Amazfit Helio Strap → Zepp → Health Connect → Aeon

## Why two apps can disagree about a completed day

Zepp has a daily summary and separate routines for exporting intervals. Aeon can query only the records that reach Health Connect. In a completed-day comparison, Zepp’s own screen showed more steps and substantially more distance than its exported data. For each metric the source-filtered raw sum, Health Connect aggregate and Aeon import agreed at display precision. The distance records covered fewer hours than the step records. The last updates arrived after midnight.

This narrows down that particular discrepancy to the boundary between Zepp’s display and the records available to Aeon. It does **not** identify the missing intervals. An empty hour could also mean no movement. A later sync, different day boundaries, a partial history export or a vendor correction can produce similar symptoms. Avoid a universal multiplier. It would make complete days wrong and could change the apparent trend.

### What the supplied Android build does

Examined Zepp **10.11.2-play**, version code **152033**, package `com.huami.watch.hmwatchmanager`. Static inspection used the [REA Android bridge](https://github.com/morluto/rea/tree/8484551fbb1d00cafe77460425f727d003ccb4d3/bridge/android) and a DEX reference index to trace record constructors back to their producers. This was a read-only review of one build. No account, network interception, live strap session or execution of Zepp was involved. Symbol names can change between versions. Several classes contain branches for multiple plugins, so these findings refer to the named branch only.

| Path | Evidence from this build | Consequence for Aeon |
| --- | --- | --- |
| Daily steps · StepHCPlugin, `u280.x` → `hpi0.u` | The exporter walks ten-minute slots from the day’s start. It skips empty or negative counts, slots ending at or before an export watermark and slots whose end is still in the future. The record identifier uses the start time. | An open slot can account for a live lag. Closure makes it eligible for a later export. It does not guarantee a write at that minute or explain a persistent discrepancy on a finished day. |
| Distance · DistanceHCPlugin, `vza.x` → `vi6.v` | The examined path reads activity history, checks positive distance and a valid time span, and uses the entry’s start and duration. It also checks an export watermark. | Distance coverage can differ from step coverage. Do not assume each step interval carries metres, or that every history entry represents a formal workout. |
| Daily summary · `rg20.k` | A daily StepsInfo object exposes separate count, distance and calorie fields. | The display can have data unavailable in the export. These getters alone do not establish the formula used by a particular screen. |
| Heart rate · HeartRateHCPlugin, `jwm.x` | The daily path uses minute offsets and a validity check before creating records. | Preserve gaps. A minute sample does not give beat intervals for deriving HRV. A live BLE reading is a separate observation. |
| Energy · CalorieHCPlugin, `fs.x` | This branch reads positive consumed calories from history entries with a start and duration. | Compare like scopes. A daily active energy total, walking calories and total energy can differ. |
| Sleep · `cut.q` | The sleep writer constructs a session with start, end, offsets and stage data. | Calculate time asleep separately from the session span. Preserve unknown intervals when stages are incomplete. |

Manifest write permissions and additional sport-specific export branches establish capability only. No universal stride, proprietary score weights or guaranteed per-device export frequency could be established. The APK, extracted files, personal data and private screenshots are excluded from this note.

### How to verify an import

1. Choose a completed local date and record the time zone and units. Sync the strap in Zepp. Reopen Aeon and wait for a fresh import. Check the last interval end **and** the last Health Connect modification time.
2. Compare Zepp’s screen, its package-filtered raw intervals, the same package’s [Health Connect aggregate](https://developer.android.com/health-and-fitness/health-connect/aggregate-data), and the stored Aeon import independently for steps and distance. A total across all apps can involve activity-source priorities. Keep the original units until formatting.
3. Use the next local midnight as the exclusive end. Include intervals that start before the date and end inside it. A proportional split of a crossing interval is an estimate. Check daylight saving, travel, repeated writes, overlapping intervals and all response pages before blaming the exporter.
4. If the stored value differs from a fresh aggregate, investigate stale reads, missing permissions or the source choice. If only the raw sum differs, examine overlap and boundary handling. If all three agree and Zepp differs, a fresh read cannot recover data absent from the records.
5. For a live day, watch for late writes with the [Changes API](https://developer.android.com/health-and-fitness/health-connect/sync-data). A change invalidates the snapshot. Refresh totals rather than adding a delta that can duplicate an update. Bound foreground checks and stop on pause.
6. When the discrepancy persists, offer a **local correction** for one date and one metric. Save a replacement total, label it in Movement and keep syncing the original. Restore should reveal the newest import. Never write the correction back into Health Connect or silently adjust strain, calories or other days.

Android stores [steps](https://android.googlesource.com/platform/packages/modules/HealthFitness/+/refs/heads/main/service/java/com/android/server/healthconnect/storage/datatypehelpers/StepsRecordHelper.java) and [distance](https://android.googlesource.com/platform/packages/modules/HealthFitness/+/refs/heads/main/service/java/com/android/server/healthconnect/storage/datatypehelpers/DistanceRecordHelper.java) independently. The source filter selects a writer, not an upstream device or a particular Zepp screen.

### Reports and open-source examples

[Helio sync reports](https://www.reddit.com/r/amazfit/comments/1up5wdu/continous_syncing_to_health_connect/) describe both quick updates and updates seen only after opening Zepp. [Vora users](https://www.reddit.com/r/vorahealth/comments/1w251qw/looks_like_my_data_isnt_syncing_right_with_health/) and [Amazfit users](https://www.reddit.com/r/amazfit/comments/1w0dwy0/step_count_difference/) also report discrepancies. Treat these as cases to reproduce, never as proof of a particular export defect.

[Ridge](https://github.com/TheCommishDeuce/ridge-helio-strap) illustrates how a direct Helio connection can expose a richer chronology. Its data-access assumptions differ from Aeon’s Health Connect route. [FORM](https://github.com/wynn-dev/whoop-dashboard) and a [Fitbit dashboard](https://github.com/En-Min/fitbit-dashboard) offer useful patterns for personal baselines and activity heatmaps. For Aeon, use one time axis across related metrics with distinct states for no record, recorded zero and partial coverage.

## Metrics, feedback and interaction design

Vendor descriptions identify inputs and behaviors. They generally leave model weights, calibration, firmware filtering and missing-data rules undisclosed.

| Product | How it interprets data | Feedback and interaction worth studying |
| --- | --- | --- |
| Zepp / Helio | [HybridCharge](https://uk.amazfit.com/products/helio-strap) brings together BioCharge, daily demands and training load. The [manual](https://support.amazfit.com/en/amazfit_helio_strap/files/user-manual.pdf.pdf#page=9) describes sleep plans and naps. | A selected date scopes the screen. A stage cursor gives interval, duration and available vitals. The [Helio guide](https://support.amazfit.com/en/amazfit_helio_strap/docs/Hebod0LDCofNMQxf6fhcDIZ6nle) describes configurable vibration alarms and sustained threshold alerts with conditions such as rest and sleep exclusions. Those checks run on the device. A delayed record cannot reliably trigger a live alert. |
| Fitbit | [Activity tracking](https://support.google.com/googlehealth/answer/14237111?hl=en) can use steps and estimated stride, or GPS during supported exercise. [Readiness](https://support.google.com/googlehealth/answer/14236710?hl=en) considers HRV, resting heart rate and recent sleep. | [Movement reminders](https://support.google.com/googlehealth/answer/14225534?hl=en) use a 250-step hourly goal within chosen hours. If an export can lag an entire reminder window, avoid telling the user they were inactive. |
| WHOOP | [Recovery](https://support.whoop.com/s/article/WHOOP-Recovery?language=en_US) compares signals such as HRV, resting heart rate, breathing and sleep with personal history. [Strain Coach](https://support.whoop.com/s/article/Strain-Coach) connects exertion targets to recovery. | [Sleep Planner](https://support.whoop.com/s/article/The-Haptic-Alarm-Dashboard?language=en_US) combines wake preferences with haptic feedback. Aeon can explain a bedtime choice while leaving device alarms to Zepp. |
| Bevel | [Recovery](https://help.bevel.health/en/articles/11258177), [strain](https://help.bevel.health/en/articles/11257857) and [sleep](https://help.bevel.health/en/articles/11258625) connect physiological trends, intensity, duration and sleep quality. | [Day navigation](https://help.bevel.health/en/articles/10436737) keeps a date in context. [Notifications](https://help.bevel.health/en/articles/10430849) include briefs, targets and scheduled check-ins. An overnight measurement needs a different label from a calendar-day average. |

### How Aeon currently calculates its own values

- [Readiness](../app/src/main/java/app/helio/domain/Readiness.kt) requires HRV and resting HR. The relative weights are log HRV 0.30, resting HR 0.22, sleep 0.16, sleep balance 0.12, skin temperature 0.06 and breathing 0.04. Available weights are normalized. With enough readings the HRV term blends tonight with a recent average. Prior watch or alert nights are excluded from baseline construction.
- [Strain](../app/src/main/java/app/helio/domain/Load.kt) uses heart-rate reserve, sustained effort and time coverage. It maps accumulated training impulse to a bounded scale with `21 × (1 − exp(−TRIMP / 180))`. A corrected step total supplies no missing heart-rate minutes.
- [Sleep debt](../app/src/main/java/app/helio/domain/Scores.kt) uses positive shortfalls against the sleep goal over seven nights, requiring at least four recorded nights. Separate time in bed, awake time and time asleep. Mark missing stages explicitly. [Body age](../app/src/main/java/app/helio/domain/BodyAge.kt) is a limited estimate based on sleep and resting HR.
- Display SpO₂, respiratory rate and HRV with source and observation window. Distinguish the last observed value from a mean. Match plotted precision to the number on screen. Leave unavailable readings blank and avoid treating a status color as a diagnosis.

## Suggested next experiments

These are product recommendations, separate from the movement import and correction work.

| Priority | Behavior | Guardrail and acceptance check |
| --- | --- | --- |
| 1 | Show one morning summary after the latest sleep arrives. Link to the selected night, with one possible action tied to the user’s goal. | Require a new session. A rewrite of the same session must not send a second notification. Show missing baseline progress in the app. |
| 2 | Extend the sleep timeline to compare time-aligned pulse and breathing where available. Keep a selected segment when expanding the chart. | A cursor in a gap should report missing samples. Never attach a whole-night median to a specific minute. Offer accessible previous and next controls. |
| 3 | Offer a user-scheduled wind-down reminder and a weekly progress review. Let the user choose the metric. | Opt in per category. Respect quiet hours, travel and dismissal. Hide sensitive values on the lock screen. A tap should open the relevant date and evidence. |
| 4 | Explain source freshness inline and offer a targeted retry. | Avoid prompts during an open step interval. Simulate revoked permissions, expired change tokens, late writes, a midnight crossing and two active source apps. Keep device safety alerts with their original provider. |

Success means users can identify the source and time of a value, understand why it changed and undo a manual choice. A larger score or a higher notification count is not a measure of data quality.
