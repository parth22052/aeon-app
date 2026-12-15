# Gadgetbridge and the Helio Strap: what it does, what it does not, and what that gives Aeon

15 Dec 2026, 01:35 IST. Verified against Gadgetbridge source at `codeberg.org/Freeyourgadget/Gadgetbridge` @ `9293527` (14 Dec 2026) and its Codeberg issue tracker, not the website summary.

**Labels:** `source` = read in the current code; `tracker` = issue tracker; `docs` = public documentation; `inferred` = my reasoning.

---

## 1. The two claims, checked

**Claim 1: "the device page lists it as mostly supported and experimental, requiring the Huami token."**
**Confirmed, on both counts.** The device page (gadgetbridge.org/gadgets/wearables/amazfit/) lists the Helio Strap as **"Mostly supported — Missing a few features"**, flagged **experimental**, with the standard Huami note that you must pair with Zepp first, obtain the authentication key, and put it into Gadgetbridge. The code agrees: `AmazfitHelioStrapCoordinator.isExperimental()` returns `true`, and `ZeppOsCoordinator.getBondingStyle()` returns `BONDING_STYLE_REQUIRE_KEY` (`source`).

**Claim 2: "an open issue from April reporting no HRV, VO2, PAI or SpO2 and no deep or REM sleep on firmware 3.11."**
**Confirmed as written.** Issue **#5986**, opened **2026-04-08**, reporter on **firmware 3.11.0**, Gadgetbridge 0.90.0, key obtained with the `huami-token` tool. Reported: nothing displayed for HRV, VO2 max, PAI or SpO2; temperature "quite wrong (86°F)"; sleep showing **0 deep and 0 REM** (`tracker`).

**Does it still hold?** Split answer, and the difference matters:
- **Sleep: improved but not fixed.** On current firmware the strap does sync sleep — but issue **#7500** (opened 2026-11-25, still open, comment 2026-12-10) reports that on **firmware 3.3.6.5** with Gadgetbridge **2026.11.1**, split sleep ("sleep, wake, sleep") often syncs only one of the two periods, sometimes none. So sleep now arrives, incompletely.
- **HRV, VO2 max, PAI, SpO2: no evidence of a fix.** No newer issue or changelog entry closes them, and the code still cannot confirm them for this device (§3). Treat them as **unproven, not fixed**.
- Two more current, open issues worth knowing: **#6218** (2026-05-31) "some activities not being synced from Helio Strap", and **#5266** (2025-08-18) SpO2 not displayed on the Helio band.

---

## 2. What Gadgetbridge thinks the device is

`source`, `app/src/main/java/.../devices/huami/zeppos/straps/AmazfitHelioStrapCoordinator.java`:

- It is registered as a **Zepp OS device** (`extends ZeppOsCoordinator`), not in the legacy Huami "MILI" family.
- Bluetooth name is exactly `Amazfit Helio Strap` (no MAC suffix).
- `hasDisplay()` is `false`; device kind is `FITNESS_BAND`; it supports workout activity-type configuration but not workout detection categories.
- **`getDeviceSources()` returns an empty set with the comment `// TODO are there?`** — the device-source IDs are unknown to Gadgetbridge. The Zepp app, by contrast, knows them: 10289410 and 10289411 (per the unstrap spec).
- The Zepp OS device-info service carries a strap-specific note in the payload parser: `// Helio Strap: 0x000000000000007f`, i.e. the strap returns a shorter device-info payload with fewer optional fields than a watch.

**That last point is the crux of the whole answer.** The strap is driven through the generic Zepp OS stack, with the device-specific parts left as TODOs.

---

## 3. What the code says the strap can emit

This is the part that separates the capability flags from reality.

`ZeppOsCoordinator` sets the capability flags **for every Zepp OS device**, and for a screenless device it returns `true` for all of these (`source`, lines 197–255 and 620):

| Capability | Flag for a screenless device | Meaning |
|---|---|---|
| Recorded activities | true | workout sync |
| Stress measurement | true | stress samples requested |
| SpO2 | true | SpO2 samples requested |
| VO2 max | true | VO2 max requested |
| Heart-rate stats | true | per-day HR stats |
| PAI | true | PAI requested |
| Sleep respiratory rate | true | requested |
| Sleep score | true | requested |
| Awake-sleep | true | requested |
| HRV measurement | `!hasDisplay() || …` → **true** for the strap | HRV requested |
| Temperature | `!hasDisplay() || …` → **true** for the strap | temperature requested |

The fetcher (`HuamiFetcher`, lines 58–105) then requests each of these data types only when the flag is set, so on paper Gadgetbridge asks the strap for **stress, SpO2, VO2 max, PAI, HRV, temperature, sleep and sleep score**.

**So the code is optimistic by default and the device is not.** Three reasons the flags overstate reality:
1. `getDeviceSources()` is empty for this device, and several of the fetchers key their data to a device source.
2. The flags are inherited defaults, never validated against the strap.
3. The tracker shows the gap: PAI, HRV, VO2 max and SpO2 reported missing (#5986), temperature wrong (#5986), sleep incomplete (#7500, #6218).

**Plain statement: Gadgetbridge requests everything and is confirmed to deliver workouts, daily activity/HR, sleep (partially), and basic device state. It is not confirmed to deliver PAI, HRV, VO2 max or SpO2 from this strap.**

---

## 4. Pairing and data access

A direct companion connection has different pairing requirements from Aeon’s Health Connect reader. The current inventory performs service discovery without collecting a vendor credential. It does not fetch authenticated history.


## 5. Metrics Gadgetbridge can reach that Health Connect does not carry

This is the question that decides the whole "take the key" argument, so state it precisely, separating what the strap *has* from what Gadgetbridge *delivers*.

The manifest lists 26 health write permissions. Published records do not guarantee access to vendor scores such as BioCharge. The reviewed builds lack a skin temperature write permission.

**What a direct BLE reader can, in principle, obtain** — the strap's own history records, per the unstrap spec and the Zepp app's fetch types: per-second and per-minute heart rate, activity, **SLEEP_RESULT (type 72) including on-device sleep staging**, spot HR, workouts with GPS, plus the vendor metrics the app computes (stress, PAI, BioCharge, exertion) — the last group being computed in the app/cloud, not necessarily emitted by the strap.

**What Gadgetbridge actually delivers today from the Helio Strap:** workouts, daily activity and heart-rate stats, sleep (partially, with the #7500 bug), battery and device state, and it *requests* stress, SpO2, VO2 max, PAI, HRV and temperature with no confirmed result.

**Therefore the honest answer to "what can Aeon get that Zepp will not give":**
1. **The raw per-second/per-minute heart rate and activity stream**, which is what a self-computed PAI, readiness or BioCharge needs and which Health Connect only carries as already-aggregated records.
2. **The strap's own sleep staging record**, if the fetch path is completed — this is the one metric class where the strap holds something Health Connect does not.
3. **Skin temperature at source**, versus nothing in Health Connect.
4. **Workout records with full detail** rather than the Health Connect projection.

And a fifth that is easy to miss: **independence from Zepp's publishing policy.** The skin-temperature gap we found in the Zepp pass is a permission decision in their manifest. On the strap's own link, that decision is not theirs to make.

**What it does not give:** Zepp's computed scores. Those are their native libraries (§ the Zepp report), and neither Health Connect nor Gadgetbridge contains them.

---

## 6. Data model and export

`source`: Gadgetbridge keeps its own database (GreenDAO-generated entities, migrated to Room in current versions) with per-sample tables for activity, heart rate, sleep, SpO2, stress, temperature, PAI, workouts, plus device and preference tables. It is a local, single-user store — the opposite of Zepp's `(userId, timestamp, deviceSource, deviceId)` multi-device keys.

Export formats available to the user: **GPX and TCX** for activities, **FIT** for workouts (there is a `FitCodeGenerator` module in the repo), database export/import for backup, and per-activity JSON. There is also an Android "share" path for raw files.

`inferred`: this matters for Aeon because a FIT/GPX export pipeline is already solved in the open-source world and can be reimplemented from the published formats rather than from Gadgetbridge's code.

---

## 7. Gadgetbridge's protocol implementation against the unstrap docs

| Area | unstrap (clean-room, strap-specific) | Gadgetbridge (generic Zepp OS) |
|---|---|---|
| Device family | MILI / "MiLi Pro", device sources 10289410/10289411 | Zepp OS coordinator, **no device sources** (`TODO`) |
| GATT | Huami base `0000xxxx-0000-3512-2118-0009af100700`; channel `0016`/`0017`; legacy `0003`/`0006`/`0007`/`0008` | Zepp OS chunked transport (`Huami2021ChunkedEncoder/Decoder`) over the same channel characteristics; no legacy MILI path |
| Pairing | Device-specific | Outside the inventory scope |
| History sync | fetch loop, START `0x01`, per-type codes, record formats incl. SLEEP_RESULT type 72 | generic Zepp OS activity fetch (`0x004b`) driven by capability flags |
| Firmware | HMFW/SIGN trailer, UIHH batch container, DFU V5 | Zepp OS firmware/OTA path, AGPS only for display devices |
| Workout session | framing `01`, SportConfig `02`, State `03` | Zepp OS workout service (`ZeppOsWorkoutService`) |

**Reading:** Gadgetbridge is broader but shallower on this device; unstrap is narrower and deeper. The auth implementation is the same in both. Where they diverge — device family and the legacy MILI characteristics — **unstrap is the one that matches what the Zepp app actually does** (it cites the app's own device classes), while Gadgetbridge treats the strap as a watch minus a screen.

That divergence is my best explanation for the missing metrics: the strap is not a Zepp OS watch, and the generic path asks for data in a shape the strap may not answer.

---

## 8. Where Gadgetbridge is weaker than Zepp

1. **No computed scores.** No BioCharge, readiness, PAI or stress *scoring* — at best raw samples. Zepp computes all of these in native code.
2. **No AI insight layer.** Zepp's `aura_insight`, coach and daily analysis are server content plus local rendering; Gadgetbridge has none of it.
3. **No cloud sync.** Deliberate, and a privacy win, but it means no cross-device history, no web dashboard, no account recovery.
4. **Weaker on this specific device.** Experimental, unknown device sources, sleep sync bugs, unconfirmed SpO2/HRV/VO2/PAI.
5. **No watch-face or mini-app ecosystem.** Irrelevant for a screenless strap, decisive for a watch.
6. **No firmware update path for the strap** (AGPS and OTA are gated on `hasDisplay()`).
7. A direct companion adds pairing and device-ownership considerations.

---

## 9. Source reuse

Consult the [Gadgetbridge project](https://codeberg.org/Freeyourgadget/Gadgetbridge) for the license applicable to the revision under consideration. This comparison is for reference. The Aeon inventory uses an independent implementation.


## 10. REA engines on this target

Gadgetbridge is a source repository, so the engine mix differs from the Zepp pass:

| Engine | Applies | Disposition |
|---|---|---|
| Artifact inventory / keyed archive | yes | repo tree walk (98 MB, Kotlin/Java) |
| JADX / Android static | yes, on a built APK | not run this pass; the source is present, which is strictly better than decompiled output |
| apk-signature | yes, on a release APK | not run this pass; releases are F-Droid/GitHub-signed and the source is authoritative |
| ELF / native inspection | marginal | the app ships no health algorithm libraries of its own |
| Ghidra / IDA | **not needed** | there is no black box here; the algorithms, if any, are readable Kotlin |
| `.NET`, Dart/Flutter, Mach-O, firmware, sqlite-file | no | wrong artifact class |
| `import-reference-source` | applicable in principle | the source tree itself is the reference |

**The honest framing:** with Zepp, REA was the only way in. With Gadgetbridge, the code is the source of truth and the work is reading it, which is what this pass did. That is a better position, not a worse one.

---

## 11. What this means for Aeon, in three lines

1. **Gadgetbridge proves the strap can be driven without Zepp** — same auth, same channel transport — but it does not yet prove the strap will hand over PAI, HRV, VO2 max or SpO2 through a generic Zepp OS path. Nobody has shown those arriving on current firmware.
2. **The one thing worth taking from it is the shape, not the code:** a per-sample local store, capability flags per device, and a fetch loop over typed records. Aeon already has the first; the second and third are what a strap link would need.
3. Confirm data availability on test hardware with consent. Keep that evidence separate from static compatibility tables.
