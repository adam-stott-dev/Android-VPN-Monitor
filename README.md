<div align="center">

<img src="docs/brand/social-preview.png" width="860" alt="VPN Monitor: see at a glance whether your VPN is connected, on Android TV and Android phones. Beside it, a TV screen with a red border and a label saying VPN not connected.">

# VPN Monitor

[Download](https://github.com/adam-stott-dev/Android-VPN-Monitor/releases/latest) ·
[Website](https://adam-stott-dev.github.io/Android-VPN-Monitor/) ·
[Screenshots](#screenshots) ·
[Setting up](#setting-up) ·
[Good to know](#good-to-know)

</div>

A small background app that shows the VPN's status on top of whatever is on screen. Out of the
box, "VPN connected" shows for ten seconds and then becomes a faint green dot, and when
there's no VPN, a red border and a flashing "VPN not connected" stay on screen. You choose how each
looks.

## Features

- **Four styles:** a dot, a label with words, a border around the screen, or a full-screen message.
- **Two at once:** show a second style at the same time, such as a border with a label in the corner.
- **Primary and secondary:** start with something bold when the VPN changes, then switch to something
  smaller after a few seconds.
- **Your look:** any colour and opacity; steady, flashing or pulsing; and the speed, shape, size,
  position, distance from the edge, border thickness and wording.
- **Only in some apps:** limit any style to the apps you choose, such as a label that only shows in your
  video player.
- **Set separately** for connected and not connected, so you can have nothing at all while the VPN
  is on and a red border when it drops.
- **Live preview:** the real status changes on screen as you change its settings.
- **Remote or touch:** every setting works with a TV remote, and it starts by itself with the device.
- **Updates itself** from this repository's releases, using
  [android-app-auto-update](https://github.com/adam-stott-dev/android-app-auto-update).

## Screenshots

| | |
|---|---|
| ![A red border around the TV screen and a label in the corner saying VPN not connected](docs/screenshots/border-and-label.png)<br>**Two at once:** a border with a label in the corner. | ![A label with a green dot in the corner saying VPN connected](docs/screenshots/label.png)<br>**Label:** a few words in the corner, over any app. |
| ![A red full-screen message saying VPN not connected](docs/screenshots/full-screen.png)<br>**Full screen:** hard to miss. Close it with OK, Back or a tap. | ![The menu for when the VPN is not connected](docs/screenshots/status-menu.png)<br>**Primary and secondary:** what shows first, and what it switches to. |
| ![The settings for one style](docs/screenshots/style.png)<br>**Every detail:** changes show on screen straight away. | ![Choosing a colour from swatches or sliders](docs/screenshots/colour.png)<br>**Any colour:** pick one or mix your own. |
| ![A step of the setup guide](docs/screenshots/setup.png)<br>**Setup guide:** opens the right screen for each permission. | <p align="center"><img src="docs/screenshots/phone.png" width="180" alt="The settings on a phone"></p>**On a phone:** the same settings, by touch. |

The screenshots are rendered from the app's own code, over a plain background.

## What it checks

It asks Android whether any VPN is connected on the device. It makes no connections of its own,
except to check for updates.

If you limit a style to some apps, it also needs to know which app is open. Android only allows
that through an accessibility service, which stays off until you turn it on. It can't read what is
on screen, and nothing is saved or sent anywhere.

- It isn't a VPN or a kill switch: it doesn't block anything when the VPN is off.
- It can't tell whether the VPN's server is working, only that Android has the VPN connected.
- Some ad blockers and firewalls run as a VPN on the device, and count as one.
- A VPN on your router isn't visible to the device, so it shows as not connected.

## Setting up

1. Install the APK from the [latest release](https://github.com/adam-stott-dev/Android-VPN-Monitor/releases/latest).
   It needs Android 8.0 or later.
2. Open **VPN Monitor**. A setup guide takes you through each permission, with a button that
   opens the right screen.

The guide needs nothing from a computer. A few TVs have no screen for **Display over other
apps**, which the app can't work without. If yours is one, the guide says so, and you can turn
it on once from a computer instead:

```
adb shell appops set io.github.adamstottdev.vpnmonitor SYSTEM_ALERT_WINDOW allow
```

If a switch is greyed out (Android 13 and later), open the app's info screen, then its menu,
and choose **Allow restricted settings**.

## Good to know

- On Android 12 and later, Android limits everything except the full-screen message to 80%
  opacity, because touches pass through it to the app behind.
- Android hides other apps' overlays on some of its own screens, such as permission prompts
  and the lock screen.
- Flashing never goes above two flashes a second, and full screen dims rather than going
  dark, because fast flashing can trigger seizures.
- The full-screen message closes with OK, Back or a tap. The other styles never take the
  remote or touches.

## Building it yourself

You need JDK 17 and the Android SDK.

```
./gradlew testDebugUnitTest assembleRelease
```

The APK is in `app/build/outputs/apk/release/`, signed with your own debug key. An APK signed with
a different key can't install over it, so uninstall it before switching to a release from here.

## Releases

Every merge to `main` builds a signed APK and publishes it as a GitHub release, numbered
`0.1.<run number>`. The workflow needs these repository secrets, the same key every time:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

The app finds updates through GitHub's public releases, so the repository has to be public for
updates to work.

Pull requests run the same tests and build, and keep the APK as a download on the workflow run.
To publish again without a merge, run the Android workflow by hand on `main`.

## Website

The [website](https://adam-stott-dev.github.io/Android-VPN-Monitor/) is `docs/index.html`, served by GitHub
Pages from the `docs` folder on `main`. Its download button finds the newest release by itself.

## Licence

MIT, see [LICENSE](LICENSE).
