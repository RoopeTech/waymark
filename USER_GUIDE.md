# Waymark User Guide

*Built with **Google Antigravity** for MeshCore off-grid LoRa mesh radios.*

---

## 1. Connecting Your Radio

Tap the **Connect** pill in the top-right corner of the **Home** screen to choose a transport:

- **BLE (Bluetooth Low Energy):** Tap **Scan**, grant Bluetooth permissions if prompted, and tap your MeshCore / Waymark device. Waymark remembers your last device and automatically reconnects on launch and when the radio powers back on.
- **Wi-Fi TCP:** Enter one or more IP addresses (comma-separated, e.g. `192.168.4.1, 192.168.1.50`) and port `5000`. Waymark tries each address in turn.
- **USB:** Connect a `-usb` MeshCore/Waymark build via USB OTG cable, tap **Refresh**, and select the serial device. Waymark also auto-connects when a USB radio is plugged in.
- **Sim:** Starts an interactive simulated node so you can explore every screen without hardware.

---

## 2. Home Dashboard & Background Banner

![Home Dashboard](docs/screens/01-home.png)

- **Clock & Grid:** Displays local time, date, Maidenhead grid square, and calculated Sunrise (`↑`) / Sunset (`↓`) times.
- **Advert:** Broadcasts a flood advertisement on the mesh.
- **Tools:** Opens the **Mesh Tools** sheet (Wardrive, Range Test, Line of Sight / Fresnel Zone, Check-In Beacon, Trace Path, Export CSV).
- **Persistent Notification Banner:** When connected, Waymark runs a `connectedDevice` foreground service showing battery, saved nodes, uptime, noise floor, TX/RX traffic, and a **Disconnect** button.

---

## 3. Chats & Channels

| Chats Inbox | Conversation |
| :---: | :---: |
| ![Chats](docs/screens/02-chats.png) | ![Conversation](docs/screens/03-conversation.png) |

- **Filter & Search:** Filter by `All`, `Unread`, `Channels`, `Direct`, or `Rooms`, or search by name/message. Long-press any thread to mute/unmute notifications.
- **Join / Create Channel (`+`):**
  - Join a `#hashtag` channel (key derived automatically via SHA-256).
  - Create a **Private** channel with a random 16-byte key.
  - Tap **Scan Channel QR** to join via camera.
- **In a Conversation:**
  - Long-press any message for **Message Actions** (emoji reactions, **Copy**, **Retry Send** if failed, and **Details & Path**).
  - Tap a failed (`!`) message to resend it immediately.
  - Messages over 133 characters are automatically split into numbered chunks (`[1/2]`, `[2/2]`).

---

## 4. Nodes & Repeater / Room Admin

![Nodes](docs/screens/04-nodes.png)

- **Browse & Sort:** Filter by `All`, `Companions`, `Repeaters`, `Rooms`, `Favorites`, or `Blocked`, and tap **Sort** to cycle `Recent` → `Name` → `Distance`.
- **Scan Contact QR:** Tap the QR icon in the top bar to scan a `meshcore://` contact QR code.
- **Node Detail:**
  - View public key, distance, bearing, Maidenhead grid, and share a contact QR code.
  - Run **Trace Path**, **Telemetry** (CayenneLPP), **Reset Path**, **Compass** HUD, or **Block / Remove**.
  - **Repeater / Room Admin:** Log in with your admin password, **Fetch Status**, **Sync Clock** (`clock sync`), or send **Remote CLI** commands (`ver`, `clock`, `neighbors`, `get freq`, etc.).

---

## 5. Spectrum & Traffic

![Spectrum](docs/screens/05-spectrum.png)

- **5 Chart Styles:** Switch between `Modern`, `Radio Screen`, `Analyzer`, `Waterfall`, and `Line Chart`.
- **Tap-to-Inspect:** Tap anywhere on the chart to see that moment's RSSI level, margin above the noise floor, and age.
- **Traffic Tab:** Lists up to 2,048 received packets with RSSI/SNR stats. Tap any packet to inspect its audience (`Direct`, `Group Channel`, `Node Advertisement`, etc.) and raw hex.

---

## 6. Maps, Offline `.mbtiles`, Trips & Compass HUD

![Map & GPS](docs/screens/06-map.png)

- **Map Layers:** Tap the layers button to cycle `Standard`, `Satellite`, and `Topo`.
- **Offline Maps & `.mbtiles`:**
  - Tap the **Cloud Download** button to cache the visible map area.
  - Tap the **Storage** button to view cache size, clear cached tiles, or import `.mbtiles` files from your phone.
- **Record Trip & GPX Export:** Tap the **Walking** button to start/stop recording a GPS trail, view distance and climb, and export `.gpx` via the Android share sheet.
- **Compass HUD:** Tap the **Compass** button (or **Compass** on any Node Detail page) to point a live needle toward that node using your phone's sensors.
- **Sync GPS:** Sends your phone's GPS coordinates to the connected radio.

---

## 7. Mesh Tools

![Mesh Tools](docs/screens/07-tools.png)

Open **Home › Tools**:
- **Wardrive Mode:** Sends periodic flood adverts (`15s`) while moving to map heard nodes.
- **Range Test Mode:** Sends numbered GPS-tagged pings (`Range #N @ <Grid>`), logs RSSI/SNR, and exports results as CSV.
- **Line of Sight & Fresnel Zone:** Calculates distance, bearing, and 60% / full 1st Fresnel zone clearance to any node at your active LoRa frequency.
- **Emergency / Check-In Beacon:** Confirmation-armed beacon that broadcasts your GPS coordinates, grid, and battery every 2 minutes on `#Public`.

---

## 8. Home Screen Widget, Android Auto & Settings

![Settings](docs/screens/08-settings.png)

- **Home Screen Widget (`4×3`):** Add the **Waymark Mesh** widget to your Android launcher to see connection status, battery, noise floor, unread count, recent channels/messages, nearby repeaters/nodes, and a one-tap **Advert** button.
- **Android Auto:** Supports `CarAppService` dashboard views and `MessagingStyle` voice-reply notifications.
- **Settings (Gear Icon on Home):** Configure 28+ regional LoRa presets or custom frequency/BW/SF/CR/TX power/path hash mode, export/import your private key, sync the radio clock, switch between all **9 color themes** (`Dark`, `Neon`, `Light`, `Sunlight`, `Night`, `Ocean`, `Cartoon`, `Red Radar`, `Green Radar`), toggle imperial/metric or 12h/24h, and check for GitHub app updates.
