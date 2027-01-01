# HaloTV 6.0 · Release

HaloTV is a derivative of [Aerial](https://github.com/pengchujin/aerial-tv), not an official upstream release. Original copyright and MIT license are retained; see LICENSE-MIT.txt and NOTICE.md.

Standard and Guard are build 498 (`app.halotv.launcher`), and Lite is build 329 (`app.halotv.launcher.lite`). The app list uses Android launcher entries and the existing verified device shortcuts. The broader firmware activity scan has been removed. Home and folders display tiles from the current scan while keeping the user's saved arrangement.

Standard and Guard offer Glass (default) and Frosted for the home clock and weather. Open the clock and date tab of Time & Weather. Use Left and Right to preview the finish on Home, OK to save and Back to cancel. Glass uses a single native text fill without a raster outline. Lite keeps its existing typography.

The control center fades its backdrop and controls together. The power prompt starts on Cancel. On confirmation the existing accessibility service requests the TV’s own power menu, as in 5.0. The TV chooses the actions and may start a shutdown countdown. On unsupported devices use the remote’s power key.

Glass focus styles use narrow highlights and a small lift. The control center falls back to a static veil on older or constrained devices. Automatic text contrast treats the main header, status metrics and shortcuts separately when a wallpaper sample exists. Manual colors take precedence. Lite shares the settings palette and preview dimensions. Downloadable desktop fonts have been retired.

With the music island enabled, the flip clock in Standard and Guard shows a note, the title, an optional artist credit and five rounded bars on a single line. The bars indicate playback without sampling audio. They stay still under reduced motion or a lightweight rendering profile. The caption disappears on pause.

Video wallpaper requires confirmation on the TV after 15 seconds. The 5.3 playback and upload rules apply. Lite supports local video screensavers only. Magic App shape matching defaults to off on fresh installs.

Magic wallpapers are silent. Weather linkage and existing visuals are unchanged. Open the full-screen background app list by pressing Clean once in Control Center or the desktop shortcuts. Use Left or Right to select, OK to open, Up to request cleanup and Down to manage all eligible apps. Only visible launcher apps with a reported background process appear. Platform restrictions may hide processes or disallow cleanup. Try cleanup is a separate manual request. On supported systems, Standard and Guard can request cleanup for eligible third-party packages even if their processes are hidden. Lite only uses reported cached processes. Counts indicate requests, not confirmed terminations.

Chinese narration is available for Intro and Preschool. Import a matching pack from phone management after upgrading. Older packs can contain a different voice for the answer choices. Each of the eight built-in levels now has 300 questions. Parent-created questions are preserved. Downloads can continue when the settings window closes while the launcher process stays alive.

Select Block Drift or Pet Motion under Magic wallpapers. Both use the existing weather switch and adapt to the clock layout. Standard and Guard use the desktop island’s current music session to highlight the player in Block Drift. Pausing playback returns the highlight to the focused app. Lite follows desktop focus without listening for media sessions.

Holiday greetings are opt-out and prefetched. Only selecting the gift on Home can start a video. Three completions, expiry or opting out clear the local copy. Use the holidayGift field for manual playback clients. See [delivery notes](docs/holiday-greetings.md). No greeting video ships with the APK.

Reusable disk caches have a 1 GB budget shared by aerial video, generated tiles and online image caches. Old aerial spans are removed at startup and as new spans are written. The cleanup works in the background, and preserves user media, custom icons, settings and pending installs.

The phone settings app-icon chooser offers the bundled app icon, locally available library art or an uploaded image. The same sheet lets users rename apps.

The Control Center main panel has larger round shortcut icons and aligned icons across the button rows. The main panel's navigation chevrons have been removed.

Standard and Lite offer a separate default Home action through the TV system. HaloTV reads back the resolved Home after you return. The ADB confirmation lists each edition’s permissions, including accessibility where permitted. The same page reports each permission’s actual state and offers revocation. On older systems without local ADB permission management, the page shows the default Home option and the setup guide.

On supported Android versions the TV-side ADB page defaults to port 5555 for traditional debugging. Set the current port manually or choose Auto to look for a local _adb._tcp. service. Discovery falls back to 5555 if no service is found. Only local addresses are accepted. Wireless TLS debugging and six-digit pairing are not included.

Up to five optional app shortcuts are available under remote settings on the regular Home screen. The default keys are 1 through 5. Choose another digit or a color key, assign a visible app, or clear a shortcut. Choosing an occupied key swaps the two key assignments. Other apps, restricted modes, the screensaver and dialogs do not use these bindings.

Each permission row explains how HaloTV uses that access. The TV-side ADB flow includes a manufacturer startup permission only when the supported firmware operation is available and HaloTV can open the matching original system page. Other startup permissions can be checked manually in the TV settings.

The Coocaa K3 startup switch is an experimental adapter for model 7T634_P3H, Android 13, build `eng.www-da.20260902.162554`. After local ADB confirmation it checks and updates only this edition’s startup status. See the [K3 device report](https://github.com/pengchujin/aerial-tv/issues/864) for the firmware evidence. The HaloTV in-app flow still requires testing on the matching television.

Standard and Guard settings pickers display in their parent window and handle D-pad navigation independently of Compose focus. In Apps and Dock, Dock animation defaults to Focus wave. Select No animation to keep the Dock plate flat while navigating apps.

The TV interface defaults to the bundled Inter variable font, with a system fallback for older Android versions and missing characters. Chinese labels use a slightly heavier fallback weight by default. See [notices](NOTICE.md) and [maintenance notes](BUILD-NOTES.md).

The flip clock fits all hour and minute digits to a shared visible height, including the bitmap fallback on older devices.

## 6.0 release

- Standard and Guard 498, Lite 329. Keep the same edition when upgrading. See [build notes](BUILD-NOTES.md).
- The desktop, app grid, menus, settings, media panels and family screens use the revised TV layout. Time and weather can be placed on the left, in the center, on the right or in the status bar.
- Experimental canvas, refresh trials and the performance probe have been retired. Video resolution caps and playback error handling still apply.
- See [license guide](LICENSE), [scope](LICENSE-SCOPE.md), [original MIT terms](LICENSE-MIT.txt) and [third-party notices](NOTICE.md).

## Build

Use JDK 17 and Android SDK 36. Set the local Android SDK location through `local.properties` or your environment. Release signing is private and excluded. For your own builds, create `local/independent-signing.properties` with `storeFile`, `storePassword`, `keyAlias`, and `keyPassword` pointing to your own keystore; never commit it. A build signed with another key cannot replace an official installation.

```
./gradlew :app:assembleStandardRelease :app:assembleGuardRelease :lite:assembleRelease
# Only for distribution builds signed with the original HaloTV key
python3 tools/verify-halo-signature.py app/build/outputs/apk/standard/release/app-standard-release.apk app/build/outputs/apk/guard/release/app-guard-release.apk lite/build/outputs/apk/release/lite-release.apk
./gradlew :app:testStandardReleaseUnitTest :app:testGuardReleaseUnitTest :lite:testReleaseUnitTest
```

Use the existing independent signing configuration for an upgrade with the same certificate. Without a key use Debug, or pass `-PunsignedCheck=true` to check an unsigned Release build locally. The Lite `-Pnohome` build has its own .nohome application ID and keeps the launcher entry. The old 3.2.x release notes are historical. See docs/ARCHITECTURE.md for source navigation and docs/HALOTV-PERMISSIONS.md for feature permissions. Upstream Aerial installer scripts require an explicit opt-in. Use tools/halo-guard.sh for the independent HaloTV desktop guard.

[Website](https://halo-tv.pages.dev/) · [Releases](https://github.com/Null9797/halo-tv/releases)

The TV-hosted phone page places four shortcuts below the preview. Wallpapers & Screensaver groups photo and video uploads, online libraries, local media, and screensaver settings. The information button opens About and language selection. Send APK opens the existing same-edition HaloTV update form and still requires TV confirmation. Tap an application to edit its name, artwork and visibility. Changes in this editor are submitted on Done. No separate mobile app update is required.


**HaloTV 6.0 正式版**　请先查阅 [适用范围](LICENSE-SCOPE.md) 与 [个人使用与非商业许可](LICENSE-HaloTV.md)。历史 MIT 及第三方授权继续适用。
