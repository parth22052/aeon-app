# Zepp under REA: what the app actually is, end to end

Static analysis of the Zepp Android app (`com.huami.watch.hmwatchmanager`), run for the Aeon workstream.
Compiled 15 Dec 2026, 00:15 IST.

**Labels used throughout:** `observed` = I read it in the APK myself with REA/jadx; `documented` = public source (cited); `inferred` = my reasoning from observed facts; `unknown` = not established.

---

## 0. What was analysed, and what was not

| Item | Value |
|---|---|
| Package / version | `com.huami.watch.hmwatchmanager`, 10.11.1-play, versionCode 152032 |
| APK size / SHA-256 | 184,153,952 bytes / `76f2a4714c97e98579126ecc956be424a52ae0476dc54263a55d3199af87881f` |
| Signing | APK Signature Scheme v2 + v3, single self-signed cert `CN=wangpingjun, O=hhcn-app, OU=hhcn, L=hefei, ST=anhui, C=zh` (Huami's app cert), digest verified against the archive (`observed`) |
| Build facts | minSdk 32, targetSdk 36, 13,708 zip entries, 72,601 classes across 10 DEX files (79 MB of bytecode), 138 native `.so` files in the `armeabi-v7a` split |
| Tooling | REA 7.1.0 (`inspect-apk-signature`, `inspect-android-package` attempted), jadx 1.5.3 for decompilation, androguard 4.1.4 for the manifest, plus my own DEX string/class-table parser |

Scope limited to static analysis. No cloud access or device pairing.

**Coverage limit:** this box has 1 CPU and 2 GB RAM. JADX needs roughly 1.5–2 GB to load the whole 184 MB APK, so REA's `inspect-android-package` (which loads the APK through JADX) ran out of heap at 507 MB and again at 850 MB. I worked around it: signature via REA, manifest via a direct binary-XML decode, bytecode decompiled one DEX at a time. Full DEX coverage reached: `classes2`, `classes6` (complete), `classes5` (~87%), `classes9` (~60%). The rest were read at the class-name and string-table level, which is complete for every DEX. So class inventory, tables, endpoints and constants are complete; a few method bodies in DEX 1, 3, 4, 7, 8, 10 are unread.

---

## 1. The ten findings that matter

1. **Health Connect.** The manifest declares 26 health write permissions. This identifies potential exports, not which records are present for an individual device.
2. **Skin temperature.** The app contains a skin temperature data model. The reviewed manifest lacks the corresponding Health Connect write permission. This does not establish the reason or predict future support.
3. **The scoring maths is not Java. It is native code.** `ChargeAlgorithm` (the Charge/BioCharge score) is a `System.loadLibrary("charge_jni")` wrapper. The same pattern repeats: `pai_jni`, `readiness`, `sleep_post_process_jni`, `emotion_algo`, `sport-run`, `libHealthCare.so`, `libxeno_native.so`, plus `libonnxruntime.so` for on-device ML (`observed`). A Java-level reading gets you the inputs and the plumbing, never the formula. That is a hard wall for anyone hoping to lift the scoring logic by decompiling.
4. **The Charge algorithm's full input vector is readable from its JNI signature** — 44 parameters, including stress, heart rate, activity, sleep flags and stages, RHR, age, gender, wake-time mental and physical charge, yesterday's and today's health scores, chronic weights, sleep parameters, naps, event info, fitness and stress-fitness scores, snapshots, no-wear periods, history and severity scores, morning-alarm result, life-load input and sports batches (`observed`). This is a better spec of "what Zepp's score eats" than any marketing page.
5. **Notifications are mirrored through a full `NotificationListenerService`**, `com.xiaomi.hm.health.ui.smartplay.NotificationAccessService`, exported with `BIND_NOTIFICATION_LISTENER_SERVICE`. The smartplay package is the phone-side alert factory: app notifications, incoming calls, phone and watch alarms, goal-reached, disconnect reminder, idle/"sit" reminder, custom vibration, heart-rate broadcast (`observed`).
6. **Diagnostics are a first-class module, not a debug leftover.** `com.huami.apm.prod` ships with its own crash/OOM and performance event types (`APM_CRASH_OOM`, `APM_PERFORMANCE`), a `traceId` on log lines, and a Firebase background init provider. Alongside it: `com.huami.mifit.analytics`, `com.huami.bigdata.statistics`, and a feedback module with its own `FeedbackWorkService` and file provider (`observed`).
7. **The local database is 54 Room tables**, mapped by their generated table-name strings. The health ones are the interesting ones: `readiness` score records (physical, mental, AFib, AHI, skin temp), `aura_insight`, `exertion_daily_algo_result`, `phn_daily_ana_result`, `sleep_result_data`, `sleep_insight`, `sport_load_data`, `vo2_max_data`, `afib`, `ecg_data`, `rest_heart_rate`, `recovery_hr`, `notification` (`observed`).
8. **There is a whole AI-insight layer.** `com.huami.module.aurainsight` (insights, science-knowledge articles, manual insights), `com.huami.ai.piedpiper` (105 classes), `com.huami.phn` (184 classes: coach, plans, daily analysis) and `com.huami.ai.foodlog` with photo-based food logging through a React Native bridge. `libxeno_native.so` and ONNX Runtime sit underneath (`observed`).
9. **The phone is a device hub for far more than the strap.** The manifest carries Ingenic IWDS (`com.ingenic.iwds.*` — the watch OS transport), a companion-device service for BLE association, AGPS sync, OTA service, eSIM/telecom services (`com.euicc`, China Mobile, China Telecom), payment stacks (UnionPay, Alipay, WeChat, Amazon, LINE), eID, and a Mapbox offline-map engine (`observed`).
10. Public interoperability projects describe a direct connection to the Helio Strap. The Aeon inventory records service metadata only.

---

## 2. Anatomy

**Module map (classes per top-level module, observed):** `com.xiaomi.hm.health` 1,788 (the legacy Mi Fit core, still the app class: `com.xiaomi.hm.health.BraceletApp`), `com.huami.health.matrix` 556 (the health data model), `com.huami.watch.companion` 267 (device companion), `com.huami.sport` 648, `com.huami.health` 630, `com.huami.phn` 184, `com.huami.sleep` 213, `com.huami.device` 225, `com.huami.sky` 254, `com.huami.ai` 270, `com.huami.applet` 153 (the Zepp OS mini-app engine), `com.xiaomi.ai` 2,530 (bundled voice/AI stack), plus React Native (`com.facebook.react` 326), Mapbox (1,500), protobuf, Firebase, and payment SDKs.

**Manifest scale:** 699 activities, 52 services, 33 receivers, 19 providers, 100 permissions. `largeHeap=true`, `allowBackup=false`, `extractNativeLibs=true`, `directBootAware=true`.

**Native layer:** 138 `.so` files. Beyond the algorithm libraries above: `libonnxruntime` 13 MB, `libopencv_java4` 11 MB, `libmapbox-maps` 7 MB, `libxeno_native` 6.7 MB, `libHealthCare` 2.5 MB, `libcardioRecognizer`, `libvad2` (voice activity), `libhermes` (React Native), `libsqliteJni`, `libagim-split` (the SenseID liveness splitter).

**Inference:** the shape is a phone app that is really four products in one coat — a device companion, a health-data platform, an AI insight layer, and a commerce/payment shell. Almost all of the *intelligence* that Zepp markets is either native code or server-side.

---

## 3. The Health Connect bridge (the Aeon-critical part)

`observed` from the manifest:

- **Write permissions** include heart rate, HRV, resting HR, sleep, steps, distance, oxygen saturation, respiratory rate and exercise. The full count is reconciled in [the version comparison](07-version-reconciliation.md).
- **Read permissions** include nutrition, weight and background access. A declaration alone does not establish a grant.
- The movement export paths differ. Steps use eligible closed slots and distance uses activity history in the reviewed 152033 build. See [Aeon’s movement investigation](https://github.com/parth22052/aeon-app/blob/09883ef60ec909c009276fb123b0aba6a13b24f2/docs/WEARABLE_RESEARCH.md).

---

## 4. Notification pipeline

`observed`:

- **Ingest:** `NotificationAccessService` (a `NotificationListenerService`) receives every posted notification on the phone. Settings strings show the control surface: `notificationSwitch`, `notificationAssistantSwitch`, `phoneNotificationSwitch`, `wakeOnNewNotificationSwitch`, `screenOnByNewNotificationSwitch`, `notificationsIndicatorEnableState`, `postWorkoutHeartRateNotificationSwitch`, `DeviceAppNotificationSettings`, `DeviceAppNotificationSwitch(appId=…)`, and a `NotificationBlacklistChangedEvent` with a per-app blacklist (`com.huami.watch.companion.notification.AppSettingActivity`, `NotificationTestActivity`).
- **Transform:** the `smartplay` package turns events into watch alerts — `AppNotificationAlertActivity`, `IncomingCallAlertActivity`, `PhoneAlarmActivity`, `MiBandAlarmActivity`, `HuamiOSAlarmActivity`, `ReachGoalRemindActivity`, `ProgressRemindActivity`, `DisconnectRemindActivity`, `SportHRBroadcastActivity`, `AvoidDisturbActivity`, `customvibrate`, `eventremind`, `logsit` (sedentary), `ScreenUnlockActivity`.
- **Deliver:** over `com.huami.watch.transport.DataTransportService` to the device; a local `NotificationEntity` Room table keeps state.
- **Push from cloud:** `com.huami.push.fcm.FcmService` (Firebase) plus MiPush beans (`MiPushItem`, `MiPushNotificationData`, `LvMiNoticeBean`).
- **Health reminders run on their own AlarmManager receivers:** `LifeLoadReminderReceiver` (Charge/life-load), `MealReminderReceiver` (food log), `SkyReminderNotificationReceiver` (sleep), `ReminderNotification` in the sleep-plan and stress modules, `TrainingReminder`.

**Thresholds.** The trigger values for these reminders are not in Java constants; the reminder receivers read settings objects (`SleepReminderSettingInfo`, `SleepReminderInfo`, `LifeLoadInput`) that are populated from the device or the cloud. `inferred`: the thresholds are configurable per user and pushed from the server, which is why there is no fixed number to quote. What is certain is the *set* of things that can fire a reminder, listed above.

---

## 5. Diagnostics and telemetry

`observed`:

- **`com.huami.apm.prod`** — an APM (application performance monitoring) module with a Firebase background-init provider, event classes for `APM_CRASH_OOM` and `APM_PERFORMANCE`, Chinese-language init/config log lines, and a custom-key mechanism. Log lines carry a `traceId` and `usedHeapMemory` in the same message, i.e. heap and trace correlation on every log record.
- **`com.huami.mifit.analytics`** (34 classes) and **`com.huami.bigdata.statistics`** — the behavioural analytics pipeline.
- **Feedback:** `com.huami.feedback.zepp` with `FeedbackWorkService` and `FeedbackFileProvider`, i.e. user-initiated log bundles attached to a support ticket.
- **Diagnostics UI:** `DiagnoseNotificationSwitchUseCase` exists as a use case, so notification problems have their own in-app diagnostic path.

**Inferred:** if you ever need to see what Zepp logs about a session, the `traceId` + `usedHeapMemory` pairing means the log format is structured and greppable; and the APM module is where an OOM on the phone would be reported from.

---

## 6. The algorithms

`observed`, and this is the important structural finding:

| Score | Java entry point | Where the maths lives |
|---|---|---|
| Charge / BioCharge | `com.huami.algorithm.charge.ChargeAlgorithm.runChargeAlgo(...)` | `libcharge_jni.so` (native) |
| Readiness | `com.huami.pai.service`, readiness record types in `com.huami.health.matrix.record.readiness` | `libreadiness.so` (native) |
| PAI | `com.huami.pai.*` (23 classes in DEX 7) | `libpai_jni.so` (native) |
| Sleep staging/post-processing | `com.huami.algo.sleeppostprocess` | `libsleep_post_process_jni.so` (native) |
| Emotion/stress | `com.huami.stress.*`, `emotion_algo` | `libemotion_algo.so` (native) |
| Exercise load / sport | `com.huami.sport`, `sport-run` | `libsport-run.so` (native) |
| Health score / general | `com.huami.algo.healthcare`, `libHealthCare.so` | native |
| On-device ML (insights, food, voice) | `com.huami.ai.*`, ONNX Runtime | `libonnxruntime.so` + model assets |

The Charge signature in full (`observed`, from the JNI declaration):

```
runChargeAlgo(ChargeStressInfo stressInfo, int minuteOfDay, byte[] stress, byte[] hr,
  byte[] act, byte[] sleepFlag, int[] timeS, byte[] sleepStage, int len, int rhr,
  int age, int gender, long utcTime, int timeZone, boolean initFlag,
  float[] wakeMetalCharge, float[] wakePhysicalCharge,
  HealthScoreParam yesterdayHealthScore, HealthScoreParam currentHealthScore,
  short[] chronicWeight, boolean callFlag,
  SleepAlgoParam yesterdaySleepAlgoParam, SleepAlgoParam currentSleepAlgoParam,
  NapTime[] napTimeDuringYes, NapTime[] napTimeDuringCurr, int eventCount,
  long utcTimeEvening, long utcTimeSleepStart, ChargeEventInfoParam[] eventInfo,
  HealthValueParam healthValue, float[] fitnessScores, float[] stressFitnessScores,
  int algoMethod, Snapshot[] snapshots, NoWearParams latestNoWearParams,
  ScoreData[] historyScores, float[] severityScores, MorningAlarmResult morningAlarm,
  LifeLoadInput lifeloadInput, SportsBatch sportsBatch) -> ChargeAlgoResult
```

**What this gives Aeon even without the maths.** The signature is a specification of the feature set a credible readiness score needs: minute-level stress, HR and activity; sleep flags and stages; RHR; age and sex; morning mental/physical charge; a chronic-weighting window; nap accounting; explicit no-wear handling; event annotations; and a history of past scores and severities. That is a checklist we can implement against, in our own code, with our own formula.

There are also two separate "is the score computed on the phone or elsewhere" flags in the strings: `isAppComputeReadiness`, `isSupportReadiness`, `onlySupportReadiness`. `inferred`: for devices that cannot compute readiness on-strap, the phone runs the native library; for others the strap does. That is the same fork Aeon faces.

**There is a shipped GLM.** `com.huami.algorithm.charge` also contains `OnlineGlm.java`, `OnlineScaler.java`, `OnlineDecomposer.java`, `StreamingDecomposer.java` and `SignalBPredictor.java` — an online (incrementally fitted) generalised linear model with its own scaler and a streaming signal decomposition. `inferred`: this is the adaptive layer that personalises the score per user rather than a fixed formula.

---

## 7. Local database

`observed` — 54 Room tables, recovered from their generated table-name strings. The ones that matter:

- **Readiness:** `ReadinessScoreRecord`, `PhyScoreRecord`, `MentScoreRecord`, `AfibScoreRecord`, `AhiScoreRecord`, `SkinTempRecord`, `DynamicReadinessScoreRecord` (with `AlertFlag` and `EventType`).
- **Insight:** `aura_insight`, `new_aura_insight`, `manual_insight`, `science_knowledge_article`.
- **Load and performance:** `exertion_daily_algo_result`, `exertion_insight`, `sport_load_data`, `vo2_max_data`, `phn_daily_ana_result`, `phn_summary_record`, `phn_daily_running_plan`, `phn_daily_smart_plan`, `phn_project`.
- **Sleep:** `sleep_result_data`, `sleep_insight`, `sleep_insight_card`, `sleep_peer_compare`, `sleep_daily_ask`.
- **Cardio:** `afib`, `afib_new`, `ecg_data`, `ecg_tag`, `hr_events`, `rrpeak`, `rest_heart_rate`, `max_heart_rate`, `recovery_hr`.
- **Other:** `notification`, `music_entity`, `my_route`, `place*` (5 tables for route places and sync state), `abtest_record`, `schedule_model`, `vocation_model`, `sys_calendar`, treadmill tables, offline map download cache.

`inferred`: the app keeps its own authoritative store and treats Health Connect as an outbound publication channel, not its source of truth. That is exactly the architecture Aeon should assume.

---

## 8. Cloud services

The build contains account, synchronization and messaging components. Their presence does not establish a public interface for Aeon. This review used no account data.

## 9. Bluetooth

A standard service inventory can describe what a peripheral advertises. Profile support and the presence of usable history are separate questions. This release keeps Zepp as the Health Connect writer.


## 10. What this changes for Aeon

1. Keep observing the records actually delivered to Health Connect.
2. Document each Aeon score independently. Native library names and argument lists do not reveal proprietary weights.
3. Keep reminders optional and label stale data.
4. Maintain source attribution in local history.
5. Treat Bluetooth inventory as a diagnostic with limited scope.

## 11. Further validation

Use synthetic intervals first and compare repeated snapshots with explicit observation times. Investigate absent stages separately from absent sessions.


## 12. Sources

| Source | Type | Used for |
|---|---|---|
| The APK itself (SHA-256 `76f2a471…f87881f`) | observed | everything labelled observed |
| REA 7.1.0 (`inspect-apk-signature`) | tool output | signing scheme, certificate, digest match |
| jadx 1.5.3 + androguard 4.1.4 + own DEX parser | tool output | class inventory, manifest, decompiled code |
| https://github.com/sayed0am/unstrap — `docs/protocol/01-transport-auth-realtime.md` (and 02–04) | documented, open source | GATT layout, channel transport, auth handshake, strap identity |
| https://github.com/morluto/rea — README, `DISCLAIMER.md`, `docs/guides/android/android-analysis.md` | documented | tool scope and its stated responsible-use boundary (interoperability allowed; no DRM/auth bypass, no copying proprietary code) |

*Method note: this is a static read of a shipped binary for interoperability and understanding. No account was used, no service was contacted, no protection was bypassed, and no proprietary code or assets are reproduced here — only names, signatures and structure.*

---

## 13. Addendum: PAI internals, analytics configuration, APM location

Added after a second decompile pass (DEX 1 and 7).

### PAI is computed on the phone, from per-minute samples, in native code

`observed`, `com.huami.pai.service` + `com.huami.algorithm.pai`:

- **Input** (`PaiAlgoRunInput`): the device's own PAI result (`PaiDo`), a list of `PaiAlgoSensorSample`, the *previous* device result, a user profile, a history, a source descriptor (device id, serial, device source, timezone), a result timestamp, and a flag marking the last sample as end-of-day.
- **A sample** (`PaiAlgoSensorSample`) is one minute: `timeMillis`, `heartRate`, `restHeartRate`, `minActive`, `minMode`, `minStep`, `minHr`, `isMinEnd`, `isSecEnd`, `isMissingHrTick`. That is a complete spec of the per-minute record PAI needs.
- **The profile is three fields**: `age`, `gender`, `restHr`.
- **The output is zone-shaped** (`PaiZoneInfo`): low / medium / high zone each carry `duration`, `actScore` and `paiEarned`.
- **Device fusion is explicit**: `PaiAlgoFusionDeviceInput`, `PaiAlgoFusionSkippedDeviceInput`, `PaiFallbackDeviceRecord`, `PaiAlgoFirmwareComparison`, `PaiAlgoBulkHeartRateDecoder`. `inferred`: when the strap's firmware computes PAI, the phone fuses it with its own; when it does not, the phone falls back to running the algorithm itself over decoded bulk HR.

The signatures suggest inputs for an independent activity metric. They do not establish the constants, calibration or equivalence of any proposed score.

### Analytics collection is configured remotely

`observed`, `com.huami.mifit.analytics.proto.data`: a protobuf schema of `Filter`, `Condition`, `UploadWhen` (with `minUploadInterval`), `Sensor`, `Health`, `EDAConfig` and `AppSettings`. This is not a fixed analytics list compiled into the app; the rules for *what* is collected and *how often* it uploads are server-supplied. `inferred`: any privacy statement about telemetry has to be read as "the current server config", not as a property of this build.

### APM lives in obfuscated code

`observed`: the `com.huami.apm.prod` package holds only the Firebase background-init provider; the constants `APM_CRASH_OOM` and `APM_PERFORMANCE` resolve into an obfuscated class in `defpackage` (`wji0` in DEX 5). So the performance-monitoring implementation is deliberately name-stripped, unlike the rest of the health code, which keeps readable package names.
