# Penflow Lab

A community fork of [ZPenFlow](https://github.com/zhangyushao0/zpenflow) for using a Wacom MovinkPad Android tablet as a Windows pen display over **USB or trusted local Wi-Fi**, with customizable pen buttons.

Current test builds: **Windows 0.1.11 / Android 0.1.10**. This is an experimental fork tested on one MovinkPad 14 setup, not an official Wacom product. Original authorship and the MIT / Apache-2.0 license files are retained. The [upstream English README](docs/upstream-README.md) is preserved for historical reference; its performance measurements and defaults describe upstream, not this fork.

## What this fork adds

- Direct TCP Wi-Fi connection with a user-chosen pairing password, alongside the USB ADB connection.
- PC address display with adapter names, password generation/reveal, and Apply and reconnect controls.
- Explicit physical USB device selection so an offline emulator does not break USB setup.
- Recovery for stalled video senders, decoder errors, excessive decoder backlog and encoded-frame queue overflow.
- Pause/Reconnect lock cleanup and release of held pen-button keyboard/mouse bindings on disconnect.
- Correct DXGI cursor bitmap placement. This fixed a reported brush-cursor offset in Adobe Fresco without changing stroke coordinates.
- A HUD switch that hides the statistics, resolution and connection button while drawing. Android Back reopens connection settings.
- Disconnect from PC on the tablet; intentional disconnection persists until you explicitly reconnect.
- Conservative defaults: 60 fps, HEVC, 25 Mbps, with 90/120 fps available for testing.
- A bounded Android decoder operating-rate hint and pause on Android's severe-or-higher thermal status. This relies on the device's thermal reporting and is not a guaranteed temperature limit.
- Explicit Windows taskbar and Alt-Tab icons.

See [CHANGELOG.md](CHANGELOG.md) for implementation details.

## Network privacy

**Wi-Fi traffic and the pairing password are unencrypted. Use only a trusted local network. Do not expose the port through your router.** The password is set by each user; there is no shared default password. It is stored in that user's PC settings and the tablet's private app preferences, not in this repository or in an APK built from these sources.

## Install test builds

When a release has been published in this fork's GitHub Releases page, download its Windows MSI and Android APK. Do not use the upstream release page to obtain this fork's features.

1. Close any original Penflow instance on both devices, including the PC tray icon. The two versions share Windows display/pen drivers and should not run together.
2. Install Penflow Lab on Windows and the APK on the tablet. The tablet package is `dev.penflow.lab`; the desktop application ID is `dev.penflow.lab.gui`, with settings under `%APPDATA%/Penflow Lab`.
3. For initial driver setup, open the PC app as administrator. If shown, click Install VDD and Install Pen Driver, approve the Windows prompts, then restart the app. This fork's MSI does not automatically install or remove shared drivers.
4. Keep the defaults for a short first test. Confirm drawing, pressure, hover, tilt and your custom pen-button bindings.

These are test builds: the Windows application is unsigned and the current Android APK is debug-signed. Keep Android signing keys private and reuse the same key for updates; changing it may require uninstalling the previous APK. CI-generated debug APKs use runner-generated signing keys and are not a stable update channel. See [docs/PUBLISHING.md](docs/PUBLISHING.md).

### USB

Select USB in the PC app and apply/reconnect when changing modes. Connect a data-capable USB cable, enable USB debugging on the tablet, and authorize the PC. Open the tablet app and choose Connect USB. Both apps remember their settings; an unplugged cable ends the USB session, and reconnecting normally reconnects automatically.

### Wi-Fi

1. Connect the PC and tablet to the same trusted LAN. The PC can use Ethernet to that router.
2. In the PC app, choose Wi-Fi. Use the displayed IPv4 address for the adapter connected to the tablet's LAN. Keep port `47891` unless you need another port.
3. Create or generate a pairing password, then click Apply and reconnect.
4. Allow this application and selected TCP port through Windows Firewall for the intended LAN. Scope access to the relevant local adapter address and remote subnet; a router being marked Public by Windows can otherwise cause silent timeouts. Each user must configure their own network addresses. This repository does not apply machine-specific firewall rules automatically.
5. On the tablet, open USB / Wi-Fi, enter the PC's address, port and matching password, then Connect Wi-Fi. A USB cable and USB debugging are not needed for Wi-Fi streaming.

On the PC, Pause stops the server. On the tablet, Android Back opens connection settings, where Disconnect from PC stops either mode and stays disconnected. Cancel only closes the menu. To resume after deliberate disconnection, choose Connect USB or Connect Wi-Fi.

### Hide drawing overlays

Turn off System → Show tablet HUD overlay in the PC app and apply/reconnect. Android Back opens the connection menu even when its button is hidden.

## Performance and validation

The tester reported smooth drawing over both USB and a dedicated local Wi-Fi router. These observations come from one setup. No controlled pen-to-photon latency comparison has been performed for this fork.

The HUD's `stream est` value estimates capture-to-display timing using clock synchronization and one negotiated frame period for display delay. It does not measure complete pen-input-to-panel latency or actual panel presentation.

Local validation at source preparation: 87 Rust tests passed; 11 GPU/interactive tests were skipped. Android: 14 unit tests passed. Strict Rust lints, formatting, frontend builds, Windows MSI packaging and APK signature checks passed. Windows adapter enumeration and the Wi-Fi setup controls were also checked. GitHub CI has not yet run for this fork; hardware-dependent behaviors still need broader testing.

## Build from source

Prerequisites: Windows 10/11 x64, Rust stable with rustfmt/clippy, Visual C++ build tools and Windows SDK, Node.js 20+, Tauri CLI 2, and Java 17 / Android SDK 34 for the tablet app.

```powershell
# From the repository root: stage unmodified upstream resources locally.
./installer/fetch-vdd.ps1
./installer/fetch-vmulti.ps1
./installer/fetch-adb.ps1

cd apps/penflow-gui/ui
npm ci
npm run build
cd ../../..

cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace

cd apps/penflow-gui/src-tauri
cargo tauri build --bundles msi
```

For Android, set `JAVA_HOME` and `ANDROID_HOME`, then run `gradlew.bat testDebugUnitTest assembleDebug` from `android`. The real pen/touch smoke test injects desktop input and must be run explicitly in an idle interactive session with appropriate permissions.

Driver/ADB downloads, local SDKs, compiler installations, logs, keystores, settings and build outputs are not source files to commit.

## Credits and licenses

Upstream: [zhangyushao0/zpenflow](https://github.com/zhangyushao0/zpenflow), based here on commit `f129cf51933c875c83c6e5d96d613a08518b7f42`. The original [MIT](LICENSE-MIT) and [Apache-2.0](LICENSE-APACHE) licenses are retained.

Credit for the original Penflow application and architecture belongs to **zhangyushao0 and the upstream contributors**. **[stmalk](https://github.com/stmalk)** maintains this community fork and provided feature direction and tablet testing. The fork's adaptations, debugging and documentation were developed with **ChatGPT / OpenAI Codex assistance**. That assistance is credited as a development tool, not as upstream authorship or an endorsement by OpenAI.

Bundled driver/tool binaries remain the work of their original authors. Their downloads and source projects are [Virtual Display Driver](https://github.com/VirtualDrivers/Virtual-Display-Driver), [VMulti](https://github.com/X9VoiD/vmulti-bin), and Google's Android SDK platform-tools; Microsoft utilities retain their respective notices and redistribution terms. Review the pinned upstream resources and notices before distributing installer binaries.

Wacom, MovinkPad and Pro Pen are trademarks of their owners. This fork is not affiliated with or endorsed by Wacom or the upstream author.
