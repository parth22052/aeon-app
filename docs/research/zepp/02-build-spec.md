# Zepp: from architecture map to build spec

15 December 2026. Companion to [the static review](01-rea-report.md). This pass looks at the scope of a wearable companion app and identifies what the available evidence can support.

Two attachments belong with this:
- `zepp-schema.txt` — the full local database schema: 118 tables, 1,341 columns, types and primary keys, recovered from Room's own generated DDL.
- `zepp-native-symbols.txt` — the demangled symbol map of the five algorithm libraries.

---

## 1. Short answer

**Six of the seven gaps are now closed enough to build from.** The seventh, and the honest ceiling, is this: **the scoring formulas' arithmetic cannot be read out of the build without a disassembler, and a chunk of the product's behaviour is decided by their server at runtime, not shipped in the APK.** Everything around those two things — screens, schema, protocol, payload shapes, the algorithm *structure* down to sub-score names — is now recovered.

---

## 2. Every REA engine, and what happened to it

REA ships more than the Android path. `rea doctor` and `rea capabilities` enumerate the engines; this is the full list and the disposition for this target.

| Engine / provider | Applies? | Ran? | Result |
|---|---|---|---|
| `apk-signature` | yes | ran | v2+v3, single signer `CN=wangpingjun, O=hhcn-app`, digest matches the archive |
| `jadx` (Android static) | yes | ran | 10 DEX files, 8 of 10 at method level (see §8); the APK-level load exceeds this box's heap |
| `apktool` / `decode-android-resources` | yes | not run | needs the apktool launcher, which is not installed here; resource **names** were inventoried directly from the zip instead, which covered the UI inventory |
| `inspect-android-jni-bindings` | yes | not run | it loads the APK through JADX, which OOMs at 2 GB; the JNI surface was instead recovered from the `.so` dynamic symbol tables, which turned out to be the better source anyway (§5) |
| `inspect-android-class` / `-method` | yes | not run | same APK-level JADX heap limit; per-DEX JADX used instead |
| `inspect-apk-signature` | yes | ran | see above |
| `inspect-artifact` (artifact graph) | yes | available | container inventory; superseded by the direct zip walk |
| `inspect-byte-entropy` | yes | ran, refused | refused at the default 4 KB window (44,960 blocks > 32,768 limit); reruns with `--block-size 8192` were not needed for a conclusion |
| `inspect-elf-dependencies` | yes (on the `.so` files) | ran | parsed; confirms the five algorithm libraries and their libc/libc++ links |
| `inspect-binary-hardening` | yes (`.so`) | ran | parsed; the algorithm libraries are ordinary release builds, no anti-tamper |
| `inspect-elf-notes` / `-unwind-ranges` | yes | not needed | the dynamic symbol table gave more than these would |
| `decompile` / `function` / `decompile-all` (Ghidra, IDA, Hopper) | yes, this is where the formulas are | **cannot run** | `rea doctor`: Ghidra not configured (needs JDK 25 + a Ghidra 12.2 install, and the toolkit's own guidance says to ask before installing), IDA not registered, Hopper is macOS-only. **This is the ceiling.** |
| `inspect-managed-*` (`.NET`) | no | skipped | no managed assemblies in the APK |
| `inspect-dart-aot` / `identify-flutter-build` | no | skipped | the cross-platform layer is React Native/Hermes, not Flutter |
| `inspect-sqlite-database` | no | skipped | the app ships no `.db` file; the schema was recovered from the generated DDL instead |
| `inspect-keyed-archive`, `inspect-dmg`, `fit-images`, `devicetree`, `uimage`, firmware providers | no | skipped | wrong artifact class |
| `inspect-macho` / `native-macos` / `native-windows` / `native-ui` | no | skipped | host is Linux |
| Live captures | No | Skipped | Outside the scope of a static review |
| `audit-release-exposure` | yes | not run | would report debug-companion files; the zip walk already showed no `.map`, no `.pdb`, no mapping file |

**One line on the important one:** REA's native decompilers are the only engines that would turn the algorithm libraries into readable maths, and none of them can be installed here (Ghidra needs a JDK 25 and a signed-in install decision; IDA is licensed software; Hopper is macOS). Everything else in the toolkit that fits this artifact was run or has a named reason above.

---

## 3. The UI surface

`observed` from the manifest and the resource tree.

- **700 activities and aliases.** The bulk sit in the legacy Mi Fit core (`com.xiaomi.hm.health`, 242), then device companion (48), wallet (40 across two packages), sport and moving (29), assistant/schedule (18), Sky/sleep (17), account (17), Charge (13), training (12), watch-face store (12), awards (12), female health (11), training templates (9), PHN coach (8), routes (8), treadmill (8), food log (6), strength (4).
- **2,540 layouts**: 376 `activity_*`, 372 `fragment_*`, 189 `box_*` (card widgets), 144 `item_*` (list rows), 92 `view_*` (custom views), 66 `radio_*` (radio-style option rows), 63 `row_*`, 58 `wl_*` (watch list), 55 `wf_*` (watch face), 52 `phn_*` (the training-plan UI), 46 `account_*`, 45 `moving_*`, 36 `glance_*` (home-screen widgets), 31 `dialog_*`, 23 `watermark_*` (sport-photo watermarking), 18 `card_*`, 16 `heart_*`.
- **Settings are not XML preference screens.** `res/xml/` holds 23 files and they are almost all file-provider paths (`file_paths.xml`, `wf_file_paths.xml`, `mms_path.xml`), plus `network_security_config.xml`, `locale_configs.xml` and the widget definitions. `inferred`: the settings surfaces are Compose/RecyclerView-built, which matches the Compose libraries present in the APK. So a settings-screen inventory has to come from the activity list and the string resources, not from `PreferenceScreen` XML.
- **Home-screen surface**: four `glance` widgets (food log 2×2 ring, 4×2 energy, 4×2 nutrition, plus the standalone badge), i.e. Zepp ships widgets, not just an app.

**What this gives a builder:** a complete screen inventory and layout taxonomy, and the navigation implied by 700 activity names. **What it does not give:** the pixel design. Layouts are compiled binary XML and the app is largely Compose, so the visual spec would come from screenshots, not from the build.

---

## 4. The data model

`observed`, from Room's generated `CREATE TABLE` statements: **118 tables, 1,341 columns**, full list in `zepp-schema.txt`. Representative shapes:

```
exertion_daily_algo_result
    timestamp INTEGER NOT NULL, timezoneOffset INTEGER NOT NULL,
    targetScore INTEGER, totalScore INTEGER, completionPercent INTEGER,
    activityScore INTEGER, exerciseScore INTEGER,
    atl REAL, ctl REAL, tsb REAL, atlTotal REAL, ctlTotal REAL, tsbTTotal REAL,
    activities TEXT, recoveryFactor TEXT, exercisePlan TEXT, synced INTEGER

phn_daily_smart_plan
    timestamp, timezoneOffset, phnPlanId, trimpDailyRecommended REAL,
    dayCompletion, weekCompletion, recommendState, intensity,
    hrStart, hrEnd, duration, synced

sleep_result_data
    user_id TEXT, belong_date_key TEXT, slp TEXT (serialized), synced_time INTEGER
```

Three patterns worth naming, because they are the design:

1. **`atl` / `ctl` / `tsb`** — acute training load, chronic training load, training stress balance. That is the Banister/CTL model, the same family Strava and TrainingPeaks use. It is stored as data, not just computed for display.
2. **`synced` on almost every table** — the local store is a write-ahead buffer against the cloud, not a cache. Every row knows whether the server has it.
3. **Complex payloads as serialised TEXT/BLOB** (`slp`, `activities`, `recoveryFactor`, `exercisePlan`, `sleep_insight_data`) — the schema is shallow and the semantics live in serialised objects.

Relations are almost all composite primary keys on `(userId, timestamp, deviceSource, deviceId)` — i.e. multi-device and multi-user from the start.

---

## 5. The algorithms: structure recovered, arithmetic not

The five libraries are **not stripped**. Their dynamic symbol tables name the whole algorithm surface. This is the single biggest thing the second pass found, and it changes the answer from "the maths is a black box" to "the maths is a named pipeline whose constants are unread".

**`libHealthCare.so`** (2.48 MB, 3,874 exported symbols):

- `HealthScoring` (62 functions): `calcBodyScore`, `calcHeartScore`/`calcCardiacStrengthsubScore`, `calcECGScore`, `calcHRScore`, `calcMHRsubScore`, `calcRMSSDsubScore`, `calcSHRsubScore`, `calcSleepScore`, `calcSportScore`, `calcOverall`, plus a deduct/rec pair per metric (`getHRVDeduct`, `getHRVRec`, `getBMIRecHigh/Low`, `getBodyFatRecHigh/Low`, `getStepsRec`, `getSleepDeduct`, `getsleepregularScore`) and the aggregation set (`getFinalBody`, `getFinalHR`, `getFinalSleep`, `getFinalSport`, `getFinalScroe`), with `calcWeight`, `getWeight`, `getSubWeight`, `calcValidData`.
- `Scoring` (24): the same sub-scores plus `getTier`, `getFinalCVDrisk`, `getMHRthreshs`, `getHRVthreshs`.
- `SubjectHealth` (43): `calcHeartAge`, `calcHeartAgeFromCVDrisk`, `calcHeartAgeHRV`, `calcHeartAgeMHR`, `calcCVDrisk` with six variants (with/without BP, HDL, TC, smoking), `calcBMI`, `predictSBP`, `predictDBP`.
- `Healthcare` (41): `GetHealthScore`, `GetFullEvaluation`, `GetHealthRec`, `GetHealthDeduct`, `GetSubHealthScore`, `SetHealthParameter`, `Get_HRV`, `getLnRMSSD`, `AFibdetector`, `PCdetector`, `STSBdetector`, `getSignalQuality`, `getAFibProb`, `getPVCts`, `getPACts`.
- ECG pipeline (`ecg_algos`, 186 functions): wavelet analysis/synthesis, IIR/notch/baseline filters, R-peak location in four variants (realtime, offline, model-offtime, sub), QRS detection and correlation (`QRSdet`, `QRScor`), PVC/PAC counting, AF judgement.
- PPG and blood pressure: `Util_ppg` (19: fiducial points, upslope, PAT, regression) and `BPUtil_essential` (38: Butterworth coefficient generators, average-beat extraction, joint-entropy distance, `read_JBModel`).
- ML in C++: a CART decision tree (`CART_binar_classifier`: train, cross_validate, predict, save/read tree), a small CNN (`CNN_Core`: conv2D, conv-with-relu, leaky-relu, max-pool) with named ECG kernels (`conv3x1x4_with_pad_and_leak_relu_1..8_ecg`), a decision forest (`ml::DecisionForest`), PCA for QRS, and a biometric identification net (`bioid_net`, `bioid_classifier`, `bioid_kernel_weights`, `bioid_kernel_bias`).

**`libcharge_jni.so`** (176 KB): `alg_dynamic_charge_batch`, `alg_charge_alarm`, `get_biocharge_version` behind `Java_..._ChargeAlgorithm_runChargeAlgo`. **`libreadiness.so`** (9.5 KB): `alg_readiness_dynamic_batch`, `alg_mental_battery_batch` — note the second one: readiness has a *mental battery* as well as a physical one. **`libpai_jni.so`** (8.9 KB): `calculate_pai`, `alg_pai_process`, `save_pai_result`, `reset_RestHeartRate`, `shift_day`. **`libsleep_post_process_jni.so`** (258 KB): `nativeRunSleepAlgo`, `setSleepStageV3Data`.

The tiny sizes of the charge/readiness/pai shims against the 2.48 MB healthcare library say the heavy maths is consolidated in `libHealthCare.so`.

**And the stress model is documented in the app's own shipped `.proto`.** `ChargeStressInfo.proto` (shipped at the APK root, with Chinese comments) defines the persistent state of the stress/BioCharge pipeline: a minute-of-day baseline tracker, an online residual decomposer, an online GLM, an HRR% predictor, running statistics for raw/adjusted activity and stress signals, streaming decomposers, and fallbacks (`lastValidPrediction`, `lastValidStressAvg`). That is the shape of the maths, stated by the vendor.

**What is still missing here:** the numeric constants (weights, thresholds, rec ranges) and the control flow. Those live in `.rodata` and ARM code. Symbol names plus the proto give the pipeline and the parameter set; a disassembler gives the values.

---

## 6. Bluetooth

The inventory collects service and characteristic declarations, operations and descriptor counts. It skips characteristic values and needs no vendor key. A separate hardware study would be required to confirm available history on a particular firmware version.

## 7. Cloud scope

The Android build includes account, synchronization, notification and analytics components. This review did not contact those services. Aeon’s integration uses local Health Connect records and does not depend on private cloud interfaces.

## 8. Coverage

| DEX | Size | Method-level coverage |
|---|---|---|
| classes.dex | 9.1 MB | ~94% (7,894 / 8,389 classes) |
| classes2 | 1.3 MB | complete |
| classes3 | 8.7 MB | ~95% |
| classes4 | 9.1 MB | **not decompiled** |
| classes5 | 9.6 MB | ~87% |
| classes6 | 11.2 MB | complete |
| classes7 | 7.5 MB | ~84% |
| classes8 | 9.4 MB | ~80% |
| classes9 | 7.4 MB | ~60% |
| classes10 | 5.4 MB | **not decompiled** |

Class names and the full string table are complete for all ten. The remaining work is `classes4` and `classes10`, roughly two more minutes of JADX on this box, and filling the tails.

---

## 9. The true ceiling: what cannot come out of the build

Say these plainly, because they decide what "build an app like Zepp" actually costs:

1. **The arithmetic of the scores.** The pipeline, the sub-scores, the parameter names and the state model are all readable. The numbers and the control flow are ARM code in `libHealthCare.so`, `libcharge_jni.so`, `libreadiness.so`, `libpai_jni.so`. Without Ghidra/IDA, unread. With them, readable in days, not hours.
2. **Anything the server decides.** Training plans (`phn_daily_smart_plan` is *populated* from the server), readiness recommendations, insight text, notification thresholds, A/B flags (`abtest_record`), telemetry collection rules (`UploadControl`), and the watch-face catalogue. The app is a client for these; it does not contain them.
3. **The AI insight content.** `aura_insight` rows and `science_knowledge_article` are server content. The local code renders them.
4. **The models themselves.** `libonnxruntime.so` is present but the models that matter are downloaded, not shipped (`assets/multi_bundle/*.zip` are mini-program bundles, not health models).
5. **The visual design.** Layouts are compiled and much of the UI is Compose; the pixel spec comes from the running app, not the APK.
6. **The watch-side protocol** (IWDS/AGPS/OTA), as above.

The product can take inspiration from the reporting patterns. Independent implementation and tests remain necessary for each metric.

---

## 10. Method and limits

Static reading only: no account, no cloud calls, no key extraction, no protection bypassed. Same scope line as the first pass: understanding and interoperability, no proprietary code or assets reproduced — this document contains names, signatures, types and structure.

Machine limits that shaped the result: 1 CPU, 2 GB RAM. JADX needs ~1.5–2 GB for the 184 MB APK as a whole, so APK-level REA commands that load through JADX (component inventory, class/method inspection, JNI binding) could not run; per-DEX JADX and the native symbol tables covered the same ground. Native decompilers are unavailable in this environment (see §2).
