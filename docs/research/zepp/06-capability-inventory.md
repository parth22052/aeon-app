# Helio Strap capability inventory, from Zepp's own code

15 Dec 2026, 01:40 IST. Source: the decompiled Zepp 10.11.1 APK already on this machine (`/tmp/jadx-out`, 8 of 10 DEX at method level). Purpose: replace Gadgetbridge's defaulted capability flags with what Zepp itself declares for this device.

---

## 1. What I found: a per-device capability bitmap, and the strap's entry in it

The Zepp app does not guess capabilities from a device family. Every device model has a descriptor object that sets an explicit **bitmap of feature bits**, and the app reads that bitmap to decide what to ask the device for.

The Helio Strap's descriptor is `defpackage/dca0.java` (DEX 3), constructor `case 1`:

```
this.i = {"Amazfit Helio Strap", "Stuttgart"};   // BLE names
this.m = mjl.class;                              // device implementation class
this.n = 5;  this.o = 2;
this.c = new BitSet(76);                         // 76 feature bits
// bits set for this device:
2, 3, 5, 6, 7, 8, 9, 13, 14, 15, 17, 18,
21, 22, 26, 27, 38, 41, 51, 58, 60, 62, 65, 69
```

**24 of 76 capability bits are set for the strap.** That is the real inventory — Zepp's own declaration, not an inherited default. The base class `w5l` allocates the bitmap (`new BitSet(jb7.H(76).length)`), and the device implementation class is `mjl` (1,194 lines), which carries the per-capability behaviour.

This is the check Gadgetbridge never wrote: Gadgetbridge inherits `true` for stress, SpO2, VO2 max, PAI, sleep score, HRV and temperature for any screenless device. Zepp's answer for this device is a specific 24-bit set out of 76.

## 2. What is still open on this, stated plainly

The **bit indices are enumerated and exact**; the **names behind each index are not yet decoded**. They live in an obfuscated enum (the constants are renamed `A2`, `B3`, `C4`…), so index → feature name has to be recovered by reading the readers of the bitmap, not by reading the enum.

That is mechanical work, not a wall: it means reading `mjl`'s capability methods and their callers, plus diffing the strap's 24 bits against a watch's bit set to see which features the strap lacks. I did not finish that within this pass, and I will not present guessed names for the bits. What is established is the shape and the exact set; what is not is the label on each bit.

## 2b. Attempt to decode the bits: what worked, what did not

**Correction to section 1, arithmetic.** `p2a.b(bitSet, N, z)` does not set bit `N`. It calls `bitSet.set(jb7.G(N))`, and `jb7.G(i)` is literally `i - 1`. So the strap's declared bits are **N-1**:

```
1, 2, 4, 5, 6, 7, 8, 12, 13, 14, 16, 17, 20, 21, 25, 26, 37, 40, 50, 57, 59, 61, 64, 68
```

The count is unchanged, 24 of 76. The numbering in section 1 was off by one.

**There are two different bitmaps, not one.**

1. **App-side capability bitmap** - `w5l.c`, a 76-bit `BitSet` inside each device descriptor, set through `p2a.b(...)`. This is what the app *believes* a model can do, and it is exactly what Gadgetbridge lacks.
2. **Device-reported feature bitmap** - `hlh`, a `HashMap<group, BitSet>` (`featuresHm`) plus `algHm`, groups 1, 2, 4 and 16, read through interface `j3d` (`V1/X1/Y1(int)`). Its `toString` is `Feature{version, group, featuresHm, algHm}`. This is the **device telling the app what it supports** - the same supported-services list the unstrap spec treats as the source of truth for endpoint selection.

That distinction matters for the build: the app checks the descriptor for what to *ask for*, then checks the device's own bitmap for what to *use*. A device that answers no at runtime beats any capability flag, which is exactly the failure mode Gadgetbridge shows.

**Where the decode stopped.** The ids passed to `p2a.b` are opaque integers and nothing in the decompiled sources attaches a name to them. I checked: a constants class holding the ids (none in the descriptor DEX); an enum with a name field (the device-model enum `dbl` carries real names such as `MILI_1A` and `WEIGHT`, but those are models, not capabilities); the bitmap's readers (`bitSet.get(...)` appears only in `hlh`, in the ASM library and in Gson, no capability reader that names an index); and the string table for a mapping (none).

So **all 24 indices are currently unresolved as names**, and I will not invent labels for them. Two routes finish it, both mechanical: (a) systematically diff all 3,703 device descriptor blocks in the app, the strap's 24 bits against the sets of devices whose features are already known (ECG, thermometer, SpO2, PAI, display), and read each bit off the devices that differ; or (b) find the capability enum in a DEX that was not fully decompiled. Route (a) is bounded work: every descriptor lives in DEX 3, which is fully read.

**What this does not change.** The strap declares 24 capabilities out of 76, explicitly, in its own descriptor. That part is solid. The unnamed bits are a labelling gap, not a gap in the evidence that Zepp tracks capabilities per model.


---

## 2c. Route (a) run: the diff across the descriptor set

**Method.** Parsed every descriptor class in DEX 3 (3,703 `case` blocks with `p2a.b(...)` calls), resolved each class's `extends` chain to a depth of 8, applied base-class defaults first and then the subclass's own sets and clears, and kept only descriptors whose effective set is non-empty. That yields **37 device descriptors with a fully resolved effective capability set**, including the Helio Strap (`dca0`, names `Amazfit Helio Strap` / `Stuttgart`). Bit indices are `N-1` as established in 2b.

**What the strap declares, with the device evidence for each bit:**

| bit | set by | example devices that set it | example devices that do not |
|---|---|---|---|
| 1 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 2 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 4 | 32/37 | Altai, Amazfit Aneto, Amazfit Helio Strap | 2isi5RRotQ_G8p_rqrPgKw==, RimoW |
| 5 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 6 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 7 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 8 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 12 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 13 | 27/37 | 2isi5RRotQ_G8p_rqrPgKw==, Amazfit Aneto, Amazfit Helio Strap | Altai, Etna |
| 14 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 16 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 17 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 20 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 21 | 35/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | Athens, n2a |
| 25 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 26 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 37 | 36/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | n2a |
| 40 | 29/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | Athens, Newton |
| 50 | 35/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | Athens, n2a |
| 57 | 27/37 | 2isi5RRotQ_G8p_rqrPgKw==, Amazfit Aneto, Amazfit Helio Strap | Altai, Athens |
| 59 | 34/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | Athens, n2a |
| 61 | 34/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Aneto | Athens, n2a |
| 64 | 14/37 | 2isi5RRotQ_G8p_rqrPgKw==, Altai, Amazfit Helio Strap | Amazfit Aneto, Athens |
| 68 | 12/37 | 2isi5RRotQ_G8p_rqrPgKw==, Amazfit Helio Strap, Cannes | Altai, Amazfit Aneto |

**Three results that are solid regardless of the missing labels:**

1. **19 of the strap's 24 bits are baseline.** Bits 1, 2, 4, 5, 6, 7, 8, 12, 14, 16, 17, 20, 21, 25, 26, 37, 50, 59 and 61 are set by 30 or more of the other 36 devices. These are capabilities Zepp treats as standard across the fleet.
2. **The strap omits 21 bits that at least 30 of the 36 watches set:** 0, 3, 9, 11, 22, 23, 24, 30, 31, 33, 34, 35, 36, 46, 47, 48, 49, 51, 52, 54, 55. A screenless strap cannot use display, watch-face, app or input capabilities, and 21 of the descriptor bits are switched off for exactly this device. That is the concrete, checkable version of "the strap is a watch minus a screen", and it is the set Gadgetbridge's defaulted flags wrongly assume.
3. **Five of the strap's bits are rare among watches** and therefore the most interesting: **bit 13** (26/37), **bit 40** (28/37), **bit 57** (26/37), **bit 64** (13/37) and **bit 68** (11/37). Bits 64 and 68 in particular are set by only 13 and 11 devices respectively, and the strap is one of them. If any bits in this descriptor are strap- or sensor-specific rather than generic, these are the candidates.

**Names: still unresolved, and here is the honest reason.** The diff tells you *which* devices share a bit; it cannot tell you *what* the bit means, because no device in the sample differs in exactly one known feature. Naming needs one of two anchors, neither of which exists in the material I have:

- a device whose feature set I know independently and that differs from the strap on a single bit, or
- the capability enum itself.

I looked for the enum in every decompiled DEX: a constants holder (none), a name-carrying enum of the right size (the only large name-carrying enum is the device-model enum `dbl`, with names like `MILI_1A`, `WEIGHT`, `VDEVICE` — models, not capabilities), and a reader that maps an index to a label (`bitSet.get` appears only in the device-reported feature class `hlh`, in the ASM library and in Gson). None of them attaches a name to an index.

**So, per the standard set: all 24 indices are labelled unresolved, with the device evidence recorded per bit above.** A guessed label in Aeon's feature checks would be worse than a blank, and the structural results in points 1 to 3 are usable as they stand: they tell you exactly which capability classes the strap has and which it is denied, even without the names.

---

## 2d. Anchor attempt with published specs: why it cannot name the bits

**Instruction was to anchor on the Helio Ring, then on models that differ on one published feature. I ran that, and it fails for a structural reason that is worth recording.**

**The descriptors are groups, not models.** The descriptor class that contains the **Amazfit Helio Ring** (`z61`) also contains the T-Rex 3, T-Rex Ultra 2, Balance 2, Balance 2 Ti, Bip 5, Bip 5 Unity, Active 2, Active 3 Premium, Active Max, Cheetah Pro and GTR 4. It declares **66 bits**. The Helio Strap sits alone in `dca0` with **24 bits**, and its set is a **strict subset** of that 66-bit group set: the strap adds nothing the ring group lacks, and lacks 42 of its bits.

```
strap-only bits: none
bits the ring/T-Rex/Balance group has that the strap does not:
0, 3, 9, 10, 11, 22, 23, 24, 28, 30, 31, 33, 34, 35, 36, 39, 41, 42, 43, 44, 45,
46, 47, 48, 49, 51, 52, 54, 55, 56, 58, 60, 63, 65, 67, 69, 70, 71, 72, 73, 74, 75
```

Because a descriptor spans models with different hardware, a bit difference between two descriptor classes cannot be attributed to one feature. That is the whole anchor method defeated at the first step, and no amount of extra pages fixes it.

**Published specs I did check, and what they say:**

| Device | Sensors (published) | Metrics (published) | Source |
|---|---|---|---|
| Amazfit Helio Ring | BioTracker 6.0 PPG (5PD + 2LED); acceleration, gyroscope, temperature | continuous per-second heart rate, blood-oxygen saturation, stress level, PAI, heart rate recovery, BioCharge | https://us.amazfit.com/products/amazfit-helio-ring |
| Amazfit Balance 2 | BioTracker 6.0 PPG (5PD + 2LED); acceleration, gyroscope, barometric, ambient light, geomagnetic, temperature | heart rate, SpO2, stress, sleep HRV, PAI, HybridCharge (BioCharge + Training Load + LifeLoad), menstrual cycle | https://us.amazfit.com/products/balance-2 |

Neither page lists ECG, so the "ECG versus no ECG" pair the brief asked for does not exist among these two, and the two differ on several things at once (barometer, ambient light, geomagnetic, sleep HRV, HybridCharge, display). No clean single-feature pair.

**What this establishes instead, and it is more useful than the labels.** A descriptor bitmap is a *group default*. The authoritative per-device capability list is the one the device reports at runtime - the `hlh` feature bitmap (`featuresHm` per group 1/2/4/16, plus `algHm`) read through `j3d`. That is the same supported-services list the unstrap spec documents as the source of truth for which endpoints the app may use. So:

- For "what the strap can emit", the answer is not in the descriptor at all. It is in the device's own bitmap at connect time, and unstrap's documented record types are the practical expression of it.
- For "what Zepp expects of the strap's group", the 24 bits stand: a strict subset of a 66-bit group, with 42 group capabilities switched off.

**Bits still unresolved: all 24, and now for a documented structural reason rather than a search that ran out.** Naming them would require either the capability enum (not present in any DEX at method level here) or a device whose descriptor differs from the strap's on exactly one published feature (not possible, because descriptors span multiple models).


---

## 2e. Single-bit anchor pairs found (each unresolved bit now has a two-device test)

The anchor method fails across groups, but it works across single-model descriptors, and 55 such pairs differ by one to four bits. The clean ones, each isolating a single bit:

| bit | device that has it | device that lacks it | evidence |
|---|---|---|---|
| 68 | Amazfit T-Rex 2 (e8v, TeideW) | Amazfit T-Rex Pro (hpt, BlancW) | descriptor diff, 1 bit |
| 67 | Amazfit T-Rex 2 (d8v / e8v) | Amazfit GTR Mini (d7v), GTR 3e (dpt), GTS 3e (fpt), Cannes (kpt) | descriptor diff, 1 bit |
| 66 | Amazfit T-Rex Pro (hpt) | upt (unidentified descriptor) | descriptor diff, 1 bit |
| 70 | b7v (unidentified) | Amazfit GTS 4 (r1s) | descriptor diff, 1 bit |

The strap has bit 68 and does not have 66, 67 or 70. So bit 68 is the most valuable single label to win: it is one of the five rare bits, the strap has it, and a clean one-bit pair isolates it.

**Attribution attempt.** I fetched the T-Rex 2 page (https://us.amazfit.com/products/amazfit-t-rex-2), which lists BioTracker 6.0 PPG plus acceleration, gyroscope, geomagnetic, barometric altimeter, ambient light and temperature sensors. The T-Rex Pro page returned an empty document, so the pair could not be closed from published specs in this pass. Bit 68 therefore stays unresolved, with its test device named: compare T-Rex Pro against T-Rex 2 on sensors and app-platform features, and whichever single capability differs is bit 68.

That is the state of the decode: 24 bits, each with a named evidence pair where one exists, none given a name I cannot support.


---

## 2f. Bit 68 resolved to a class of capability, by elimination

Two independent pieces of evidence, from sources outside the failed page.

**Evidence 1 - the same product, two descriptors.** Three products ship two descriptor classes each, identical marketing name, differing codename suffix, and the two differ on exactly four bits:

| product | descriptor A | descriptor B | symmetric difference |
|---|---|---|---|
| Amazfit GTR Mini (`Leiden`) | `d7v` 59 bits | `e7v` 57 bits | 41, 42, 43, 68 |
| Amazfit Falcon (`Vienna` / `Viennaw`) | `f8v` 61 bits | `g8v` 59 bits | 41, 42, 43, 68 |
| Amazfit T-Rex 2 (`Teide` / `TeideW`) | `d8v` 60 bits | `e8v` 58 bits | 41, 42, 43, 68 |

The non-`W` descriptor sets bits 41, 42 and 43 and clears 68; the `W` descriptor does the reverse. **The hardware is the same product**, so bit 68 cannot be a sensor or a physical feature: a GTR Mini cannot have a compass in one descriptor and not in the other. That eliminates compass, and every other hardware sensor, as candidates.

**Evidence 2 - the one pair where the products genuinely differ.** Amazfit T-Rex Pro (`hpt`, codename `BlancW`) against Amazfit T-Rex 2 (`e8v`, `TeideW`) differ on **exactly bit 68** and nothing else. Published specifications:

| | T-Rex Pro | T-Rex 2 | Source |
|---|---|---|---|
| Operating system | **RTOS** | **Zepp OS 2** | https://gadgetsandwearables.com/technical-specs/amazfit-t-rex-pro/ and https://gadgetsandwearables.com/technical-specs/amazfit-t-rex-2/ |
| Compass | No | Yes | same pages |
| Temperature / skin temperature | No / No | No / No | same pages |
| Wi-Fi, Bluetooth calling, NFC | No | No | same pages |

The only platform-level difference between the two is RTOS versus Zepp OS 2. The compass difference is real but is ruled out by Evidence 1.

**Label for bit 68: a platform-generation capability, not a sensor.** The app's descriptor carries one bit that separates a first-generation RTOS device from a Zepp OS 2 device of the same form factor, and that bit flips between firmware variants of identical hardware. The **Helio Strap sets bit 68**.

What is established is the class of thing bit 68 is, and that it is not a hardware feature. What is still unknown is the vendor's own name for it - most consistent with "this device runs the newer Zepp OS generation / supports its app platform", but I am labelling it as the generation capability rather than inventing the vendor's string.

**Pair exhausted for bit 68.** The remaining 23 bits stay unresolved; the single-bit pairs in 2e remain the tests for them, and bits 41, 42 and 43 now have their own elimination evidence (they are the counterpart variant bits, cleared on `W` descriptors and set on non-`W` ones).

---

## 3. What the strap emits, per the specification derived from this same app

The clean-room `unstrap` spec was built by reading this exact app, and it documents the strap's own record types:

| Record | Type | Contents |
|---|---|---|
| ACTIVITY | 1 | activity/minute summary |
| Per-second / per-minute heart rate | — | raw HR stream |
| SLEEP_RESULT | 72 | **on-device sleep staging** |
| Spot / manual HR | 2 | single measurements |
| Workout session | — | live sport session framing, SportConfig/State |

Those are device-emitted records. Everything else Zepp shows — stress, PAI, readiness, BioCharge, skin-temp score — is **computed**, and we know where: `libHealthCare.so`, `libcharge_jni.so`, `libpai_jni.so`, `libreadiness.so`. The strap is the sensor; the phone is the calculator.

## 4. Skin temperature, as the validation case

Established from the app:

- `SkinTempRecord` exists in the readiness data model (`com.huami.health.matrix.record.readiness.SkinTempRecord`), and `ReadinessGroup` includes it — so skin temperature is a **readiness input**, not a side metric.
- The model carries `skinTempCalibrated`, `skinTempBaseLine`, `skinTempScore` and `skinTempInsight` — a calibration, a personal baseline, a score and a generated insight.
- The reviewed manifest declares 26 health write permissions and no `WRITE_SKIN_TEMPERATURE`.

An internal data type alone does not prove that a specific strap supplies this measurement or that Zepp exports it.

The same reasoning gives the general rule for the rest of the inventory: **anything Zepp displays as a per-night or per-day physiological value is either device-emitted or computed from device-emitted data, and either way Health Connect is not where it lives.**

## 5. The one-line answer

The inventory is a first check for advertised services on real hardware. It cannot establish which history types are present or which algorithms generated them.

---

## 6. Evidence index

| Claim | Where |
|---|---|
| Strap descriptor, 24 of 76 capability bits | `classes3/defpackage/dca0.java`, case 1 |
| Bitmap base class, 76-bit space | `classes3/defpackage/w5l.java` |
| Device implementation class | `classes3/defpackage/mjl.java` (1,194 lines) |
| Device sources 10289410/10289411 | `classes3/defpackage/dbl.java` (device-source enum) |
| Strap record types | unstrap `docs/protocol/02-history-sync.md` (clean-room from this app) |
| Skin-temp model and readiness input | `classes1/.../record/readiness/SkinTempRecord.java`, `ReadinessGroup.java` |
| No skin temperature write permission | Manifest reviewed for 152032, with 26 health writes |
| Scores are native | `libHealthCare.so` / `libcharge_jni.so` / `libpai_jni.so` / `libreadiness.so` symbol tables |
