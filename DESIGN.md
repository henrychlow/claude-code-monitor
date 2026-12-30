---
name: Claude Pulse
description: Minimalist Liquid Glass Android control plane for remote Claude Code sessions — rim-lit glass over a slow aurora.
colors:
  midnight-ink: "#070A12"
  night-panel: "#101522"
  panel-raised: "#171D2C"
  signal-blue: "#7FB3FF"
  iris-haze: "#B69CFF"
  aurora-mint: "#6EE7D8"
  soft-coral: "#FF9C9C"
  moon-white: "#F1F4FA"
  slate-mist: "#A8B4C9"
  glass-rim: "#33FFFFFF"
  glass-card-underlay: "#75070A12"
  glass-dark-top: "#B8101726"
  glass-dark-bottom: "#8F101726"
  glass-divider: "#24FFFFFF"
  header-scrim: "#D9080C16"
  warm-amber: "#FFD98A"
  on-accent: "#08101F"
typography:
  display:
    fontFamily: "Roboto / platform sans"
    fontSize: "22sp"
    fontWeight: 600
  headline:
    fontFamily: "Roboto / platform sans"
    fontSize: "20sp"
    fontWeight: 600
  title:
    fontFamily: "Roboto / platform sans"
    fontSize: "16sp"
    fontWeight: 600
  body:
    fontFamily: "Roboto / platform sans"
    fontSize: "13sp"
    fontWeight: 400
  body-strong:
    fontFamily: "Roboto / platform sans"
    fontSize: "14sp"
    fontWeight: 600
  label:
    fontFamily: "Roboto / platform sans"
    fontSize: "12sp"
    fontWeight: 500
  micro:
    fontFamily: "Roboto / platform sans"
    fontSize: "11sp"
    fontWeight: 400
  code:
    fontFamily: "monospace / platform"
    fontSize: "12sp"
    fontWeight: 400
rounded:
  sm: "10dp"
  md: "12dp"
  lg: "16dp"
  xl: "18dp"
  xxl: "22dp"
  full: "999dp"
spacing:
  tight: "4dp"
  row-gap: "8dp"
  item-gap: "12dp"
  card-pad: "16dp"
  gutter: "20dp"
components:
  button-primary:
    backgroundColor: "{colors.signal-blue}"
    textColor: "{colors.midnight-ink}"
    typography: "{typography.label}"
    rounded: "{rounded.xl}"
    padding: "18dp 12dp"
    height: "48dp"
  button-secondary:
    backgroundColor: "#1AFFFFFF"
    textColor: "{colors.moon-white}"
    typography: "{typography.label}"
    rounded: "{rounded.xl}"
    padding: "18dp 12dp"
    height: "48dp"
  button-danger:
    backgroundColor: "#38FF9C9C"
    textColor: "{colors.soft-coral}"
    typography: "{typography.label}"
    rounded: "{rounded.xl}"
    padding: "18dp 12dp"
    height: "48dp"
  button-text:
    backgroundColor: "#00000000"
    textColor: "{colors.slate-mist}"
    typography: "{typography.label}"
    rounded: "{rounded.sm}"
    padding: "10dp 8dp"
    height: "48dp"
  card-glass:
    backgroundColor: "#1EFFFFFF"
    textColor: "{colors.moon-white}"
    rounded: "{rounded.xxl}"
    padding: "16dp"
  field-glass:
    backgroundColor: "#12FFFFFF"
    textColor: "{colors.moon-white}"
    typography: "{typography.body}"
    rounded: "{rounded.lg}"
    padding: "14dp"
    height: "56dp"
  prompt-bubble:
    backgroundColor: "#2BFFFFFF"
    textColor: "{colors.moon-white}"
    typography: "{typography.body}"
    rounded: "{rounded.xl}"
    padding: "14dp 10dp"
  progress-liquid:
    backgroundColor: "#1AFFFFFF"
    rounded: "{rounded.full}"
    height: "6dp"
---

# Design System: Claude Pulse

## Overview

**Creative North Star: "Night Observatory"**

Claude Pulse is a quiet instrument you check at night, on the move, while your Mac keeps working. The interface is a stack of frosted glass panels floating over a slow aurora in deep midnight ink — calm, translucent, quietly alert. Depth comes from light catching glass edges, never from shadows: each panel has a translucent white fill gradient, a brighter top specular line, and a gradient rim border that brightens toward the lit corners.

The mood is calm and translucent. Signal Blue is the single accent for primary actions and working state, Iris Haze partners it in gradients, and Aurora Mint is reserved for live/connected indicators and affirmative success status. Soft Coral is the only alarm colour: pending permission, "needs you", errors, deny. Everything else is moon-white text and slate-mist secondaries on dark glass.

Confirmed anti-references: neon cyberpunk, cartoon or game-style UI, Material purple category defaults, and soft drop shadows.

**Key Characteristics:**
- Rim-lit translucent glass panels, zero drop shadows
- Deep midnight base with a slow drifting blue/violet/teal aurora
- One accent (Signal Blue), mint for live, coral for urgency only
- Flat, typographic hierarchy with platform sans + monospace for paths, commands, results
- Restrained motion: spring press feedback, staggered prompt reveal, fade-through navigation

## Colors

A dark, low-saturation glass palette with one blue accent and two semantic signals.

### Primary
- **Signal Blue** (#7FB3FF): primary buttons, working status, focus rings, progress fill start, selected option tint, "show" text action.
- **Iris Haze** (#B69CFF): second stop of primary gradients and accent for question headlines.

### Tertiary
- **Aurora Mint** (#6EE7D8): live/connected indicator dots and affirmative success status ("Connection OK", "Monitoring on"); also present as one low-alpha ambient blob in the aurora backdrop.

### Neutral
- **Midnight Ink** (#070A12): app background behind the aurora.
- **Night Panel** (#101522): Material surface role and dialog/card fallback.
- **Panel Raised** (#171D2C): inline field fills and chips.
- **Moon White** (#F1F4FA): primary text and icons.
- **Slate Mist** (#A8B4C9): secondary text, labels, placeholders, idle status.
- **Glass Rim** (#33FFFFFF, gradient 0.36→0.16): card and button borders.
- **Glass Dark** (#B8101726 → #8F101726): translucent dark glass surface for the metrics card and bottom composer dock.
- **Glass Card Underlay** (#75070A12): dark underlay drawn beneath every glass fill so cards stay legible over bright aurora patches.
- **Glass Divider** (#24FFFFFF): hairline contrast between metrics stats and context bar.
- **Header Scrim** (#D9080C16 → #59080C16 → transparent): top-bar protection gradient behind titles and status pills.
- **Warm Amber** (#FFD98A): warm stop in the sheet's chromatic sweep rim only.
- **On Accent** (#08101F): text on Signal Blue/Iris Haze primary buttons.

### Named Rules
**The One Accent Rule.** In UI, Signal Blue (with Iris Haze only in gradients) is the only decorative colour; Aurora Mint is reserved for live/connected state and affirmative success, Soft Coral for urgency and errors — never decoration. The low-alpha six-blob aurora field is ambient backdrop light, not a UI accent.

**The Glass Over Ink Rule.** Dark surfaces are `Midnight Ink` plus the aurora; panels are translucent white gradients (11.5% → 4.5%, strong 17% → 7%), never opaque fills.

**The Refraction Rule.** A moving glass surface shows what's behind it through a blurred, refracted copy (slightly magnified below API 33, edge-refracted on API 33+) pinned to screen space — never a flat opaque fill.

## Typography

**Display / Body / Label-Mono Fonts:** Roboto (Compose platform default) for all UI text; platform monospace for file paths, commands, tool input and results only — never as decoration.

### Hierarchy
- **Display** (22sp, 600): Sessions screen title.
- **Headline** (20sp, 600; session title 18sp, 600): screen headers and the session title above its `~` path.
- **Title** (16sp, 600): card headings ("Permission requested", "Question", "Activity") and session card titles.
- **Body / Body-strong** (13sp, 400; 14sp, 600): prompt bubbles, option labels, expanded thoughts and replies; stat values use body-strong.
- **Label** (12sp, 500): buttons, status labels, secondary actions.
- **Micro** (11sp, 400): paths, timestamps, expiry, feedback lines, context captions.
- **Code** (12sp monospace): tool input JSON, tool results, commands, queued prompt text.

## Layout

A three-line grid keeps every screen uniform: **line 1** is the 20dp screen gutter (`Gutter`), **line 2** is the 16dp card content line (`CardPad` = gutter + 16dp), **line 3** is the trailing 20dp gutter for right-aligned status and numbers.

- Screen headers use one shared 64dp minimum row (`HeaderHeight`) padded 20dp horizontally with Back/Archive/actions on line 1 (text actions align their text to the 20dp gutter); no heavy app bars. Header rows grow with large font scales so two-line headers never clip. Cards scroll beneath the `HeaderScrim` and fade under it instead of clipping at a hard header edge. The session opens as a rounded-top liquid-glass sheet (36dp top corners) with a plain grabber bar centred at the top — no glass container; drag the header/notch down past 72dp or flick faster than 220dp/s (or tap the notch) to return to the screen it was opened from. On tablets/foldables the sheet is capped at `SheetMaxWidth` (720dp) and centred; list and settings content are capped at `ContentMaxWidth` (720dp).
- Lists use 20dp horizontal content padding and 12dp gaps (`ItemGap`); inner rows use 8dp (`RowGap`) and tight clusters 4dp (`TightGap`). Radii are `sm` 10dp, `md` 12dp, `lg` 16dp, `xl` 18dp, `xxl` 22dp, sheet 36dp.
- Edge-to-edge: root applies `statusBarsPadding()`; prompt bar applies `navigationBarsPadding()` + `imePadding()` and collapses its helper line and queue depth in landscape/small height with the IME; empty/loading/error states scroll when space is tight. Cards are full width within the gutter. Button and text-action labels wrap at large font scales instead of truncating.
- All touch targets are at least 48×48dp (text actions included); buttons default to 48dp height.

## Elevation & Depth

**No drop shadows.** Depth is purely rim-lit glass over the aurora:
- **Surface fill**: `GlassCardUnderlay` (#75070A12) beneath a vertical white gradient 11.5% → 4.5% (normal) / 17% → 7% (`strong` for pending cards and prompt bubbles).
- **Rim**: 1dp linear-gradient border white 0.36 → 0.07 → 0.05 → 0.16, brightening to 0.52/0.28 for strong surfaces, drawn inset by half its stroke so the shape clip never halves it. Focus rings are 2.5dp Signal Blue, also drawn inset so the full ring is visible.
- **Specular**: surfaces draw their fill and a directional gradient rim (linear, top-left bright → bottom-right faint) through `drawWithCache` (brushes built once per size), plus a clipped 1dp top-edge specular line — no thick uniform frame. The prompt pill adds a slightly brighter fill and faint chromatic rim; the sheet adds a 10% radial top-left sheen, a 5dp inner glow at 4.5%, a 1dp directional white rim (0.50 → 0.06 → 0.16), a 1.1dp chromatic sweep rim (Signal Blue → Iris Haze → warm amber → Aurora Mint → white at ~40–60%), a 55% top hairline and AGSL edge refraction on API 33+.
- **Header protection**: every screen header sits on a `HeaderScrim` gradient so titles and status pills stay legible over bright aurora patches; scrolling content passes beneath it and fades instead of clipping.
- **Backdrop depth**: the aurora is a low-frequency ambient light field (six large drifting radial blobs: blue, violet, mint, sky, magenta, warm) giving glass surfaces tonal variation to refract.
- **Backdrop**: `AuroraBackground` — six large radial blobs drifting on a 20s loop over `#070A12`: blue `#335B7CFF` (20%), violet `#2A8E6BFF` (16%), mint `#252DD4BF` (15%), sky `#1F7FB3FF` (12%), magenta `#1AC06BFF` (10%), warm `#13FFD98A` (7.5%), with a soft vertical vignette `#33000000` → transparent → `#66000000`.

## Shapes

Generously rounded, capsule-leaning forms: buttons and prompt bubbles 18dp, cards 22dp, activity rows and fields 16dp, small chips/text targets 10–12dp, status dots and icon buttons full circle. Prompt bar has 22dp top corners and bleeds to the bottom edge. Borders are always 1dp gradient rims; no hard or one-sided borders.

## Components

**Buttons.** Pill-rounded glass controls with spring press (scale 0.94) and glow. Primary: Signal Blue → Iris Haze gradient, Midnight Ink text, white rim; Secondary: translucent white fill, Moon White text; Danger: coral-tinted fill, Soft Coral text with coral rim. All 48dp min height, labels use the 12sp/500 Label token and wrap rather than truncate, disabled via reduced alpha (text 0.4–0.55).

**Text actions.** `GlassTextButton` — Slate Mist or Signal Blue label, 48dp touch target, press scale 0.93 with subtle white wash; used for Back, Show/Hide, Expand all, queue remove; labels wrap at large font scales. Queue remove and expand chevrons are drawn vector icons, not text glyphs.

**Glass cards.** 22dp `GlassSurface` with 16dp inner padding and 12dp vertical rhythm; `strong = true` for anything requiring an answer (pending permission with Soft Coral headline, pending question with Iris Haze headline).

**Bottom composer.** A cohesive dark frosted dock (`GlassSurface(dark = true)`, top corners 22dp) holding queued prompts, the glass prompt field, a clearly differentiated Send (primary gradient when enabled; neutral translucent glass with muted text when disabled) and a legible 12sp helper/feedback line.

**Inputs.** `OutlinedTextField` with transparent glass fill (7% focus / 5.5% rest), 16dp radius, Signal Blue focus rim, Slate Mist label, single-line for URL and token.

**Prompt bubbles & activity rows.** User prompts are right-aligned `strong` glass bubbles with the prompt text and an Expand all/Collapse all text action beneath. Activity rows (Thinking, tool name, result, claude) are collapsed by default and hidden until their prompt's Expand all; revealed rows unfurl staggered (28ms steps, capped 220ms), display monospace for tool/result and italic for thinking, with a drawn chevron rotating from right to down. Individual rows can be collapsed.

**Metrics card.** Translucent dark glass (`GlassSurface(dark = true)`) with an inner top highlight, a 1dp `GlassDivider` between the four token stats and the context bar, and tabular numerals (`tnum`) on values and percentages.

**Liquid progress.** 6dp capsule track (white 10%) with Signal Blue → Iris Haze fill animated by spring and a slow 2.8s white sheen sweep; used for session context fill.

**Navigation.** `AnimatedContent` between office, settings and archive, with the session as an overlay sheet: opening a session slides a rounded liquid-glass sheet up from the bottom edge like the iOS notification sheet (spring, damping 0.86 / stiffness 380) over the real home screen, which stays full-size and undimmed underneath; the sheet's own backdrop is a heavily blurred (30dp) copy of the home screen pinned to screen space and counter-translated under a light 30–40% frosted midnight tint (1.015× on API < 33, or 1× with AGSL edge refraction on API 33+), so the home list and aurora show clearly through the glass and shift gently as the sheet moves; corners are 36dp rounded with a flowing soft edge — layered inner-glow strokes (5dp at 4.5% down to a 1dp directional rim at 50%), a 1.1dp chromatic sweep-gradient rim (signal blue → iris haze → warm amber → aurora mint → bright white) echoing iOS control-center glass, a glossy top-left radial sheen (10%) and a 55% top highlight; dragging the header or top-centre grabber pulls the sheet down the full height of the screen, progressively revealing the identical home screen beneath, with drag velocity sampled from recent movement and clamped so the sheet never lifts above the top edge; settings slides/fades up; archive slides from the right; exits fade/scale out faster than entrances (180ms vs 260–400ms). System Back (and the notch/header pull) closes a session sheet back to the screen it was opened from (home, archive or settings, including notification deep links); Back on archive/settings returns to the office.

**Motion grammar.** Quick feedback 140ms, standard state change 260ms, authored entrance 400ms; arrivals use cubic-bezier(0.2, 0, 0, 1), exits cubic-bezier(0.4, 0, 1, 1); press feedback uses springs (damping 0.45–0.55, stiffness 620–750); sheet/pull springs use damping 0.86 / stiffness 380 and close animation starts from the drag's release velocity. Stagger uses 28ms steps capped at 220ms. Authored focal moment: a prompt's steps unfurl from the prompt bubble on Expand all; the home card stagger plays once per app session and never delays cards scrolled into view. When Android's animation scale is 0 ("Remove animations"), aurora, sheen, pulses, slides and springs collapse to static or short fades while state and colour feedback remain; the sheet opens static and fades out instead of vanishing.

## Do's and Don'ts

### Do:
- **Do** keep every glass surface rim-lit with the 1dp gradient border and top specular line, on the deep midnight + aurora backdrop.
- **Do** align screens to the 20dp gutter, 16dp card content line and right gutter; keep 48dp minimum touch targets.
- **Do** use only Signal Blue/Iris Haze for primary actions and working state, Aurora Mint for live, Soft Coral for errors/needs-you.
- **Do** use monospace only for paths, commands, tool input and results.
- **Do** honour system Remove animations with a static/fade alternative while keeping state feedback legible.

### Don't:
- **Don't** add drop shadows, elevated Material surfaces, or opaque cards over the aurora.
- **Don't** introduce neon cyberpunk palettes, cartoon/game characters, or Material purple defaults.
- **Don't** use Aurora Mint or Soft Coral for decoration, or gradient text.
- **Don't** show activity rows under a prompt before the user presses that prompt's Expand all.
- **Don't** hardcode raw hex values in screens — use the Glass tokens/colour roles above.
