English | [简体中文](README.zh_CN.md) | [日本語](README.ja.md)

# Hail (雹) — Haoke Community Edition

[![License](https://img.shields.io/badge/License-GPL--3.0--or--later-blue.svg)](LICENSE)

> **Haoke Community Edition (`v1.11.0-haoke.3`, `versionCode 38`)** — Based on upstream [`aistra0528/Hail`](https://github.com/aistra0528/Hail) `v1.11.0` (`8bd6f4d`), licensed under `GPL-3.0-or-later`.
>
> **Official Download & Software Page (Haoke Tools):** [https://www.haoke.org/software/21a5908a4dc35e38](https://www.haoke.org/software/21a5908a4dc35e38)

## Haoke Edition Highlights (`v1.11.0-haoke.3`)

- **Style C "Warm Tactile Clay" 2.5D UI Redesign**: Full native redesign across Home, Apps, Settings, About, Environment Diagnostics dialog, update dialog, and home screen widgets, with both Light (Warm Paper Clay) and Dark (Warm Charcoal Clay) themes, curved tactile bottom dock, centered spherical freeze button, adaptive hexagonal icon, and bundled commercial-free `Noto Sans SC` (SIL OFL 1.1).
- **Strict Primary-Language Localization**: Maps `zh*` primary system language to Simplified Chinese (`雹`) and all other primary languages to English (`Hail`), with full 275-key parity across resource qualifiers.
- **Safety & Reliability Improvements**:
  - 6-item **Environment & Permission Diagnostics** dialog (`Root`, `Shizuku`, `Dhizuku`, `Device Owner`, `Usage Access`, `Notification Access`) with one-tap mode recommendation and copyable report.
  - **Mode-switch freeze-lock protection** (warns to unfreeze existing frozen apps before switching across Disable / Hide / Suspend families) and **critical system app warning** before adding launchers/IMEs/core packages.
  - Optional **Force-stop before suspend** (Root - Suspend mode), biometric re-authentication after returning from background, instant dark theme switching without wallpaper dynamic-color override, and tightened widget broadcast manifest exposure.
- **Everyday Usability Additions**:
  - Home status summary + 4-state filter chips (`All / Unfrozen / Frozen / Whitelisted`), **Temporary Unfreeze & Launch** with timed auto re-freeze (`10 / 15 / 30 / 60 / 120 min`), SAF pure-local JSON config backup/restore, recent 50-item operation log, uninstalled residual cleanup, multi-tag batch assignment bar in Apps, external whitelist API, and `2×1` / `1×1` adaptive one-tap freeze desktop widgets.
- **Signed Version Update Notifications**: Opt-in read-only Ed25519-signed version check (`GET https://www.haoke.org/api/client-updates/v1/com.aistra.hail/stable`) on foreground home screen or manually from About; zero telemetry, zero ads, zero background polling, zero legacy remote popups.

## Release Artifact, Signing & Verification

- **Current Version**: `1.11.0-haoke.3` (`versionCode 38`), Package ID: `com.aistra.hail`
- **Requirements & ABIs**: Android 6.0+ (`minSdk 23`, `targetSdk 36`); universal APK (`arm64-v8a`, `armeabi-v7a`, `x86`, `x86_64`)
- **Download Page**: [https://www.haoke.org/software/21a5908a4dc35e38](https://www.haoke.org/software/21a5908a4dc35e38) *(Installer binaries are distributed via the Haoke software page rather than attached to GitHub Releases.)*
- **APK Size**: `16,577,181` bytes (`15.81 MB`)
- **APK SHA-256**: `41A5A8802F23A0E5703273E7498D1D4530F35FE4FE8A6E29EC625EF1DAFDCA3D`
- **Release Signing Certificate SHA-256** (independent Haoke release key, V1+V2 verified): `49b62d8bf9e37940c2035dddfec4c532931d82dc84a137a493e4c5b8f76b2202`
- **Upgrade / Coexistence Note**: Keeps package ID `com.aistra.hail` for full Tasker / MacroDroid / shortcut / `dpm` compatibility. Because the signing certificate differs from upstream official builds, back up your configuration and uninstall the upstream build before installing this edition.
- **Verification Scope**:
  - `AUTO TESTED`: `:app:testDebugUnitTest` (26/26 passed, 8 test classes covering core logic, locale, backup, log, critical-app guard, and signed-update verifier/state machine) & `:app:lintVitalRelease` passed.
  - `EMULATOR TESTED`: MuMu Android 15 (`x86_64/arm64`) release APK cold start, app selection, light/dark themes, diagnostics dialog, manual update check, About link, and widget registration verified.
  - `NOT TESTED`: Physical Android device installation and Shizuku/Dhizuku/Device Owner runtime freeze verification on physical hardware were not executed in this build environment.

## Building from Source

1. Install JDK 17+ and Android SDK (compileSdk/targetSdk 36).
2. Copy `signing.properties.sample` to `signing.properties` (kept out of Git) or build unsigned debug/release variants.
3. Run `./gradlew :app:testDebugUnitTest :app:assembleRelease`.
4. Additional third-party licenses: `net.i2p.crypto:eddsa:0.3.0` (`CC0-1.0`), `Noto Sans SC` (`SIL OFL 1.1`, included at `app/src/main/assets/licenses/NotoSansSC-OFL.txt`).

---

## Upstream Overview (Hail)

Hail is a free-as-in-freedom software to freeze Android apps. Upstream repository: [`aistra0528/Hail`](https://github.com/aistra0528/Hail).

## Freeze

Freeze is a word that describes the action of **blocking (immediately stopping) apps when they are not needed/in-use (
on-demand request)** which in turn helps the device to cut down on the usage of RAM and save power. Users can also
unfreeze them to revert to their original state.

In general, "freeze" means disable, but also Hail can "freeze" apps by hiding and suspending them.

### Disable

Disabled apps will not be shown in the launcher and will be shown as "Disabled" in the installed apps list. Enable them
to revert the action.

### Hide

Hidden apps will not be shown in the launcher and in the installed apps list. Unhide them to revert the action.

> While in this state, which is almost like an uninstalled state, the package will be unavailable, however, the
> application data and the actual package file will not be removed from the device.

### Suspend (Android 7.0+)

Suspended apps will have their icons shown in grayscale within the device's launcher. Unsuspend them to revert the
action.

> While in this state, the application's notifications will be hidden, any of its started activities will be stopped and
> it will not be able to show toasts, dialogs or even play audio. When the user tries to launch a suspended app, the
> system will, instead, show a dialog to the user informing them that they cannot use this app while it is suspended.

Suspend only prevents the user from interacting with the app, it does **NOT** prevent the app from running in the
background.

## Working mode

**Any app that has been frozen on Hail will need to be unfrozen by the same working mode.**

1. For devices supporting wireless debugging (Android 11+) or rooted devices, `Shizuku` is recommended.

2. For rooted devices, `Root` is an alternative. **It is slower.**

| Privilege                                                                                         | Force Stop | Disable | Hide | Suspend | Uninstall/Reinstall (System Apps) |
|---------------------------------------------------------------------------------------------------|------------|---------|------|---------|-----------------------------------|
| Root                                                                                              | ✓          | ✓       | ✓    | ✓       | ✓                                 |
| Device Owner                                                                                      | ✗          | ✗       | ✓    | ✓       | ✗                                 |
| Privileged System App                                                                             | ✓          | ✓       | ✗    | ✗       | ✗                                 |
| [Shizuku](https://github.com/RikkaApps/Shizuku) (root)/[Sui](https://github.com/RikkaApps/Sui)    | ✓          | ✓       | ✓    | ✓       | ✓                                 |
| [Shizuku](https://github.com/RikkaApps/Shizuku) (adb)                                             | ✓          | ✓       | ✗    | ✓       | ✓                                 |
| [Dhizuku](https://github.com/iamr0s/Dhizuku)                                                      | ✗          | ✗       | ✓    | ✓       | ✗                                 |
| [Island](https://github.com/oasisfeng/island)/[Insular](https://gitlab.com/secure-system/Insular) | ✗          | ✗       | ✓    | ✓       | ✗                                 |

### Device Owner

**You must remove Hail as a device owner before you can uninstall it**

#### Set device owner by adb

[Android Debug Bridge (adb) Guide](https://developer.android.com/studio/command-line/adb)

[Download Android SDK Platform-Tools](https://developer.android.com/studio/releases/platform-tools)

Issue adb command:

```shell
adb shell dpm set-device-owner com.aistra.hail/.receiver.DeviceAdminReceiver
```

In response, adb prints this message if device owner has been successfully set:

```
Success: Device owner set to package com.aistra.hail. Active admin set to component {com.aistra.hail/com.aistra.hail.receiver.DeviceAdminReceiver}
```

Search the message by search engine otherwise.

#### Remove device owner

Settings > Remove Device Owner

### Privileged System App

The following privapp-permissions is required:

```xml
<?xml version="1.0" encoding="utf-8"?>
<permissions>
    <privapp-permissions package="com.aistra.hail">
        <permission name="android.permission.PACKAGE_USAGE_STATS"/>
        <permission name="android.permission.FORCE_STOP_PACKAGES"/>
        <permission name="android.permission.CHANGE_COMPONENT_ENABLED_STATE"/>
        <permission name="android.permission.MANAGE_APP_OPS_MODES"/>
    </privapp-permissions>
</permissions>
```

To use this mode, you should install Hail as a privileged system app.

The recommended approach is to import Hail when building your ROM, here's an example for `Android.bp`:

```bp
android_app_import {
    name: "Hail",
    apk: "Hail.apk",
    privileged: true,

    dex_preopt: {
        enabled: false,
    },
    presigned: true,
    preprocessed: true,

    required: ["privapp-permissions_com.aistra.hail.xml"]
}

prebuilt_etc {
    name: "privapp-permissions_com.aistra.hail.xml",
    src: "privapp-permissions.xml",
    sub_dir: "permissions",
}
```

## Revert

### By adb

Replace com.package.name to the package name of target app.

```shell
# Enable app
adb shell pm enable com.package.name
# Unhide app (root required)
adb shell su -c pm unhide com.package.name
# Unsuspend app
adb shell pm unsuspend com.package.name
```

### Modify file

Access `/data/system/users/0/package-restrictions.xml`, this file stores the restrictions about apps. You can modify,
rename or just delete it.

- Enable app: Modify the value of `enabled` from 2 (DISABLED) or 3 (DISABLED_USER) to 1 (ENABLED)

- Unhide app: Modify the value of `hidden` from true to false

- Unsuspend app: Modify the value of `suspended` from true to false

### Wipe data by recovery

**None of my business :(**

## API

```shell
adb shell am start -a action -e key value
```

`action` can be one of the following constants:

- `com.aistra.hail.action.LAUNCH`: Unfreeze and launch target app. If it is unfrozen, it will launch directly.
  `key="package"` `value="com.package.name"`

- `com.aistra.hail.action.FREEZE`: Freeze target app. It must be checked at Home. `key="package"`
  `value="com.package.name"`

- `com.aistra.hail.action.UNFREEZE`: Unfreeze target app. `key="package"` `value="com.package.name"`

- `com.aistra.hail.action.FREEZE_TAG`: Freeze all non-whitelisted apps in the target tag. `key="tag"` `value="Tag name"`

- `com.aistra.hail.action.UNFREEZE_TAG`: Unfreeze all apps in the target tag. `key="tag"` `value="Tag name"`

- `com.aistra.hail.action.FREEZE_ALL`: Freeze all apps at Home. `extra` is not necessary.

- `com.aistra.hail.action.UNFREEZE_ALL`: Unfreeze all apps at Home. `extra` is not necessary.

- `com.aistra.hail.action.FREEZE_NON_WHITELISTED`: Freeze all non-whitelisted apps at Home. `extra` is not necessary.

- `com.aistra.hail.action.FREEZE_AUTO`: Auto freeze apps at Home. `extra` is not necessary.

- `com.aistra.hail.action.LOCK`: Lock screen. `extra` is not necessary.

- `com.aistra.hail.action.LOCK_FREEZE`: Freeze all apps at Home and lock screen. `extra` is not necessary.

or use following `schema`:

- `hail://launch?package=xxx`

- `hail://freeze?package=xxx`

- `hail://unfreeze?package=xxx`

- `hail://freeze_tag?tag=xxx`

- `hail://unfreeze_tag?tag=xxx`

- `hail://freeze_all`

- `hail://unfreeze_all`

- `hail://freeze_non_whitelisted`

- `hail://freeze_auto`

- `hail://lock`

- `hail://lock_freeze`

## Help Translate

To translate Hail into your language, or to improve an existing translation,
use [Weblate](https://hosted.weblate.org/engage/hail/).

[![Translation status](https://hosted.weblate.org/widgets/hail/-/multi-auto.svg)](https://hosted.weblate.org/engage/hail/)

## License

    Hail - Freeze Android apps
    Copyright (C) 2021-2026 Aistra
    Copyright (C) 2022-2026 Hail contributors

    This program is a free software: you can redistribute it and/or modify
    it under the terms of the GNU General Public License as published by
    the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>.
