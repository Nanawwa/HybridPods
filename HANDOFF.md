# 项目状态交接（HANDOFF）

> 最后更新：2026-12-03
> 读者：接手这个仓库的 agent 或开发者。
> 目标：让你在 10 分钟内知道"现在是什么状态、哪里能信、哪里是空的、下一步该干什么"。

---

## 1. 一句话现状

HybridPods 是 [HyperDrop](https://github.com/C1-000/HyperDrop)（水月雨 / MOONDROP，GAIA 协议）与
[OppoPods](https://github.com/1812z/OppoPods)（OPPO / OnePlus / realme，OPOv1 协议）的融合。
**一个 LSPosed 模块同时驱动两家耳机**，`applicationId = com.nanawwa.hybridpods`。

截至 2026-12-03，代码构建通过，**214 个单测通过**，Debug APK 已安装到小米 24122RKC7C
（ADB 序列号 4a06a58a），并观察到 MOONDROP EDGE 2 保持系统蓝牙连接。模块详情页实机截图显示
三种 ANC 模式、三档 ANC 子模式及 100% 电量布局。该截图只验证了可见 UI 与连接状态，
**不证明 ANC 指令、电量来源、图片导入或 OPPO 协议已端到端工作**。

⚠️ 接手第一件事：读 §6「已知问题」。那里列的是"看起来能用但其实没验证"的地方。

---

## 2. 仓库与分支状态

| 项 | 值 |
|---|---|
| 远程 | `origin` → https://github.com/Nanawwa/HybridPods |
| 历史 | 融合代码保留独立提交线；截至 2026-12-03 main 共 26 个提交 |
| 分支 | 只有 `main` 一个分支 |
| 版本 | `3.0.0`（`versionCode = 300`） |
| 首次推送 | 2026-12-03 |

**关于 fork 关系**：GitHub API 当前仍将 `Nanawwa/HybridPods` 标记为 fork。代码与前身的提交线已独立，
但 GitHub 关系尚未切断。仓库设置、规则集和 CI 已规范化；脱离 fork network 的 UI 操作仍未执行，
因为会影响 stars 与 PR 等仓库元数据，需由仓库所有者决定是否接受。

**不是 HyperDrop 的 fork**，也不是 OppoPods 的 fork（内容层面）。两边的代码都以 GPL-3.0 引入，
`README.md` 的致谢与 `AboutPage` 里都保留了署名。

---

## 3. 融合做了什么

一句话：**协议层和会话层按厂商彻底分开，UI 层和系统集成层合并成一套。**

```
                      ┌─────────────────────────────────┐
     系统集成（共用）   │ 超级岛 / 融合设备中心 / 设置页 / 弹窗 │
                      └───────────────┬─────────────────┘
                                      │
                      ┌───────────────▼─────────────────┐
                      │          DeviceSession           │  ← hook 只认这一个入口
                      │  connectPod 时按 profile.vendor 分流 │
                      └───────┬─────────────────┬────────┘
              vendor == MOONDROP│                 │vendor == OPPO
                      ┌───────▼────────┐  ┌─────▼──────────┐
                      │  GAIA 路径      │  │  OppoSession    │
                      │  在 DeviceSession│  │  独立 socket /   │
                      │  内（原 HyperDrop）│  │  独立读循环      │
                      └───────┬────────┘  └─────┬──────────┘
                      ┌───────▼─────────────────▼────────┐
                      │        PodTransportLink          │
                      │  RFCOMM（两家都走，socket 顺序不同）│
                      └──────────────────────────────────┘
```

### 3.1 会话层：`OppoSession` 是新增的

`pods/OppoSession.kt`（约 1777 行）以 OppoPods 的 `RfcommController` 为蓝本，逐条保留其行为：
连接后的固定查询序列、每条命令的字节、各处 `delay` 毫秒数、通知订阅握手、Hi-Res 的 SEQ 匹配 ACK、
auto game mode 的重试逻辑。它**不是**一个适配层，而是一份完整的 OPPO 会话实现。

`DeviceSession` 保持公开接口不变（hook 与 UI 不需要改），内部在 `connectPod` 处按
`profile.vendor` 分流：OPPO 连接整体交给 `OppoSession`，MOONDROP 走原有 GAIA 路径。
之前融合留在 `DeviceSession` 里的 7 处 OPPO 补丁已全部删除。

### 3.2 协议层：删掉了一份重复的旧 OPPO 协议

HyperDrop 的 `pods/Packets.kt` 本身是一个**更早的 OPPO 协议移植**（连 `object OppoPackets` 这个名字
都保留了），与 OppoPods 的新版有 19 个同名顶层声明。现在：

- `pods/Packets.kt` = 纯状态类型（`NoiseControlMode` / `WearState` / `SpatialAudioMode` 等），全项目唯一一份
- `pods/OppoPackets.kt` = OPPO 协议实现（来自 OppoPods，字节级一致）
- `pods/OppoPacketFramer.kt`、`pods/Calibration*.kt`、`pods/DeviceModelRegistry.kt` 等来自 OppoPods

**旧移植的三个真 bug 已随之消失**（新实现没有这些问题）：
1. `parseAnc` 取 payload 最后一个字节，把自适应 `00 08` 解析成 `0x08`
2. `queryBattery` 发了多余的 `[0x00]` 载荷，而官方是空载荷
3. `parseActiveReport` 把佩戴检测报告（type 0x02）当成 ANC 变更

### 3.3 图片系统：从"两套打架"合并成一套

融合前两套 `PodImagePrefs` / `PodImageProvider` / `PodImageLoader` **写同一个 SharedPreferences key**
（`earphone_prefs_json`），但数据结构不同 —— 这是"图片资源对不齐"的直接原因：谁最后写，
另一边就读不出来。

现在只有一套：
- `artwork/PodImagePrefs`（OppoPods 的超集结构，额外补了 MOONDROP 需要的 `findOrLatest` 与 `saveImages`）
- `config/PodImageProvider`（manifest 里注册的唯一 provider，两家图片都通过它分发）
- `utils/PodImageLoader`（hook 进程唯一入口）：自定义图 → MOONDROP 内置机型图 → 通用占位图

### 3.4 UI：两个页面真正合并了，不是二选一

`PodDetailPage` 两边都不是超集，所以是合并：
- OPPO 侧：状态卡、带自适应的 ANC、游戏模式、Hi-Res、空间音频、EQ 入口、更多功能、3D 模型
- MOONDROP 侧（新增 `moondropControlItems`）：增益、LED、提示音与音量、头部追踪、LC3 / LDAC / LHDC、设置入口
- 两边都由 `capabilities.*Supported` 门控，任何设备只会看到自己支持的控件

`AncSwitch` 同时保留两家形态：MOONDROP 的档位行 + OPPO 的自适应独立按钮。

### 3.5 设置：从单页改成分组子页

采用 OppoPods 的结构（入口页 + 焦点通知 / 超级岛 / 设备互联 / 行为 / 杂项 / LE Audio 子页），
MOONDROP 的官方 App 退避、调试入口等设置项并入对应子页。

---

## 4. 代码结构

```
app/src/main/java/com/nanawwa/hybridpods/
├── device/                    设备档案与能力模型（MOONDROP）
│   ├── DeviceModels.kt        45 款 MOONDROP 机型表，17 款 verified
│   ├── OppoModels.kt          OPPO 产品线识别 + 降噪档位定义
│   ├── DeviceRegistry.kt      能力合并：声明 → 观察 → 快照 → 用户覆盖
│   └── protocol/              GAIA 协议层
├── pods/
│   ├── DeviceSession.kt       GAIA 会话（约 2000 行）+ vendor 分流入口
│   ├── OppoSession.kt         OPPO 会话（约 1777 行，独立 socket 与读循环）
│   ├── OppoPackets.kt         OPPO 协议（帧、命令字、解析器）
│   ├── OppoPacketFramer.kt    OPPO 组帧 / 分片 / 重同步
│   ├── DeviceModelRegistry.kt OPPO 141 款机型表（assets/device_models.json）
│   ├── Calibration*.kt        验配：贴合检测与听力增强
│   └── transport/             RFCOMM / GATT 传输层
├── hook/                      LSPosed 注入点（两家合并）
├── artwork/                   OPPO 图片系统（欢律导入、在线下载、3D 模型）
└── ui/                        Compose / Miuix 界面（两家合并）
```

---

## 5. 验证状态（哪些能信）

### 能信

```bash
./gradlew testDebugUnitTest    # 214 个测试全过（2026-12-03 本机验证）
./gradlew assembleDebug        # 构建通过，产出 app-debug.apk
```

测试覆盖（按来源）：

| 测试 | 数量 | 内容 |
|---|---|---|
| `DeviceCapabilitiesTest` | 46 | MOONDROP 45 款档案、17 款 verified、EDGE 2 的 ANC_V2 映射 |
| `GaiaHandshakeTest` | 21 | GAIA 握手序列、协商、feature 分页 |
| `SupportedFeaturesParserTest` | 11 | GAIA feature 列表解析 |
| `BluetrumPeqCodecTest` + `Edge2PeqWiringTest` | 14 | EDGE 2 PEQ 编解码与端到端字节比对（真机抓包） |
| `GaiaPacketTest` / `GaiaApiVersionTest` / `GaiaPairingTest` | 22 | GAIA 帧、版本、配对 |
| `OppoPacketFramerTest` | 3 | OPPO 组帧、分片、重同步 |
| `OppoDeviceCapabilitiesTest` | 7 | OPPO 机型表解析 |
| `CalibrationProtocolTest` | 8 | 验配协议 |
| `A2dpPreferenceTest` / `EarphoneAddressesTest` | 18 | LE Audio 地址映射、A2DP 参数 |
| 其余（`AncStrength` / `YieldPolicy` / `MutualExclusion` / `AppNavigation` / `Locale` / `LogRing` / `NotificationPopupVisibility`） | 42 | 共用逻辑 |

### 不能信（没验证）

| 项 | 状态 |
|---|---|
| **融合后的整体** | 已在小米真机安装并观察 EDGE 2 详情页；只确认连接及显示布局，ANC/电量/协议仍需行为级验证 |
| OPPO 会话协调 | 修正了包装会话未计入 active-session 判断的缺陷，避免状态重协调误启新 OPPO 会话；214 项单测通过，仍待 OPPO 真机验证 |
| OPPO 真机 | OppoPods 有实测基础，但**本仓库的 OPPO 路径没有独立验证过** |
| GATT 传输 | 零真机验证（MOONDROP 的 BLE 路径） |
| EDGE 2 PEQ | 有真机抓包（见 §6.2），但**融合后没重测** |
| 两家耳机同时连接 | 未测试。`DeviceSession` 设计为一次只跟一台，但 OPPO 走独立 socket 后是否仍成立未验证 |
| OPPO 141 款机型差异 | 机型表接入了，但**没有逐款核对过能力位** |
| 繁体中文 | 原有 176 个 key 是繁体，新增的 324 个 OPPO key 回退到英文（上游无繁体包） |

---

## 6. 已知问题

### 6.1 【高】融合后没有跑过真机

这是最大的风险。已确认模块在一台真机上安装运行且 EDGE 2 维持系统连接；尚未完成控制指令端到端检查，
更没有 OPPO 真机和跨厂商切换/双连接验证。
最可能出问题的地方：
- `HookEntry` 同时装载了 MOONDROP 与 OPPO 的 hook（尤其是 `com.android.bluetooth` 进程里 4 个 hook）
- `DeviceSession` 与 `OppoSession` 各自持有 receiver / socket / 状态
- 两家耳机先后连接时，前一次会话是否彻底释放

**建议的第一步**：用一台 MOONDROP 耳机 + 一台 OPPO 耳机，分别连接、切换 ANC、看电量、
读日志，确认没有互相干扰。

### 6.2 【中】EDGE 2 的 PEQ 在融合后没有重测

PEQ 协议本身有真机依据（`docs/FUSION_MOONDROP_OPPO.md` §3、`docs/` 下的审计文档），
两个设计要点仍然成立：
1. `PeqBand` 以 `qRaw` / `gainRaw` 定点数为真相，浮点只是显示
2. `filter` 默认 0 而非 13

### 6.3 【中】`OppoModels.ancModes` 对 OPPO 恒为四档

这是照 OppoPods 的真实行为写的（官方控件对所有 OPPO 机型都显示智能/轻/中/深四档），
但**机型表里有可能只支持其中几档的机型**。如果要精细化，应改成按
`DeviceModelRegistry` 的 `noiseReductionMode` 数组生成。

### 6.4 【低】虚拟设备（SimulatedDevice）未接回导航

HyperDrop 有调试用的虚拟设备功能。`DevicePickerPage` 保留了显示能力（参数默认空列表），
但 `MainTabs` 没有传入数据，所以界面上看不到。配置数据结构在 `ConfigManager.simulatedDevices` 里还在。

### 6.5 【低】繁体中文不完整

见 §5 表格最后一行。要补需自己翻译 324 个 key。

---

## 7. 关键设计约束（改代码前必读）

1. **协议选择靠 `vendor`，不做字节嗅探。** GAIA 帧和 OPOv1 帧都可能以看似合法的头开始。
   `vendor` 在 `connectPod()` 一次性设定。

2. **OPPO 设备不会走到 `commandTable()`。** OPPO 档案填的是 `ControlProfile.PROBE_FALLBACK`，
   只为满足接口非空。任何在 OPPO 路径上调用 `commandTable()` 的新代码都是 bug。

3. **`DeviceSession` 是唯一的公开入口。** hook 与 UI 只认 `SessionRegistry.current()`，
   不要绕过它直接调 `OppoSession`——那样会丢掉 yield、广播、重连这些共用逻辑。

4. **一次连接只持有一个 `PodTransportLink`。** 断开即废弃，重连新建。不要在 link 上缓存状态。

5. **`close()` 必须能打断阻塞的 `read()`。**

6. **`Packets.kt` 只放状态类型。** 协议实现放 `OppoPackets.kt` / `device/protocol/`。
   往 `Packets.kt` 加协议代码会重新引入两套协议撞名的问题。

7. **图片必须走 `content://` URI。** hook 进程没有模块文件目录的读权限，只能经
   `PodImageProvider`。不要在 hook 里用 `BitmapFactory.decodeFile`。

8. **`isNoiseCancellation()` 是并集。** 它回答"这是不是任一厂商的降噪档位"，用于 UI 按钮点亮。
   需要 MOONDROP 子集语义的地方（如 `AncStrength`）要用自己的集合，不要借用它。

---

## 8. 下一步建议（按优先级）

| 优先级 | 任务 | 预估 |
|---|---|---|
| P0 | **行为级真机验证**：MOONDROP + OPPO 各一台，ANC/电量/图片导入/日志 | 需要硬件与页面交互 |
| P0 | 验证两家耳机先后连接时，前一个会话是否彻底释放 | 需要硬件 |
| P1 | OPPO 机型表逐款核对能力位（至少覆盖常见型号） | 1–2 天 |
| P1 | `OppoModels.ancModes` 改成按机型表生成 | 半天 |
| P1 | EDGE 2 PEQ 在融合后重测 | 需要硬件 |
| P2 | 把虚拟设备接回 `MainTabs` | 半天 |
| P2 | 补繁体中文的 324 个 key | 1 天 |
| P3 | GATT 真机验证（需要 dual-mode 水月雨机型） | 需要硬件 |

---

## 9. 环境与构建

```bash
# local.properties 已被 gitignore，需自行创建：
#   sdk.dir=<your Android SDK path>

./gradlew assembleDebug        # 产出 app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # 当前 214 个测试（以测试报告为准）
```

- AGP 9.5.3 / Kotlin 2.4.21 / Gradle 9.6.1 / compileSdk 37 / minSdk 35
- JDK 25（toolchain）
- LSPosed API 102.0.0
- 依赖需要联网（插件与 Miuix 仓库）

---

## 10. 相关文件索引

| 想看什么 | 去哪 |
|---|---|
| 双协议架构与决策理由 | `docs/FUSION_MOONDROP_OPPO.md` |
| EDGE 2 真机协议细节 | `docs/FUSION_MOONDROP_OPPO.md` §3、`docs/CONTROL_PROTOCOL_BY_MODEL.md` |
| 水月雨 GAIA 适配 | `PUDDING_ADAPTATION.md`、`docs/` 其余文件 |
| 设备档案 | `device/DeviceModels.kt` |
| OPPO 机型表 | `app/src/main/assets/device_models.json`（141 条） |
| 会话主逻辑 | `pods/DeviceSession.kt`（GAIA）、`pods/OppoSession.kt`（OPPO） |
| OPPO 协议 | `pods/OppoPackets.kt`、`pods/OppoPacketFramer.kt` |
| 传输层 | `pods/transport/` |
| EDGE 2 PEQ 编解码 | `device/protocol/BluetrumPeqCodec.kt` |

---

## 11. 快速自检

接手后先跑这两条，任一条失败说明环境没配好，别急着改代码：

```bash
./gradlew testDebugUnitTest     # 应全绿
./gradlew assembleDebug         # 应产出 app-debug.apk
```

然后确认这几件事与文档一致：

```bash
# 1. OPPO 会话确实存在且被 DeviceSession 分流
grep -c "oppoSession" app/src/main/java/com/nanawwa/hybridpods/pods/DeviceSession.kt   # 应 > 5

# 2. 没有任何地方还在引用已删除的 pods.oppo 包
grep -rn "pods\.oppo\." app/src/main/java | wc -l                                      # 应为 0

# 3. 协议实现只有一份
grep -c "^object OppoPackets" app/src/main/java/com/nanawwa/hybridpods/pods/*.kt       # 应只有 OppoPackets.kt 一处

# 4. 两套图片 prefs 只剩一套
ls app/src/main/java/com/nanawwa/hybridpods/config/PodImagePrefs.kt 2>&1                # 应报 "No such file"
```
