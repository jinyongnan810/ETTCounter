# ETTCounter (Android)

[日本語版 README (readme-jp.md)](readme-jp.md)

**ETTCounter for Android** is an adaptive companion app for smartphones, foldables, and tablets that connects over Wi-Fi to **Eleven Table Tennis** running on your Meta Quest and displays your full shot, serve, practice, and match analytics.

---

## Setup

1. Ensure your **Android device** and **Meta Quest** are connected to the **same Wi-Fi network**.
2. On your Meta Quest, open **Eleven Table Tennis** and enable:
   - **Settings → Advanced → Logging**
   - **Settings → Advanced → Network**
3. Open **ETTCounter** on your phone/tablet and enter your **Meta Quest's Wi-Fi IP address** (e.g. `192.168.1.45` — port `8090` is used automatically, or you can specify `ip:port`).
4. Tap **Connect & Sync**. You can change the Quest IP anytime in **Settings**.

---

## Build & Install

```sh
make build
make install
```
