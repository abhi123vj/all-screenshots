# All Screenshots

An LSPosed (Xposed) module that allows screenshots and screen recordings in
apps that block them, and stops Android notifying apps that a capture happened.

**Android 17 only.** Tested on one phone: a OnePlus 11 with LineageOS 24.0.
Screenshots are confirmed working there. Screen recording support is included but
has not been tested yet. Other Android 17 ROMs may differ.

> **Requires:** Magisk (or another root solution) with Zygisk, and LSPosed with
> module API 101 or newer.

## What it does

It runs **only in the Android system** (`system_server`). No module code is
loaded into any app, so apps hidden on Magisk's DenyList stay covered and can
stay there.

| Job | System method hooked | Effect |
|---|---|---|
| Allow screenshots | `WindowManagerService.getCaptureArgs` | Include secure windows — but only when the system screenshot tool is the caller |
| Allow recordings | `VirtualDisplayAdapter.createVirtualDisplayLocked` | Include secure windows — only for the built-in screen recorder |
| Hide screenshots | `WindowManagerService.notifyScreenshotListeners` | Apps are not told a screenshot was taken |
| Hide recordings | `registerScreenRecordingCallback`, `dispatchCallbacks` | Apps always hear "not recording" |

Each hook installs independently with a protective exception mode: if a ROM
update changes one method, that hook is skipped and logged, and the rest keep
working.

## What it does not do

- **Casting, screen sharing and accessibility services** still cannot capture
  secure windows — only the phone's own screenshot tool and recorder can.
- **DRM-protected video** (Netflix, etc.) stays black. That is copy protection
  on the video stream, not an app screenshot flag.
- **Detection by other means.** An app with access to your photos can still
  notice a new screenshot file appear. Grant photo access carefully.

## Please use it responsibly

The "hide" hooks remove the signal that tells another person you captured
content they shared expecting it to be private or to disappear. If a capture is
something the other person would mind, ask them — don't rely on this to do it
quietly. Many apps also treat tampering as grounds to restrict your account.

## Build

Install the toolchain into a directory and point `TOOLS` at it (or put it in
`./.build-tools/`, which is git-ignored):

```
<TOOLS>/jdk/                    Temurin JDK 21
<TOOLS>/bt/android-37.0/        Android build-tools 37.0.0
<TOOLS>/platform/android-37.0/  Android platform 37.0 (android.jar)
<TOOLS>/lib/api-102.0.0.aar     io.github.libxposed:api:102.0.0 (Maven Central)
```

Then:

```sh
TOOLS=/path/to/tools ./build.sh
```

The APK is written to `dist/`. On the first build a signing key is generated in
`./.keystore/` — **back it up and reuse it**, or Android will refuse to update
an already-installed copy. Neither `.keystore/` nor `dist/` is committed.

## Install

1. Install the APK from [Releases](https://github.com/abhi123vj/all-screenshots/releases),
   or your own build from `dist/`.
2. In LSPosed, enable the module with **only System Framework** in its scope.
3. Reboot.

Logs appear in LSPosed under the tag `AllScreenshots`. To remove it, disable it
in LSPosed and reboot. If the device won't boot, use Android safe mode (Magisk
disables modules) or `adb shell su -c "touch /data/adb/modules/zygisk_lsposed/disable"`.

### Upgrading from 1.0

Version 1.1 has a new package name, so Android treats it as a separate app.
Install and enable 1.1, uninstall 1.0 (`dev.local.allscreenshots`), then reboot.

## Acknowledgements

The Android hook points were learned by reading these open-source modules. No
code was copied from them:

- [LSPosed/DisableFlagSecure](https://github.com/LSPosed/DisableFlagSecure)
- [99keshav99/CaptureSposed](https://github.com/99keshav99/CaptureSposed)
- [cxOrz/SimpleDisableSecureFlag](https://github.com/cxOrz/SimpleDisableSecureFlag)

## License

MIT — see [LICENSE](LICENSE).
