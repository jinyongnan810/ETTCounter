# ETTCounter (Android)

[日本語版 README (readme-jp.md)](readme-jp.md)

**ETTCounter for Android** is an adaptive companion app for smartphones, foldables, and tablets that connects over Wi-Fi to **Eleven Table Tennis** running on your Meta Quest and displays your full shot, serve, practice, and match analytics.

---

## Setup

1. Ensure your **Android device** and **Meta Quest** are connected to the **same Wi-Fi network**.
2. On your Meta Quest, open **Eleven Table Tennis** and enable:
   - **Settings → Advanced → Logging**
   - **Settings → Advanced → Network**
3. Open **ETTCounter** on your phone/tablet and tap **Find Meta Quest** to scan your Wi-Fi on port `8090`.
4. Once detected, ETTCounter saves the Quest address and reuses it for every sync. You can tap **Re-scan Wi-Fi** anytime in **Settings** if your Quest's IP changes.

---

## Build & Install

```sh
make build
make install
```
