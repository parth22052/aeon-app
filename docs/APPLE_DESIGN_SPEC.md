# Apple design and design-engineering spec for Aeon

Implementation spec for the motion, gesture, material and type work, written against the app as it
stands at `51824ce`. It is a plan, not a description of shipped code: nothing in `app/src` has been
changed for it.

It maps two external design skills onto Aeon's real files, with values that can be typed in:

- `apple-design` (Apple's WWDC *Designing Fluid Interfaces* and *Principles of Great Design*,
  translated to the web)
- `emil-design-eng` (Emil Kowalski's design engineering notes: press states, popover origin,
  easing, durations, interruptibility, perceived speed)

`docs/UI_DESIGN.md` describes the system that exists. This file describes the gaps between that
system and the two skills, and the exact edits that close them. Where the two disagree, §2 says
which one wins and why.

## 1. Source and vetting

| Item | Value |
|---|---|
| Repo | `https://github.com/emilkowalski/skills` |
| Commit | `5feb474` (9 Dec 2026) |
| Files read | `skills/apple-design/SKILL.md` (287 lines), `skills/emil-design-eng/SKILL.md` (674 lines) |
| Scanner | SkillSpector 2.13.8 (NVIDIA), `skillspector scan <dir> --no-llm` |
| Verdict, `apple-design` | score 0, severity LOW, 0 findings, recommendation SAFE |
| Verdict, `emil-design-eng` | score 0, severity LOW, 0 findings, recommendation SAFE |

Both scans report 100% file coverage and 0 findings. Of the 27 analyzers, 19 completed: 15 static
pattern analyzers (prompt injection, data exfiltration, privilege escalation, memory poisoning,
supply chain, tool misuse, SSRF, deserialization, rogue agent, anti-refusal, agent snooping,
excessive agency, harmful content, output handling, system-prompt leakage) plus artifact integrity,
MCP rug-pull, MCP tool poisoning and YARA. Five were not applicable to a Markdown-only skill, and
the three semantic analyzers were disabled: no LLM provider credential was available in the
scanning environment. So this is static analysis plus a line-by-line human read of both files, not
a model review. The only caveat the scanner raised was reference resolution on
inline backticked numbers (`0.8`, `1.0`) in `apple-design`, which are values, not file references.

One thing worth recording, because it is a real finding about the source: the same repository's
sibling skills do not scan clean. `choreograph` scores 85 (CRITICAL), `improve-animations` 66
(HIGH), `review-animations` 43 (MEDIUM), on prompt-injection and YARA matches. The repository as a
whole is therefore `DO_NOT_INSTALL`. Only these two files are cleared, and only these two are used.
Do not pull in `choreograph` for stagger recipes, which `emil-design-eng` links to twice.

Neither file contains executable code, network calls, tool invocations or instructions to the agent
beyond the design guidance itself. The one instruction-shaped block in each is an "Initial
Response" greeting, which is inert in a document context.

## 2. Where the two skills disagree, and the resolution

| Question | `apple-design` | `emil-design-eng` | Aeon takes |
|---|---|---|---|
| Springs or durations | Springs for anything a user can touch; avoid CSS transitions on gesture-driven UI | Springs only for gesture and momentum; durations and custom easings for everything scripted | Springs for anything driven by a finger or interruptible; duration + easing for scripted entrances (card reveal, tab crossfade) |
| Bounce | Damping 0.8 when the gesture carried momentum | Bounce 0.1 to 0.3, "avoid bounce in most UI contexts" | Damping 1.0 as the house default; 0.8 only on release of a real drag. Nothing in the app bounces on a timer or a tap |
| Easing | N/A (springs) | Strong custom curves, never `ease-in`, never `transition: all` | `CubicBezierEasing(0.23f, 1f, 0.32f, 1f)` for entrances, `(0.77f, 0f, 0.175f, 1f)` for on-screen movement |
| Duration ceiling | No fixed ceiling, response is not duration | UI under 300ms, 200 to 500ms for modals and drawers | 220ms entrances, 160ms exits, 400 to 500ms only for the whole-screen sheet |

Both agree on the parts that matter most, and those are the backbone of this spec: feedback starts
on touch-down, gestures track 1:1 and hand their velocity to the animation, nothing is animated
that a user will see a hundred times a day, and reduced motion gets a gentler equivalent rather
than nothing.

## 3. What Aeon already gets right

Worth stating so the work below is not read as a teardown.

- `Modifier.pressable` already animates on `collectIsPressedAsState`, so the response starts on
  touch-down, not on release. That is the single most important rule in both skills.
- `animateFloatAsState` and `Animatable.animateTo` retarget from the current value, so press,
  pill and ring animations are interruptible by construction. There is no CSS-style restart-from-zero
  in the app.
- `LocalMotion` reads `ANIMATOR_DURATION_SCALE`, so system animation-off is honoured everywhere
  through one signal.
- The one-card shape (`AeonCard`), the single type scale (`T`), the single motion token set
  (`Motion`) and the "colour only means something" rule are exactly the discipline both skills ask
  for. This spec adds values inside that system; it does not add a second system.
- Press scale 0.972 and a 48dp minimum tap target are already inside the recommended ranges.

## 4. Motion tokens: convert Apple's two parameters into Compose springs

Apple parameterises springs by **damping ratio** and **response** (seconds to reach the target),
and Compose by `dampingRatio` and `stiffness`. For a unit-mass spring the conversion is
`stiffness = (2 * PI / response)^2`. Adding that table to `Theme.kt` lets a designer's number be
typed in directly instead of guessed.

`Theme.kt`, `object Motion`, replace the four specs with:

```kotlin
/**
 * Apple parameterises springs by damping ratio and response (seconds to reach the target); Compose
 * takes a stiffness. For unit mass, stiffness = (2*PI/response)^2. The comments carry the pair so a
 * value from a design conversation can be checked against the code without arithmetic.
 */
object Motion {
    // Position and size changes. Critically damped: no overshoot. (d 1.0, r 0.34)
    val move: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 340f)
    // Same, but snappier, for small travel such as the press scale. (d 1.0, r 0.25)
    val press: SpringSpec<Float> = spring(dampingRatio = 1.0f, stiffness = 640f)
    // A sheet or panel travelling a long distance. Slight bounce, only because a gesture threw it.
    // (d 0.8, r 0.35)
    val sheet: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 322f)
    // Value sweeps: ring fills, counters. Slow and flat so the number stays readable. (d 0.95, r 0.47)
    val sweep: SpringSpec<Float> = spring(dampingRatio = 0.95f, stiffness = 180f)
    // Only for a release that carried momentum. Never for a tap or a timed entrance.
    val throw: SpringSpec<Float> = spring(dampingRatio = 0.8f, stiffness = 439f)

    const val staggerMs = 40
    const val enterMs = 220
    const val exitMs = 160
}
```

Changes to existing call sites, all mechanical:

| Old | New | Why |
|---|---|---|
| `Motion.settle` (0.85 / 340) in `AnimCount`, tab transition | `Motion.move` (1.0 / 340) | 0.85 overshoots a little on a number sweep and on a full-screen slide, where the skill asks for no overshoot |
| `Motion.snappy` (0.7 / 640) in `pressable` | `Motion.press` (1.0 / 640) | A button that overshoots on press reads as a toy. Same stiffness, no bounce |
| `Motion.bouncy` (0.45 / 520) on the tab icon | `Motion.move`, or `Motion.throw` at most | 0.45 is a rubber-band bounce on a state change nobody threw. Keep some play only if Parth wants it, and then at 0.7 |
| `Motion.gentle` (0.95 / 180) in `Ring` | `Motion.sweep` (same numbers, honest name) | No behaviour change, name says what it is for |
| `spring(dampingRatio = 0.82f, stiffness = 420f)` for the pill slide | `Motion.move` | The pill is a position change between two known points, not a throw |

New easing constants, `Theme.kt`:

```kotlin
object Ease {
    /** Entrances: fast start, long settle. cubic-bezier(0.23, 1, 0.32, 1). */
    val out = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)
    /** On-screen movement between two visible states. cubic-bezier(0.77, 0, 0.175, 1). */
    val inOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)
    /** iOS-like drawer curve, for the settings panel. cubic-bezier(0.32, 0.72, 0, 1). */
    val drawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
}
```

`Ease.in` deliberately does not exist. Every `ease-in` entrance in the app would be a regression:
it delays the first movement, which is the frame the user is watching.

## 5. Velocity handoff and momentum (the parts Aeon has no code for yet)

Nothing in Aeon is draggable today, so these are the rules a future gesture has to be built to, not
edits to existing code. They belong here because the next likely feature (a workout detail sheet, a
scrubbable chart) will need them and the answer should not be re-derived.

Release velocity, in `px/s`, is measured over the last 3 to 5 pointer samples, not the last one:

```kotlin
// Hand the finger's velocity to the spring so there is no seam between dragging and animating.
Animatable(offset).animateTo(target, Motion.throw, initialVelocity = releaseVelocityPxPerSec)
```

Where the element should land after a flick is projected, not read off the release point:

```kotlin
/** Apple's projection: where the element is going, not where the finger let go. */
fun project(velocityPxPerSec: Float, decelerationRate: Float = 0.998f): Float =
    (velocityPxPerSec / 1000f) * decelerationRate / (1f - decelerationRate)

val target = snapPoints.minBy { abs(it - (offset + project(releaseVelocity))) }
```

A flick of 0.11 px/ms (110 px/s) or more commits regardless of distance. Rubber-banding past a
boundary uses `(overshoot * dimension * 0.55f) / (dimension + 0.55f * abs(overshoot))` rather than a
hard clamp, so an over-drag slows instead of stopping dead. Multi-touch is ignored after the first
pointer is captured, and the grab offset is preserved so the element does not jump to the finger.

## 6. Press layer: `Components.kt`, `Modifier.pressable`

Three real gaps.

1. **The haptic is the wrong kind, and the right one is not in this Compose version.** Every press
   fires `HapticFeedbackType.LongPress`, the pattern the platform uses for a long press, on a tap.

   The constraint, stated plainly because a spec that hands over an uncompilable table is worse than
   no table. This project is on `compose-bom:2024.09.00`, which resolves to Compose UI 1.7.2. On
   1.7.2, `HapticFeedbackType` has exactly two values:

   | `HapticFeedbackType` value on 1.7.2 | Reads as |
   |---|---|
   | `LongPress` | a long press |
   | `TextHandleMove` | a text selection handle moving |

   Everything else people quote is Compose 1.8: `Confirm`, `Reject`, `SegmentTick`,
   `SegmentFrequentTick`, `ToggleOn`, `ToggleOff`, `GestureStart`, `GestureEnd`,
   `GestureThresholdActivate`, `ContextClick`, `VirtualKey`, `DragStart`. Writing any of them here
   fails the build with `Unresolved reference`, which is exactly what happened when this was tried
   (commit `ead04ef` reverts it).

   The equivalent until the BOM moves is the platform constant, called through the view. The API
   floor per constant is from the official API diff pages: `CONFIRM` and `REJECT` arrived in API 30,
   `SEGMENT_TICK`, `SEGMENT_FREQUENT_TICK`, `TOGGLE_ON`, `TOGGLE_OFF` and `GESTURE_THRESHOLD_ACTIVATE`
   in API 34. `minSdk` is 28, so each call needs a guard and a fallback.

   | Action | What to fire | Floor | On 28 and 29 |
   |---|---|---|---|
   | Card tap that navigates | nothing: the scale plus the screen change is the feedback | | |
   | Tab selection | `HapticFeedbackConstants.SEGMENT_TICK` | API 34 | `KEYBOARD_TAP` |
   | Save, grant access, sync | `HapticFeedbackConstants.CONFIRM` | API 30 | `KEYBOARD_TAP` |
   | Validation failure, permission denied | `HapticFeedbackConstants.REJECT` | API 30 | `KEYBOARD_TAP` |
   | Slider snapping to a step | `HapticFeedbackConstants.SEGMENT_FREQUENT_TICK` | API 34 | `CLOCK_TICK` |
   | Toggle on or off | `HapticFeedbackConstants.TOGGLE_ON` / `TOGGLE_OFF` | API 34 | `KEYBOARD_TAP` |

   ```kotlin
   // Called from the action's own lambda, not from pressable, because the right pattern depends on
   // whether the action succeeded: a confirm on a rejected save is feedback that lies.
   val view = LocalView.current
   view.performHapticFeedback(
       if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
       else HapticFeedbackConstants.KEYBOARD_TAP
   )
   ```

   `Modifier.pressable` keeps its `HapticFeedbackType?` parameter, since that is what compiles today
   and it still covers the two values that exist. When the BOM moves to 1.8, the typed values replace
   the platform calls one for one, and the guards and the fallbacks come out.

2. **Press state does not survive a fast tap.** `animateFloatAsState` with a 640 stiffness spring
   can be most of the way back to 1.0 before a 60ms tap ends, so a quick tap shows almost nothing.
   Hold the pressed scale for a floor of about 90ms:

   ```kotlin
   fun Modifier.pressable(onClick: () -> Unit, haptic: HapticFeedbackType? = null): Modifier = composed {
       val src = remember { MutableInteractionSource() }
       val pressed by src.collectIsPressedAsState()
       val motion = LocalMotion.current
       val s = remember { Animatable(1f) }
       LaunchedEffect(pressed) {
           if (!motion) { s.snapTo(if (pressed) 0.972f else 1f); return@LaunchedEffect }
           if (pressed) s.animateTo(0.972f, Motion.press)
           else { delay(90); s.animateTo(1f, Motion.press) }
       }
       this.graphicsLayer { scaleX = s.value; scaleY = s.value }
           .clickable(src, null) { haptic?.let { LocalHapticFeedback.current.performHapticFeedback(it) }; onClick() }
   }
   ```

   Use `graphicsLayer` rather than `Modifier.scale`: it keeps the transform on the draw layer, so no
   recomposition of the card's children and no layout work per frame.

3. **Tab items have no press state at all.** `FloatingTabBar.kt` gives the selected tab a colour and
   scale, and an unselected tab nothing until it commits. Add a press-down scale of 0.94 on the icon
   and an immediate colour shift to `C.TextSoft` while held, so the bar answers the finger before the
   screen changes.

## 7. Screen transitions: `MainActivity.kt`

The tab crossfade and the settings slide are the two most-seen transitions in the app, so both get
the short end of the ranges.

```kotlin
AnimatedContent(tab, transitionSpec = {
    val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
    if (!motion) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
    else (slideInHorizontally(Motion.move) { dir * it / 6 } + fadeIn(tween(Motion.enterMs, easing = Ease.out))) togetherWith
         (slideOutHorizontally(Motion.move) { -dir * it / 6 } + fadeOut(tween(Motion.exitMs, easing = Ease.out)))
})
```

Specific fixes:

- **Exit must stay faster than enter** (160 vs 220). It already is; keep it when the numbers change.
  A tab that leaves slowly reads as a hang.
- **The tab bar and the settings panel currently animate in two different directions at once.** The
  bar slides down (`slideInVertically { it }`) while settings slides in from the right. One gesture,
  two spatial answers. Settings is a push, so the bar should fade and scale back slightly, and the
  content should be pushed left by the same 1/6 width the tab transition uses. Enter and exit then
  share one path.
- **Settings panel curve.** `slideInHorizontally { it }` with a default spring is a position change
  driven by a tap, so it is scripted, not thrown: use `tween(320, easing = Ease.drawer)`. It is the
  one transition allowed past 300ms because it carries the whole screen.
- **Settings background.** `SettingsScreen` paints `C.Bg.copy(alpha = 0.96f)` over the aurora. A 4%
  window onto the moving backdrop reads as a dirty screen, not as depth. Either take it to 1.0 (a
  solid pushed layer, the platform's own answer for a pushed screen) or, if the aurora is wanted
  behind it, drop it to 0.88 and give the panel its own glass rim so it reads as a material rather
  than as haze.

**Deferred, with reason: the 1/6 content shift.** A push that lets the screen behind it recede is the
last piece of this section, and it is deliberately not built yet. The rule that carries the meaning,
one path in and one path out, is already satisfied by the panel's own slide and the bar answering in
place. The shift is second-order: with the panel solid, the old screen is only visible during the
320ms transition, in the strip the panel has not covered yet. It is also structural rather than a
value change, because the content column has to animate on the same drawer curve as the panel, so it
needs its own commit and its own frame to prove the two do not fight each other. Recorded here so it
is deferred rather than dropped, in the same spirit as `docs/DEFERRED.md`.

## 8. Card reveal: `Components.kt`, `AeonCard`

Current: `delay(idx * 55)` then `tween(420, FastOutSlowInEasing)`, alpha plus a 16dp rise, and the
counter resets inside `Page`, so **every tab switch re-runs the whole reveal**. Five cards on Today
means up to 4 x 55ms + 420ms of content arriving again on every tab change, and a user switching
tabs twenty times a day sees that animation twenty times.

- The reveal is for a screen's first appearance, not for navigation between screens already seen.
  Hold the visited set in `MainActivity` (`remember { mutableStateSetOf<Tab>() }`) and pass
  `reveal = tab !in visited`.
- Stagger 40ms, non-uniform (40, 34, 30, 26), and cap the total: at most four cards stagger, the
  rest appear with the last one. `40 * 4 + 220` is 380ms of arriving content, which is the most a
  screen can carry before it feels slow.
- Entrance easing is `Ease.out`, not `FastOutSlowInEasing`. Fast-out-slow-in is an ease-in-out: it
  starts slowly, exactly where the skill says not to.
- Rise 8dp, not 16dp. At 16dp the card appears to come from off-screen rather than to settle in.
- Never animate from `alpha = 0` and `scale = 0` together. If a scale is added at all, start at 0.97
  with alpha 0, so the card has a shape before it has presence.

## 9. Material and depth: `Glass.kt`, `FloatingTabBar.kt`

`docs/UI_DESIGN.md` is honest that `Modifier.glass` is a gradient and a rim, not a captured backdrop
blur, and names `RenderEffect` as the place a true blur would go. Compose 1.7 (already in the BOM)
makes that reachable with no new dependency: record the scrolling content into a `GraphicsLayer` and
draw that layer, blurred, behind the bar.

```kotlin
// In Page(): record the scroll content so the bar can sample it.
val content = rememberGraphicsLayer()
Column(Modifier.drawWithContent { content.record { this@drawWithContent.drawContent() } }) { ... }

// In FloatingTabBar(): draw the blurred capture, then the glass fill on top.
Modifier.drawBehind {
    drawLayer(content)
}
```

with the blur applied through `graphicsLayer { renderEffect = BlurEffect(24f, 24f, TileMode.Clamp) }`
on a layer that draws `content`. Two constraints: API 31+ (the app's emulator is 34, Parth's phone
is Android 17), and one capture for the bar only, never per card, because a per-card capture is the
expensive path both skills warn about.

Whether or not that lands, three rules from `apple-design` §12 are not yet in the code:

- **Material weight should encode hierarchy, and today every card is the same weight.** `glass()`
  already takes `body` and `sheen`; nothing passes anything but the default. Give the hero card on
  each screen `body = 1.15f, sheen = 0.14f`, supporting cards `body = 0.85f`, and the settings panel
  a heavier material of its own. Right now hierarchy is carried only by which number is bigger.
- **Never stack a light translucent surface on another.** `SettingsScreen`'s error log box uses
  `.glass(18.dp, C.Text, 0.05f)` inside a screen that is itself translucent. That is the collapse
  case: it should be a solid `C.Card` fill with a hairline, not a third glass layer.
- **Scroll edge, not divider, and never zero.** The 170dp bottom scrim in `MainActivity` is the
  right shape (transparent to solid, only where the bar overlaps). It must be painted whenever
  content sits under the bar, which includes a screen at rest. The first version of this item said
  the scrim should fade in with scroll because at scroll top nothing is behind the bar. That was
  wrong, and the 6c286ed frames show it: on Today the Distance and energy card runs under the bar
  at rest, on You the Settings row does, and at `fontScale` 1.3 on You the primary button itself
  sits behind it. Gate the scrim on whether content is under the bar
  (`scroll.canScrollForward || scroll.value > 0`), not on scroll offset, and leave it unpainted
  only when the whole screen fits the viewport.

### Corners are G2, not G1

Parth's read of the shipped build was that the rounded-corner curves "ate g1 or g2", meaning
geometric continuity, and he was right about the mechanism: every corner in the app was a
`RoundedCornerShape`, which resolves to a `RoundRect`, four straight edges joined by quarter circles.
At each of those eight joins per card the tangent is continuous and the curvature steps from 0 to
`1/r` and back. That is G1: the corner switches on instead of easing in.

`SmoothCornerShape` (new, `app/src/main/java/app/helio/ui/SmoothCornerShape.kt`) builds each corner
from three pieces: a cubic ramp that leaves the straight edge, a circular arc of radius `r`, and a
mirrored ramp back to the next edge. Two properties make it exact rather than close:

- Both inner control points of the ramp sit on the edge's own line, so the second derivative at that
  end is parallel to the tangent and curvature there is exactly 0, matching the straight edge.
- The distance from the far control point to the arc start is solved, `n = 3λ²/(2r|u × t|)`, so the
  curvature at that end is exactly `1/r`, matching the arc.

Curvature is therefore continuous at both joins of every corner, which is G2. With smoothing `s` the
corner occupies `r(1+s)` along each edge and the arc spans `90(1-s)` degrees; `s = 0` degenerates to
the old arc corner. The app ships `s = 0.6`. The corner extent is clamped to half the short side, so
a 48dp button or the 66dp bar cannot produce overlapping corners; the bar's 33dp capsule therefore
becomes a continuous corner at an effective radius of 20.6dp, which is the same shape at the ends
without the curvature step.

Applied to the card (`Modifier.glass`), the tab bar, the primary button and the settings field. The
5dp and 6dp chips and the `RoundedCornerShape(50)` percent pill are left as circular arcs and a true
capsule: at those sizes the curvature step is under a pixel of visual difference, and a capsule is
the intended shape.

One path serves the clip, the fill and the rim. The 1dp line used to be an inset copy of the corner
path at `r - 0.5dp`, which is not the same curve once the corner is continuous: the line and the fill
would have carried different curvature and separated at the corner. It is now the same path stroked
at twice its width and clipped to itself, leaving exactly 1dp inside.

Verified two ways. `SmoothCornerTest` asserts curvature 0 at the edge join and `1/r` at the arc join
to 1e-3 for the radii the app uses, that curvature rises monotonically across the ramp, and that the
corner extent never exceeds half the short side. In pixels, the 3x frames before and after are
compared corner for corner.

## 10. Typography: `Theme.kt`, `object T`

The scale itself is right: one place, size-specific tracking, tight leading on the large styles and
looser on body, and `label` carries +1.2sp on 12sp, which is the positive tracking small text wants.
Four gaps:

1. **Tabular numerals.** `AnimCount` counts up in `T.metric`, and every `Row2` value is a number in
   `T.value`. With proportional digits, a counting value changes width on every frame and the row
   jitters. Add `fontFeatureSettings = "tnum"` to `metric`, `display` and `value`, and to the
   `Text` inside `AnimCount`.
2. **`metric` tracking is slightly too tight.** 34sp with -1.2sp is -0.035em; the guidance for large
   display type is about -0.02em. Use -0.7sp for `metric` and keep `display` at -0.8sp (-0.025em).
3. **`T.value` is used with `maxLines = 2` in `Row2`.** The design rules say never let a value wrap.
   One line plus a shorter value plus a footnote is the pattern the repo already chose; enforce it
   with `maxLines = 1` and let a too-long value be a bug the screenshot catches.
4. **The ring's centre text can outgrow the ring, and the fix is not a font-scale multiplier.**
   An earlier version of this item said the ring ignores the user's text size and told the
   implementer to multiply by `LocalDensity.current.fontScale`. That was wrong and would have
   double-scaled: `sp` already resizes with the user's preferred text size, which is what the unit
   is for (Android's density guidance: "The sp unit is the same size as a dp, by default, but it
   resizes based on the user's preferred text size"). The real problem is the other half of that
   sentence: the ring's diameter is fixed in dp while its centre text is in sp, so at a large font
   scale the number grows and the circle does not. `fontSize = (d.value * 0.20f).coerceIn(12f, 22f).sp`
   with `maxLines = 1` and `softWrap = false` will then draw outside the ring and into the next
   ring's space, because three of them sit in one row.
   Fit the type to the ring instead of to the font scale: measure the string with `TextMeasurer`
   against the inner circle's width and step the size down until it fits, which keeps the user's
   text size honoured wherever it can be and stops it where it cannot. The caption under the ring is
   already `maxLines = 1` and truncates, so it is not the risk; the centre number is.
   This one is only proven by a frame at `font_scale 1.3`, not by reading the code.

## 11. Charts: `Screens.kt`, `TrendLine`, `StageBar`, `HrChart`

Charts are seen a few times a day, so they earn an entrance, once.

- `TrendLine` draws its path at full length on the first frame. Draw it in with a `sweep`-driven
  `PathMeasure` segment from 0 to 1 over 400ms, or, cheaper and enough, animate the stroke's end
  offset. Do not animate on re-entry to the screen.
- `StageBar`'s four segments should grow from 0 to their weight with `animateFloatAsState` and a
  30ms per-segment stagger. The stacked bar is the one place in the app where a stagger is
  explaining the data rather than decorating it.
- `HrChart` is a `TrendLine` over 24h, so it inherits both the entrance and the existing honest gap
  behaviour (a minute with no sample stays a gap). Keep the range printed as text beside the line:
  the line scales to its own min and max, so without the text the shape overstates a 2 bpm change.

## 12. Accessibility

`LocalMotion` covers reduced motion. Two more signals are available and unused:

- **High text contrast.** `AccessibilityManager.isHighTextContrastEnabled` (or
  `Settings.Global.HIGH_TEXT_CONTRAST_ENABLED`). When on: raise `GlassTop`/`GlassBottom` alpha,
  raise the rim to full white at 0.5, stop the aurora drift, and drop `sheen` to 0. Contrast beats
  depth every time.
- **Reduced motion, done properly.** When `LocalMotion` is false the app currently snaps
  everything, including the skeleton shimmer, which then becomes a static grey block and reads as a
  frozen app. Reduced motion means gentler, not absent: keep the skeleton as a slow opacity
  crossfade (no translation), keep the ring filling instantly, and keep colour transitions, which
  carry meaning.

Both belong in `Theme.kt` next to `rememberMotionEnabled()`, exposed as one
`LocalEffects` object so a composable asks for `effects.motion`, `effects.transparency` and
`effects.contrast` in one read.

## 13. File-level work list

| File | Change | Skill rule |
|---|---|---|
| `ui/Theme.kt` | Replace the four `Motion` specs with the named set in §4; add `Ease`; add `LocalEffects` (motion, transparency, contrast) | Apple §4, §14 |
| `ui/Components.kt` | Rewrite `pressable` (typed haptics, 90ms press floor, `graphicsLayer`); reveal easing to `Ease.out`, 40ms non-uniform stagger, 8dp rise, once per screen; `Row2` value to `maxLines = 1`; `AnimCount` tabular numerals | Emil press, stagger, duration; Apple §1, §4 |
| `ui/Glass.kt` | Hero/supporting material weights; `SettingsScreen`'s inner box stops being glass; optional `RenderEffect` capture for the bar | Apple §12 |
| `ui/FloatingTabBar.kt` | Pill slide to `Motion.move`; icon pop off `bouncy`; per-item press state; haptic `SegmentTick` | Apple §1, §13; Emil press |
| `ui/MainActivity.kt` | Tab transition to `Motion.move` + `Ease.out` at 220/160; settings push and bar fade share one direction; visited-tab set for reveal | Apple §7; Emil duration |
| `ui/Screens.kt` | `TrendLine` entrance; `StageBar` segment stagger; ring centre text honours `fontScale`; scroll-edge scrim fades with scroll | Apple §8, §15; Emil "animate rarely" |
| `ui/SettingsScreen.kt` | Solid or clearly glassed panel (not 0.96 over aurora); "Saved, syncing" label swap crossfades with a 2px blur; `Slider` snapping haptic through the platform constant and its API floor (§6) | Apple §12; Emil blur-on-crossfade |
| `widgets/AeonWidgets.kt` | Out of scope for motion (Glance has no springs). Only the type tokens apply |  |

## 14. Current code, before and after

| Before | After | Why |
|---|---|---|
| `spring(dampingRatio = 0.45f, stiffness = 520f)` on the tab icon | `Motion.move`, bounce only on a real throw | 0.45 is a rubber band on a state change nobody threw |
| `tween(420, easing = FastOutSlowInEasing)` card reveal | `tween(220, easing = Ease.out)` | Ease-in-out starts slow, at the frame the user is watching |
| reveal re-runs on every tab switch | reveal on first visit per tab | Never animate something seen tens of times a day |
| `delay(idx * 55)` with 5 cards | 40ms, non-uniform, capped at 4 | 55 x 4 + 420 is 640ms of arriving content |
| `translationY = (1f - a.value) * 16.dp` | `* 8.dp` | 16dp reads as arriving from off-screen |
| `performHapticFeedback(HapticFeedbackType.LongPress)` on every click | `Confirm` / `SegmentTick` / none by action | Match the pattern to the physicality; over-feedback trains people to ignore it |
| tab bar slides down while settings slides in from the right | one direction for one push | Enter and exit along the same path |
| `SettingsScreen` background at `alpha = 0.96f` over the aurora | 1.0, or 0.88 with its own rim | A 4% window onto a moving backdrop reads as haze |
| `.glass(18.dp, C.Text, 0.05f)` error-log box inside a translucent screen | solid `C.Card` + hairline | Never stack a light translucent surface on another |
| every card at `body = 1f, sheen = 0.10f` | hero 1.15/0.14, supporting 0.85 | Material weight should encode hierarchy |
| `Row2(value, maxLines = 2)` | `maxLines = 1` | A value that wraps breaks the row's alignment |
| `(d.value * 0.20f).coerceIn(12f, 22f).sp` ring text | the same, multiplied by `LocalDensity.current.fontScale` | Respect the user's text size |
| skeleton static when motion is off | slow opacity crossfade | Reduced motion means gentler, not frozen |

## 15. Order of work

1. **Tokens and the press layer** (`Theme.kt`, `Components.kt`). Everything else reads the tokens,
   so this lands first and is verifiable on its own: tap a card, a tab, a button, and check the
   scale starts on touch-down and settles without overshoot.
2. **Screen transitions** (`MainActivity.kt`). One direction per push, 220/160, and the reveal fires
   once per tab. This is the change a user feels most, because it happens on every navigation.
3. **Material hierarchy** (`Glass.kt`, `SettingsScreen.kt`). Hero weight, the un-stacked error log,
   the settings panel's own material.
4. **Type and charts** (`Theme.kt`, `Screens.kt`). Tabular numerals, ring text at font scale, chart
   entrances.
5. **Optional, separate decision:** the `RenderEffect` capture for a true backdrop blur behind the
   bar. It is API 31+, it needs a pixel check on Parth's phone, and it should be one composable
   around the scroll content, not a change to every card.

Do not: add a third-party animation library; add bounce anywhere it was not thrown; animate the tab
transition, the press state or the row values with anything longer than 250ms; add a scrim to a
non-blocking panel; or pull `choreograph`, `improve-animations` or `review-animations` from the same
repository (see §1).

## 16. How to prove it

Every item here is a pixel claim, so each one is checked on a rendered frame, not in code review.

- Slow the emulator's animation scale and capture the press, the tab change and the card reveal.
  At 10x a 90ms press floor is visible as a held state; without it, a fast tap shows nothing. The
  capture has to land inside the transition, so tap and screenshot in one breath. A helper that
  settles for two seconds after the tap captures the end state at any scale and the frame then
  proves nothing: the first version of this item said 5x, was run through the settling helper, and
  its four stills came out identical. Use the clip as the second source, because it records at 1x
  and holds two to four frames of every transition.
- Frame-step the tab transition and confirm the outgoing screen's fade ends before the incoming
  screen's slide finishes.
- Confirm the reveal does not re-run: switch Today to Sleep and back, and check that Today's cards
  are already at full opacity. Check the positive case too, a frame caught in the first second
  after a cold launch, or the set proves only that the reveal is absent and not that it works.
- Count the cards on a 320x640 render and confirm the stagger total is under 400ms.
- With `fontScale` at 1.3, check that the ring centre text and its caption do not collide.
- With animations off in system settings, check the skeleton still moves (opacity) and nothing
  translates.
- On an API 28 or 29 image the save tick is a soft-key tap, not a confirm; on API 30 and up it is
  the confirm pattern. Both are correct, and the difference is the platform, not a bug.
