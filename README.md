# ColorOS 17 Charge FX

Plays the ColorOS 17 plug-in animation on any Android phone (minSdk 30), including above the lock screen.

## What was converted

| Stock file (SystemUI) | What it is | Where it ends up |
|---|---|---|
| `ripple_update_density_001.coz` | centre refraction ring: rotating crescents, RGB-split glow, 2.0 s timeline | `assets/coz/`, parsed at runtime by `CozLoader` |
| `WaterRippleAnimation.coz` | bottom shock-wave ring, 0.45 s timeline | `assets/coz/`, parsed at runtime |
| `OPPOSans4.0Charge.ttf` | battery-number font | `assets/` |
| `os15_charge_*`, `wired_charge_vooc_logo`, `stat_charge_normal` | SuperVOOC / VOOC / AirVOOC bolt + logo vectors | `res/drawable/` (unchanged) |
| `chargeOS13.json` | emitter data: the bolt "flash" keyframes (rotateY 160 to 0, bezier .27,0,.4,1, 69 frames) | used for the bolt entrance in the HUD |

A `.coz` is a ZIP with one entry `data` = `"CO"` + base64(JSON). The JSON holds the GLSL ES 3.00 shaders, every uniform and cubic-bezier keyframes.
`coz/CozFile.kt` reads that directly, so no Oppo runtime is needed. `tools/decode_coz.py` dumps the same data as plain JSON/GLSL (already done in `docs/decoded/`).

The shader maths is untouched. `gl/ShaderPatcher.kt` makes five small edits (NaN guards + replacing the last line, which composited onto SystemUI's own layer, with a transparent-overlay output). Each edit is logged in logcat (tag `ChargeFx/GL`).
Density is scaled by `screenWidth / 1080` (the layout the effects were authored on), so the ripple covers the same part of the screen on every phone.

## Lock screen / permissions

* Display over other apps (`SYSTEM_ALERT_WINDOW`): draws over apps and home.
* Accessibility service (`LockscreenAccessibilityService`): the only overlay type Android allows above the keyguard. It never reads the screen.
* Foreground service (`ChargingService`) + notification permission: receives `ACTION_POWER_CONNECTED`; started at boot.
* Battery unrestricted: keeps the listener alive. Optional "wake screen when plugged in".

## Known limits (please read)

1. **Siphon frames are missing.** All 157 `kgd_wired_charging_*_siphon_*.webp` in the zip are 1x1 pixels. `SiphonView` is ready and switches on by itself once real frames are placed in `assets/siphon/`.
2. **Particle assets are missing.** `chargeOS13/12.json` reference `flash.obj`, `tur.ptsg`, `white/inner/mask.astc`, which are not in the zip, so the particle rings are not reproduced.
3. **Refraction needs a wallpaper.** An overlay cannot read other windows. Pick your lock-screen image in the app for real refraction; otherwise a lens-shading fallback derived from the same refraction vector is used.
4. HUD sizes (`LEVEL_SP` etc. in `ChargeOverlayView`) are estimates, because the stock `@dimen` values were not in the extract.

Not compiled or run on a device by me; the shader maths was checked against a desktop simulation.
