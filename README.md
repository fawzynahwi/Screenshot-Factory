# BouncyShot

Vector/LSPosed module (libxposed API 102) that replaces the thumbnail animation of the HyperOS
screenshot app with one of four styles: Liquid morph (Android 13+; the screen pours into the corner
while the content ripples, with a bottom-only gradient and tiny dot grid that flow along), Polaroid (white flash, a tilted instant photo that develops
as it lands), Droplet (the screen pinches into a circle, falls, smacks the bottom and springs back
up into the thumbnail) or a bouncy Spring. Left/right is switchable in the settings.

The Scroll and Send buttons become round icon buttons in a single row (switchable in the settings).

Target: com.miui.screenshot RELEASE-1.6.2.11-02251424 (obfuscated names are pinned to this build).

Build: open in Android Studio, or `./gradlew assembleRelease` (needs Android SDK 37).
Install the APK, enable it in Vector for com.miui.screenshot, force-stop the screenshot app, take a screenshot.
Logs: Vector log, tag "BouncyShot" ("hooks installed" or "install failed").

## GitHub

Pushing to `main` builds the APK (Actions tab, artifact `BouncyShot-apk`).
Pushing a tag like `v0.1.0` also publishes it as a GitHub release.
Release builds are signed with the debug key, so APKs from different CI runs have different
signatures: uninstall before updating, or add your own keystore later.
