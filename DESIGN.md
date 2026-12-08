# Smart Battery Alert Pro — DESIGN.md

> Complete design specification for every screen of Smart Battery Alert Pro
> (user app `com.smartbattery.alert`) and SBA Admin (`com.smartbattery.admin`).
> Purpose: any AI (or developer) reading this file alone must be able to
> rebuild the design faithfully — layout, colours, typography, exact text,
> components and behaviour.
>
> **Sources:** the 25 design mockups in `~/workspace/your_files/sba-ui-designs/`
> (`00_Full_UI_Overview.png`, `01`–`24`), and the current Compose code in
> `app/src/main/java/com/smartbattery/alert/ui/` (`Design.kt`, `Color.kt`,
> `Theme.kt`, `Type.kt`, `components/`, `screens/`), `app/src/main/res/values/`
> (`colors.xml`, `strings.xml`), and the `admin/` module.
>
> **Status labels used on every screen:**
> - **✅ IN APP** — the screen exists in the current code.
> - **🟡 PARTIAL** — the feature exists in the app, but not as the separate
>   screen the design shows (usually folded into `SettingsScreen`).
> - **❌ DESIGN ONLY** — mockup only; no such screen or feature exists in
>   the app. Do not assume it is implemented.
>
> **Honesty rule:** every hex and every string below comes from a named
> source (code file or PNG). Where a value can only be read off a PNG
> (no code value exists), it is marked **"PNG অনুযায়ী আনুমানিক"**
> (approximate, from the PNG). No invented numbers or colours are used.
>
> **Version note:** the design mockups say "Version 2.0.0" everywhere.
> The actual built app is `versionCode 7 / versionName "0000000001"`
> (`app/build.gradle.kts`); SBA Admin is `versionCode 1 / versionName "1.0"`.
> The "2.0.0" in the mockups is a design label, not the shipped version.

---

## 1. Global Design System

### 1.1 Colour palette

Two palettes exist in the repo. **The Compose palette (`Color.kt`) is the
live one** — the app UI is built from it. The XML palette (`colors.xml`)
is stale/legacy and is **not** used by the Compose screens.

**Live palette — `app/src/main/java/com/smartbattery/alert/ui/theme/Color.kt`**
(also `admin/.../ui/theme/Color.kt`, which uses the older grey values):

| Token | Hex | Role |
|---|---|---|
| `BackgroundDark` | `#04140B` | App background — very dark black-green |
| `CardDark` | `#0B2A17` | Card / surface background — dark green |
| `ElectricGreen` | `#00E676` | Primary accent — buttons, ring, active states, links |
| `GlowGreen` | `#22C55E` | Ring gradient + glow |
| `SoftGreen` | `#4ADE80` | Ring gradient (light end) |
| `RingTrack` | `#14532D` | Battery-ring background track |
| `AccentBlue` | `#2196F3` | Secondary accent (admin theme `secondary`; unused in user-app screens) |
| `TextPrimary` | `#F2F2F2` | Primary text (near-white) |
| `TextSecondary` | `#9AA0A6` | Secondary / muted text |
| `DangerRed` | `#FF5252` | Danger — stop-alarm button, overheat warning, error text |

**Legacy XML palette — `app/src/main/res/values/colors.xml` (NOT live in Compose):**

| Name | Hex |
|---|---|
| `background_dark` | `#101114` |
| `card_dark` | `#1D2026` |
| `electric_green` | `#00E676` |
| `accent_blue` | `#2196F3` |
| `text_primary` | `#F2F2F2` |
| `text_secondary` | `#9AA0A6` |

> ⚠️ **Discrepancy:** `colors.xml` says background `#101114` / card
> `#1D2026` (grey-blue), while `Color.kt` says `#04140B` / `#0B2A17`
> (black-green). The Compose screens use `Color.kt`. The admin module
> still uses the grey values (`#101114` / `#1D2026`) in its own
> `Color.kt` and `colors.xml`. The widget (`res/layout/widget_battery.xml`)
> also uses the grey values: background `#1D2026`, percent `#F2F2F2`,
> status `#00E676`.

**Material 3 scheme — `ui/theme/Theme.kt` (dark only, no light theme):**

| Slot | Value |
|---|---|
| `primary` | `ElectricGreen` `#00E676` |
| `secondary` | `SoftGreen` `#4ADE80` |
| `background` | `BackgroundDark` `#04140B` |
| `surface` | `CardDark` `#0B2A17` |
| `onPrimary` / `onSecondary` | `BackgroundDark` `#04140B` (dark text on green) |
| `onBackground` / `onSurface` | `TextPrimary` `#F2F2F2` |

**Admin theme — `admin/.../ui/theme/Theme.kt`:** same structure, but
`background #101114`, `surface #1D2026`, `secondary AccentBlue #2196F3`,
`onSecondary TextPrimary #F2F2F2`. No custom typography (Material defaults).

**Glow / border treatment (from `Design.kt` + PNGs):**
- Cards: 1 dp border, `ElectricGreen` at 35% alpha
  (`ElectricGreen.copy(alpha = 0.35f)`), corner radius 16 dp.
- Battery ring: gradient sweep (`SoftGreen → ElectricGreen → GlowGreen →
  SoftGreen`), arc stroke 18 dp with round caps, plus a wider (44 dp)
  copy of the same arc at 18% alpha behind it as the glow; dark track
  (`RingTrack`) 18 dp full circle underneath.
- Screen edges in the PNGs show a soft green outer glow around the whole
  phone frame — "PNG অনুযায়ী আনুমানিক": a green rim light, not a coded
  value; do not treat it as a layout element.
- Backgrounds in the PNGs are not flat: dark green with soft radial
  light / leaf shapes behind the hero icon. In code the background is
  flat `BackgroundDark #04140B`. The PNG decoration is illustrative.

### 1.2 Typography

**Code — `ui/theme/Type.kt`** (`FontFamily.Default`, no custom font —
Bengali renders in the system default font):

| Style | Weight | Size | Line height |
|---|---|---|---|
| `displayLarge` | Bold | 64 sp | 68 sp |
| `titleLarge` | SemiBold | 24 sp | — |
| `titleMedium` | SemiBold | 16 sp | — |
| `bodyMedium` | Normal | 14 sp | — |
| `labelMedium` | Medium | 12 sp | — |

Other sizes used inline in code (not in `Type.kt`):
- `headlineSmall` (Material default, ~24 sp) — dashboard status line
  ("চার্জ হচ্ছে" etc.).
- Alarm screen title: 44 sp; alarm message: 24 sp; alarm stop button
  text: 28 sp (`AlarmActivity.kt`).
- Disabled screen title: 32 sp (`DisabledScreen.kt`).
- Admin title "SBA Admin": 28 sp (`admin/MainActivity.kt`).

**PNG-only screens:** headings look ~20–24 sp bold white, body ~13–15 sp
grey-white, small captions ~11–12 sp — "PNG অনুযায়ী আনুমানিক", no code
value exists for those screens.

**Numbers are Bengali digits in the app.** All percentages, times,
temperatures and voltages shown to the user are converted with
`toBengaliDigits()` (`BengaliDigits.kt`): e.g. `78%` is rendered `৭৮%`,
`34°C` as `৩৪°C`, `1h 12m` as `~১ ঘণ্টা ১২ মিনিট`. The design PNGs show
Western digits (`78%`, `34°C`, `856 mA`, `Dec 8, 2026`); the app shows
Bengali digits and Bengali text instead. A rebuild must keep Bengali
digits for every user-facing number.

### 1.3 Buttons

From `ui/components/Design.kt`:

| Component | Spec (code) |
|---|---|
| **`GreenButton`** (primary) | Full width, height 56 dp (alarm screen: 72 dp), corner radius 28 dp (full pill), fill `ElectricGreen #00E676`, text black, bold, 18 sp (dashboard action buttons: 15 sp). Disabled: fill `ElectricGreen` at 35% alpha, text black at 50% alpha. Danger variant: fill `DangerRed #FF5252`, text white. |
| **`GreenOutlineButton`** (secondary) | Full width, height 56 dp, radius 28 dp, 1.5 dp `ElectricGreen` border, transparent fill, text `ElectricGreen`, bold, 18 sp. |
| **Small mode buttons** (`SettingsScreen.ModeRow`) | `OutlinedButton`, min height 48 dp, label "চালু আছে" (selected, disabled) / "ব্যবহার করো" (unselected). |
| **Plain `Button` / `OutlinedButton`** | Used inside Settings cards and dialogs (e.g. "সেভ করো", "আপডেট চেক করো", update dialog "ডাউনলোড ও ইনস্টল করো" / "পরে"), min height 56 dp, default Material 3 green-on-dark styling from the theme. |

### 1.4 Cards

| Component | Spec (code) |
|---|---|
| **`GlowCard`** (`Design.kt`) | Full width, `CardDark #0B2A17`, 1 dp `ElectricGreen` 35% border, radius 16 dp, inner padding 16 dp, children spaced 8 dp apart. Used for dashboard info card, estimate card, history rows, setup checklist rows, stop-app card. |
| **Settings cards** (`SettingsScreen.kt`) | Same look, written inline: `CardDark` surface, 1 dp `ElectricGreen` 35% border, radius 16 dp, padding 16 dp, spacing 8 dp. |
| **Stat card** (dashboard) | `CardDark`, 1 dp `ElectricGreen` 35% border, radius 16 dp, padding 12 dp, centred: label (`labelMedium`, 70% white) on top, value (`titleMedium`, `ElectricGreen`) below, 4 dp apart. Three cards in a row, equal weight, 8 dp gaps. |
| **History row card** | `GlowCard` containing a 48 dp green rounded-square bolt icon (`BoltIcon`: `ElectricGreen` fill, radius 12 dp, black bolt drawn on Canvas, 28 dp) + date / time / `% → % · duration` text. |
| **Guide card** | Plain `Card` with `surface` colour, padding 16 dp, title (`titleMedium`) + body (`bodyMedium`), 6 dp apart. |

### 1.5 Switches, rows, inputs

- **Switch:** Material 3 `Switch`, default theme colours (green when on).
  Rows are full width, min height 56 dp, label left (`weight(1f)`),
  switch right. When a child switch depends on a parent toggle, it is
  disabled (`enabled = false`) while the parent is off.
- **Settings search field:** `OutlinedTextField`, full width, single line,
  label "সেটিংস খুঁজো — যেমন WiFi, ৮৫%". Typing filters the cards below
  (Bengali digits in the query are normalised to ASCII, so "৮৫%" matches
  "85"). No match shows: "কিছু পাওয়া যায়নি — অন্য শব্দ লিখে দেখো।"
- **Custom % field:** `OutlinedTextField`, numeric keyboard, digits only,
  max 3 chars, label "কাস্টম %", next to a "সেভ করো" button (min 56 dp).
- **Text field (admin):** `OutlinedTextField`, full width, with label;
  the secret field uses `PasswordVisualTransformation` (dots).

### 1.6 Bottom navigation — ✅ IN APP

`MainActivity.kt` — 4 tabs, shown on Dashboard / History / Guide /
Settings only (hidden on Setup and on the Disabled screen). Row, full
width, `surface` (`CardDark`) background, vertical padding 8 dp,
`Arrangement.SpaceEvenly`. Each tab: 24 dp Canvas-drawn glyph
(`NavGlyph` in `Design.kt` — the project has **no icon pack**; every
glyph is drawn with Canvas paths) above a label (`labelSmall`).

| Tab | Glyph | Label | Active colour | Inactive colour |
|---|---|---|---|---|
| Home | House outline | "হোম" | `ElectricGreen #00E676` | `onSurfaceVariant` (grey) |
| History | Clock (circle + 2 hands) | "ইতিহাস" | `ElectricGreen` | grey |
| Guide | Open book | "গাইড" | `ElectricGreen` | grey |
| Settings | 3 sliders with knobs | "সেটিংস" | `ElectricGreen` | grey |

> ⚠️ **Discrepancy:** the design PNG (05) shows the 4th tab as
> **"Analytics"**; the app has no analytics screen, so **Guide** takes
> its place (comment in `Design.kt` and `MainActivity.kt`). The PNG also
> shows a crown icon + settings gear in the dashboard header; the app
> dashboard header is plain text only.

### 1.7 Icons

The project has **no icon pack / no drawable icons**. All glyphs are
drawn in code with Canvas (`Design.kt`): `ShieldCheckIcon` (96 dp shield
+ check, green outline with 25% glow stroke), `BoltIcon` (48 dp green
square + black bolt), `NavGlyph` (24 dp tab glyphs). The PNG mockups show
rich coloured illustrations (battery with sunglasses + red cape,
thermometer, speaker, Wi-Fi arcs, rocket, crown, padlock) — those are
**illustrations in the mockups only**; a rebuild from code uses the
Canvas glyphs above, or must draw new equivalents. Do not expect image
assets in the repo.

### 1.8 App-wide behaviour notes (apply to all screens)

- **Language:** UI text is Bengali (with a few English words: "Smart
  Event Mode", "WiFi", "Default", "HyperOS / MIUI"). No language switcher
  exists in the app (see §18).
- **Theme:** dark only. No light/AMOLED switch exists in the app.
- **Scrolling:** every screen is a vertically scrolling `Column`
  (16 dp page padding, 12 dp spacing between sections) except the
  Alarm and Disabled screens, which are centred non-scrolling columns.
- **Loading state:** while `setupDone` is still loading, the app shows a
  centred `CircularProgressIndicator` (no splash branding).
- **First-launch flow (code):** Setup checklist → Dashboard. There is no
  splash screen and no onboarding carousel in the app.
- **Kill switch:** if Firebase `smartbattery/status.enabled == false`,
  the whole app is replaced by the Disabled screen (§26), whatever
  screen was open.

---

## 2. Splash Screen — ❌ DESIGN ONLY

**Source:** `01_Splash_Screen.png` (+ `00` overview, top-left).

**Purpose:** brand moment while the app starts; shows the app identity
and a loading bar.

**Layout (top → bottom):**
1. Status bar (time / signal / battery — system, not app UI).
2. Large hero illustration, centred, upper half: green battery with a
   white lightning bolt, glowing green rings underneath, soft green
   leaf/light shapes behind — "PNG অনুযায়ী আনুমানিক" illustration.
3. Title, centred, two lines: "Smart" (white, bold, ~28 sp) /
   "Battery Alert Pro" (`ElectricGreen #00E676`, bold, ~28 sp).
4. Tagline, centred, white/light grey, ~14 sp: "Monitor • Protect • Save Battery".
5. "Version 2.0.0" — white/light grey, ~13 sp, centred.
6. Loading bar near the bottom: thin rounded track (dark grey-green)
   with a bright-green fill at roughly 40–50% — "PNG অনুযায়ী আনুমানিক".

**Colours:** background near-black green (code equivalent
`BackgroundDark #04140B`); accent `ElectricGreen #00E676`; text
`TextPrimary #F2F2F2`.

**Behaviour:** static; disappears when loading finishes. No buttons, no
tap action.

**App reality:** ❌ **No splash screen exists in the code.**
`MainActivity` shows only a centred `CircularProgressIndicator` while
settings load, then goes straight to Setup or Dashboard. If this screen
is built, it is new work.

---

## 3. Onboarding Screen — ❌ DESIGN ONLY

**Source:** `02_Onboarding_Screen.png`.

**Purpose:** first-run welcome; one friendly slide explaining the app.

**Layout (top → bottom):**
1. Hero illustration, centred, upper half: smiling green battery
   character wearing black sunglasses and a red cape, giving a thumbs-up
   — "PNG অনুযায়ী আনুমানিক" illustration.
2. Title, centred: "Smart Battery" (white) / "Alert Pro" (`ElectricGreen`),
   bold, ~26–28 sp.
3. Subtitle, centred, light grey, ~14 sp: "Get smart alerts and keep your battery safe!"
4. Page dots, centred: 3 dots, first one green/active, others grey —
   "PNG অনুযায়ী আনুমানিক".
5. "Next →" pill button, bottom-right: green fill (`ElectricGreen`),
   black bold text, pill radius — the `GreenButton` style at smaller
   width (not full width).

**Behaviour:** "Next →" advances to the next onboarding page
(Protection Overview, §4). Dots show page position.

**App reality:** ❌ **No onboarding exists in the code.** First launch
goes directly to the permission checklist (§5). If built, it is new work.

---

## 4. Protection Overview — ❌ DESIGN ONLY

**Source:** `03_Protection_Overview.png`.

**Purpose:** second onboarding page; lists what the app protects.

**Layout (top → bottom):**
1. Hero: large green shield outline with a white/green check mark,
   glowing, centred upper half — the code equivalent is `ShieldCheckIcon`
   (96 dp, `Design.kt`), but without the lock (see §5).
2. Title, centred, white bold ~26 sp: "Smart Protection".
3. Checklist, left-aligned, three rows, each a green circle-check +
   white text ~15 sp:
   - "Battery Alert"
   - "Temperature Monitor"
   - "Overging Analytics" — ⚠️ the PNG literally reads **"Overging
     Analytics"** (apparent typo for "Charging Analytics"); quote it
     as shown, do not silently correct it.
4. Page dots (3 dots, middle active) + "Next →" green pill button,
   bottom-right (same as §3).

**Behaviour:** "Next →" advances to Permission Setup (§5).

**App reality:** ❌ **No such screen in the code.** The three features
exist only as settings/behaviour (alert thresholds, overheat alert,
history), not as an overview page.

---

## 5. Permission Setup — ✅ IN APP (richer than the design)

**Sources:** `04_Permission_Setup.png`; `ui/screens/SetupScreen.kt`
(first launch + re-shown whenever an alarm-critical permission is
missing); `PermissionChecker.kt`.

**Purpose:** get every permission the alarm path needs, one row at a
time, with a Bengali explanation of what to tap on the system page.

**Design PNG layout (top → bottom):**
1. Shield-with-padlock illustration, centred, glowing green.
2. Title, centred, white bold: "Permission Required".
3. Subtitle, centred, grey: "Allow required permissions to use all features."
4. Three green circle-check rows: "Battery Permission",
   "Notification Permission", "Overlay Permission".
5. Full-width green pill button: "Allow Now".

**App layout (top → bottom) — this is what is actually built:**
1. `ShieldCheckIcon` (96 dp, Canvas shield + check, green outline with
   glow) — centred.
2. Title (`titleLarge`, 24 sp SemiBold): "পারমিশন সেটআপ".
3. Intro paragraph (`bodyMedium`): "Smart Event Mode ব্যাটারি ইভেন্ট শুনে
   চলে — পোলিং করে না, তাই চার্জ প্রায় খায় না আর ব্যাকগ্রাউন্ডে চালু
   থাকে না। কিন্তু অ্যান্ড্রয়েড (বিশেষ করে HyperOS / MIUI)
   ব্যাকগ্রাউন্ড কাজ আটকাতে পারে — এই ধাপগুলো অ্যালার্ম ঠিক সময়ে
   বাজতে দেয়।"
4. Section title (`titleMedium`): "অনুমতি চেকলিস্ট".
5. Instruction paragraph: "অ্যাপ ঠিকমতো কাজ করতে এই অনুমতিগুলো লাগবে।
   একটা একটা করে দাও — বাটন চাপলেই ঠিক ওই সেটিংস পেজে যাবে। প্রতিটা
   ধাপের নিচে লেখা আছে পেজ খুললে ঠিক কী চাপতে হবে। ফিরে এলে পাশে ✓
   দেখাবে। কোনোটা না দিলেও অ্যাপ চলবে, শুধু ওই কাজটা হবে না।"
6. **Checklist rows** (each a `GlowCard`): title (`titleMedium`) →
   optional "এখন এই ধাপটা করো" line (green, `titleSmall`, only on the
   first still-missing row) → "why" paragraph (`bodyMedium`) → status
   line (`bodyMedium`, green if granted, red/error colour if not) →
   optional "পেজ খুললে: …" line (green) → optional extra hint (red,
   HyperOS only) → outline button (label changes after first attempt)
   → optional second outline button (HyperOS only).
   - **১. নোটিফিকেশন** — why: "অ্যালার্ম আর সতর্কতা দেখাতে লাগবে — না
     দিলে কিছুই দেখতে পারবে না।" Button: "অনুমতি দাও" → opens the
     system permission dialog. "পেজ খুললে: ডায়ালগে Allow / অনুমতি দাও
     চাপো". Permanently denied → opens the system notification
     settings page instead.
   - **২. ব্যাটারি অপটিমাইজেশন ছাড়** — why: "চার্জিং অ্যালার্ট ঠিক সময়ে
     বাজতে দেবে; ফোন ব্যাকআপ চেক আটকে রাখবে না। Recent থেকে অ্যাপ
     কাটলেও (swipe) অ্যালার্ম চলতে এটা চালু থাকতেই হবে।" Button:
     "ছাড় দাও" → system battery-optimisation dialog/page. "পেজ খুললে:
     ডায়ালগে Allow চাপো; ডায়ালগ না এলে লিস্ট থেকে এই অ্যাপ খুঁজে
     \"Don't optimize\" বাছো".
   - **৩. অন্য অ্যাপের উপরে দেখাও** — why: "লক স্ক্রিনের উপরে বড়
     \"চার্জ থেকে খুলো\" অ্যালার্ম স্ক্রিন দেখাতে লাগবে — বিশেষ করে
     Xiaomi HyperOS / MIUI ফোনে এটা ছাড়া অ্যালার্ম স্ক্রিন আসে না।"
     Button: "সেটিংস খুলো". "পেজ খুললে: পেজে \"অন্য অ্যাপের উপরে
     দেখাও\" সুইচ ON করো". HyperOS/MIUI only: extra red hint
     "HyperOS-এ দুটো সুইচই চালু লাগবে — উপরের পেজে \"অন্য অ্যাপের
     উপরে দেখাও\" আর নিচের বাটনের পেজে Permissions → Other
     permissions-এ \"পপ-আপ উইন্ডো দেখাও\"। দুটোর একটাও বন্ধ থাকলে লক
     স্ক্রিনে অ্যালার্ম আসবে না।" + second button
     "HyperOS পপ-আপ সেটিংস খুলো".
   - **৪. ফুল-স্ক্রিন নোটিফিকেশন (Android 14+)** — why: "লক স্ক্রিনের
     উপরে বড় \"চার্জ থেকে খুলো\" স্ক্রিন দেখাতে লাগবে।" Button:
     "সেটিংস খুলো". "পেজ খুললে: পেজে সুইচ ON করো". On Android < 14
     this row shows "✓ এই ফোনে দরকার নেই" and no button.
   - **৫. অজানা অ্যাপ ইনস্টল** — why: "অ্যাপের ভেতর থেকে আপডেট ইনস্টল
     করতে লাগবে।" Button: "সেটিংস খুলো". "পেজ খুললে: পেজে \"এই উৎস
     থেকে অনুমতি দাও\" ON করো".
   - **৬. Shizuku / রুট (ঐচ্ছিক — উন্নত)** — `GlowCard`: explains
     Shizuku/root can grant the battery exemption itself; live status
     lines "Shizuku: চালু আছে ✓" / "Shizuku: অনুমতি হয়নি" /
     "Shizuku: চালু নেই (অ্যাপে Start দরকার)" / "Shizuku: ইনস্টল নেই"
     and "রুট: আছে ✓" / "রুট: নেই" etc. Buttons appear by state:
     "Shizuku অনুমতি চাও", "Shizuku অ্যাপ খুলো", "রুট পরীক্ষা করো",
     "অটো ছাড় দাও" (green filled; success note "অটো চালু হয়েছে ✓ —
     ব্যাটারি-অপটিমাইজেশন ছাড় দেওয়া হয়েছে"), "Shizuku ইনস্টল করো".
     Already exempt shows "ব্যাটারি ছাড় আগেই চালু আছে ✓". Never
     blocks launch.
   - Status texts per row: granted → "✓ দেওয়া হয়েছে"; not needed →
     "✓ এই ফোনে দরকার নেই"; after a failed attempt → "চালু হয়নি —
     আবার চেষ্টা করো" and the button becomes "আবার চেষ্টা করো";
     untouched → "এখনো দেওয়া হয়নি".
7. Section title: "আরও ভালো করতে (ঐচ্ছিক)" — three `GlowCard` steps,
   each title + body + outline button:
   - "Xiaomi HyperOS / MIUI — ব্যাকগ্রাউন্ড থেকে কাটলেও যেন চলে" —
     button "Autostart পেজ খুলো" (MIUI) / "অ্যাপ সেটিংস খুলো".
   - "Samsung" — button "অ্যাপ সেটিংস খুলো".
   - "সিস্টেম ব্যাটারি সেটিংস" — button "ব্যাটারি সেটিংস খুলো".
8. Footnote (`labelMedium`): "Shizuku / রুট শুধু একটা কাজে ব্যবহার হয় —
   ব্যাটারি-অপটিমাইজেশন ছাড় দেওয়া (cmd deviceidle whitelist)।
   সিস্টেম বদলানো হয় না, কিছু ইনস্টল করা হয় না।"
9. Full-width green pill button: "ড্যাশবোর্ডে যাও" — always available
   (skip), marks setup done and opens the Dashboard.

**Behaviour:** returning from a system page re-checks all permissions
(`onResume → refreshNow`), so a granted row flips to ✓ immediately.
The screen re-appears on every launch while any alarm-critical
permission (notification, battery exemption, overlay, full-screen
intent on Android 14+) is missing. "অজানা অ্যাপ ইনস্টল" missing alone
does **not** force this screen.

> ⚠️ **Discrepancy:** the PNG shows 3 permissions and one "Allow Now"
> button. The app has 5 checklist rows + Shizuku + 3 optional OEM steps,
> each with its own button that opens the exact system page, plus
> Bengali "পেজ খুললে:" instructions the PNG does not have.

---

## 6. Home Dashboard — ✅ IN APP

**Sources:** `05_Home_Dashboard.png`; `ui/screens/DashboardScreen.kt`;
`ui/components/BatteryRing.kt`.

**Purpose:** live battery state at a glance + the main actions
(check now, test notification/alarm, stop alarm).

**Layout (top → bottom):**
1. Title, centred (`titleLarge`, 24 sp): "Smart Battery Alert Pro".
   (PNG shows a crown icon left, crown + gear right, and the title in
   two lines — the app has plain centred text only.)
2. **"অ্যাপ সম্পূর্ণ বন্ধ" red banner** (only when fully stopped):
   error-container card, title "অ্যাপ সম্পূর্ণ বন্ধ আছে" + body
   "কোনো অ্যালার্ম, নোটিফিকেশন বা ব্যাকগ্রাউন্ড চেক চলবে না — অ্যাপ
   এখন শূন্য চার্জ খাবে।" + green button "আবার চালু করো". Shown first,
   before any battery reading.
3. **Battery ring** — `BatteryRing`, 240 dp × 240 dp, centred:
   gradient sweep arc (top = 0%, clockwise from 12 o'clock), dark
   `RingTrack` full circle underneath, glow arc behind; centre text is
   the level in Bengali digits at `displayLarge` 64 sp bold
   (e.g. "৭৮%"). Animates to a new level over 400 ms.
4. Status line under the ring (`headlineSmall`, ~24 sp): "সম্পূর্ণ"
   (full) / "চার্জ হচ্ছে" (charging, green) / "চার্জ কমছে"
   (discharging, white).
5. **Three stat cards** (row, equal weight, 8 dp gaps) — label grey on
   top, value green below:
   - "স্বাস্থ্য" — value from `healthLabel()`: "ভালো" / "গরম" /
     "নষ্ট" / "ভোল্টেজ বেশি" / "ঠান্ডা" / "ত্রুটি" / "—".
     (PNG shows "Health / Good".)
   - "তাপমাত্রা" — e.g. "৩৪.০°C", or "—" if unknown.
     (PNG: "Temp / 34°C".)
   - "গতি" — while charging with a known current: "+৮৫৬ mA";
     otherwise "—". (PNG: "Speed / +856 mA".)
6. **"Full Charge" pill** (only while charging, not full, 0–99%):
   green pill (`ElectricGreen`, radius 24 dp, padding 20×10 dp),
   black `titleMedium` text: "ফুল চার্জ: ~১ ঘণ্টা ১২ মিনিট" (ready),
   "ফুল চার্জ: হিসাব হচ্ছে…" (calculating). (PNG: "Full Charge: + 1h 12m".)
7. **"চার্জের হিসাব" card** (`GlowCard`, only while charging):
   title "চার্জের হিসাব", then rows (label grey / value white):
   "চার্জের গতি" ("১.২ %/মিনিট"), "ফুল হবে" ("~১২ মিনিট"),
   "রেডি হবে" (clock time, e.g. "৪:৩০ PM" in Bengali digits),
   next enabled threshold row ("৮৫% হবে" → "~৫ মিনিট", only if one
   exists), "চার্জের কারেন্ট" ("৮৫৬ mA · ৪.২ W"). Footnote:
   "শেষের চার্জের গতি থেকে হিসাব — ফুলের কাছে গতি কমলে সময় বদলাবে।"
   While calculating: "হিসাব হচ্ছে… — লেভেল ১% বাড়তে হবে।"
8. **Overheat warning** (only when temperature ≥ 40°C): red
   (`DangerRed`) `titleMedium` text: "ব্যাটারি গরম — ৪১.০ °C, চার্জার
   খুলে ঠান্ডা হতে দাও".
9. **Info card** (`GlowCard`): label/value rows, label 70% white:
   "চার্জের ধরন" ("AC" / "USB" / "ওয়্যারলেস" / "—"), "তাপমাত্রা",
   "ভোল্টেজ" (e.g. "৪.২১ V"), "চালার মোড" ("Smart Event" /
   "ব্যাকগ্রাউন্ড বন্ধ"), "অ্যালার্ম" ("বাজছে" / "বন্ধ"),
   "নোটিফিকেশন" ("দেওয়া আছে" / "দেওয়া হয়নি — সেটআপে যাও"),
   "ব্যাকগ্রাউন্ড" ("ইভেন্ট + ১৫ মিনিট ব্যাকআপ" / "শুধু ইভেন্ট" /
   "বন্ধ — শুধু এখনই চেক করো"), "অ্যালার্মের ভলিউম" ("ফোনের অ্যালার্ম
   ভলিউমের ৮০% — অ্যাপ নিজে বদলায় না").
10. **"অ্যাপ সম্পূর্ণ বন্ধ" card** (`GlowCard`, only while running):
    title "অ্যাপ সম্পূর্ণ বন্ধ" + `Switch` (off) + explanation
    "চালু করলে সব ব্যাকগ্রাউন্ড কাজ বন্ধ হবে — কোনো অ্যালার্ম,
    নোটিফিকেশন বা ১৫ মিনিটের ব্যাকআপ চেক চলবে না। আবার বন্ধ করলে
    আগের মোডেই ফিরবে।" Turning it on switches to the red banner (§2
    above); the previous mode is remembered and restored.
11. **Action buttons** (two rows of two, 8 dp gaps, 15 sp text):
    Row 1: green "এখনই চেক করো" (refresh now) | outline
    "নোটিফিকেশন পরীক্ষা". Row 2: outline "অ্যালার্ম পরীক্ষা" | red
    "অ্যালার্ম বন্ধ করো" (disabled unless the alarm is playing).
12. Update status line (only during update flow): "আপডেট ডাউনলোড
    হচ্ছে…" or the failure message in red.
13. Footnote (`labelMedium`, 70% white): "অ্যান্ড্রয়েড আর HyperOS
    ব্যাকগ্রাউন্ড ইভেন্ট দেরি করাতে পারে। সেটআপ দেখো — কোনো অ্যাপই সব
    ব্যাকগ্রাউন্ড ইভেন্টের গ্যারান্টি দিতে পারে না।"
14. **Update dialog** (only when an update is available): title
    "নতুন আপডেট এসেছে", body "ভার্সন X এসেছে।" + notes, buttons
    "ডাউনলোড ও ইনস্টল করো" (confirm, min 56 dp) / "পরে" (dismiss).
15. **First-launch skeleton:** while no battery reading exists yet
    (`levelPercent < 0`), the ring area shows pulsing `SkeletonBox`
    placeholders (240 dp circle, 140×32 dp bar, full-width 200 dp box;
    alpha pulses 0.35 ↔ 0.85 every 900 ms) + text "ব্যাটারি তথ্য আসছে…".

**Behaviour:** live — the ring, status, stats and estimate update from
the battery broadcast. Tapping a stat card does nothing (not a link).
"এখনই চেক করো" forces an immediate re-check. Test buttons fire a real
test notification / alarm. Bottom nav below (§1.6).

> ⚠️ **Discrepancies vs PNG:** PNG shows crown/gear header icons, a
> "Full Charge" pill reading "+ 1h 12m" in Western digits, and a 4-tab
> nav ending in "Analytics". The app has a plain title, Bengali-digit
> times, and Guide as the 4th tab. The PNG has no info card, no
> estimate card, no stop-app card, and no test buttons — the app has
> all of those.

---

## 7. Battery Health — ❌ DESIGN ONLY (as a separate screen)

**Source:** `06_Battery_Health.png`.

**Purpose:** battery condition summary (health %, cycles, voltage,
temperature, technology).

**Layout (top → bottom):**
1. Top bar: back arrow (green circle, left) + title "Battery Health"
   (white bold, ~20 sp) + gear icon (right).
2. Large ring, centred: "92%" (white bold, ~40 sp) with "Excellent"
   (green, ~16 sp) underneath; ring mostly green with a small lighter
   segment — "PNG অনুযায়ী আনুমানিক".
3. Detail rows (label grey left, value white right, divider lines):
   "Cycle Count — 412", "Voltage — 4.21 V", "Temperature — 33.5°C",
   "Technology — Li-ion".
4. Green pill row: green circle-check + "Battery in Good Condition"
   (white text on dark-green pill).
5. Full-width dark pill button with green border: "View Details".

**Behaviour:** back arrow returns; gear opens settings; "View Details"
opens a detailed health view (not specified in the mockup).

**App reality:** ❌ **No separate Battery Health screen exists.**
Health appears only as the dashboard stat card ("স্বাস্থ্য" → "ভালো"
etc.) and the voltage/temperature rows in the dashboard info card
(§6). Cycle count, "Excellent" grading and Li-ion technology are not
shown anywhere in the app. If built, it is new work; note the app has
no cycle-count data source in the current code.

---

## 8. Charging Analytics — ❌ DESIGN ONLY

**Source:** `07_Charging_Analytics.png`.

**Purpose:** charging-speed chart over time + totals.

**Layout (top → bottom):**
1. Top bar: back arrow + title "Charging Analytics" + gear icon.
2. Segmented period control: three pills — "Today" (green fill, black
   text, selected), "Week", "Month" (dark fill, grey text).
3. Line chart on a dark-green grid: green line with dot markers,
   Y axis "856 / 420 / 0" (mA, "PNG অনুযায়ী আনুমানিক"), X axis times
   ("13:00 / 15:00 / 17:00 / 19:00 / 21:00" — "PNG অনুযায়ী আনুমানিক").
4. Stats text, white/grey: "Avg. Charging Speed / 856 mA",
   "Total Charging Time / 2h 14m".
5. Full-width green pill button: "View Report".

**Behaviour:** tapping Today/Week/Month switches the chart range;
"View Report" opens a full report (not specified).

**App reality:** ❌ **No analytics screen exists in the code.**
The comment in `Design.kt` says so explicitly: *"the design's 4th tab
is Analytics — the app has no analytics screen, so Guide takes its
place."* The closest live data is the dashboard "চার্জের হিসাব" card
(current speed + time-to-full, §6) and the History screen (§9). No
chart, no daily/weekly/monthly aggregation, no "View Report".

---

## 9. Charging History — ✅ IN APP

**Sources:** `08_Charging_History.png`; `ui/screens/HistoryScreen.kt`.

**Purpose:** list of finished charging sessions, newest first.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Charging History" + gear icon.
2. Session rows: green rounded-square bolt icon + date bold
   ("Dec 8, 2026") + "2h 14m • 78% → 100%" (grey).
   Four rows shown (Dec 8 / 7 / 6 / 5, 2026).
3. Full-width green pill button: "Clear History".

**App layout (top → bottom):**
1. Title (`titleLarge`): "চার্জিং ইতিহাস".
2. Intro (`bodyMedium`): "শেষ ৩০টা চার্জিং সেশন — কখন চার্জ দিলে,
   কতক্ষণে কত % হইলো। শুধু Smart Event Mode চালু থাকলে আর অ্যাপ বেঁচে
   থাকলে সেশন লেখা হয়।"
3. Empty state (`GlowCard`): "এখনো কোনো সেশন লেখা হয়নি — চার্জার
   লাগিয়ে খুললেই এখানে আসবে।"
4. Session rows (last **30** finished sessions, newest first; each a
   `GlowCard`): `BoltIcon` (48 dp green square + black bolt) + column:
   date in Bengali digits (`titleMedium`, system date format, e.g.
   "৮ ডিসেম্বর, ২০২৬" — format follows the phone locale), time range
   (`bodyMedium`, e.g. "২:১৪ PM – ৪:২৮ PM"), then "৭৮% → ১০০% ·
   ২ ঘণ্টা ১৪ মিনিট" (`bodyMedium`; under 60 min: "৫২ মিনিট").
5. Full-width outline button: "ইতিহাস মুছে ফেলো" — disabled when the
   list is empty. Tap clears all stored sessions.

**Behaviour:** reached from the bottom nav ("ইতিহাস"); no back button
in the app (bottom nav is the way out). Sessions are recorded only in
Smart Event Mode while the app is alive.

> ⚠️ **Discrepancies vs PNG:** PNG uses English dates ("Dec 8, 2026")
> and Western digits; the app uses the phone-locale date in Bengali
> digits. PNG button is a green filled "Clear History"; the app button
> is an outline "ইতিহাস মুছে ফেলো". PNG has a top bar with back/gear;
> the app screen has a plain title (bottom-nav screen).

---

## 10. Temperature Monitor — ❌ DESIGN ONLY (as a separate screen)

**Source:** `09_Temperature_Monitor.png`.

**Purpose:** current battery temperature + safe range.

**Layout (top → bottom):**
1. Top bar: back arrow + title "Temperature" + gear icon.
2. Large thermometer illustration, centred (red bulb + fill, grey
   stem) — "PNG অনুযায়ী আনুমানিক".
3. Big temperature, centred, white bold ~40 sp: "34°C".
4. Status, centred, green ~18 sp: "Normal".
5. Green pill, centred: "Safe Range" (white) / "(0°C – 45°C)" (grey-green).
6. Caption, centred, grey ~14 sp: "Keep your phone cool!"

**Behaviour:** display only in the mockup; no controls shown.

**App reality:** ❌ **No separate Temperature screen exists.**
Temperature appears as the dashboard "তাপমাত্রা" stat card and info
row (§6), as a red dashboard warning at ≥ 40°C, and as the overheat
alert card in Settings (§11/§15 logic: alert above 40°C, re-arms below
38°C). The "Safe Range (0°C – 45°C)" band and the "Normal" grading
are PNG-only; the app's only temperature thresholds are 40°C / 38°C.

---

## 11. Battery Alert Settings — ✅ IN APP (as a Settings card, not a separate screen)

**Sources:** `10_Battery_Alert_Settings.png`; `ui/screens/SettingsScreen.kt`
("অ্যালার্মের %" card + "অ্যালার্ম" card); `SettingsRepository.kt`.

**Purpose:** choose at which % the alarm fires, and what each alert does.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Battery Alert Settings" + gear icon.
2. Toggle rows (label left, green switch right): "100% Alert",
   "95% Alert", "90% Alert", "20% Alert", "Custom Alert" — all ON.
3. Selector rows: "Alarm Sound — Default ›", "Voice Alert (Bangla) — ›".
4. Full-width green pill button: "Test Alert".

**App layout — two cards inside `SettingsScreen` (scrollable, with the
search field on top, §1.5):**

*Card "অ্যালার্মের %"*
1. Title "অ্যালার্মের %".
2. Note: "প্রতি % একবার চার্জের সাইকেলে বাজে। চার্জার খুললে — বা %
   নিচে নামলে — আবার চালু হয়।"
3. **Threshold editors** — one block per % (default: **100%** and the
   custom % **85%**; `DEFAULT_PERCENTS = listOf(100)`,
   `customPercent` default 85): percent as title ("১০০%"), then four
   switch rows, each min 56 dp: "চালু", "নোটিফিকেশন", "অ্যালার্ম
   সাউন্ড", "ভাইব্রেশন". The three child switches are disabled while
   "চালু" is off. Searching digits (e.g. "৮৫") filters the list to
   matching thresholds.
4. Custom % row: number field "কাস্টম %" (digits only, max 3 chars) +
   "সেভ করো" button (min 56 dp). Invalid (empty) → "একটা % লেখো
   (১–১০০)"; saved (clamped 1–100) → "সেভ হয়েছে — ৮৫% হলে অ্যালার্ম
   বাজবে (Smart Event Mode-এ)".

*Card "অ্যালার্ম"*
1. Title "অ্যালার্ম".
2. Switch rows: "অ্যালার্ম সাউন্ড" (default ON), "ভাইব্রেশন"
   (default ON), "বাংলায় ভয়েসে বলো" (default OFF).
3. Note: "থ্রেশহোল্ডে পৌঁছালে ফোন মুখে বলে দেবে — যেমন \"ব্যাটারি ৮৫
   শতাংশ হয়েছে\"। ফোনের নিজের TextToSpeech ব্যবহার করে, ইন্টারনেট
   লাগে না।"
4. Outline button "ভয়েস পরীক্ষা করো" (min 56 dp) — speaks the test
   sentence "ব্যাটারি ৮৫ শতাংশ হয়েছে — চার্জ থেকে খুলো".
5. Outline button "অ্যালার্মের টোন বাছো (সিস্টেমের ডিফল্ট)" — opens
   the Android system ringtone picker (alarm type); once a tone is
   picked the label becomes "অ্যালার্মের টোন বদলাও". (See §12.)
6. Note: "অ্যালার্ম ফোনের অ্যালার্ম ভলিউমেই বাজে — যেমন সেট করা আছে।
   এই অ্যাপ কোনো ভলিউম বাড়ায় না, কমায় না, বদলায় না।"

**Behaviour:** every switch saves immediately (DataStore); there is no
"Save" button for thresholds. A threshold fires once per charging
cycle; unplugging (or dropping below the %) re-arms it.

> ⚠️ **Discrepancies vs PNG:** PNG shows fixed toggles for 100% /
> 95% / 90% / 20% and a "Custom Alert" toggle, plus a "Test Alert"
> button. The app has only 100% + one custom % (default 85%), each
> with **four** switches (enabled/notification/alarm/vibration)
> instead of one, and no "Test Alert" button on this card — testing
> lives on the Dashboard ("অ্যালার্ম পরীক্ষা", §6). The PNG's "Alarm
> Sound — Default ›" row is the system tone picker in the app (§12).

---

## 12. Custom Alarm Sound — 🟡 PARTIAL (system picker only)

**Source:** `11_Custom_Alarm_Sound.png`; `SettingsScreen.kt` (alarm card,
tone picker).

**Purpose:** choose the sound the alarm plays.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Custom Alarm Sound" + gear icon.
2. Segmented tabs: "Default" (green fill, selected), "Music",
   "Record" (cut off at the right edge in the PNG — "PNG অনুযায়ী
   আনুমানিক" that a third tab exists).
3. Sound rows: green circle-play icon + "Alarm Sound 1" … "Alarm Sound 4"
   (rows 1–4 visible; a selected row shows a green radio/switch at the
   right edge, cut off in the PNG).
4. Full-width green pill button: "Select Sound".

**App reality:** 🟡 **No sound list, no Default/Music/Record tabs, no
"Alarm Sound 1–4" exist.** The app opens the **Android system ringtone
picker** (`RingtoneManager.ACTION_RINGTONE_PICKER`, type alarm, title
"অ্যালার্মের টোন বাছো", silent not offered, system default offered)
from the button "অ্যালার্মের টোন বাছো (সিস্টেমের ডিফল্ট)" /
"অ্যালার্মের টোন বদলাও" in the Settings "অ্যালার্ম" card. The picked
tone URI is stored (`alarmToneUri`); picking nothing keeps the system
default. There is no in-app preview/play button and no recording
feature. Building the PNG screen means adding a sound library + a
recorder — new work.

---

## 13. Bengali Voice Settings — 🟡 PARTIAL (one toggle + test, no speed/pitch)

**Source:** `12_Bengali_Voice_Settings.png`; `SettingsScreen.kt`
(alarm card); `VoiceAnnouncer.kt`.

**Purpose:** spoken Bengali announcements when a threshold is reached.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Bengali Voice Settings" + gear icon.
2. Large green speaker illustration, centred.
3. Row: "Enable Bengali Voice" + green switch (ON).
4. Selector rows: "Voice Speed (Normal)" — value pill "Normal ›";
   "Voice Pitch (Normal)" — value pill "Normal ›".
5. Full-width green pill button: "Test Voice".

**App reality:** 🟡 **Only the enable toggle and the test button exist,**
inside the Settings "অ্যালার্ম" card (§11): switch "বাংলায় ভয়েসে
বলো" (default OFF) + outline button "ভয়েস পরীক্ষা করো". There is
**no separate screen, no voice-speed control and no voice-pitch
control** in the app — `VoiceAnnouncer` uses the phone's own
TextToSpeech with locale `bn`, default rate/pitch, on the ALARM audio
stream, `QUEUE_FLUSH`. If no Bengali voice is installed it falls back
to the system default voice. Test sentence: "ব্যাটারি ৮৫ শতাংশ হয়েছে
— চার্জ থেকে খুলো". Live announcement sentences (from
`BatteryAlertEngine.kt`): "ব্যাটারি ৮৫ শতাংশ হয়েছে — চার্জ থেকে
খুলো" (high threshold), "ব্যাটারি ৮৫ শতাংশ হয়েছে" (low threshold),
"ব্যাটারি ৮৫ শতাংশ — চার্জার লাগাও" (low-battery alert),
"ব্যাটারি গরম হয়ে গেছে — চার্জার খুলে ফেলো" (overheat).

---

## 14. WiFi Alerts — 🟡 PARTIAL (inside Settings connection card)

**Source:** `13_WiFi_Alerts.png`; `SettingsScreen.kt` ("কানেকশন অ্যালার্ট"
card); `ConnectionAlertEngine.kt`; `SettingsRepository.kt`.

**Purpose:** alert when WiFi disconnects / connects with real internet.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Wi-Fi Connection Alerts" + gear icon.
2. Large blue Wi-Fi arcs illustration, centred.
3. Row: "Alert on Wi-Fi Disconnect" (two lines) + green switch (ON).
4. Selector row: "Notification Sound" — value pill "Default ›"
   (the PNG text is partly obscured/overlapped — "PNG অনুযায়ী
   আনুমানিক").
5. Full-width green pill button: "Test Alert".

**App reality:** 🟡 **No separate WiFi screen, no "Test Alert" button,
no per-alert sound picker.** WiFi alerts live in the Settings
"কানেকশন অ্যালার্ট" card as two editors, each with four switches
("চালু" / "নোটিফিকেশন" / "অ্যালার্ম সাউন্ড" / "ভাইব্রেশন"):
- **"WiFi বন্ধ"** — message shown: "WiFi বন্ধ হয়ে গেছে" / body
  "WiFi সংযোগ বিচ্ছিন্ন হয়েছে". Default: enabled ON, notification ON,
  alarm OFF, vibration ON.
- **"WiFi চালু"** — message: "WiFi কানেক্ট হয়েছে" / body "ইন্টারনেট
  পাওয়া গেছে". Default: enabled ON, notification ON, alarm OFF,
  vibration ON.
- Card note: "শুধু Smart Event Mode-এ। WiFi অ্যালার্টের জন্য অ্যাপের
  মনিটরিং চালু থাকতে হয় — অ্যান্ড্রয়েড অ্যাপ বন্ধ করে দিলে ১৫
  মিনিটের ব্যাকআপ চেক WiFi বদল দেরিতে ধরতে পারে।"
- "WiFi চালু" fires only when Android reports a WiFi network **with
  real internet** (not just router association), and only on a
  transition (already-connected at monitor start does not re-fire).

> ⚠️ **Discrepancy:** the PNG shows only a disconnect toggle; the app
> has both disconnect and connect alerts, each with 4 switches, and no
> test button.

---

## 15. Charger Disconnect Alerts — 🟡 PARTIAL (inside Settings connection card)

**Source:** `14_Charger_Disconnect_Alerts.png`; `SettingsScreen.kt`
("কানেকশন অ্যালার্ট" card); `ConnectionAlertEngine.kt`.

**Purpose:** alert when the charger is plugged in / unplugged.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Charger Disconnect" + gear icon.
2. Large green plug illustration, centred.
3. Row: "Alert on Charger Disconnect" (two lines) + green switch (ON).
4. Selector row: "Alarm Sound" — value pill "Default ›" (text partly
   obscured in the PNG — "PNG অনুযায়ী আনুমানিক").
5. Full-width green pill button: "Test Alert".

**App reality:** 🟡 **No separate screen, no "Test Alert" button, no
per-alert sound picker.** Two editors in the Settings "কানেকশন
অ্যালার্ট" card, each with four switches ("চালু" / "নোটিফিকেশন" /
"অ্যালার্ম সাউন্ড" / "ভাইব্রেশন"):
- **"চার্জার লাগানো"** — message: "চার্জার লাগানো হয়েছে" / body
  "ব্যাটারি ৭৮% — চার্জ হচ্ছে". Default: all four ON.
- **"চার্জার খোলা"** — message shown to the user: "চার্জ বন্ধ হয়ে
  গেছে" / body "ব্যাটারি ৭৮% ছিল — চার্জার খুলে গেছে". Default: all
  four ON.
- Same card note and Smart-Event-only limitation as §14.

> ⚠️ **Discrepancy:** the PNG shows only a disconnect toggle; the app
> has both plug-in and unplug alerts. Note the wording split: the
> editor title is "চার্জার খোলা" but the notification title the user
> sees is "চার্জ বন্ধ হয়ে গেছে".

---

## 16. Background Mode — 🟡 PARTIAL (inside Settings mode card)

**Source:** `15_Background_Mode.png`; `SettingsScreen.kt` ("চালার মোড"
card); `SettingsRepository.kt`.

**Purpose:** choose how the app runs in the background.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Background Mode" + gear icon.
2. Rocket illustration (orange/blue), top-right area.
3. Row: "Run in Background (Smart Mode)" (two lines) + green switch (ON).
4. Small grey caption: "Work even when app is closed" (partly
   obscured in the PNG — "PNG অনুযায়ী আনুমানিক").
5. Row: "Enable Vibration" + green switch (ON, small).
6. Full-width green pill button: "Save Settings".

**App reality:** 🟡 **No separate screen and no "Save Settings" button**
(changes save immediately). The Settings "চালার মোড" card contains:
1. Title "চালার মোড".
2. Mode rows (radio-style, §1.3): "ব্যাকগ্রাউন্ড বন্ধ" — "সম্পূর্ণ হাতে
   চালানো। ব্যাকগ্রাউন্ডে কোনো অটো চেক নেই।" / "Smart Event Mode" —
   "অটো, ইভেন্ট-ভিত্তিক চেক — ব্যাটারি খুব কম খায়।" Selected row shows
   a disabled "চালু আছে" button; the other shows "ব্যবহার করো".
   Default mode: **Smart Event Mode**.
3. Switch: "ব্যাকআপ চেক (১৫ মিনিট পর পর)" (default ON; disabled unless
   Smart Event Mode is selected).
4. Switch: "অ্যাপ সম্পূর্ণ বন্ধ" (default OFF) + explanation "চালু করলে
   সব ব্যাকগ্রাউন্ড কাজ বন্ধ হবে — কোনো অ্যালার্ম, নোটিফিকেশন বা ১৫
   মিনিটের ব্যাকআপ চেক চলবে না, অ্যাপ শূন্য চার্জ খাবে। আবার বন্ধ
   করলে আগের মোডেই ফিরবে।"
5. "Enable Vibration" is **not** here — vibration toggles live per
   threshold / per connection alert / overheat (§11, §14, §15).

> ⚠️ **Discrepancy:** the PNG implies the app "runs in background";
> the real design is event-driven — the app does **not** stay running
> in the background, it wakes on battery events (+ an optional 15-min
> backup check). The PNG's "Save Settings" button does not exist
> anywhere in the app.

---

## 17. Advanced Settings — 🟡 PARTIAL (only Setup link + Reset exist)

**Source:** `16_Advanced_Settings.png`; `SettingsScreen.kt` (bottom
buttons); `SetupScreen.kt`.

**Purpose:** power-user options + reset.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Advanced Settings" + gear icon.
2. Chevron rows (icon + label + "›"): "Auto Start", "Battery
   Optimization", "Data Usage", "Debug Mode", "Developer Options".
3. Red row (no chevron): "Reset Settings".

**App reality:** 🟡 **None of the five PNG rows exists as a setting.**
What exists:
- Outline button at the bottom of Settings: "অ্যাডভান্সড সেটআপ" —
  opens the permission checklist screen (§5), which *does* contain
  battery-optimisation, autostart (HyperOS) and Shizuku steps, but as
  setup rows, not as these rows.
- Green filled button at the bottom of Settings: "সব সেটিংস আগের মতো
  করো" — resets all settings to defaults (the PNG's "Reset Settings"
  equivalent, but a full-width green button, not a red row).
- No Auto Start toggle, no Data Usage screen, no Debug Mode, no
  Developer Options anywhere in the app.

---

## 18. Notification Settings — 🟡 PARTIAL (channels exist; no screen)

**Source:** `17_Notification_Settings.png`; `app/src/main/res/values/strings.xml`;
`SetupScreen.kt` (notification row).

**Purpose:** control how notifications look and behave.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Notification Settings" + gear icon.
2. Row: "Show Notifications" + green switch (ON).
3. Selector row: "Notification Style" (two lines) — value pill
   "Detailed ›"; small grey caption "Version 2.0.0" under the label
   (as rendered in the PNG — "PNG অনুযায়ী আনুমানিক").
4. Chevron row: "Notification Channel" (two lines) — "Battery Alert ›".
5. Row: "Sound & Vibration" + green switch (ON).

**App reality:** 🟡 **No notification-settings screen exists.**
What exists:
- Notification channels (names in `strings.xml`): "Battery Alerts"
  (`notification_channel_battery`) and "Battery Alarm"
  (`notification_channel_alarm`); alarm channel is used for the
  full-screen alarm notification, whose title is "চার্জ থেকে খুলো".
- "Show Notifications" is the system notification permission, granted
  from Setup row 1 (§5) — there is no in-app toggle for it.
- Sound/vibration are per-alert switches (§11, §14, §15), not a global
  "Sound & Vibration" toggle. No "Detailed" style picker, no channel
  picker.

---

## 19. Theme & Language — ❌ DESIGN ONLY

**Source:** `18_Theme_and_Language.png`.

**Purpose:** choose app theme and language.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Theme & Language" + gear icon.
2. Section label "App Theme".
3. Segmented pills: "Dark" (green fill, selected), "Light",
   "AMOLED ›" (dark fill).
4. Section label "Language".
5. Two option pills: "English" (green radio/check, selected),
   "বাংলা" (green radio/check, selected — both appear marked in the
   PNG; "PNG অনুযায়ী আনুমানিক" which is actually active).
6. Full-width green pill button: "Apply Theme".

**App reality:** ❌ **No theme or language setting exists.**
The app is dark-only (`Theme.kt` defines a single dark scheme) and
Bengali-only in the UI. Building this screen means adding a light
theme, an AMOLED theme, an English string set, and a language switch —
all new work.

---

## 20. App Update — ✅ IN APP (as a Settings card + dashboard dialog)

**Sources:** `19_App_Update.png`; `SettingsScreen.kt` ("অ্যাপ আপডেট"
card); `DashboardScreen.kt` (update dialog); `AppUpdater.kt`;
`FirebaseControl.kt`.

**Purpose:** check for and install a new version.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "App Update" + gear icon.
2. Rocket illustration, centred.
3. "Version 2.0.0" (white bold) / "Latest Version" (green).
4. Grey caption: "No update available".
5. Full-width green pill button: "Check for Update".

**App layout — Settings "অ্যাপ আপডেট" card:**
1. Title "অ্যাপ আপডেট".
2. "ইনস্টল করা ভার্সন: 0000000001 (code 7)" — real installed
   version name + code, not "2.0.0".
3. Note: "আপডেট চেক শুধু menarul.cc.cd থেকে ছোট একটা version.json
   পড়ে — কোনো ট্র্যাকিং বা অ্যাকাউন্ট নেই।"
4. Button "আপডেট চেক করো" (min 56 dp).
5. Status line after checking (e.g. the check result / failure text).
6. If an update is available: "নতুন ভার্সন: X" + notes, then button
   "ডাউনলোড ও ইনস্টল করো".
7. While downloading: "আপডেট ডাউনলোড হচ্ছে…"; on failure the error
   message in red.

**Update dialog (Dashboard):** title "নতুন আপডেট এসেছে", body
"ভার্সন X এসেছে।" + notes; buttons "ডাউনলোড ও ইনস্টল করো" /
"পরে". The app also checks once automatically on launch.

**Behaviour:** the check reads Firebase `smartbattery/update`
`{versionCode, versionName, apkUrl, notes}` first, falling back to
`https://menarul.cc.cd/battery-update/version.json`. An update is
offered only when the remote `versionCode` is **greater** than the
installed one. Downloading fetches the APK and opens the system
install prompt (needs the "অজানা অ্যাপ ইনস্টল" permission, §5 row 5).

> ⚠️ **Discrepancy:** the PNG says "Version 2.0.0 / Latest Version /
> No update available". The app shows the real installed version
> ("0000000001 (code 7)") and the real check result; "2.0.0" never
> appears in the app.

---

## 21. About App — ❌ DESIGN ONLY

**Source:** `20_About_App.png`.

**Purpose:** app identity, version, developer credit.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "About App" + gear icon.
2. App icon (green battery in a rounded square), centred.
3. "Smart Battery Alert Pro" (white bold, ~20 sp).
4. "Version 2.0.0" (grey).
5. "Developed by" (grey) / "MENARUL ISLAM" (white bold).
6. "Powered by ❤️ with Passion" (grey, red heart).
7. Full-width green pill button: "More Apps".

**App reality:** ❌ **No About screen exists.** The developer name
appears nowhere in the app UI; the version shown anywhere is the real
installed version (§20). "More Apps" has no target in the app.

---

## 22. Help & Support — 🟡 PARTIAL (Guide screen covers the content)

**Source:** `21_Help_and_Support.png`; `ui/screens/GuideScreen.kt`.

**Purpose:** help, contact, feedback.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Help & Support" + gear icon.
2. Chevron rows (icon + label + "›"): "FAQ", "Contact Us",
   "Report Bug", "Rate App", "Privacy Policy".
3. Full-width green pill button: "Send Feedback".

**App reality:** 🟡 **No Help & Support screen with these rows exists.**
The help content lives in the **Guide screen** ("কীভাবে ব্যবহার করবে",
bottom-nav tab "গাইড", §1.6): a scrolling list of `Card`s, each with a
numbered Bengali title + body, in this order:
1. "১. শুরু করা" — notification permission; Smart Event Mode on.
2. "২. কত %-এ অ্যালার্ম বাজবে" — thresholds, custom % (e.g. ৮৫).
3. "৩. চার্জ হতে কতক্ষণ" — charging estimate card, "Calculating…".
4. "৪. লক স্ক্রিনে বড় অ্যালার্ম" — "চার্জ থেকে খুলো" + %; "বন্ধ করো"
   stops it; Back also stops it.
5. "৫. চার্জার আর WiFi অ্যালার্ট" — "চার্জ বন্ধ হয়ে গেছে", WiFi +
   real internet.
6. "৬. গরম হলে সতর্কতা" — over 40°C alerts; re-arms below 38°C.
7. "৭. বাংলায় ভয়েসে বলা" — "ব্যাটারি ৮৫ শতাংশ হয়েছে".
8. "৮. চার্জিং ইতিহাস আর উইজেট" — last 30 sessions; home-screen
   widget via Widgets → Smart Battery Alert Pro.
9. "৯. ১০০% রিমাইন্ডার" — every 5 min until unplugged.
10. "১০. অ্যাপ আপডেট করা" — Settings → অ্যাপ আপডেট.
11. "১১. অ্যালার্ম না বাজলে" — permission checklist + Test Alarm.
- Bottom: outline button "ড্যাশবোর্ডে ফিরো" → back to Dashboard.
- There is no FAQ page, no Contact Us, no Report Bug, no Rate App,
  no Privacy Policy, no Send Feedback in the app.

---

## 23. App Lock — ❌ DESIGN ONLY

**Source:** `22_App_Lock.png`.

**Purpose:** protect the app with a PIN.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "App Lock" + gear icon.
2. Green padlock illustration, centred.
3. "Set App Lock" (white bold, ~20 sp).
4. Caption (grey): "Protect your app with PIN".
5. Four empty circles in a row (PIN dots — "PNG অনুযায়ী আনুমানিক").
6. Full-width green pill button: "Enable Lock".

**App reality:** ❌ **No app lock / PIN exists in the code.**
No lock screen, no PIN storage, no unlock prompt. Building it is new
work (and needs a PIN store + a lock gate in `MainActivity`).

---

## 24. Premium Version — ❌ DESIGN ONLY

**Source:** `23_Premium_Version.png`.

**Purpose:** upsell to a paid version.

**Design PNG layout (top → bottom):**
1. Top bar: back arrow + "Premium Version" + gear icon.
2. Gold crown with laurel illustration, centred.
3. "Unlock Premium Features" (gold/yellow bold, ~20 sp).
4. Green check rows: "Remove Ads", "More Features", "Priority Support".
5. Full-width **gold/yellow** pill button: "Go Premium" (black text) —
   the only gold button in the whole design set; "PNG অনুযায়ী
   আনুমানিক" hex ~`#FFC107`/`#FFD54F` (no code value exists).

**App reality:** ❌ **No premium version, no ads, no payment exists.**
`README.md` states: no tracking, no analytics, no ads, no account.
"Remove Ads" is meaningless in the current app (there are no ads to
remove). Building this means adding billing + a premium entitlement —
new work.

---

## 25. Battery Statistics — ❌ DESIGN ONLY

**Source:** `24_Battery_Statistics.png`.

**Purpose:** usage statistics (bar chart + battery usage %).

**Design PNG layout (top → bottom):**
1. Top bar: "Statistics" title (no back arrow visible in this crop)
   + status icons.
2. Segmented pills: "7 Days" (green fill, selected), "30 Days",
   "1 Year".
3. Bar chart: 7 green vertical bars of varying heights, X labels
   "Mon Tue Wed Thu Fri Sat Sun" — "PNG অনুযায়ী আনুমানিক".
4. "Battery Usage" (grey) / "76%" (white bold, ~28 sp).
5. Small battery icon, bottom-right.

**App reality:** ❌ **No statistics screen exists.** No daily/weekly/
yearly aggregation, no bar chart, no "Battery Usage 76%" figure
anywhere in the code. The closest live data is History (§9, last 30
sessions) and the dashboard estimate (§6).

---

## 26. Alarm (lock-screen full-screen) — ✅ IN APP

**Source:** no PNG in the design set (not one of `01`–`24`);
`AlarmActivity.kt`; `AlarmService.kt`; `NotificationHelper.kt`.

**Purpose:** the full-screen alarm shown over the lock screen when a
threshold fires — the app's core moment.

**Layout (top → bottom, centred column, 24 dp padding):**
1. Title, centred, 44 sp, white: "চার্জ থেকে খুলো".
2. 24 dp gap.
3. `BatteryRing` (240 dp, §6) showing the fired %.
4. 16 dp gap.
5. Message, centred, 24 sp, white — the same Bengali message as the
   notification, e.g. "ব্যাটারি ১০০% হয়েছে — চার্জার খুলে ফেলো"
   (default when no message is passed:
   "ব্যাটারি ১০০% হয়েছে — চার্জার খুলে ফেলো", with the % in Bengali
   digits). Other messages: "ব্যাটারি ৮৫% হয়েছে" (low threshold,
   notification-only wording), "ব্যাটারি কমে গেছে" /
   "ব্যাটারি ২০% — চার্জার লাগাও" (low-battery alert),
   "ব্যাটারি গরম হয়ে গেছে" (overheat).
6. 48 dp gap.
7. Big red pill button (`GreenButton`, `danger = true`, 28 sp text,
   72 dp height, full width): "বন্ধ করো".

**Behaviour:**
- Shown over the lock screen (`setShowWhenLocked` + `setTurnScreenOn`,
  `FLAG_KEEP_SCREEN_ON`); launched by the alarm notification's
  full-screen intent. It only gets a full-screen intent when Android
  14+ full-screen-intent permission **and** the overlay switch are both
  on; otherwise the message arrives as a high-priority heads-up
  notification, and tapping it opens this screen.
- Stopping the alarm — any of: the "বন্ধ করো" button; the Back button;
  the notification's "বন্ধ করো" action; **unplugging the charger**
  (the screen listens for `ACTION_POWER_DISCONNECTED` and closes
  itself). On destroy, if finishing, the sound is stopped so it can
  never keep ringing behind a closed screen.
- Sound: the alarm plays on the phone's **Alarm Volume** stream; the
  app never changes any volume. Voice (if enabled) speaks on the same
  stream.
- `strings.xml` names: notification channels "Battery Alerts" /
  "Battery Alarm"; "Battery alarm is ringing" is the foreground-service
  text; buttons "Stop Alarm" / "Snooze" exist as string resources —
  ⚠️ "Snooze" has **no snooze UI or behaviour in the current code**;
  do not build a snooze button from the string alone.

**Design note:** there is no mockup PNG for this screen. The PNG set's
closest relative is the dashboard ring (§6). The title "চার্জ থেকে
খুলো" is the single most important string in the app — quote it
exactly.

---

## 27. Disabled (kill-switch) — ✅ IN APP

**Source:** no PNG in the design set; `ui/screens/DisabledScreen.kt`;
`FirebaseControl.kt` (`smartbattery/status`).

**Purpose:** replaces the whole app while the admin has switched it
off remotely.

**Layout (top → bottom, centred column, 24 dp padding):**
1. Title, centred, 32 sp, white: "অ্যাপটি বন্ধ আছে".
2. 16 dp gap.
3. Admin message (only if non-blank), centred, white: the
   `status.message` text from Firebase (free text set in SBA Admin,
   §28).
4. 16 dp gap.
5. Caption, centred, `onSurfaceVariant` grey: "অ্যাডমিন আবার চালু করলে
   অ্যাপ চলবে।"
6. 32 dp gap.
7. Full-width green pill button: "আবার চেক করো" — re-checks the remote
   status immediately.

**Behaviour:** shown instead of every other screen (including Setup)
while `smartbattery/status.enabled == false`. Monitoring and alarms
stay off. When the admin turns it back on, the app works again on the
next check / live-stream update. Bottom nav is hidden on this screen.

---

## 28. SBA Admin app — ✅ IN APP (separate app, `admin/` module)

**Sources:** `admin/src/main/java/com/smartbattery/admin/MainActivity.kt`,
`AdminViewModel.kt`, `AdminFirebase.kt`; `admin/.../ui/theme/` (grey
palette §1.1); `admin/src/main/res/values/strings.xml` (app name
"SBA Admin").

**Purpose:** a separate admin-only app (package `com.smartbattery.admin`,
version 1.0) that switches the user app off/on remotely and publishes
updates. Not part of the user app; no design PNG exists for it.

**Visual style:** same component shapes as the user app (Material 3,
dark) but the **grey palette** (`BackgroundDark #101114`,
`CardDark #1D2026`, `ElectricGreen #00E676`, `AccentBlue #2196F3`,
`TextPrimary #F2F2F2`, `TextSecondary #9AA0A6`); `secondary` is
`AccentBlue` (not `SoftGreen`). No custom typography (Material
defaults). Buttons are default Material 3 (not the user app's green
pills, except height 56 dp + 18 sp text on the two save buttons).

### 28.1 Secret screen (first run)

**Layout (top → bottom, 24 dp padding, vertically centred, scrolling):**
1. Title, 28 sp: "SBA Admin".
2. 12 dp gap.
3. Body: "Firebase Database secret লেখো — একবারই লাগবে, শুধু এই
   ফোনে থাকবে।"
4. 8 dp gap.
5. Body: "কোথায় পাবে: Firebase console → menarultech প্রজেক্ট →
   Project settings → Service accounts → Database secrets। সিক্রেট
   কাউকে পাঠাবে না।"
6. 16 dp gap.
7. `OutlinedTextField`, full width, label "Database secret", password
   dots (`PasswordVisualTransformation`).
8. 8 dp gap.
9. Note: "সেভ করার পর সিক্রেট যাচাই করা হবে — ভুল হলে সাথে সাথে
   জানিয়ে দেওয়া হবে।"
10. 16 dp gap.
11. Full-width button, 56 dp, 18 sp text: "সেভ করো" (disabled while
    busy).
12. Result line below (success/error text) when present.

**Behaviour:** the secret is stored only on this phone (DataStore,
`AdminStore.kt`), verified on save, and sent to Firebase only as
`?auth=`. It is never shown again. Loading state first shows a centred
`CircularProgressIndicator`.

### 28.2 Admin screen (Status card + Update card)

**Layout (top → bottom, 16 dp padding, 16 dp spacing, scrolling):**
1. Title, 28 sp: "SBA Admin".
2. Row: "সিক্রেট দেওয়া আছে" (weight 1) + outline button "বদলাও"
   (clears the saved secret → back to §28.1).
3. Full-width outline button: "বর্তমান মান পড়ো" (disabled while
   busy) — reloads current values from Firebase.
4. **Status card** (section title `titleMedium`: "অ্যাপ চালু / বন্ধ"):
   - Row: status text (weight 1) + `Switch`. ON → "অ্যাপ চালু আছে";
     OFF → "অ্যাপ বন্ধ আছে". This switch is the kill switch the user
     app reads (§27).
   - `OutlinedTextField`, full width, label "বন্ধ থাকলে দেখানো মেসেজ"
     — the message shown on the user app's Disabled screen.
   - Full-width button, 56 dp, 18 sp: "স্ট্যাটাস সেভ করো" (disabled
     while busy) — writes `smartbattery/status` (`enabled`, `message`).
5. **Update card** (section title `titleMedium`: "আপডেট দাও"):
   - `OutlinedTextField` "versionCode (সংখ্যা)" — numeric keyboard.
   - `OutlinedTextField` "versionName".
   - `OutlinedTextField` "APK লিংক".
   - `OutlinedTextField` "নোট (ইউজারকে কী বলবে)".
   - Full-width button, 56 dp, 18 sp: "আপডেট সেভ করো" (disabled while
     busy) — writes `smartbattery/update`. The user app offers the
     update only if this `versionCode` is greater than its installed
     one (§20).
6. Result line (success/error text) when present.

**Behaviour:** live Firebase stream (SSE) while the screen is open —
values changed elsewhere arrive immediately; the stream restarts with
the current secret and stops when the app goes to background. No
service runs while the app is not on screen.

---

## 29. Home-screen widget (for completeness)

**Source:** `app/src/main/res/layout/widget_battery.xml`,
`BatteryWidgetProvider.kt`. Not in the PNG set.

- Vertical `LinearLayout`, background `#1D2026`, padding 12 dp, centred.
- Percent: 36 sp bold, `#F2F2F2` (initial text "—").
- Status: 14 sp, `#00E676` (initial text "—").
- Caption: "Smart Battery Alert Pro", 11 sp, `#9AA0A6`.
- Guide (§22.8) tells the user: home screen → long-press → Widgets →
  Smart Battery Alert Pro.

---

## 30. Screen inventory (quick reference)

| # | Screen | PNG | Status | Where it lives in code |
|---|---|---|---|---|
| 1 | Splash | 01 | ❌ DESIGN ONLY | — (only a spinner while loading) |
| 2 | Onboarding | 02 | ❌ DESIGN ONLY | — |
| 3 | Protection Overview | 03 | ❌ DESIGN ONLY | — |
| 4 | Permission Setup | 04 | ✅ IN APP | `ui/screens/SetupScreen.kt` |
| 5 | Home Dashboard | 05 | ✅ IN APP | `ui/screens/DashboardScreen.kt` |
| 6 | Battery Health | 06 | ❌ DESIGN ONLY | (health = dashboard stat card) |
| 7 | Charging Analytics | 07 | ❌ DESIGN ONLY | — |
| 8 | Charging History | 08 | ✅ IN APP | `ui/screens/HistoryScreen.kt` |
| 9 | Temperature Monitor | 09 | ❌ DESIGN ONLY | (temp = dashboard stat; overheat = Settings) |
| 10 | Battery Alert Settings | 10 | ✅ IN APP (Settings cards) | `ui/screens/SettingsScreen.kt` |
| 11 | Custom Alarm Sound | 11 | 🟡 PARTIAL | system ringtone picker in Settings |
| 12 | Bengali Voice Settings | 12 | 🟡 PARTIAL | toggle + test in Settings; no speed/pitch |
| 13 | WiFi Alerts | 13 | 🟡 PARTIAL | Settings "কানেকশন অ্যালার্ট" card |
| 14 | Charger Disconnect Alerts | 14 | 🟡 PARTIAL | Settings "কানেকশন অ্যালার্ট" card |
| 15 | Background Mode | 15 | 🟡 PARTIAL | Settings "চালার মোড" card |
| 16 | Advanced Settings | 16 | 🟡 PARTIAL | "অ্যাডভান্সড সেটআপ" link + reset button |
| 17 | Notification Settings | 17 | 🟡 PARTIAL | channels only; no screen |
| 18 | Theme & Language | 18 | ❌ DESIGN ONLY | — (dark-only, Bengali-only) |
| 19 | App Update | 19 | ✅ IN APP (Settings card + dialog) | `SettingsScreen.kt`, `DashboardScreen.kt` |
| 20 | About App | 20 | ❌ DESIGN ONLY | — |
| 21 | Help & Support | 21 | 🟡 PARTIAL | Guide screen (`GuideScreen.kt`) |
| 22 | App Lock | 22 | ❌ DESIGN ONLY | — |
| 23 | Premium Version | 23 | ❌ DESIGN ONLY | — (no ads/payments in app) |
| 24 | Battery Statistics | 24 | ❌ DESIGN ONLY | — |
| 25 | Alarm (lock-screen) | — | ✅ IN APP | `AlarmActivity.kt` |
| 26 | Disabled (kill-switch) | — | ✅ IN APP | `ui/screens/DisabledScreen.kt` |
| 27 | SBA Admin — Secret | — | ✅ IN APP (admin module) | `admin/.../MainActivity.kt` |
| 28 | SBA Admin — Status + Update | — | ✅ IN APP (admin module) | `admin/.../MainActivity.kt` |

**Count:** 9 entries fully in the app (Permission Setup, Dashboard,
History, Alert Settings, App Update, Alarm, Disabled, Admin Secret,
Admin Status+Update), 8 partial, 11 design-only — 28 rows total.

---

## 31. Discrepancies found (design vs current code)

1. **Version label:** every PNG says "Version 2.0.0"; the shipped app
   is `versionCode 7 / versionName "0000000001"`. Do not copy "2.0.0"
   into the app as a version string.
2. **Colour palettes disagree:** `colors.xml` (and the admin module and
   the widget) use grey `#101114` / `#1D2026`; the live Compose user-app
   palette (`Color.kt`) uses black-green `#04140B` / `#0B2A17`. The
   Compose palette is authoritative for the user app.
3. **Bottom nav, 4th tab:** PNG shows "Analytics"; the app shows
   "গাইড" (Guide). There is no analytics screen at all.
4. **Alert thresholds:** PNG shows 100% / 95% / 90% / 20% + Custom.
   The app has only 100% + one custom % (default 85%), each with four
   switches instead of one.
5. **PNG typo, quoted as-is:** "Overging Analytics" (§4) — the mockup's
   own spelling.
6. **Dashboard header:** PNG shows crown + gear icons; the app header
   is plain centred text.
7. **History button:** PNG green filled "Clear History"; app outline
   "ইতিহাস মুছে ফেলো".
8. **Numbers:** PNGs use Western digits and English dates ("Dec 8,
   2026", "78%"); the app renders Bengali digits and locale dates
   everywhere user-facing.
9. **"Background Mode" wording:** the PNG implies the app runs in the
   background; the real app is event-driven and never stays running —
   it wakes on battery events (+ optional 15-min backup check).
10. **"Snooze" string exists, feature does not:** `strings.xml` has
    "Snooze" / "Stop Alarm", but there is no snooze UI or behaviour in
    the code.
11. **Admin palette differs from the user app:** admin uses the grey
    palette with `AccentBlue` secondary; the user app uses black-green
    with `SoftGreen` secondary. This is current behaviour, not a bug to
    "fix" silently.
12. **Charger-disconnect wording split:** the Settings editor is titled
    "চার্জার খোলা" but the notification the user sees is titled
    "চার্জ বন্ধ হয়ে গেছে".
13. **Theme & Language PNG shows both "English" and "বাংলা" marked:**
    ambiguous in the mockup — "PNG অনুযায়ী আনুমানিক"; the app has no
    language switch at all.
14. **PNG illustrations vs code icons:** all PNG hero art (cape battery,
    thermometer, speaker, rocket, crown, padlock) is mockup-only. The
    code draws every glyph with Canvas (`ShieldCheckIcon`, `BoltIcon`,
    `NavGlyph`) and ships no image assets.
