# Privacy Policy — ETTCounter

[日本語版 (Japanese)](privacy-policy-jp.md)

Last updated: December 2, 2026

## 1. Overview

**ETTCounter** is an unofficial, non-profit, open-source companion application for **Eleven Table Tennis** on Meta Quest, Android, and iOS. It is not affiliated with, endorsed by, or associated with For Fun Labs, Inc. or Meta Platforms, Inc.

## 2. Information Accessed

ETTCounter reads gameplay log files generated locally by Eleven Table Tennis only when you enable **Logging** and **File Sharing** inside Eleven Table Tennis:

- **On Meta Quest:** ETTCounter connects locally to `http://127.0.0.1:8090` on your headset.
- **On Android and iOS:** ETTCounter connects over your local Wi-Fi network to `http://<Meta Quest IP>:8090` using the Quest IP address you configure.

From those `ALL-*.log` files, ETTCounter processes gameplay telemetry (shot counts, contact zones, ball speed, spin rates, serve types, match scores, and opponent display names, player IDs, and ELO ratings recorded in the match logs) solely to display your statistics and history inside the app.

## 3. Local-Only Storage

All parsed statistics, match histories, and app settings (such as your configured Quest IP address and UI preferences) are stored **exclusively on your device** (using local Room database and Jetpack DataStore on Meta Quest and Android, and local SwiftData without iCloud sync and `UserDefaults` on iOS).

## 4. No External Collection, Analytics, or Sharing

- ETTCounter does **not** collect, transmit, upload, sell, or share any personal data, gameplay logs, usage analytics, crash telemetry, or advertising identifiers to any external server or third party.
- Network permissions (the Android `INTERNET` permission and iOS Local Network / local HTTP networking access) are used strictly to communicate over your local loopback or local Wi-Fi network with Eleven Table Tennis's built-in file-sharing HTTP server on port `8090`.
- Opening external links (such as this Privacy Policy on GitHub) launches your device's web browser only when you explicitly tap the link.

## 5. Data Retention & Deletion

Your data remains on your device only as long as you choose to keep it. You can delete all locally stored shot and match history at any time from **Settings → Clear History**, or remove all app data by uninstalling ETTCounter.

## 6. Source Code & Contact

ETTCounter is open source. You can inspect the source code or open an issue on GitHub:

- Repository: https://github.com/jinyongnan810/ETTCounter
