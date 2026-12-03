# 双协议融合说明（MOONDROP + OPPO）

这份文档记录 HybridPods 的融合架构决定、为什么这样选，以及融合过程中发现的问题。
它不重复 `HANDOFF.md` 的状态信息，只回答"为什么代码长这样"。

---

## 1. 为什么是"融合"而不是"选一个当底"

两个仓库同源，但各自发展出了对方没有的东西：

| 维度 | HyperDrop（水月雨侧） | OppoPods（OPPO 侧） |
|---|---|---|
| 设备抽象 | `DeviceProfile` / `ControlProfile` / `CapabilityProfile` 三层解耦，45 款机型档案 | `DeviceModelRegistry` 读 141 条 JSON，按产品 ID 路由 |
| 协议层 | `GaiaCommandTable` + `GaiaTransport` 分层 | `Packets.kt` + `RfcommController` 两个大单文件 |
| 能力门控 | `GET_SUPPORTED_FEATURES` 快照作上限 + `FeatureGate` + 用户覆盖 | 机型表声明 + 设备回报 |
| 连接层 | 多进程 hook 抽象、官方 App 退避、虚拟设备 | LE Audio 地址映射、A2DP 参数、设置页 hook |
| 功能 | PEQ、增益/LED/提示音、超级岛 carrier | 游戏模式、Hi-Res、EQ 预设、验配、3D 模型、欢律图片 |
| 逆向文档 | `docs/` 有官方 app smali 一级证据 | 无 |

任何一方当底、另一方"移植进来"都会丢掉对方的架构优点。所以取：
- **HyperDrop 的设备档案体系**作底（它对机型的表达力更强）
- **OppoPods 的 OPPO 协议与会话实现**原样保留（它是真机验证过的）
- 两边都有的层（hook、UI）逐项合并

## 2. 融合后的分层

### 2.1 会话层：一个入口，两个引擎

```
DeviceSession（公开入口，hook 与 UI 只认它）
├── vendor == MOONDROP → GAIA 路径（DeviceSession 内部，原 HyperDrop 实现）
└── vendor == OPPO     → OppoSession（原 RfcommController，独立 socket / 读循环 / 状态）
```

**为什么不让 OPPO 继续住在 `DeviceSession` 里打补丁？**
上一轮融合试过：`DeviceSession` 里加了 7 处 `if (vendor == OPPO)`，结果是
- OPPO 的 10 个 setter 仍走 GAIA 命令表（把 GAIA 帧写到 OPPO socket 上，固件静默丢弃）
- `setEqPreset` 被改成空操作
- 产品 ID 读出来只写日志，没有反查机型
- 空间音频只存不广播

OPPO 有 20 多个控件（EQ 预设与自定义、Hi-Res、游戏模式、空间音频、佩戴、双连、
通知订阅、验配），塞进一个为 GAIA 设计的单体只会越补越乱。独立引擎是唯一能保持
OppoPods 行为不变的做法。

**`DeviceSession` 保持公开接口不变**是刻意的：hook 与 UI 不需要知道下面换了一个引擎。

### 2.2 协议层：一份状态类型，一份协议实现

融合前 `pods/Packets.kt` 与 OppoPods 的 `Packets.kt` 在同一个包里撞了 **19 个同名顶层声明**
（`OppoPackets`、`Cmd`、`Enums`、`AncMode`、`NoiseControlMode`、所有 `*Parser`）。

原因很有意思：HyperDrop 的 `pods/Packets.kt` **本身就是一次更早的 OPPO 协议移植**，
连 `object OppoPackets` 这个名字都保留了。也就是说 HyperDrop 里同时存在两代 OPPO 协议代码。

处理：
- `Packets.kt` 瘦身为**状态词汇表**（`NoiseControlMode` / `WearState` / `WearStatus` /
  `SpatialAudioMode` / `AncMode` / `AncImplementation` / `EqPreset` 及几个转换函数）。
  这些类型被 UI、hook、两家协议共同使用，必须全项目唯一。
- `OppoPackets.kt` 放 OPPO 协议实现（帧、命令字、解析器），来自 OppoPods。
- 水月雨的协议仍在 `device/protocol/`。

### 2.3 传输层：socket 顺序是厂商属性

`RfcommTransportLink` 原本固定"先 insecure 再 secure"，注释说明这是模仿**水月雨官方客户端**。
但 OppoPods 的蓝本用的是 **secure**（`createRfcommSocketToServiceRecord`）。

如果 OPPO 耳机套上 insecure 优先，每次连接都会先失败一次。所以加了 `secureFirst` 参数：
- MOONDROP → `secureFirst = false`（insecure 优先，符合水月雨官方行为）
- OPPO → `secureFirst = true`（secure 优先，符合 OppoPods 蓝本）

### 2.4 图片系统：同一个 key 被两套结构写，是"图片对不齐"的根因

融合前两边各有一套 `PodImagePrefs`，**写同一个 SharedPreferences key**（`earphone_prefs_json`）
但数据结构不同：OppoPods 的 `EarphonePref` 多了 `customBoxImage` 和 `modelArtwork`。
谁最后写，另一边就解析失败或丢字段 —— 这正是用户说的"图片资源对不齐"。

统一后的解析顺序（`utils/PodImageLoader`，hook 进程唯一入口）：

```
1. 用户为这台耳机选/导入的图（两家共用同一组字段）
2. 水月雨内置机型图（按设备档案查 DeviceImageCatalog；OPPO 没有档案，此步跳过）
3. 调用方给的通用占位图
```

图片必须经 `content://` URI 读（`config/PodImageProvider`），因为 hook 在蓝牙/SystemUI 进程里，
没有模块文件目录的读权限。

### 2.5 UI：`PodDetailPage` 是合并而非二选一

两边详情页的控件集合**互不包含**：

| 只有水月雨侧 | 只有 OPPO 侧 |
|---|---|
| 增益、LED、提示音与音量、头部追踪 | 游戏模式、Hi-Res、EQ 入口、更多功能入口 |
| LHDC / LC3 / LDAC | 自适应降噪、3D 模型、验配 |

所以合并成两组控件块，各由自己的能力位门控：
- OppoPods 版 `podControlItems`（OPPO 控件）保持原样
- 新增 `moondropControlItems`（MOONDROP 控件）
- 双连开关**只保留一个**（OppoPods 版），门控条件为
  `dualDeviceSupported || capabilities.dualConnectionSupported`

### 2.6 `isNoiseCancellation()` 是并集，但 `AncStrength` 不能借它

这个函数回答的是"这个模式算不算降噪"，用于 UI 按钮点亮。融合后它覆盖两家：
- 水月雨：`NOISE_CANCELLATION`、`ADAPTIVE`、`NOISE_CANCELLATION_SMART`
- OPPO 新增：`NOISE_CANCELLATION_LIGHT` / `MEDIUM` / `DEEP`

但 `AncStrength`（水月雨的"记住上次档位"逻辑）**不能**用这个宽泛语义 —— 它只该认水月雨的档位，
否则 OPPO 的 `LIGHT` 会被当作水月雨的可记忆档位。所以它有了自己的 `MOONDROP_STRENGTHS` 集合。

**教训**：一个语义宽泛的谓词被两个语义不同的地方复用，迟早出错。

## 3. 关于羽翼 EDGE 2 的协议事实（保留自上一轮融合）

仓库原文档写的"EDGE / EDGE2 走 GAIA v3 over BLE GATT"是**错的**。真机实测（固件 1.2.5）：

| 项 | 原文档 | 实测 |
|---|---|---|
| 传输 | BLE GATT | **Classic RFCOMM / SPP channel 1**，无 GAIA BLE service |
| 形态 | 未说明 | **头戴式**（MD-HP-033），单路电量 |
| ANC 路径 | `ac3Pairs` + AudioCuration | **ANC_V2**（feature 0x20），4 档 |
| 档位编码 | OFF→1 / ANC→2 / 通透→4 | **0 关 / 1 基础 / 2 通透 / 3 抗风 / 4 自适应** |
| 提示音 | false | **true**（VOICE 14） |
| 双连 | false | **true**（ONEBRINGTWO 20） |
| 充电状态 | — | **蓝牙不上报**，官方 App 也不显示 |

PEQ：`[start:u8][end:u8][preGain:s16 BE][band×N]`，band 7 字节
（`freq:u16 / q*4096:u16 / filter:u8 / gain*60:s16`）。GET `0x0A05` / SET `0x0A06`，
SET **不回 ACK**，判生效只能回读；写后约 600ms 内固件忙。

### 3.1 固件行为约束
1. SET 不回 ACK —— 把"没有响应"当失败是错的
2. 切换降噪后固件忙约 2 秒，期间命令被静默丢弃
3. 任意 0–5 都能回读成功 —— **回读成功不代表模式存在**
4. 固件单任务，连续快速下发会被丢弃
5. EDGE 1 与 EDGE 2 不是同一套协议，不要互相套用

## 4. 融合时发现并修掉的问题

按严重程度排列，都是"看起来能用"的类型：

| # | 问题 | 后果 | 处理 |
|---|---|---|---|
| 1 | OPPO ANC 解析取 payload 最后一字节 | 自适应 `00 08` 被解析成 `0x08`（错档） | 换成 OppoPods 的 `01 01 v1 v2` 双字节扫描 |
| 2 | OPPO 电池查询带了多余 `[0x00]` 载荷 | 电量查询失败 | 改为空载荷 |
| 3 | 佩戴检测（type 0x02）被当成 ANC 变更 | 佩戴状态误触发 ANC 切换 | 按 OppoPods 的 report type 区分 |
| 4 | `pods/Packets.kt` 与 `OppoPackets.kt` 19 个同名声明 | 编译失败 / 二义性 | 前者瘦身为状态类型 |
| 5 | `OppoModels.conservativeCaps` 的 `AncModeOption` 标签是资源 id `0` | OPPO 降噪档位标签显示异常 | 改为真实字符串资源 |
| 6 | `DeviceSession.setEqPreset` 被写成空操作 | OPPO EQ 完全不可用 | 由 `OppoSession` 接管 |
| 7 | OPPO 产品 ID 读出后只写日志 | 机型能力永远停在保守集 | `OppoSession` 用产品 ID 反查机型表 |
| 8 | 空间音频状态只存不广播 | UI 永远收不到 | `OppoSession` 正确广播 |
| 9 | `miuiAncLevel` 用 PUDDING 三档映射去套 OPPO 五档 | 通知栏降噪状态显示错档 | `miuiRefreshPayload` 按 vendor 分流 |
| 10 | 两套 `PodImagePrefs` 写同一 key | 图片互相覆盖、"对不齐" | 统一成一套 |
| 11 | `AppLocale` 换成 OppoPods 版时丢了繁体中文 | 繁体用户界面变英文 | 保留 HyperDrop 的 `TRADITIONAL_CHINESE` |
| 12 | `HookEntry` 硬编码旧 prefs 名 | hook 进程读不到配置 | 改用 `ConfigManager.PREFS_NAME` |

## 5. 测试

```
./gradlew testDebugUnitTest    # 192 个
```

与融合直接相关的覆盖：
- `OppoPacketFramerTest` —— OPPO 组帧、分片、重同步
- `OppoDeviceCapabilitiesTest` —— OPPO 机型表解析
- `CalibrationProtocolTest` —— 验配协议
- `A2dpPreferenceTest` / `EarphoneAddressesTest` —— LE Audio 地址映射
- `AncStrengthTest` —— 水月雨的档位记忆（含"OPPO 档位不应被记住"的边界）
- `DeviceCapabilitiesTest` —— 水月雨 45 款档案、17 款 verified

**没有覆盖的**：融合后的整体行为。见 `HANDOFF.md` §5。
