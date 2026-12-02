# HyperDrop

**System-level earphone control for Xiaomi HyperOS: MOONDROP and OPPO in one module**

A single LSPosed module driving both ecosystems. The protocol layers are fully isolated; the UI and system integration share one state model.

[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS%203%2B-orange?style=flat-square)](https://hyperos.mi.com)
[![License](https://img.shields.io/badge/License-GPL%20v3-blue?style=flat-square)](../../LICENSE)

[简体中文](../../README.md) | English | [繁體中文](README_zh-TW.md)

---

## Supported Devices

| Ecosystem | Protocol | Transport | Models |
|---|---|---|---|
| MOONDROP | Qualcomm GAIA v3 / v4 | RFCOMM (SPP); BLE GATT implemented but not verified on hardware | 45 profiles, 17 verified on hardware |
| OPPO / OnePlus / realme | OPOv1 | RFCOMM (SPP) | Matched by product line; all models share one conservative capability profile |

> Unverified models only expose a conservative capability set. Protocol details per model are in [docs/](../../docs/).

## Features

**Noise control and audio**
- ANC modes: Off / Transparency / Basic / Adaptive / Wind Noise Reduction, shown per model capability
- 5-band parametric EQ: the protocol path works and was measured on EDGE 2, but there is no UI entry point yet
- LHDC / LC3 / LDAC codec toggles where supported
- Three-step gain, prompt tone on/off and volume (MOONDROP)

**Battery and status**
- Left / right / case battery levels; headphones report a single cell
- Mode sync after an earbud-side ANC change, refreshing battery at the same time
- Manual refresh reads the real device state

**System integration**
- Focus Island (HyperOS Focus Notification)
- Device Center earphone card
- Bluetooth settings page and advanced earphone page
- Quick popup and a dedicated detail page

**OPPO-specific**
- Noise control, battery and dual-device connection are wired over OPOv1
- Game mode, Hi-Res, spatial audio and transparency vocal enhancement exist in the command table but are not wired to the session or UI yet

## Architecture

```
                  ┌────────────────────────────────────┐
   HyperOS        │  Focus Island / Device Center / UI  │
                  └────────────────┬───────────────────┘
                                   │ shared state (battery / ANC / codec)
                  ┌────────────────▼───────────────────┐
                  │          DeviceSession             │
                  │   vendor split · reconnect · yield  │
                  └───────┬────────────────┬───────────┘
          GAIA codec      │                │      OPOv1 codec
                  ┌───────▼──────┐  ┌──────▼──────────┐
                  │ GaiaCommand  │  │ OppoPackets     │
                  │ Table        │  │ OppoPacketFramer│
                  └───────┬──────┘  └──────┬──────────┘
                  ┌───────▼────────────────▼───────────┐
                  │          PodTransportLink          │
                  │     RFCOMM (SPP)  │   GATT (LE)    │
                  └────────────────────────────────────┘
```

- The codec is chosen from the device profile's `vendor`, never by sniffing bytes
- Transports are tried in the profile's declared order, falling back to SPP; every profile currently declares SPP only, so the GATT path has never run on hardware
- One connection holds exactly one `PodTransportLink`, discarded on disconnect

## Verified Hardware

**MOONDROP EDGE 2 (MD-HP-033)** — measured December 2026:

| Item | Finding |
|---|---|
| Form factor | Over-ear headphone, not TWS; single battery cell, no case |
| Transport | Classic RFCOMM / SPP channel 1 (**no** BLE GATT service) |
| Chip | Bluetrum BT8931H running Qualcomm GAIA v3 |
| ANC | ANC_V2, mode byte `0` off / `1` basic / `2` transparency / `3` anti-wind / `4` adaptive |
| Parametric EQ | 5 bands, read and write (feature `0x05`, GET `0x0A05` / SET `0x0A06`) |
| Prompt tone / dual connection | Supported |
| Charging state | Not reported over Bluetooth; the official app shows none either |
| Codecs | LDAC works; LHDC reports 0 (spec sheet claims support, unconfirmed); no LC3 |

> The EDGE 2 firmware accepts and echoes back any mode value 0–5, so a successful read is not proof that a mode exists. The module exposes only the four measured modes.

Other verified models and per-model protocol notes: [docs/CONTROL_PROTOCOL_BY_MODEL.md](../../docs/CONTROL_PROTOCOL_BY_MODEL.md).

## Installation

**Requirements**
- Xiaomi device running HyperOS (Android 15+; Focus Island features target HyperOS 3+)
- LSPosed API >= 101

**Steps**
1. Install the APK
2. Enable the module in LSPosed and select the recommended scope
3. Reboot the scope or the device
4. Connect a supported earphone — the device list labels each entry `MOONDROP · GAIA` or `OPPO · OPOv1`

## Coexistence with the Official App

The MOONDROP app and HyperDrop contend for the same SPP / GAIA control channel. To let HyperDrop yield while the official app runs:

1. Enable **yield while the official app runs** in HyperDrop settings
2. Add `com.moondroplab.moondrop.moondrop_app` to the module scope in LSPosed
3. Reboot so the new scope takes effect

Once enabled, HyperDrop releases the RFCOMM channel and hides its status card while the official app is alive and the earphone is connected; control resumes about 12 seconds after the app is force-stopped.

## Building

```bash
# Android SDK required; local.properties is not tracked
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug          # output in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # unit tests
```

Toolchain: AGP 9.1.0 · Kotlin 2.4.21 · compileSdk 37 · minSdk 35 · LSPosed API 101.0.1

## Repository Map

| Document | Contents |
|---|---|
| [HANDOFF.md](../../HANDOFF.md) | Current project state, known gaps, onboarding notes |
| [FUSION_MOONDROP_OPPO.md](../../docs/FUSION_MOONDROP_OPPO.md) | Dual-protocol architecture decisions |
| [CONTROL_PROTOCOL_BY_MODEL.md](../../docs/CONTROL_PROTOCOL_BY_MODEL.md) | Per-model protocol findings |
| [HEADSET_CONNECTION_REFERENCE.md](../../docs/HEADSET_CONNECTION_REFERENCE.md) | Connection layer reference (LE discovery, GATT serialisation) |

## Credits

**Upstream projects**
- [HyperPods](https://github.com/Art-Chen/HyperPods) (GPL-3.0) — the original HyperOS earphone integration
- [PuddingPods](https://github.com/lingbai-rong/PuddingPods) — HyperDrop's direct predecessor
- [OppoPods](https://github.com/1812z/OppoPods) (GPL-3.0) — source of the OPOv1 stack in `pods/oppo/`

**Protocol and adaptation research**
- [Edge2Pods](https://github.com/Konakonai/Edge2Pods) (MIT) — real-hardware EDGE 2 measurements, ANC and PEQ data
- [MiuixMoondrop](https://github.com/huime180/MiuixMoondrop) — model adaptation data and capability definitions
- [HyperOriG](https://github.com/KiriChen-Wind/HyperOriG) — HyperOS multi-process integration references
- [HyperEars](https://github.com/silverpoetry/HyperEars) — Pill family and Robin protocol captures

**UI and libraries**
- [Miuix](https://github.com/YuKongA/miuix) (Apache-2.0) — HyperOS-style Compose components

## Contributors

- **[C1-000](https://github.com/C1-000)** — project author. 61 commits: upstream protocol reverse-engineering, the 45 model profiles, and the module core.
- **[Nanawwa](https://github.com/Nanawwa)** — dual-protocol refactor: transport abstraction, OPPO OPOv1 support, EDGE 2 adaptation and PEQ. 6 commits.
- **[lingbai-rong](https://github.com/lingbai-rong)** — PuddingPods foundation, 3 commits.

Several commit addresses and display names in this history belong to the same person. The [.mailmap](../../.mailmap) at the repository root folds them into one identity, so `git shortlog -sne` and GitHub's commit list group them correctly. See [CONTRIBUTING.md](../../CONTRIBUTING.md) before opening a pull request.

## License

[GPL-3.0](../../LICENSE)

This project includes code ported from OppoPods (`pods/oppo/`), also released under GPL-3.0.
