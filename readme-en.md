# ETTCounter

[日本語 (readme.md)](readme.md)

**ETTCounter** is a free, unofficial companion app for **Eleven Table Tennis (ETT)** on Meta Quest that turns your gameplay logs into clear, easy-to-read table tennis stats.

It works on **Meta Quest**, **Android** (phones, foldables, and tablets), and **iPhone / iPad**. There are no accounts, no ads, and no cloud uploads—everything stays privately on your own device.

<p>
  <a href="https://apps.apple.com/app/ettcounter/id6841725526">
    <img src="https://tools.applemediaservices.com/api/badges/download-on-the-app-store/black/en-us?size=250x83" alt="Download on the App Store" height="44">
  </a>
</p>
<sub>For Meta Quest & Android, download from <a href="https://github.com/jinyongnan810/ETTCounter/releases">GitHub Releases</a>.</sub>

---

## Screenshots

<table>
  <tr>
    <td align="center" width="55%">
      <img src="metaquest/screenshots/en/01_today_dashboard.png" alt="Meta Quest Today Dashboard" /><br />
      <sub>Meta Quest: Today Dashboard</sub>
    </td>
    <td align="center" width="45%">
      <img src="ios/screenshots/iPhone18Pro/en/01_today_dashboard.png" alt="iPhone Today Dashboard" width="240" /><br />
      <sub>iPhone: Today Dashboard</sub>
    </td>
  </tr>
  <tr>
    <td align="center" colspan="2">
      <img src="metaquest/screenshots/en/03_history_day_heatmap_top.png" alt="History Heatmap and Match Win Rates" width="640" /><br />
      <sub>History & Stats: Activity Heatmap and Match Win Rates</sub>
    </td>
  </tr>
</table>

---

## What You Can See

- **Today Dashboard (`Today` tab)**
  - Tracks your **Serves**, **Rallies**, and **Matches (Wins–Losses)** for the day.
  - Breaks down where you hit the ball (**FH Side**, **Middle**, **BH Side**) and your spin mix (**Topspin**, **Chop/Push**, **Flat**).
  - Shows your average and peak rally ball speed (`m/s`), plus peak Topspin, Backspin, and Sidespin (`rev/s`).
  - Your dominant hand is detected automatically from your logs (shots within `±10 cm` of the table center line count as **Middle**).
- **History & Progress (`History & Stats` tab)**
  - View an **Activity Heatmap** calendar to see how often and how much you play.
  - Switch between **Day**, **Week**, **Month**, and **Year** views to compare your progress over time.
- **Match Details & Win Rates**
  - Review Ranked and Casual match results, set scores, and opponent ELO ratings.
  - Use the **`You` / `Opponent`** switch at the top of any match to inspect your opponent's shot breakdown and win rates too.
  - Check win rates for **Serve**, **Receive**, **Unreturned Serves / Serve Faults**, **Contact Zone**, **Spin**, **Stroke Tier** (Loop, Fast Drive, Block, Push/Chop, etc.), **Serve Type** (Pendulum, Reverse Pendulum, Straight/Flat), and **Rally Length** (1–3, 1–5, 6–9, 10+ shots).
- **Free Practice Breakdown**
  - Inspect your shot mix, serves, speed/spin peaks, and rally-length distribution (1–3, 4–5, 6–9, 10+ shots) for every practice day.

---

## Which Device Should You Use?

| Device | Best For |
| --- | --- |
| **Meta Quest** | Runs directly inside your headset—no phone or IP address setup required. |
| **Android / iPhone / iPad** | Connects to your Quest over your home **Wi-Fi** so you can browse your stats comfortably on a phone or tablet after playing. |

---

## Easy 3-Step Setup

### Step 1: Turn on 2 settings inside Eleven Table Tennis (on Meta Quest)

Open **Eleven Table Tennis** on your Meta Quest and turn on both of these settings (you only need to do this once):

1. **Enable Logging**
   **Settings → Advanced → Logging → Check `Logging Enabled`**
2. **Enable File Sharing**
   **Settings → Advanced → Network → File Sharing → `Start Sharing`**

> 💡 **Using a phone or tablet?** Make sure your phone/tablet and Meta Quest are on the **same Wi-Fi network**—ETTCounter will scan for your Quest automatically when you tap **Find Meta Quest**.
> Also, if you have never played with logging on before, hit a few balls first so ETT creates a log file.

---

### Step 2: Install ETTCounter

- **On Meta Quest or Android**
  1. Go to the [GitHub Releases page](https://github.com/jinyongnan810/ETTCounter/releases).
  2. Download the `.apk` file for your device:
     - **Meta Quest:** `ETTCounter-metaquest-v*.apk` (install via SideQuest or a Quest file manager)
     - **Android:** `ETTCounter-android-v*.apk` (open on your Android phone or tablet to install)
  3. Once installed, you can get future updates right inside the app via **Settings (gear icon) → Check for Updates**.
- **On iPhone / iPad** *(App Store)*

  <a href="https://apps.apple.com/app/ettcounter/id6841725526">
    <img src="https://tools.applemediaservices.com/api/badges/download-on-the-app-store/black/en-us?size=250x83" alt="Download on the App Store" height="44">
  </a>

---

### Step 3: Connect & Sync

#### If you use ETTCounter on Meta Quest
1. Play **Eleven Table Tennis** (or leave it open).
2. Open **ETTCounter**—it automatically syncs your latest logs.
3. Anytime you want to refresh manually, just **pull down on the screen**.

#### If you use ETTCounter on Android / iPhone / iPad
1. Make sure your phone/tablet and Meta Quest are on the **same Wi-Fi network**.
2. Keep **Eleven Table Tennis** open on your Meta Quest with **Logging Enabled** and **File Sharing** active.
3. Open **ETTCounter** on your phone/tablet and tap **Find Meta Quest** to automatically locate your Quest on Wi-Fi.
   - **On iPhone / iPad:** When iOS asks for **Local Network** access, tap **Allow** so the app can reach your Quest on your Wi-Fi.
4. Once found, ETTCounter saves the address and reuses it on every sync—just open ETTCounter or **pull down on the screen** to sync your latest shots and matches. (If your Quest's IP ever changes, tap **Re-scan** or **Re-scan Wi-Fi** in **Settings**.)

---

## Troubleshooting & FAQ

### "Cannot Reach Meta Quest" / "Offline"
Check these one by one:

1. **Is Eleven Table Tennis open on your Meta Quest?**
   ETT's file sharing server only runs while ETT is open and the Quest is awake.
2. **Are both settings turned on in ETT?**
   Make sure **Logging Enabled** and **File Sharing → Start Sharing** from Step 1 are active.
3. **Are both devices on the same Wi-Fi?** *(Android / iPhone / iPad)*
   Make sure your phone/tablet isn't on cellular data or a separate guest Wi-Fi network.
4. **Did your Quest's IP address change?** *(Android / iPhone / iPad)*
   Routers sometimes assign a new IP address after a restart. Tap **Re-scan** on the warning banner (or **Settings** → **Re-scan Wi-Fi**) while ETT is open on Quest.
5. **Is Local Network permission enabled?** *(iPhone / iPad)*
   Open **iOS Settings → Privacy & Security → Local Network** and make sure **ETTCounter** is switched **ON**.

### "Connected, but no logs yet"
If you just turned on Logging, play a quick rally or hit a few balls in Eleven Table Tennis so a log file is created, then pull down to sync again.

### How do I clear my saved data?
Tap the **Settings** (gear icon) in the top-right corner → **Clear History** → **Delete All**.

### Why is an opponent's handedness missing or a set score off by 1?
This comes from what Eleven Table Tennis writes into its log files (for example, logs do not identify left/right hand for Pico headset opponents, and rare matches end right before the final point score is written—though the **WIN / LOSS** result is still accurate).

---

## Privacy & Disclaimer

- **100% Private & Local:** ETTCounter never collects, uploads, or shares your personal data or gameplay logs. See the [Privacy Policy](privacy-policy.md) for details.
- **Unofficial Project:** ETTCounter is a free, open-source companion app and is not affiliated with, endorsed by, or associated with For Fun Labs, Eleven Table Tennis, or Meta.
- **License:** Released under the [MIT License](LICENSE).

---

<details>
<summary>For Developers (Source Code & Technical Docs)</summary>

- Android: [android/readme.md](android/readme.md)
- Meta Quest: [metaquest/readme.md](metaquest/readme.md)
- iOS: [ios/](ios/)
- Log Mapping Spec: [docs/specs/log-mapping.md](docs/specs/log-mapping.md)
- Quest LAN Discovery Spec: [docs/specs/quest-lan-discovery.md](docs/specs/quest-lan-discovery.md)

</details>
