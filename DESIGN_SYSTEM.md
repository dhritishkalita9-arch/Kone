# BrutalVLC — Neo-Brutalist Visual Design System

Modeled after neo-brutalist component design principles (`neobrutalism.dev`, `neobrutalism.com`, `neobrutal-lib`) adapted for a touch-first mobile & tablet video player.

---

## 1. Core Structural Rules

| Token | Value | Rule |
|---|---|---|
| **Border Width (Library/UI)** | `2.5.dp` (chips/inputs), `3.0.dp` (cards, buttons, sheets, dialogs) | Pure solid `#000000` in Light Mode; crisp `#FFFFFF` (or `#FFE600`/`#2EFF9B` active) in AMOLED Dark Mode. |
| **Border Width (Player HUD)** | `2.0.dp` | High-contrast `#FFFFFF` or pop accent (`#FFE600`, `#2EFF9B`, `#FF5470`) over `#1A1A1A @ 88%`. |
| **Hard Offset Shadow** | `4.dp` X, `4.dp` Y, `0.dp` blur (`6.dp` for modal dialogs) | Drawn directly via `Canvas` / `drawBehind` as an unblurred solid rectangle. Zero Material `shadowElevation`. |
| **Corner Radius** | `0.dp` – `4.dp` maximum | Default `2.dp` on cards/buttons, `0.dp` on structural bars/sheets, `4.dp` max on tags/modals. No large pill shapes. |
| **Tactile Press Physics** | Translate `+3.dp` X, `+3.dp` Y; shadow collapses to `0.dp` | Triggered on pointer down (`MutableInteractionSource`) with `HapticFeedbackType.TextHandleMove` / clock-tick haptic. |

---

## 2. Dual-Surface Color Tokens

### 2.1 Library, Folders, Network & Settings — Light Mode
- **Canvas (`canvas`):** Warm Off-White `#F4F1EA`
- **Card Surface (`surface`):** Pure White `#FFFFFF`
- **Secondary Surface (`surfaceAlt`):** Sand `#E8E3D9`
- **Primary Ink (`ink`):** Pure Black `#000000`
- **Muted Ink (`inkMuted`):** Charcoal `#3A3A3A`
- **Border & Shadow (`border`, `shadow`):** Pure Black `#000000`

### 2.2 Library, Folders, Network & Settings — AMOLED Dark Mode
- **Canvas (`canvas`):** True AMOLED Black `#000000`
- **Card Surface (`surface`):** Deep Charcoal `#1E1E1E`
- **Secondary Surface (`surfaceAlt`):** Near-Black `#121212`
- **Primary Ink (`ink`):** Pure White `#FFFFFF`
- **Muted Ink (`inkMuted`):** Light Slate `#BDBDBD`
- **Border (`border`):** High-Contrast White `#FFFFFF`
- **Hard Shadow (`shadow`):** `#3A3A3A` on dark cards (visible against `#000000` AMOLED canvas), `#FFFFFF` on featured hero cards, `#000000` inside pop-accented banners.

### 2.3 Pop Accents (Shared Across Light, Dark & HUD)
- **Acid Yellow (`AccentYellow`):** `#FFE600` (primary action CTA, active tabs, speed badge, primary seek fill) — ink `#000000`
- **Electric Mint (`AccentMint`):** `#2EFF9B` (playing/active state, HW+ decoder badge, voice boost ON, brightness indicator) — ink `#000000`
- **Punch Pink (`AccentPink`):** `#FF5470` (delete/hide/error, A-B loop marker, >100% volume boost warning zone, lock badge) — ink `#000000`
- **Boost Orange (`AccentOrange`):** `#FF8A00` (101–150% volume boost gradient transition)

### 2.4 In-Video Player HUD Overlay — Always Dark Neo-Brutalism
- **HUD Surface:** `#1A1A1A` at `88%` alpha (`Color(0xE01A1A1A)`)
- **HUD Sheet Surface:** `#121212` at `96%` alpha (`Color(0xF5121212)`)
- **HUD Border:** `2.dp` `#FFFFFF` (or `#FFE600`/`#2EFF9B`/`#FF5470` when active)
- **HUD Hard Shadow:** `4.dp` X, `4.dp` Y `#000000` (`0.dp` blur)
- **HUD Scrim:** Subtle top/bottom gradient only behind controls (`#000000` at 0% -> 45%), leaving the video frame crisp.

---

## 3. Typography (`ui/theme/Type.kt`)

- **Display / Headings / Buttons (`DisplayFontFamily`):** `Space Grotesk` (`Regular`, `Medium`, `Bold`) — tight geometric tracking (`-0.02em` on headlines, `+0.04em` on uppercase labels/buttons).
- **Technical Metrics / Timestamps (`MonoFontFamily`):** `JetBrains Mono` (`Regular`, `Bold`) — used for `00:42:18 / 01:54:00`, speed chips (`1.50x`, `2.00x >>`), codec tags (`MKV`, `HEVC`, `10-BIT`, `AAC 5.1`), zoom `%`, and volume/brightness `%`.

---

## 4. Core Reusable Primitives (`ui/theme/Components.kt` & `Modifiers.kt`)

- `Modifier.neoBrutalBox(...)`: Renders the unblurred hard offset shadow behind, clipped sharp surface fill, and crisp solid stroke border on top, animating/snapping `+3.dp` translation on press.
- `NeoCard`: Clickable or static sharp-cornered slab (`2.dp` radius, `3.dp` border, `4.dp` shadow).
- `NeoButton`: High-contrast tactile CTA with icon + bold `Space Grotesk` label and press physics.
- `NeoChip`: Compact badge or toggleable filter/speed/track pill (`2.dp` radius, `2.dp`–`2.5.dp` border, `2.dp`–`3.dp` shadow when interactive).
- `NeoSlider`: Chunky `12.dp` rectangular track with `2.5.dp` border, solid accent progress fill, optional chapter tick marks & A-B loop range highlight, and `20.dp × 26.dp` rectangular thumb with hard `2.dp` shadow.
- `NeoBottomSheet` & `NeoDialog`: Zero-blur modal containers with `3.dp` border, `4.dp`–`6.dp` hard offset shadow, and header bar.
