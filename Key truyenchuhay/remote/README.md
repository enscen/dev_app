# Android Remote Screen Mirror

New remote-control stack that does not depend on `scrcpy`/ADB for the video path.

Folders:

- `AndroidRemoteHost`: APK installed on the phone. It captures the screen with MediaProjection and sends JPEG frames by WebSocket.
- `AndroidRemoteMirror`: Windows viewer. It includes a local WebSocket relay and displays the latest frame with frame dropping to keep latency low.

## Connection priority

1. `USB smooth`: highest FPS/lowest latency. The Windows EXE opens the bundled scrcpy mirror automatically when USB or wireless ADB is available.
2. `Same Wi-Fi`: no USB required after the APK is installed. Open the Windows QR screen, choose `Same Wi-Fi`, then scan from Android.
3. `Other IP`: for different Wi-Fi/networks. Use a reachable VPN/public/forwarded endpoint such as `ws://100.64.1.2:8765/remote`.

Run `Enscen Remote App.exe` normally to auto-pick the smooth USB/ADB path first. Run `Enscen Remote App.exe --remote` to force the QR/wireless screen.

## QR pairing flow

Open `Enscen Remote App.exe --remote` on Windows. The main screen shows QR options for same-Wi-Fi or other-IP pairing.

On Android:

1. Open `Android Remote Screen Host`.
2. Tap the QR card or `SCAN PC QR`, then scan the Windows QR inside the app.
3. Tap `HOST` to send the phone screen to PC, then allow screen capture.
4. Tap `VIEWER` to view/control the PC screen from the phone.
5. Tap `BACK` to return to the pairing screen.

When USB debugging is connected in QR mode, Windows runs `adb reverse tcp:8765 tcp:8765` only as a convenience for auto-opening the Android app. The pairing URL still prefers LAN unless you choose the USB smooth/scrcpy mode.

The Windows package bundles `platform-tools\adb.exe`, so target PCs do not need Android Platform Tools installed.

## Basic LAN flow

1. Install `Enscen Remote App.apk` on the phone.
2. Run `Enscen Remote App.exe --remote` on Windows.
3. Choose `Same Wi-Fi`, open Enscen Remote App on the phone, and scan the Windows QR.
4. Tap `HOST` to send the phone screen to PC, or `VIEWER` to receive the PC screen.
5. Allow screen capture.
6. For touch control, press `Enable remote touch control` and enable `Android Remote Input` in Accessibility settings.

## Different-network flow

This app removes the need for ADB over the network, but the phone still must reach a WebSocket relay.

Options:

- PC has a public/VPN IP: click `Other IP` in the Windows app and enter `ws://PUBLIC_OR_VPN_IP:8765/remote`, then scan the QR.
- Use a small VPS relay: run the Windows app on the VPS/remote Windows box, or later replace it with a standalone relay using the same WebSocket protocol.
- Router port forwarding: forward TCP `8765` to the Windows PC, then use `ws://PUBLIC_IP:8765/remote`. Use only on trusted networks.

## Performance tuning

- Start with `FPS=15`, `JPEG=55`.
- For smoother LAN: try `FPS=20`, `JPEG=60`.
- For weak network: try `FPS=10`, `JPEG=45`.
- The Windows app drops stale frames before decoding, so it prioritizes low latency over recording every frame.
- The Android app caps the long side to about `1280px`; this keeps CPU/network usage lower.

## Current limitations

- This first version streams video only with JPEG frames, so it is not as efficient as scrcpy/H.264 yet.
- Accessibility is required for remote tap/swipe control.
- QR scanning is built into the APK with Camera2 + ZXing core, so no external QR scanner app is needed.
- Physical phone screen-off mirroring is better handled by the existing scrcpy app. MediaProjection remote mode is intended for cross-network access without ADB.
