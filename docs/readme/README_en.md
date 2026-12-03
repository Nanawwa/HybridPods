# HybridPods

**One LSPosed module that drives both MOONDROP and OPPO earbuds**

[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS%203%2B-orange?style=flat-square)](https://hyperos.mi.com)
[![License](https://img.shields.io/badge/License-GPL%20v3-blue?style=flat-square)](../../LICENSE)

English | [简体中文](../README.md) | [繁體中文](README_zh-TW.md)

---

## What Is This

The HyperPods family (HyperDrop / PuddingPods / OppoPods) has always run on two separate tracks: the MOONDROP
track speaks Qualcomm GAIA, the OPPO track speaks OPOv1. Each had its own module, and installing both meant they
fought over the control channel. HybridPods folds the two tracks into one module: **whichever brand you plug in,
its protocol takes over**, with a single UI and a single set of system integrations.

Both protocol implementations are kept as they were, not rewritten for the sake of "unification":
- The MOONDROP side comes from [HyperDrop](https://github.com/C1-000/HyperDrop): the GAIA handshake, capability gating and PEQ are the original implementation
- The OPPO side comes from [OppoPods](https://github.com/1812z/OppoPods): the session layer is ported line by line from its `RfcommController`

## Supported Devices

| Ecosystem | Protocol | Transport | Models |
|---|---|---|---|
| MOONDROP | Qualcomm GAIA v3 / v4 | RFCOMM (SPP) | 45 profiles, 17 verified on hardware |
| OPPO / OnePlus / realme | OPOv1 | RFCOMM (SPP) + LE Audio address resolution | 141-model table; the product ID determines capabilities |

> Unverified models only expose a conservative capability set. Protocol and per-model details are in [docs/](../../docs/).

## Features

**Noise Cancellation**
- Off / Transparency / Basic ANC, shown according to what the model supports
- MOONDROP: ANC modes follow the model profile (e.g. wind noise reduction and adaptive on the EDGE 2)
- OPPO: the official four levels (Smart / Mild / Moderate / Deep) plus a separate adaptive button
- Voice enhancement in transparency mode

**Audio Quality**
- 5-band parametric EQ (PEQ): read and write verified on the MOONDROP EDGE 2
- EQ presets and custom slots (OPPO, driven by the model table)
- LHDC / LC3 / LDAC codec toggles, where the model supports them
- Game mode and Hi-Res toggles (OPPO)
- Spatial audio (fixed / head tracking)

**Battery and Status**
- Separate left / right / charging case battery levels; over-ear models report a single level
- Wear detection (some models)
- ANC changes made on the earbuds sync automatically, and the battery reading refreshes with them
- A refresh button that reads the device's real state immediately

**System Integration**
- Super Island (HyperOS Focus Notification)
- Earbud card in the Fusion Device Center (including a game mode card)
- System Bluetooth settings page and advanced earbud page
- Quick popup and a standalone detail page
- Earbud battery icon in the status bar

**OPPO-Specific**
- LE Audio (LC3) connection and dual-earbud stability handling
- A2DP sample rate / bit depth parameters
- Unlocking the "Hi-Res audio / LHDC" toggle in the settings page
- HeyMelody image import, online image download, 3D models
- Fitting: fit test and hearing enhancement

**MOONDROP-Specific**
- Three gain levels, LED, prompt tones and volume, head tracking
- Backs off while the official app is running (so the two can coexist)

## Architecture

```
                  ┌──────────────────────────────────────────────────────────────────────────┐
                  │   HyperOS integration                                                    │
                  └───────────────────────────┬──────────────────────────────────────────────┘
                                              │ unified state model (battery / ANC / codec)
                  ┌───────────────────────────▼──────────────────────────────────────────────┐
                  │                             DeviceSession                                │
                  │  routes by profile.vendor in connectPod                                  │
                  └─────────────────┬───────────────────────────────────────┬────────────────┘
                 vendor == MOONDROP │                                       │ vendor == OPPO
                  ┌─────────────────▼─────────────────┐   ┌─────────────────▼────────────────┐
                  │  GAIA session                     │   │  OppoSession                     │
                  │(from HyperDrop)                   │   │(from RfcommController)           │
                  └─────────────────┬─────────────────┘   └─────────────────┬────────────────┘
                  ┌─────────────────▼───────────────────────────────────────▼────────────────┐
                  │                            PodTransportLink                              │
                  │                          RFCOMM (SPP) / GATT                             │
                  └──────────────────────────────────────────────────────────────────────────┘
```

- The session picks its codec from the device profile's `vendor`, and **never sniffs bytes**
- The two vendors order their sockets differently: MOONDROP tries insecure first, OPPO tries secure first (matching each official client)
- A connection holds exactly one `PodTransportLink`, discarded on disconnect

## Installation

**Requirements**
- Xiaomi device running HyperOS (Android 15+; Super Island features need HyperOS 3+)
- LSPosed API ≥ 102

**Steps**
1. Install the APK
2. Enable the module in LSPosed and select the recommended scope
3. Reboot the scope, or reboot the phone
4. Connect supported earbuds or headphones — the device list labels each device as `MOONDROP · GAIA` or `OPPO · OPOv1`

## Coexistence with the MOONDROP Official App

The MOONDROP official app and the module contend for the same SPP / GAIA control channel. To have the module yield control while the official app is running:

1. Turn on **yield control while the official app is running** in Settings
2. Add `com.moondroplab.moondrop.moondrop_app` to this module's scope in LSPosed
3. Reboot the phone so the scope takes effect

Once enabled, whenever the official app process is alive and the earbuds are connected, the module releases the RFCOMM channel and hides its status card; control returns automatically about 12 seconds after the official app is force-stopped.

## Building

```bash
# Android SDK required; local.properties is not tracked
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug          # output in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # run the complete unit-test suite
./gradlew assembleDebug          # build a locally installable debug APK
./gradlew assembleRelease       # build the optimized release variant
```

Toolchain: AGP 9.5.3 · Gradle 9.6.1 · Kotlin 2.4.21 · JDK 25 · compileSdk 37 · minSdk 35 · LSPosed API 102.0.0

## Repository Map

| Document | Contents |
|---|---|
| [HANDOFF.md](../../HANDOFF.md) | Current project state, known issues, handover notes |
| [docs/FUSION_MOONDROP_OPPO.md](../../docs/FUSION_MOONDROP_OPPO.md) | Architecture decisions and rationale behind fusing the two protocols |
| [docs/CONTROL_PROTOCOL_BY_MODEL.md](../../docs/CONTROL_PROTOCOL_BY_MODEL.md) | Per-model control protocol findings |
| [docs/HEADSET_CONNECTION_REFERENCE.md](../../docs/HEADSET_CONNECTION_REFERENCE.md) | Connection layer reference (LE address discovery, GATT serialisation) |
| [CONTRIBUTING.md](../../CONTRIBUTING.md) | Contributing guide: verification standards, constraints on protocol changes |
| [PUDDING_ADAPTATION.md](../../PUDDING_ADAPTATION.md) | The complete PUDDING adaptation record |

## Credits

This project is the merger of two open-source lineages, both released under GPL-3.0:

**Direct predecessors**
- [HyperDrop](https://github.com/C1-000/HyperDrop) — the foundation of the MOONDROP side: 45 model profiles, GAIA protocol reverse engineering, Super Island and system integration
- [OppoPods](https://github.com/1812z/OppoPods) — the foundation of the OPPO side: the OPOv1 protocol stack, LE Audio, fitting, and the 141-model table

**MOONDROP lineage**
- [PuddingPods](https://github.com/lingbai-rong/PuddingPods) — HyperDrop's direct predecessor, PUDDING model adaptation
- [HyperOriG](https://github.com/KiriChen-Wind/HyperOriG) — reference for multi-process integration, Focus Island and device cards
- [Edge2Pods](https://github.com/Konakonai/Edge2Pods) — real-device protocol measurements on the EDGE 2; source of the ANC and PEQ data

**OPPO lineage**
- [OppoPods](https://github.com/Leaf-lsgtky/OppoPods) — the upstream of OppoPods
- [OPPOLeaConnect](https://github.com/Leaf-lsgtky/OPPOLeaConnect) — LE Audio connection, policy fixes and dual-earbud stability

**Shared foundations**
- [HyperPods](https://github.com/Art-Chen/HyperPods) — the common starting point of both lineages
- [Miuix](https://github.com/YuKongA/miuix) — HyperOS-style Compose components

## License

[GPL-3.0](../../LICENSE)

This project contains code from HyperDrop and OppoPods, both also released under GPL-3.0.
