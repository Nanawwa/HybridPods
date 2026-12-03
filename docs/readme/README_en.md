# HybridPods

**One LSPosed module that drives both MOONDROP and OPPO earbuds**

[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS%203%2B-orange?style=flat-square)](https://hyperos.mi.com)
[![License](https://img.shields.io/badge/License-GPL%20v3-blue?style=flat-square)](LICENSE)

English | [简体中文](../README.md) | [繁體中文](README_zh-TW.md)

---

## What this is

The HyperPods family has always been split in two: MOONDROP earbuds speak Qualcomm GAIA, OPPO
earbuds speak OPOv1, and each ecosystem got its own module. Installing both meant the two
modules fought over the same control channel. HybridPods merges them into one module:
**whichever earbud you connect, its own protocol is used**, while the UI and the system
integration stay a single set.

Neither protocol implementation was rewritten "for consistency":
- The MOONDROP side comes from [HyperDrop](https://github.com/C1-000/HyperDrop) — the GAIA
  handshake, capability gating and PEQ are the original implementation
- The OPPO side comes from [OppoPods](https://github.com/1812z/OppoPods) — the session layer
  is a port of its `RfcommController`, command for command

## Support

| Ecosystem | Protocol | Transport | Models |
|---|---|---|---|
| MOONDROP | Qualcomm GAIA v3 / v4 | RFCOMM (SPP) | 45 profiles, 17 verified on hardware |
| OPPO / OnePlus / realme | OPOv1 | RFCOMM (SPP) + LE Audio address resolution | 141-model table; the product id decides capabilities |

> Models that have not been verified on hardware only expose a conservative capability set.
> Protocol and per-model details live in [docs/](docs/).

## Features

**Noise control**
- Off / transparency / noise cancellation, shown according to what the earbud supports
- MOONDROP: the tiers each model declares (e.g. EDGE 2's wind reduction and adaptive)
- OPPO: the official four tiers (smart / light / medium / deep) plus a separate adaptive button
- Vocal enhancement while in transparency mode

**Audio**
- 5-band parametric EQ (PEQ): read/write verified on EDGE 2
- EQ presets and custom slots (OPPO, driven by the model table)
- LHDC / LC3 / LDAC switches where the model supports them
- Game mode and Hi-Res switches (OPPO)
- Spatial audio (fixed / head tracking)

**Battery and status**
- Left / right / case levels; a single level for headband models
- Wear detection on models that report it
- Noise-control changes made on the earbud sync back automatically and refresh battery
- A refresh action that re-reads the earbud's real state

**System integration**
- Super Island (HyperOS focus notifications)
- Earbud card in the fusion device centre (including the game-mode card)
- System Bluetooth settings and the advanced headset page
- Quick popup and a standalone detail page
- Status-bar headset battery icon

**OPPO-specific**
- LE Audio (LC3) connection and two-earbud link stability
- A2DP sample rate and bit depth parameters
- Unlocks the "HD audio / LHDC" switch on the settings page
- HeyMelody artwork import, online artwork download, 3D models
- Fit test and hearing enhancement

**MOONDROP-specific**
- Three-level gain, LED, prompt tone and volume, head tracking
- Yields the control channel while the official app is running

## Architecture

```
                  ┌────────────────────────────────────┐
   HyperOS side   │ Super Island / fusion centre /      │
                  │ settings page / popup               │
                  └────────────────┬───────────────────┘
                                   │ one shared state model
                                   │ (battery / ANC / codec)
                  ┌────────────────▼───────────────────┐
                  │          DeviceSession             │
                  │  dispatches on profile.vendor in    │
                  │  connectPod                         │
                  └───────┬────────────────┬───────────┘
       vendor == MOONDROP │                │ vendor == OPPO
                  ┌───────▼──────┐  ┌──────▼──────────┐
                  │  GAIA session │  │  OppoSession    │
                  │ (from HyperDrop)│ │ (from RfcommController)│
                  └───────┬──────┘  └──────┬──────────┘
                  ┌───────▼────────────────▼───────────┐
                  │          PodTransportLink          │
                  │        RFCOMM (SPP) / GATT         │
                  └────────────────────────────────────┘
```

- The codec is chosen from the device profile's `vendor`, **never by sniffing bytes**
- The two vendors want different socket flavours first: MOONDROP tries insecure, OPPO tries
  secure, matching each official client
- One connection holds exactly one `PodTransportLink`; disconnecting discards it

## Installation

**Requirements**
- A Xiaomi device running HyperOS (Android 15+; Super Island needs HyperOS 3+)
- LSPosed API ≥ 102

**Steps**
1. Install the APK
2. Enable the module in LSPosed and tick the recommended scopes
3. Restart the scopes or the phone
4. Connect a supported earbud — the device list labels it `MOONDROP · GAIA` or `OPPO · OPOv1`

## Coexisting with the MOONDROP official app

The official MOONDROP app and this module compete for the same SPP / GAIA control channel.
To let the module yield while the official app is running:

1. Turn on **Yield while the official app is running** in settings
2. Add `com.moondroplab.moondrop.moondrop_app` to this module's scopes in LSPosed
3. Restart the phone so the scope takes effect

With this on, the module releases the RFCOMM channel and hides its status card while the
official app process is alive and an earbud is connected; about 12 seconds after the app is
force-stopped, control comes back.

## Building

```bash
# An Android SDK is required; local.properties is not tracked
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug          # writes app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # 192 unit tests
```

Toolchain: AGP 9.5.3 · Gradle 9.6.1 · Kotlin 2.4.21 · JDK 25 · compileSdk 37 · minSdk 35 · LSPosed API 102.0.0

## Repository guide

| Document | Contents |
|---|---|
| [HANDOFF.md](../HANDOFF.md) | Current state, known issues, what to know before changing code |
| [docs/FUSION_MOONDROP_OPPO.md](FUSION_MOONDROP_OPPO.md) | The merge's architecture decisions and why |
| [docs/CONTROL_PROTOCOL_BY_MODEL.md](CONTROL_PROTOCOL_BY_MODEL.md) | Per-model control protocol findings |
| [docs/HEADSET_CONNECTION_REFERENCE.md](HEADSET_CONNECTION_REFERENCE.md) | Connection layer reference (LE address discovery, GATT serialisation) |
| [CONTRIBUTING.md](../CONTRIBUTING.md) | Verification standard and protocol-change rules |
| [PUDDING_ADAPTATION.md](../PUDDING_ADAPTATION.md) | The full PUDDING adaptation record |

## Credits

This project merges two GPL-3.0 lineages:

**Direct predecessors**
- [HyperDrop](https://github.com/C1-000/HyperDrop) — the MOONDROP foundation: 45 model profiles, GAIA reverse engineering, Super Island and system integration
- [OppoPods](https://github.com/1812z/OppoPods) — the OPPO foundation: the OPOv1 stack, LE Audio, fit testing, the 141-model table

**MOONDROP lineage**
- [PuddingPods](https://github.com/lingbai-rong/PuddingPods) — HyperDrop's direct predecessor and the PUDDING adaptation
- [HyperOriG](https://github.com/KiriChen-Wind/HyperOriG) — multi-process access, Focus Island and device card reference
- [Edge2Pods](https://github.com/Konakonai/Edge2Pods) — EDGE 2 hardware measurements, the source of the ANC and PEQ data

**OPPO lineage**
- [OppoPods](https://github.com/Leaf-lsgtky/OppoPods) — OppoPods' upstream
- [OPPOLeaConnect](https://github.com/Leaf-lsgtky/OPPOLeaConnect) — LE Audio connection, policy repair and two-earbud stability

**Shared foundation**
- [HyperPods](https://github.com/Art-Chen/HyperPods) — where both lineages started
- [Miuix](https://github.com/YuKongA/miuix) — HyperOS-style Compose components

## License

[GPL-3.0](../LICENSE)

This project contains code from HyperDrop and OppoPods, both released under GPL-3.0.
