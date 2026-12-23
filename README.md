<p align="center">
  <img src="docs/images/logo.svg" width="128" alt="">
</p>

<h1 align="center">VPN Monitor</h1>

<p align="center">See at a glance whether your VPN is connected, on Android TV and Android phones.</p>

A small background app that shows the VPN's status on top of whatever is on screen: green
when a VPN is connected, flashing red when it isn't. You choose how each looks.

![The full-screen message shown when the VPN isn't connected](docs/images/screenshots/full-screen.png)

| | |
| --- | --- |
| ![A red border around the screen while its settings are open](docs/images/screenshots/border.png) | ![A label saying VPN connected over the home screen](docs/images/screenshots/label.png) |
| Border, previewed live while you change it | Label, over another app |
| ![Choosing a colour from swatches or sliders](docs/images/screenshots/colour.png) | |
| Any colour, with a remote or by touch | |

- **Four styles:** a dot, a label with words, a border around the screen, or a full-screen message.
- **Set separately** for connected and not connected, so you can have nothing at all while the
  VPN is on and a red border when it drops.
- **Your look:** any colour, steady, flashing or pulsing, and the speed, opacity, shape, size,
  position, thickness and wording.
- **Primary and secondary styles:** show the primary style all the time, or for a few seconds after a
  change. An optional secondary style can then take its place, with its own look, colour, opacity
  and everything else.
- **Two at once:** either style can also show a second one with settings of its own, such as a border
  with a label in the corner.
- **Live preview:** the real status changes on screen as you change its settings.
- Works with a remote or by touch, and starts by itself when the device turns on.
- Keeps itself up to date from this repository's releases, using
  [android-app-auto-update](https://github.com/adam-stott-dev/android-app-auto-update).

## What it checks

It asks Android whether any VPN is connected on the device, and nothing else. It makes no
connections of its own, except to check for updates.

- It isn't a VPN or a kill switch: it doesn't block anything when the VPN is off.
- It can't tell whether the VPN's server is working, only that Android has the VPN connected.
- Some ad blockers and firewalls run as a VPN on the device, and count as one.
- A VPN on your router isn't visible to the device, so it shows as not connected.

## Setting up

1. Install the APK from the [latest release](../../releases/latest). It needs Android 8.0 or later.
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

## Releases

Every merge to `main` builds a signed APK and publishes it as a GitHub release, numbered
`0.1.<run number>`. The workflow needs these repository secrets, the same key every time:
`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

The app finds updates through GitHub's public releases, so the repository has to be public for
updates to work.

Pull requests run the same tests and build, and keep the APK as a download on the workflow run.
To publish again without a merge, run the Android workflow by hand on `main`.

## Licence

MIT, see [LICENSE](LICENSE).
