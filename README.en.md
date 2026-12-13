# Brightness Offset (com.zbright.offset)

**[Download APK](https://github.com/fhqwlt/AutoBrightnessOffset/releases/latest)** · No root required

[简体中文](README.md) | **English**

Applies a fixed offset **on top of your phone's own auto-brightness curve**. Set it once and it keeps working on its own. No root.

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

Quit the app when done. **No persistent notification is needed**: the accessibility service is bound automatically by the system after boot, which is exactly why it is used as the carrier.

## Reading the four status lines

| Display | Meaning |
|---|---|
| Curve: system config loaded, N light breakpoints | Your model's original auto-brightness curve was parsed successfully |
| Curve: system config unavailable, using built-in fallback | Your ROM obfuscated the resource name; a generic curve shape is used |
| Brightness range: 1 ~ 255 | The setting domain of *this* device — not every device uses 255 |
| Ambient X lux → base A / target B / written C | Live state, where B = A + offset |

## Known limitations (important)

- **The system "Auto brightness" toggle will show as off.** This is unavoidable for any takeover-style approach.
- The stock implementation also layers sensor fusion, doze freezing, face detection, content-based brightness and HDR policies. Third-party apps get none of that, so stability is slightly below stock.
- Some ROMs (HyperOS / ColorOS / EMUI) require turning off "Auto brightness" and "Extra dim" manually before writes take effect.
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
| Curve read | OK, 18 light breakpoints |
| Setting domain | 8 ~ 2047 (not 255; hardcoding 255 would cap you at 12% brightness) |
| Takeover works | Manual brightness 494 → computed 31 from 8.44 lux |
| Resists external writes | Forced to 1500 externally, pulled back to the curve value within 3 s |
| Offset applied | 24.1 lux → base 53 + offset 78 = wrote 144 |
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
build.ps1                            offline build script
fetch-toolchain.ps1                  toolchain download script
```

---

## Support

If it's useful to you, feel free to buy me a coffee. Any amount, scan the code:

<p align="center">
  <img src="assets/reward/wechat.png" width="240" alt="WeChat Pay QR">
</p>
