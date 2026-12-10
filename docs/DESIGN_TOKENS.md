# Design tokens

The app was improved one screen at a time, which is why it read as five screens that each got
better rather than one object. Tokens are the fix: a screen names a token, never a number.

All of them live in `app/src/main/java/app/helio/ui/Theme.kt`.

## Spacing — `Space`

One 4dp ladder. Nothing in a screen may be a raw dp.

| Token | Value | Job |
| --- | --- | --- |
| `xxs` | 2dp | inside a tight pair, such as a value and its unit |
| `xs` | 4dp | between a label and the thing it labels |
| `s` | 8dp | between lines in a group |
| `m` | 12dp | between a heading and its body |
| `l` | 16dp | between groups inside a card |
| `xl` | 20dp | the screen gutter and the card's own padding |
| `xxl` | 28dp | between two sections of a page |
| `cardPad` | 20dp | a card's inner padding |
| `cardGap` | 14dp | between two cards on a screen |
| `gutter` | 20dp | between a screen's edge and its content |
| `section` | 28dp | between two groups of cards |

The two 96dp bottom clearances are not spacing: they measure the floating bar.

## Type — `T`

| Token | Size / line | Job |
| --- | --- | --- |
| `display` | 34 / 40 bold | the page title, once per screen |
| `metric` | 38 / 44 bold | the one figure a card is about |
| `title` | 24 / 30 semibold | a card's own title when it carries a figure |
| `headline` | 17 / 23 semibold | a row's title |
| `body` | 15 / 22 | body text |
| `bodyStrong` | 15 / 21 semibold | a value in a row |
| `label` | 13 / 17 semibold | the quiet name of a card, sentence case |
| `caption` | 12 / 17 | the one line under a thing |
| `value` | 16 / 21 semibold, tabular | a number in a row |

The ladder matters more than any single size: a page title must be visibly bigger than a card
title, which must be visibly bigger than a value. When three sizes sit within a few points of each
other the eye has nothing to follow, and the screen reads flat.

## Radii — `Radius`

`card` 26, `control` 16, `media` 22, `capsule` 50. A radius that appears once is a screen inventing
its own shape.

## Surface weight — `Elev`

There is no drop shadow in this app. Weight is fill alpha, the light across the top edge, and the
rim.

| Token | Value | Job |
| --- | --- | --- |
| `cardSheen` | 0.10 | the light across a supporting card |
| `heroSheen` | 0.14 | the light across the card a screen is about |
| `cardBody` | 0.85 | fill alpha, supporting card |
| `heroBody` | 1.15 | fill alpha, hero card |

The rim (`C.RimTop`) is a glint, not a line. When every card carried a quarter-white rim the app
read as a wireframe: the line was doing the separating that space and weight should do.

## Colour roles — `C`

`Bg` ground, `Card` surface, `Text` primary, `TextSoft` secondary, `Dim` tertiary, `Teal` the one
accent and the only interactive colour, `Amber` a state that needs attention, `Red` a failure,
`Blue` a second series colour used only in data, never in chrome.

One accent. If a screen needs to say two things at once, size and weight say them; a second colour
is for a state, not for decoration.

## Motion — `Motion` and `Ease`

`move` for position and size, `press` for a tap, `sheet` for a thrown panel, `sweep` for a value
filling, `flick` only when a release carried momentum. Durations: `enterMs` 220, `exitMs` 160, and a
90ms press floor so a fast tap still shows its state. There is no ease-in: it delays the first
frame, which is the one the user is watching.

## The rule

A raw number in a screen is a bug. If a screen needs a size the ladder does not have, the ladder is
wrong, and the fix belongs in `Theme.kt` where every screen gets it.
