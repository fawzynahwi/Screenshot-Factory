<p align="center">
  <img src="icon.png" width="112" alt="BouncyShot icon">
</p>

<h1 align="center">BouncyShot</h1>

<p align="center">
  Fluid, bouncy screenshot animations for HyperOS.<br>
  A Vector / LSPosed module that replaces the thumbnail animation of the system screenshot app.
</p>

## Previews

<table>
  <tr>
    <td align="center"><img src="docs/previews/liquid.gif" width="200" alt="Liquid morph"><br><b>Liquid morph</b><br><sub>the screen pours into the corner</sub></td>
    <td align="center"><img src="docs/previews/polaroid.gif" width="200" alt="Polaroid"><br><b>Polaroid</b><br><sub>flash, tilted instant photo</sub></td>
    <td align="center"><img src="docs/previews/droplet.gif" width="200" alt="Droplet"><br><b>Droplet</b><br><sub>falls, smacks, reforms</sub></td>
    <td align="center"><img src="docs/previews/spring.gif" width="200" alt="Spring"><br><b>Spring</b><br><sub>bouncy shrink</sub></td>
  </tr>
</table>

> These clips were recorded on a real device (HyperOS 3, thumbnail on the right) **before** the round icon
> buttons were added, so they still show the stock Scroll / Send text buttons.

## Styles

| Style | What it does |
| --- | --- |
| **Liquid morph** | A translucent color gradient with a tiny dot grid flashes at the bottom of the screen. The content itself deforms: the screen funnels into the corner with a ripple running through it, and the gradient and dots flow along and fade out. Needs Android 13+ (runs as a GPU shader). |
| **Polaroid** | The screen flashes white, shrinks into a tilted instant photo with a white card, drops into the corner and settles with a wobble. The photo develops from grey and washed out to full color as it lands. |
| **Droplet** | The screen pinches into a circle, falls like a droplet, smacks the bottom, squashes flat and springs up into the thumbnail. |
| **Spring** | The stock animation, retuned with a bouncier spring and a longer duration. |

Liquid, Polaroid and Droplet always land at the bottom corner. Spring can also land at the top, like stock.

## Round icon buttons

The stacked **Scroll** and **Send** text buttons can be replaced by two round icon buttons side by side,
centered over the thumbnail. Tapping them does the same thing as before. Switch it off in the app to get the
stock buttons back.

## Settings

Open the BouncyShot app (it connects to the framework, so the module has to be enabled first).

| Setting | Notes |
| --- | --- |
| Custom screenshot animation | Master switch. Off means fully stock. |
| Animation style | Liquid morph, Droplet, Polaroid or Spring. |
| Placement | Thumbnail on the left or right. Bottom or top (Spring only). |
| Feel | Duration for all styles, bounciness for Spring. |
| Liquid morph | Morph strength and dot spacing. |
| Buttons | Round icon buttons on or off. |
| Restart screenshot app | Force-stops the screenshot app (needs root) so an update gets loaded. |

Changes apply on the next screenshot.

## Requirements

- **Device:** developed and tested on HyperOS 3.0.305 (Android 16).
- **Screenshot app:** `com.miui.screenshot` version `RELEASE-1.6.2.11-02251424`. The app is obfuscated, so the
  hooks are tied to this build. On a different version the module logs `install failed` and the stock
  animation keeps working.
- **Framework:** Vector (or another framework that implements the libxposed API, API 101 or newer; tested with
  API 102), with the module enabled for `com.miui.screenshot` only.
- **Root:** only for the *Restart screenshot app* button (tested with KernelSU Next). The module itself does not
  need it.
- **Liquid morph:** Android 13 or newer. On older versions it falls back to Polaroid.

## Install

1. Download the APK from the latest release, or from the **Actions** tab (artifact `BouncyShot-apk`).
2. Install it and enable the module in Vector, with `com.miui.screenshot` as its scope.
3. Open BouncyShot and tap **Restart screenshot app** (or force-stop the screenshot app yourself, or reboot).
4. Take a screenshot.

After every update, restart the screenshot app again. Vector keeps the previously loaded version in that process
until it restarts, which looks like "the update did nothing".

## Troubleshooting

Search the Vector log for the tag `BouncyShot`.

| Log line | Meaning |
| --- | --- |
| `hooks installed (x.y.z)` | The module loaded and hooked the screenshot app. |
| `animation start: ... style=N` | An animation ran. `style` is 0 Droplet, 1 Polaroid, 2 Spring, 3 Liquid. |
| `install failed` | A name the module looks for is missing: most likely a different screenshot app version. |
| `animation override failed` | An error during the animation. The log has the details. |
| `liquid shader failed to compile` | The device can't run the shader. The module falls back to Polaroid. |
| nothing | The module isn't enabled for `com.miui.screenshot`, or the app wasn't restarted. |

If something looks wrong, switch to **Spring**: it only retunes the stock animators.

## Build

Pushing to `main` builds the APK with GitHub Actions (**Actions** tab, artifact `BouncyShot-apk`). Pushing a tag
like `v0.6.4` also publishes it as a release.

Locally:

```
./gradlew assembleRelease
```

You need JDK 21 and the Android SDK 37. Release builds are signed with the debug key, so APKs from different
builds have different signatures: uninstall before updating, or add your own keystore.

## How it works

The module hooks the screenshot app through libxposed. It leaves the stock animators running (so the end state
is always exactly the stock thumbnail) and, every frame, overrides what is drawn:

- **Spring:** swaps in a lower-damping spring interpolator and a longer duration.
- **Droplet and Polaroid:** drive the screenshot view's scale, rotation, position, rounded clip and color filter
  from a pure function of progress (`Droplet.java`, `Polaroid.java`). Polaroid adds a white card view behind the
  photo.
- **Liquid morph:** one AGSL shader (`Liquid.java`) draws the whole animation on the screenshot view. For each
  pixel it works out where that pixel comes from in the screenshot, which is what makes the content bend.
- **Round buttons:** restyle the two buttons and take over the per-frame resizing the app does, so they stay
  round and sit in one row.

## Credits and license

Built on the [libxposed](https://github.com/libxposed) API and its example module. Licensed under the
Apache License 2.0, see [LICENSE](LICENSE).
