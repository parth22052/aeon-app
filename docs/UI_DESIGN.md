# UI design pass: liquid glass, motion, and the fixes behind it

Written after the 10 Dec 2026 design pass. It records what was wrong, what the system is now,
and what a future screen has to do to stay inside it. Screenshots of the before state are in
`docs/ui/before/` (emulator, 320x640, build #120).

## What the audit found

Real problems, taken off rendered frames rather than from reading the code:

**All screens**
- No type scale. Sizes were invented per call site (11, 12, 13, 14, 16, 18, 22, 30, 40, 64 sp),
  so no two screens agreed on what "small" or "big" meant.
- `Row2` gave the label no weight and the value `weight(1f, fill = false)`. Any long label
  starved the value to zero width. On Health, "Resting HR trend (7d vs 3 weeks before)" rendered
  with no value at all.
- Material3 was themed with a bare `darkColorScheme()`, so the default purple leaked in: the
  primary button on You was violet in an app whose palette is teal and blue.
- The floating bar is an overlay with no scrim, so page content and footer text showed through
  behind the labels and were unreadable.
- Cards were flat `#131A25` rectangles with 26dp corners and one alpha, so every card on a screen
  carried the same weight and nothing was a hero.

**Today**
- Three 96dp rings in an `Arrangement.SpaceEvenly` row overflow a 320dp screen (3 x 96 = 288dp
  inside a 248dp card). The strain ring was clipped by the card edge.
- Ring centre text was a fixed 18sp, so it could not shrink with the ring.

**Health check**
- The 30sp title wrapped to two lines and collided with the right-aligned "Baseline 15 nights".
- "not provided by Zepp" as a value wrapped to two lines and pushed the row out of alignment.

**Sleep**
- Raw ISO dates (`2026-12-06`) as row labels.
- Sleep debt was a sentence with a mid-phrase line break; consistency packed two numbers into one
  wrapping value.

**Body age**
- The withheld state was an empty-looking card with a paragraph in it and no visual anchor.

**You**
- Default Material buttons, 40dp tall, purple, in the brand palette.
- "Settings and error log / Open" was a row that did not look tappable.

## The system now

**Colour** (`C`): base `#070A10`, teal `#4DF0B0`, blue `#5AA7FF`, amber `#F7B63E`, red `#F26A6A`.
Text is `#F2F5F9` for primary, `#C2CBD9` for secondary on glass, `#8A93A3` for captions and labels.
Accent colour means something: teal = good/primary, blue = sleep and neutral information,
amber = attention, red = alert. Nothing is coloured for decoration.

**Type** (`T`): display 32/38 bold, metric 34/40 bold, title 22/28 semibold, headline 17/23 semibold,
body 15/22, bodyStrong 15/21 semibold, label 12/15 semibold +1.2 tracking (always uppercase),
caption 12/17, value 16/21 semibold. A screen may only use these.

**Spacing**: page gutter 16dp, header gutter 20dp, card padding 20dp, gap between cards 12dp,
row vertical padding 9dp. Hairline dividers between rows inside a card, never between cards.

**Glass** (`Modifier.glass`): a translucent white fill that ramps 12% to 4% down the card, and a
1dp specular rim that fades top to bottom. No drop shadows: on a dark backdrop the rim does the
separating and stacked shadows muddy the surfaces behind. The card carries no tinted sheen and the
screen carries no aurora backdrop. Both were removed because the sheen is what washed the cards
green: at 3x the hero card read green-minus-red +34 with the sheen and +4 without it, while the
backdrop's own cast was cool blue-green and contributed only a few points through a 12% fill.
Hierarchy now rests on the fill ramp and the rim alone, and it holds: at 1x the hero card measures
luminance 42 to 26 top to bottom against 35 to 22 for a supporting card.

The paint is behind a switch, `SurfaceStyle` in `Theme.kt`, read once per process from the global
setting `aeon_surface_style`. 2 (`FALLBACK`) is what ships; 0 (`CURRENT`, the original glass with
the sheen and the aurora) and 1 (`FLAT`, no ramp at all) stay reachable so either can be captured
and compared against what users see.

Honest limit: this is not a captured backdrop blur. A true backdrop blur needs the content behind
the panel rendered into a graphics layer and blurred with `RenderEffect` (API 31+); Compose has no
built-in for that and the app carries no third-party dependency for it. The rim and the fill ramp
carry the read on their own. If we want true capture later, the place to add it is one composable
around the scroll content, not a change to every card.

**Motion** (`Motion`): settle (damping 0.85 / stiffness 340) for position, snappy (0.70 / 640) for
press, bouncy (0.45 / 520) for the tab icon pop, gentle (0.95 / 180) for ring sweeps. Cards reveal
in a 55ms stagger. Everything reads `LocalMotion`, which is false when the system animation scale
is 0, and then every animation snaps instead of running.

**States**: skeleton (sweeping shimmer, not a blink) until the first database emission; sample
mode is a labelled card that says the numbers are fake; every missing metric reads "Not provided"
with one footnote per screen explaining that Zepp did not supply it, instead of repeating the
reason in every row.

**Accessibility**: 48dp minimum tap targets, ring centre text scales with the ring, labels are
12sp minimum, tab items carry role Tab + selected and let the visible Text provide the name once
(no duplicate content descriptions), and reduced motion is respected.

## Rules for the next screen

1. Use `Page`, `AeonCard`, `Row2`, `Label`, `GlassButton`, `StatusPill`. Do not invent a card.
2. One hero per screen: the number the screen exists for gets `T.metric` or `T.display`.
3. Context that used to fight the title for width goes in the eyebrow row or a status pill.
4. Long values become short values plus a footnote. Never let a value wrap to two lines.
5. Colour only to mean something.
6. Every interactive element gets `pressable` (press scale + haptic) or `GlassButton`.
