# Fork changes

## Windows 0.1.11 / Android 0.1.10

- Assign the Windows small and large window icon slots from the embedded ICO at the window's DPI.
- Add tablet-side Disconnect from PC. Explicit stops persist across app reopen and surface lifecycle events; choosing a connection resumes streaming.
- Use Android Back to reopen connection settings with all drawing overlays hidden.
- Fix a duplicated hotspot subtraction in the streamed DXGI cursor compositor. DDA's position already locates the bitmap top-left; stroke mapping is unchanged.
- Treat Wi-Fi as a separate TCP transport with a user-configured pairing password. List local PC IPv4 addresses by adapter and expose password Generate/Show controls.
- Add an explicit Apply and reconnect action and expandable connection error details.
- Target physical USB devices with `adb -d` for tunnel setup and cleanup.
- Release the service state lock before awaiting session shutdown and serialize lifecycle commands separately.
- Abort stalled background video tasks, bound video writes and goodbye writes, and end sessions when the video sender stops.
- Recover the encoded reference chain by requesting and waiting for an IDR after queue overflow.
- Reconnect after decoder errors/backlog, bound input queues, clear stale samples and join old per-session jobs before reconnecting.
- Keep blocking socket writes and codec teardown off the Android UI thread. Release held keyboard/mouse pen bindings on injector destruction.
- Label HUD stream latency as estimated, match timestamps at decoder precision, and base display-delay estimates on the negotiated frame period.
- Default to 60 fps / 25 Mbps and avoid continuously requesting maximum decoder operating speed.
- Pause on Android's severe thermal status and prevent reconnect while it persists.
- Keep fork app IDs, settings and autostart task names separate from upstream.
- Use Gradle 8.7 with Android Gradle Plugin 8.5.2.

The original upstream history and licenses are preserved. These builds have been exercised on one MovinkPad 14 setup; broader hardware validation is pending.
