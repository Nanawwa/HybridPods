# HybridPods

**一个 LSPosed 模块，同时驱动水月雨（MOONDROP）与 OPPO 两家的耳机**

[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS%203%2B-orange?style=flat-square)](https://hyperos.mi.com)
[![License](https://img.shields.io/badge/License-GPL%20v3-blue?style=flat-square)](LICENSE)

简体中文 | [English](docs/readme/README_en.md) | [繁體中文](docs/readme/README_zh-TW.md)

---

## 这是什么

HyperPods 系（HyperDrop / PuddingPods / OppoPods）一直分成两条线：水月雨那条走 Qualcomm GAIA，
OPPO 那条走 OPOv1，各做一个模块，装了两个就会互相抢控制通道。HybridPods 把两条线并进同一个
模块：**插入哪家的耳机，就用哪家的协议**，界面和系统集成只有一套。

两边的协议实现都保留了各自的原样，没有为了"统一"而改写：
- 水月雨侧来自 [HyperDrop](https://github.com/C1-000/HyperDrop)，GAIA 握手、能力门控、PEQ 都是原实现
- OPPO 侧来自 [OppoPods](https://github.com/1812z/OppoPods)，会话层按它的 `RfcommController` 逐条移植

## 支持范围

| 生态 | 协议 | 传输 | 机型 |
|---|---|---|---|
| MOONDROP / 水月雨 | Qualcomm GAIA v3 / v4 | RFCOMM (SPP) | 45 款档案，其中 17 款实机验证 |
| OPPO / OnePlus / realme | OPOv1 | RFCOMM (SPP) + LE Audio 地址解析 | 141 款机型表；产品 ID 决定能力 |

> 未被实机验证的机型只显示保守能力集。协议与机型细节见 [docs/](docs/)。

## 功能

**降噪**
- 关闭 / 通透 / 基础降噪，按机型能力显示
- 水月雨：按机型档案显示降噪档位（如 EDGE 2 的抗风噪、自适应）
- OPPO：官方四档（智能 / 轻度 / 中度 / 深度）+ 自适应独立按钮
- 通透模式下的人声增强

**音质**
- 5 段参数均衡（PEQ）：水月雨 EDGE 2 实测读写
- EQ 预设与自定义槽位（OPPO，走机型表）
- LHDC / LC3 / LDAC 编码开关（按机型支持）
- 游戏模式、Hi-Res 开关（OPPO）
- 空间音频（固定 / 头部追踪）

**电量与状态**
- 左 / 右 / 充电盒三路电量；头戴式为单路
- 佩戴检测（部分机型）
- 耳机端切换降噪后自动同步，并刷新电量
- 状态刷新按钮，立即回读设备真实状态

**系统集成**
- 超级岛（HyperOS Focus Notification）
- 融合设备中心耳机卡片（含游戏模式卡片）
- 系统蓝牙设置页与高级耳机页
- 快捷弹窗与独立详情页
- 状态栏耳机电量图标

**OPPO 专属**
- LE Audio（LC3）连接与双耳稳定性处理
- A2DP 采样率 / 位深参数
- 设置页的「高清音频 / LHDC」开关解锁
- 欢律图片导入、在线图片下载、3D 模型
- 验配：贴合检测与听力增强

**水月雨专属**
- 增益三档、LED、提示音与音量、头部追踪
- 官方 App 运行时退避（可与官方 App 共存）

## 架构

```
                  ┌────────────────────────────────────┐
   HyperOS 集成    │  超级岛 / 融合设备中心 / 设置页 / 弹窗  │
                  └────────────────┬───────────────────┘
                                   │ 统一状态模型（电量 / ANC / 编码）
                  ┌────────────────▼───────────────────┐
                  │          DeviceSession             │
                  │  connectPod 时按 profile.vendor 分流  │
                  └───────┬────────────────┬───────────┘
       vendor == MOONDROP │                │ vendor == OPPO
                  ┌───────▼──────┐  ┌──────▼──────────┐
                  │  GAIA 会话    │  │  OppoSession     │
                  │ （原 HyperDrop）│  │ （原 RfcommController）│
                  └───────┬──────┘  └──────┬──────────┘
                  ┌───────▼────────────────▼───────────┐
                  │          PodTransportLink          │
                  │        RFCOMM (SPP) / GATT         │
                  └────────────────────────────────────┘
```

- 会话按设备档案的 `vendor` 选定编解码器，**不做字节嗅探**
- 两家的 socket 顺序不同：水月雨先试 insecure，OPPO 先试 secure（各自官方客户端行为）
- 一次连接只持有一个 `PodTransportLink`，断开即废弃

## 安装

**要求**
- 小米设备，HyperOS（Android 15+；超级岛相关功能需 HyperOS 3+）
- LSPosed API ≥ 102

**步骤**
1. 安装 APK
2. 在 LSPosed 中启用模块并勾选推荐作用域
3. 重启作用域或重启手机
4. 连接受支持的耳机 —— 设备列表会标注该设备使用 `MOONDROP · GAIA` 或 `OPPO · OPOv1`

## 与水月雨官方 App 共存

水月雨官方 App 与模块会争用同一 SPP / GAIA 控制通道。若希望在官方 App 运行时由模块让出控制：

1. 在设置中开启 **官方 App 运行时退避**
2. 在 LSPosed 中将 `com.moondroplab.moondrop.moondrop_app` 加入本模块作用域
3. 重启手机使作用域生效

开启后，官方 App 进程存活且耳机已连接时，模块会释放 RFCOMM 通道并隐藏状态卡片；强制停止官方 App 后约 12 秒自动恢复。

## 构建

```bash
# 需要 Android SDK；local.properties 不入库
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug          # 产出 app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # run the complete unit-test suite
./gradlew assembleDebug          # build a locally installable debug APK
./gradlew assembleRelease       # build the optimized release variant
```

环境：AGP 9.5.3 · Gradle 9.6.1 · Kotlin 2.4.21 · JDK 25 · compileSdk 37 · minSdk 35 · LSPosed API 102.0.0。CI 使用 JDK 25，并在每次推送和 Pull Request 上运行单元测试及 Debug 构建。

## 仓库导航

| 文档 | 内容 |
|---|---|
| [HANDOFF.md](HANDOFF.md) | 项目当前状态、已知问题、接手须知 |
| [docs/FUSION_MOONDROP_OPPO.md](docs/FUSION_MOONDROP_OPPO.md) | 双协议融合的架构决策与理由 |
| [docs/CONTROL_PROTOCOL_BY_MODEL.md](docs/CONTROL_PROTOCOL_BY_MODEL.md) | 逐机型控制协议结论 |
| [docs/HEADSET_CONNECTION_REFERENCE.md](docs/HEADSET_CONNECTION_REFERENCE.md) | 连接层参考（LE 地址发现、GATT 串行化） |
| [CONTRIBUTING.md](CONTRIBUTING.md) | 贡献指南：验证标准、协议改动约束 |
| [PUDDING_ADAPTATION.md](PUDDING_ADAPTATION.md) | 布丁 PUDDING 的完整适配记录 |

## 致谢

本项目由两条开源血脉合并而成，两边都以 GPL-3.0 发布：

**直接前身**
- [HyperDrop](https://github.com/C1-000/HyperDrop) — 水月雨侧的基础：45 款机型档案、GAIA 协议逆向、超级岛与系统集成
- [OppoPods](https://github.com/1812z/OppoPods) — OPPO 侧的基础：OPOv1 协议栈、LE Audio、验配、141 款机型表

**水月雨血脉**
- [PuddingPods](https://github.com/lingbai-rong/PuddingPods) — HyperDrop 的直接前身，布丁机型适配
- [HyperOriG](https://github.com/KiriChen-Wind/HyperOriG) — 多进程接入、Focus Island 与设备卡参考
- [Edge2Pods](https://github.com/Konakonai/Edge2Pods) — EDGE 2 真机协议实测，ANC 与 PEQ 数据来源

**OPPO 血脉**
- [OppoPods](https://github.com/Leaf-lsgtky/OppoPods) — OppoPods 的上游
- [OPPOLeaConnect](https://github.com/Leaf-lsgtky/OPPOLeaConnect) — LE Audio 连接、策略修复与双耳稳定性

**共同基础**
- [HyperPods](https://github.com/Art-Chen/HyperPods) — 两条血脉共同的起点
- [Miuix](https://github.com/YuKongA/miuix) — HyperOS 风格 Compose 组件

## 许可证

[GPL-3.0](LICENSE)

本项目包含来自 HyperDrop 与 OppoPods 的代码，两者同样以 GPL-3.0 发布。
