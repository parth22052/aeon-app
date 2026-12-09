# Deferred metrics: why Aeon cannot show these yet

One place for every metric Parth has asked for that Aeon does not show. Each entry gives the same
four things: what the metric is, where it actually lives, why Health Connect cannot carry it, and
what it would take to get it.

Nothing here is a bug or an oversight, and nothing here is dropped. Each is deferred with a reason
that lives outside the app, in the strap or in Zepp.

| Metric | Computed by | Why Aeon cannot read it | Route if we want it |
|---|---|---|---|
| BioCharge | Zepp | Zepp keeps it in its own service, never publishes it to Health Connect, and Health Connect has no record type for it | Gadgetbridge (loses Zepp) or the unstrap protocol over Bluetooth (keeps Zepp) |
| Skin temperature | The strap sensor, processed in Zepp | Zepp does not write it to Health Connect | Bluetooth, unstrap protocol |
| Stress | Zepp, from heart rate variability | Zepp does not publish it, and Health Connect has no stress record type | Bluetooth, then compute our own |
| PAI | Zepp, from heart rate over 7 days | Zepp does not publish it, and Health Connect has no PAI record type | Bluetooth, then compute our own equivalent |
| Sleep score | Zepp | Health Connect carries sleep sessions and stages, not Zepp's score for them | Compute our own from stages, which Aeon already partly does |
| Training load | Zepp | Zepp does not publish it; Health Connect carries exercise sessions, not a load number | Compute our own from sessions and heart rate |

---

## BioCharge

**What it is.** BioCharge is Zepp's daily energy score: a single number for how charged the body is,
meant to be spent down through the day by activity and built back up by sleep and recovery. It is
Zepp's own composite of the strap's signals, not a raw measurement.

**Where it lives.** Inside Zepp's service. Zepp computes it on its side and shows it in its app.

**Why Aeon cannot read it.** Health Connect will never carry it. Health Connect has a fixed set of
record types, and a vendor's composite score is not one of them. There is no permission to request
and no record to read, so this is not a permissions problem, an API version problem, or something
that arrives once the strap is paired properly. Zepp would have to publish it as a record type that
does not exist.

**What Parth said (10 Dec 2026).** That the functionality is essentially already built and the
blocker is the source. That is his assessment of the display side, not something verified in this
repo, so the first step of any work here is to check what the display path actually does before
planning around it.

**Route A: Gadgetbridge.** Gadgetbridge talks to the strap directly and would deliver BioCharge's
inputs without Zepp in the path. The cost is the whole trade Parth rejected on 6 December
(ADR 1): Gadgetbridge takes the strap over, and Zepp stops being the strap's app at all. That means
Zepp's coach, its readiness, and the rest of its app stop applying too, not only the one score we
wanted. Do not propose this later as a free win for one metric. It is a decision to leave Zepp, and
it is his to make, not ours to slip in.

**Route B: direct Bluetooth over the unstrap protocol.** The strap's protocol is documented by the
unstrap project. We could read the raw sensor data over Bluetooth alongside Zepp, keep Zepp as the
strap's app for everything else, and compute our own equivalent of the score. No forced trade. It is
harder: a second data path, its own pairing and reliability work, and our own formula, which will
not match Zepp's number exactly and must not pretend to.

**Honest note on what this costs us.** Aeon already computes its own readiness and strain from
sleep, heart rate variability and resting heart rate. Those are our equivalents, computed from data
we can read today, and they cover the same ground BioCharge covers. BioCharge would be an
additional signal from the strap, not a capability Aeon is missing. Worth having, not worth
believing the app is incomplete without.

**Status.** Deferred. Requested by Parth 10 Dec 2026, recorded here so it is not lost and not
mistaken for a plan.

---

## Skin temperature

**What it is.** Wrist skin temperature, and its change from the wearer's own baseline overnight. It
is the most useful early signal for the illness check, because it moves before resting heart rate
and heart rate variability do.

**Where it lives.** The strap measures it. Zepp processes it. It stays inside Zepp.

**Why Aeon cannot read it.** Zepp does not write it to Health Connect, so there is no record to
read even though Health Connect has a skin temperature record type. This is the writer, not the
schema.

**What it would take.** Bluetooth over the unstrap protocol, the same route B as BioCharge.

**Status.** Deferred. The illness check runs without it and says so rather than guessing.

---

## Stress

**What it is.** Zepp's stress level, derived from heart rate variability through the day.

**Where it lives.** Zepp.

**Why Aeon cannot read it.** Two reasons at once: Zepp does not publish it, and Health Connect has
no stress record type for it to publish into.

**What it would take.** Bluetooth, then our own computation from heart rate variability, which we
can already read from Health Connect. Our number would be ours, not Zepp's.

**Status.** Deferred. The health check covers the same underlying signal for the purpose Parth
wanted it.

---

## PAI

**What it is.** Personal Activity Intelligence: Zepp's activity score from heart rate over the past
seven days, weighted by intensity.

**Where it lives.** Zepp.

**Why Aeon cannot read it.** Same as stress: not published, and no Health Connect record type.

**What it would take.** Bluetooth, then our own equivalent from heart rate and exercise sessions.
Strain already does part of this.

**Status.** Deferred.

---

## Sleep score

**What it is.** A single number for how good last night was.

**Where it lives.** Zepp computes it. Health Connect carries the sleep session and its stages, not a
score.

**Why Aeon cannot read it.** There is no score to read. The stages are there, which is the raw
material.

**What it would take.** Nothing from the strap. Compute our own from the stages we already read, and
be clear that it is ours and will not match Zepp's number. Sleep debt, consistency and body age
already use this data.

**Status.** Deferred, and the cheapest of the list because it needs no new data path.

---

## Training load

**What it is.** Zepp's accumulated training load, a rolling measure of how much work the body has
taken on.

**Where it lives.** Zepp.

**Why Aeon cannot read it.** Not published, and Health Connect carries exercise sessions rather than
a load figure.

**What it would take.** Our own computation from exercise sessions and heart rate, once exercise
sessions are read (in progress). Strain is already our version of this.

**Status.** Deferred.

---

## What Aeon already computes itself

These are not gaps, and nobody should read this document as saying the app is missing them:

- Readiness, from sleep, heart rate variability and resting heart rate
- Strain, from minutes at high effort
- Sleep debt and sleep consistency, from sleep sessions
- Body age, as an estimate with its own confidence shown
- Health check, as signs of strain and not a diagnosis

All of them are computed in Aeon from data read through Health Connect. They are ours, they are
labelled as estimates where that matters, and they will not match Zepp's numbers exactly.

## Adding one of these later

1. Confirm where the metric actually comes from. If it is a vendor composite, it is not in Health
   Connect and no permission will change that.
2. If the source is Bluetooth, treat it as a new data path with its own work: pairing, reliability,
   failure states, and a formula we own and label as ours.
3. Record the decision in `docs/ADR.md`, including the trade, before building it.
4. Until real values arrive, the screen shows the honest empty state. No seeded or sample value
   reaches a real launch (ADR 8, ADR 9).
