<h1 align="center">Rudder</h1>

<p align="center">Steer your self-hosted media stack from your Android phone.</p>

<p align="center">
  <a href="https://github.com/wellsey001/Rudder/releases/latest"><img src="https://img.shields.io/github/v/release/wellsey001/Rudder?label=download&color=FF8A4C" alt="Latest release"></a>
  <a href="https://github.com/wellsey001/Rudder/actions/workflows/build-apk.yml"><img src="https://github.com/wellsey001/Rudder/actions/workflows/build-apk.yml/badge.svg" alt="Build status"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white" alt="Android 12+">
</p>

---

Rudder is one app for Sonarr, Radarr and the rest of your stack, with a native frosted-glass look instead of a web page in a browser tab.

## Install

1. On your phone, open the **[latest release](https://github.com/wellsey001/Rudder/releases/latest)** and tap **Rudder.apk**.
2. Open Rudder and tap **Add a service**.
3. Pick Sonarr or Radarr. Enter its **home address** (for example `192.168.1.10:8989`), an optional **away address** (a domain, Tailscale or VPN address), and its **API key** (Settings → General in Sonarr or Radarr).
4. Tap **Test connection**, then **Save**.

## What it does

| | |
|---|---|
| **Home** | Each service shows whether it's online and whether Rudder is using the Home or Away address. Below that: show and film counts with how much is missing, what's downloading, and the next two weeks of releases. |
| **Library** | Your shows and films as a poster grid, with search and A–Z, Recently added or Missing sorting. Badges show what's missing. |
| **Show and film pages** | Fanart header, overview and stats (episodes, size, seasons). Toggle monitoring, start a search, or remove an item (optionally deleting its files). |
| **Add** | Search for any show or film. Pick quality, folder and what to monitor, and choose whether to start searching straight away. |
| **Calendar** | Upcoming episodes and releases for the next two weeks, marked Got it, Missing or Upcoming. |
| **Queue** | Live download progress every 5 seconds, with size, time left, warnings and remove / blocklist. |
| **Home and away** | Rudder uses your home address when it answers and switches to the away address when it doesn't. It checks again whenever you change network. |
| **Look** | Light, dark or match system, with six accent colours. |

## Services

| Service | Status |
|---|---|
| Sonarr | ✅ |
| Radarr | ✅ |
| Seerr | Coming next |
| uTorrent | Coming next |
| Prowlarr | Planned |
| Jellyfin | Planned |
| Unraid | Planned |

New services slot in by adding a type in `data/Services.kt` and a client for its API. The "Coming soon" ones can already be saved.

## Building

Every push to `main` builds an APK with GitHub Actions and publishes it under Releases. Signing uses the `SIGNING_KEYSTORE_BASE64` and `SIGNING_PASSWORD` repository secrets.
