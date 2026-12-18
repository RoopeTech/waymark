# Waymark

**Waymark** is an independent, off-grid Android companion app for [MeshCore](https://github.com/meshcore-dev/MeshCore) LoRa mesh radios, built with **Google Antigravity** in Kotlin and Jetpack Compose.

> **Built with Google Antigravity:** Designed, architected, and implemented using Google Antigravity against the open-source MeshCore Companion Radio Protocol.

---

## Key Features

- **Multiple Radio Transports:** Bluetooth Low Energy (Nordic UART Service), Wi-Fi TCP (port `5000`, with multi-address fallback), USB OTG Serial (`-usb` builds), and a built-in MeshCore Simulator.
- **Always-On Background Link:** Persistent `connectedDevice` foreground service with a live, expandable Meshtastic-style notification banner (battery, nodes, uptime, noise floor, TX/RX counts, and one-tap Disconnect), plus automatic reconnect on app launch, USB plug-in, and Bluetooth power-on.
- **Messaging & Channels:** Unified inbox for `#Public`, `#hashtag`, private 16-byte key channels, direct messages, and room servers — with delivery/ACK ticks, tap-to-retry, emoji reactions, quick replies, 133-char chunking, search, filters, and CameraX QR code scanning.
- **Nodes & Repeater Admin:** Search, filter, and sort (`Recent`, `Name`, `Distance`) saved/heard nodes; view distance, bearing, and Maidenhead grid; run Trace Path and CayenneLPP telemetry; log in to repeaters and room servers for status, clock sync, and Remote CLI.
- **Spectrum & Traffic:** 5 chart styles (`Modern`, `Radio Screen`, `Analyzer`, `Waterfall`, `Line Chart`) with tap-to-inspect markers and a 2,048-packet RF traffic inspector.
- **Maps, Trips & Compass HUD:** `osmdroid` maps (`Standard`, `Satellite`, `Topo`), offline area caching, `.mbtiles` import, GPS trip recording with GPX export, and a live magnetometer Compass HUD pointing to any node.
- **Mesh Tools:** Wardrive mode, Range Test mode (CSV export), Line-of-Sight & 1st Fresnel Zone calculator, and a confirmation-armed Check-In / SOS Beacon.
- **9 Color Themes:** `Dark`, `Neon`, `Light`, `Sunlight`, `Night`, `Ocean`, `Cartoon`, `Red Radar`, and `Green Radar`.
- **Android Auto & Home Screen Widget:** `CarAppService` dashboard + voice-reply messaging notifications, and a `4×3` launcher widget showing status, channels/messages, nearby repeaters, and a one-tap **Advert** button.

---

## Screenshots

| Home | Chats | Conversation | Nodes |
| :---: | :---: | :---: | :---: |
| ![Home](docs/screens/01-home.png) | ![Chats](docs/screens/02-chats.png) | ![Conversation](docs/screens/03-conversation.png) | ![Nodes](docs/screens/04-nodes.png) |

| Spectrum | Map & GPS | Mesh Tools | Settings |
| :---: | :---: | :---: | :---: |
| ![Spectrum](docs/screens/05-spectrum.png) | ![Map](docs/screens/06-map.png) | ![Tools](docs/screens/07-tools.png) | ![Settings](docs/screens/08-settings.png) |

---

## Install & Auto-Update (Obtainium)

1. Install **Obtainium** on your Android device.
2. Tap **Add App** and enter:
   ```text
   https://github.com/RoopeTech/waymark
   ```
3. Tap **Add** and **Install** to get the latest release (`waymark-v<version>-debug.apk`).

You can also check for updates inside the app under **Settings › App Updates (GitHub)**.

---

## Documentation

- **[User Guide](USER_GUIDE.md)** — Complete walkthrough of every screen, tool, and setting.

---

## Building from Source

```bash
./gradle testDebugUnitTest assembleDebug --no-daemon
```

Release APKs are built and published automatically on `v*` tags via [android-release.yml](.github/workflows/android-release.yml).
