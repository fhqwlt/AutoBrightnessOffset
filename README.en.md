# Brightness Offset (com.zbright.offset)

**[Download APK](https://github.com/fhqwlt/AutoBrightnessOffset/releases/latest)** · No root required

[简体中文](README.md) | **English**

Applies a fixed offset **on top of your phone's own auto-brightness curve**. Set it once and it keeps working on its own. No root.

It can also **step the whole curve down at night**: inside a time window (default 22:00–07:00) it simply subtracts a fixed amount (default 90) on top of your normal offset, so a brightness that feels right by day is less harsh in bed. In the opposite direction, **outdoor mode drives the screen to maximum brightness** in strong light and ramps back down when you step out of the sun.

## Install

Copy `AutoBrightnessOffset.apk` to the phone and install it (allow "unknown sources"), or:

```
adb install AutoBrightnessOffset.apk
```

Requires Android 8.0 (API 26) or newer.

The APK is self-signed (RSA 2048, valid until 2056) and is not distributed through any app store, so the first install runs into a few OS-level gates. The package itself is fine:

- **"Installing from unknown sources is blocked"** — allow your browser or file manager to install. It won't ask again for the same source.
- **Play Protect says "Unrecognized app"** — tap "Install anyway". It only means Google has not seen this package before.
- **Xiaomi / Redmi "Pure Mode"** — Settings → Apps → Pure Mode → off.
- **Huawei / Honor** — turn off Pure Mode in Settings → System & updates first, otherwise you get pushed to AppGallery.
- **Download won't start inside WeChat / QQ** — in-app browser restriction; open the Releases page in a system browser.
- **Signature conflict on update** — a build signed with a different key is already installed. Uninstall first.

## First-time setup (three steps, then hands-off)

1. Open the app → "Grant: Modify system settings" → find "Brightness Offset" in the list → allow
2. Go back → "Enable: Accessibility service" → find "Brightness Offset · Auto control" → turn it on
3. Drag the "Offset" slider to the amount you want (negative is darker, positive is brighter). The slider spans ±(settingMax ÷ 4) — ±511 on this device, not a fixed ±100
4. (Optional) Under "Night dimming", set the start/end hour and how much to subtract at night, e.g. 22:00–07:00 by 90; its range matches the offset slider, 0 ~ settingMax ÷ 4 (0–511 here)
5. (Optional) Under "Outdoor highlight", set the trigger threshold; 4k lux by default

Quit the app when done. **No persistent notification is needed**: the accessibility service is bound automatically by the system after boot, which is exactly why it is used as the carrier.

### How the curve is derived

```
level → setting:  setting = level × settingMax / 255
```

- It prefers `config_autoBrightnessDisplayValuesNits` (screen nits per lux breakpoint, breakpoints from `config_autoBrightnessLevels`) and only falls back to `config_autoBrightnessLcdBacklightValues` (0–255 levels) when that is empty
- Both are **0–255 level values** and must be scaled into the setting domain by `settingMax / 255` (×2047/255 here) before writing. On this ROM the scaled curve gives 429 @15.8 lux and 474 @20.5 lux, while the system's own auto brightness writes 429 and 465 — so an offset of 0 now matches the stock brightness
- If a ROM already stores setting-domain values (in the thousands), the last entry >300 disables the scaling
- Earlier v1.2 builds wrote the raw level values as setting values, which made offset 0 about ten times darker than stock (17.9 lux → 33, system 465). Fixed

### How slowly it reacts

Reacting to every flicker of ambient light makes the screen flash when a hand sweeps past the sensor. v1.3 buffers it in two stages:

- **Wait 1.2 s before moving.** A new target is held for 1.2 s; further changes during that window only update where it is heading and **do not extend the wait** (an earlier attempt kept resetting the timer, which froze brightness entirely — fixed)
- Short blips are dropped: a 500 ms bright pulse produced zero writes in testing
- After the wait it does **not jump**: a 0.8 s – 1.9 s smoothstep ramp, light at the start, faster in the middle, easing out at the end
- A change is ignored only when it is **within ±2 brightness units** (an earlier build used 8%, which meant that at offset 0 the written value could sit a full 8% below the curve — the "baseline" was quietly dimmed)
- Dragging the offset slider in the UI bypasses this buffer and uses a short 0.26 s ramp, so the slider still feels responsive

### Manual adjustment wins

- When you change brightness by hand (quick settings slider, Settings), the app **does not fight it**: that value is converted into an offset, `offset = manual value + night deduction − curve value`
- The base stays the untouched system curve, so ambient changes keep following it; only the offset moves
- Manual values are ignored while outdoor highlight pins the target to the ceiling
- The app never touches any "keep screen awake" setting. If the screen does not sleep while charging, turn off "Stay awake" in Developer options

### How night dimming is computed

```
combined = curve(lux) + offset
written  = clamp( combined − night deduction )     deduction ∈ [0, configured], default 90
```

- No percentage factor: it **subtracts a fixed amount in the darker direction** on top of your normal offset, so what you set is what you get
- Its range matches the offset slider: `0 ~ settingMax ÷ 4`, i.e. **0–511 here**, the same unit as the ±511 offset. Since the corrected curve now produces bases of 400–2047, 90 is a small step — you can pull it all the way to 511
- The deduction ramps linearly over **40 minutes at each end** (0 → target), so 22:00 doesn't snap darker; it fades back to 0 by 07:00
- It **re-checks every 30 seconds**, so the switch happens on time even if the phone is lying still
- Backlight only — nothing is drawn on top of the screen
- The UI theme has its own three-way switch: follow the night window / always dark / always light. In "follow", the app turns dark when the window starts and light again by day
- Changing the theme rebuilds the activity, and the app restores the exact scroll anchor, so dragging the hour slider into the window does not throw you back to the top

### How outdoor highlight is computed

```
if ambient ≥ threshold        → written = settingMax (2047)
if ambient < threshold × 0.8  → back to the curve (night deduction and offset apply as usual)
```

- Threshold adjustable **500 lux ~ 24k lux**, 4k lux by default; the exit threshold is 80% of it, so you don't flap around the boundary
- Three consecutive samples must agree, so a passing headlight won't slam the screen to full brightness
- Highest priority: while active, neither the night deduction nor the offset applies — it is plain maximum brightness
- That maximum is the **setting ceiling, 2047 (≈491.6 nits here)**. The burst brightness above it (HBM, 1086 nits peak on this device) is gated by the ROM on "ambient ≥ 8000 lux + auto brightness", and no public API lets a third-party app force it; the app does push the vendor `hbm_switch_state` while in outdoor mode and restores it on exit, so how much you actually get depends on the ROM

## Reading the four status lines

| Display | Meaning |
|---|---|
| Curve: system config loaded, N light breakpoints | Your model's original auto-brightness curve was parsed successfully |
| Curve: system config unavailable, using built-in fallback | Your ROM obfuscated the resource name; a generic curve shape is used |
| Brightness range: 1 ~ 255 | The setting domain of *this* device — not every device uses 255 |
| Ambient X lux → curve A / target C / written D | Live state, where C = A + offset − night deduction. "· Outdoor highlight" is appended while outdoor mode is active (C pinned to the ceiling); "· Night −90" is appended while the night deduction is running |

## Known limitations (important)

- **The system "Auto brightness" toggle will show as off.** This is unavoidable for any takeover-style approach.
- The stock implementation also layers sensor fusion, doze freezing, face detection, content-based brightness and HDR policies. Third-party apps get none of that, so stability is slightly below stock.
- Some ROMs (HyperOS / ColorOS / EMUI) require turning off "Auto brightness" and "Extra dim" manually before writes take effect.
- **On ROMs with a hard backlight floor, the night deduction is invisible.** Measured on this device (MEIZU 20 Pro / Flyme): writing 8–500 to the setting, a window brightness override of 0.06, and the system's own auto brightness all leave `mBrightnessState` pinned at **0.24389052** (≈499/2047, about 120 nits); only ≥500 scales linearly (800→0.3905, 2047→1.0). In other words the backlight is already sitting on that floor in a dark room: writing 286 (day), 186 and 92 (night −90 to −194) all report 0.24389052 with no visible change. "Subtract 90" therefore only shows up when the daytime value is already above ~590 (900→0.4394, 810→0.3957); in a bedroom at a dozen lux any subtraction lands inside the clamped band. That is a ROM-level floor, not an algorithm problem. Going lower would require software dimming (an overlay), which this version deliberately does not use.
- Add the app to the battery optimization whitelist so the service isn't frozen.
- To hand control back: turn off "Enable auto control" inside the app, then re-enable auto brightness in system settings.

## Build

Requires JDK 17, Android build-tools 34, Android platform 34.

```
pwsh -File fetch-toolchain.ps1   # first run: downloads to .toolchain (~300MB)
pwsh -File build.ps1             # produces AutoBrightnessOffset.apk
pwsh -File build.ps1 -Clean      # clean rebuild
```

Signing: `keystore.jks` (local signing key, not committed — generate your own with keytool).
**Future updates must be signed with the same keystore**, otherwise the system refuses to install them.

## Measured on real hardware (MEIZU 20 Pro / Android 16 / Flyme 12.6)

| Item | Result |
|---|---|
| Curve read | OK, 18 light breakpoints (via `config_autoBrightnessDisplayValuesNits`) |
| Setting domain | 8 ~ 2047 (not 255; hardcoding 255 would cap you at 12% brightness) |
| Takeover works | Manual brightness 494 → computed 31 from 8.44 lux |
| Manual wins | Setting brightness to 900 by hand is converted into an offset and kept (the app stays around 900 instead of pulling it back) |
| Matches stock | Same ambient: offset 0 wrote 474, system auto brightness wrote 465 (2% apart) |
| Offset 0 vs stock curve (re-checked) | App disabled and stock auto brightness enabled for comparison: at 7 lux stock wrote 244 vs curve 250; at 9 lux stock 295 vs curve 293 — 0.7%–2.4% apart, inside one-lux reading error |
| Offset 0 does not shift the baseline | After the fix: 105.7 lux → curve 607 / target 607 / written 606; continuous sampling in the 200 lux range kept target equal to the curve, with only a 1–2 unit write lag |
| Slow ramp | 20 → 900 lux: no movement for the first 1.2 s, then 413 → 432 → 551 → 751 → 990 → 1207 → 1443 → 1595 → 1702 over ~1.5 s |
| Short blips ignored | A 900 lux pulse lasting 500 ms caused zero writes over 3.5 s of sampling |
| Offset applied | 17.9 lux → curve 472 + offset 169 = wrote 641 |
| Offset ceiling | +511 reachable, wrote 562 |
| Autostart after reboot | Service comes up on its own; accessibility setting and offset both retained |
| Crashes | Nothing abnormal in logcat |

## Layout

```
AndroidManifest.xml                  manifest (accessibility service + WRITE_SETTINGS)
res/                                 resources (icon, layouts, accessibility config)
src/com/zbright/offset/
  MainActivity.java                  settings UI + status diagnostics
  BrightnessService.java             accessibility service, carrier only
  AutoBrightnessEngine.java          sensor → curve → offset → ramped write
  BrightnessCurve.java               reads the framework curve and interpolates
  OffsetStore.java                   offset and toggle storage
  NightSchedule.java                 night window, deduction amount and UI theme mode
  OutdoorMode.java                   outdoor threshold table, hysteresis, HBM switch handling
build.ps1                            offline build script
fetch-toolchain.ps1                  toolchain download script
```

---

## Support

If it's useful to you, feel free to buy me a coffee. Any amount, scan the code:

<p align="center">
  <img src="assets/reward/wechat.png" width="240" alt="WeChat Pay QR">
</p>
