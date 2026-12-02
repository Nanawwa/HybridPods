# HyperDrop

**为 Xiaomi HyperOS 提供系统级耳机控制：MOONDROP（水月雨）与 OPPO 双生态**

一个 LSPosed 模块同时驱动两家耳机。协议层完全隔离，UI 与系统集成共享同一份状态模型。

[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS%203%2B-orange?style=flat-square)](https://hyperos.mi.com)
[![License](https://img.shields.io/badge/License-GPL%20v3-blue?style=flat-square)](LICENSE)

简体中文 | [English](docs/readme/README_en.md) | [繁體中文](docs/readme/README_zh-TW.md)

---

## 支持范围

| 生态 | 协议 | 传输 | 机型 |
|---|---|---|---|
| MOONDROP / 水月雨 | Qualcomm GAIA v3 / v4 | RFCOMM (SPP)；BLE GATT 已实现但未实机验证 | 45 款档案，其中 17 款实机验证 |
| OPPO / OnePlus / realme | OPOv1 | RFCOMM (SPP) | 按产品线识别，统一使用保守能力档案 |

> 未被实机验证的机型只显示保守能力集。协议与机型细节见 [docs/](docs/)。

## 功能

**降噪与音质**
- 降噪模式：关闭 / 通透 / 基础降噪 / 自适应降噪 / 抗风噪，按机型能力显示
- 5 段参数均衡（PEQ）：协议层已打通并在 EDGE 2 实测，界面入口尚未提供
- LHDC / LC3 / LDAC 编码开关（按机型支持）
- 增益三档、提示音开关与音量（MOONDROP）

**电量与状态**
- 左耳 / 右耳 / 充电盒三路电量；头戴式机型为单路
- 耳机端切换降噪后自动同步，并刷新电量
- 状态刷新按钮，立即回读设备真实状态

**系统集成**
- 超级岛（HyperOS Focus Notification）
- 融合设备中心耳机卡片
- 系统蓝牙设置页与高级耳机页
- 快捷弹窗与独立详情页

**OPPO 专属**
- 降噪、电量、双设备连接已接通（OPOv1）
- 游戏模式、Hi-Res、空间音频、透明度人声增强：命令表已实现，尚未接入会话与界面

## 架构

```
                  ┌────────────────────────────────────┐
   HyperOS 集成    │  超级岛 / 融合设备中心 / 设置页      │
                  └────────────────┬───────────────────┘
                                   │ 统一状态模型（电量 / ANC / 编码）
                  ┌────────────────▼───────────────────┐
                  │          DeviceSession             │
                  │   vendor 分流 · 重连 · 让出控制      │
                  └───────┬────────────────┬───────────┘
          GAIA 编解码      │                │    OPOv1 编解码
                  ┌───────▼──────┐  ┌──────▼──────────┐
                  │ GaiaCommand  │  │ OppoPackets     │
                  │ Table        │  │ OppoPacketFramer│
                  └───────┬──────┘  └──────┬──────────┘
                  ┌───────▼────────────────▼───────────┐
                  │          PodTransportLink          │
                  │     RFCOMM (SPP)  │   GATT (LE)    │
                  └────────────────────────────────────┘
```

- 会话按设备档案的 `vendor` 选定编解码器，**不做字节嗅探**
- 传输层按档案声明顺序尝试，全部失败后回落 SPP；当前所有档案都只声明 SPP，GATT 路径尚未在真机跑过
- 一次连接只持有一个 `PodTransportLink`，断开即废弃

## 已验证机型

**羽翼 EDGE 2（MD-HP-033）** —— 2026-12 真机实测：

| 项 | 结论 |
|---|---|
| 形态 | 头戴式耳机，非 TWS；单路电量，无充电盒 |
| 传输 | Classic RFCOMM / SPP channel 1（**无** BLE GATT 服务） |
| 芯片 | Bluetrum BT8931H，控制协议为 Qualcomm GAIA v3 |
| 降噪 | ANC_V2，模式字节 `0` 关 / `1` 基础 / `2` 通透 / `3` 抗风 / `4` 自适应 |
| 参数均衡 | 5 段 PEQ 读写（feature `0x05`，GET `0x0A05` / SET `0x0A06`） |
| 提示音 / 双连 | 支持 |
| 充电状态 | 蓝牙不上报，官方 App 亦不显示 |
| 编码 | LDAC 可用；LHDC 报 0（规格书称支持，待确认）；无 LC3 |

> EDGE 2 固件对任意 0–5 的模式值都回读成功，因此"能读回"不等于"该模式存在"。模块只暴露实测存在的四档。

其余已验证机型与协议细节见 [docs/CONTROL_PROTOCOL_BY_MODEL.md](docs/CONTROL_PROTOCOL_BY_MODEL.md)。

## 安装

**要求**
- 小米设备，HyperOS（Android 15+；超级岛相关功能需 HyperOS 3+）
- LSPosed API ≥ 101

**步骤**
1. 安装 APK
2. 在 LSPosed 中启用模块并勾选推荐作用域
3. 重启作用域或重启手机
4. 连接受支持的耳机 —— 设备列表会标注该设备使用 `MOONDROP · GAIA` 或 `OPPO · OPOv1`

## 与官方 App 共存

水月雨官方 App 与 HyperDrop 会争用同一 SPP / GAIA 控制通道。若希望在官方 App 运行时由 HyperDrop 让出控制：

1. 在 HyperDrop 设置中开启 **官方 App 运行时退避**
2. 在 LSPosed 中将 `com.moondroplab.moondrop.moondrop_app` 加入本模块作用域
3. 重启手机使作用域生效

开启后，官方 App 进程存活且耳机已连接时，HyperDrop 会释放 RFCOMM 通道并隐藏状态卡片；强制停止官方 App 后约 12 秒自动恢复。

## 构建

```bash
# 需要 Android SDK；local.properties 不入库
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug          # 产出 app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # 单元测试
```

环境：AGP 9.1.0 · Kotlin 2.4.21 · compileSdk 37 · minSdk 35 · LSPosed API 101.0.1

## 仓库导航

| 文档 | 内容 |
|---|---|
| [HANDOFF.md](HANDOFF.md) | 项目当前状态、已知问题、接手须知 |
| [docs/FUSION_MOONDROP_OPPO.md](docs/FUSION_MOONDROP_OPPO.md) | 双协议融合的架构决策与理由 |
| [docs/CONTROL_PROTOCOL_BY_MODEL.md](docs/CONTROL_PROTOCOL_BY_MODEL.md) | 逐机型控制协议结论 |
| [docs/HEADSET_CONNECTION_REFERENCE.md](docs/HEADSET_CONNECTION_REFERENCE.md) | 连接层参考（LE 地址发现、GATT 串行化） |
| [PUDDING_ADAPTATION.md](PUDDING_ADAPTATION.md) | 布丁 PUDDING 的完整适配记录 |

## 致谢

本项目基于以下开源工作：

**上游项目**
- [HyperPods](https://github.com/Art-Chen/HyperPods)（GPL-3.0）— 最早的 HyperOS 耳机集成基础
- [PuddingPods](https://github.com/lingbai-rong/PuddingPods) — HyperDrop 的直接前身，布丁机型适配
- [OppoPods](https://github.com/1812z/OppoPods)（GPL-3.0）— `pods/oppo/` 的 OPOv1 协议栈移植来源，HyperOS 耳机集成参考

**协议与适配资料**
- [Edge2Pods](https://github.com/Konakonai/Edge2Pods)（MIT）— 羽翼 EDGE 2 真机协议实测，ANC 与 PEQ 数据来源
- [MiuixMoondrop](https://github.com/huime180/MiuixMoondrop) — 多机型适配资料、能力定义与互斥逻辑
- [HyperOriG](https://github.com/KiriChen-Wind/HyperOriG) — HyperOS 多进程接入、Focus Island 与设备卡实现参考
- [HyperEars](https://github.com/silverpoetry/HyperEars) — Pill 系列与 Robin 的实机抓包协议

**UI 与基础库**
- [Miuix](https://github.com/YuKongA/miuix)（Apache-2.0）— HyperOS 风格 Compose 组件

## 贡献者

- **[C1-000](https://github.com/C1-000)** — 项目作者。61 个提交：上游协议逆向、45 款机型档案、模块主体。
- **[Nanawwa](https://github.com/Nanawwa)** — 双协议重构：传输层抽象、OPPO OPOv1 接入、EDGE 2 适配与 PEQ 实现，6 个提交。
- **[lingbai-rong](https://github.com/lingbai-rong)** — PuddingPods 基础，3 个提交。

历史提交里同一人用过多个邮箱和署名，仓库根的 [.mailmap](.mailmap) 已把它们归并到同一身份，`git shortlog -sne` 和 GitHub 的提交列表都会按人显示。想参与贡献请先读 [CONTRIBUTING.md](CONTRIBUTING.md)。

## 许可证

[GPL-3.0](LICENSE)

本项目包含来自 OppoPods 的移植代码（`pods/oppo/`），同样以 GPL-3.0 发布。
