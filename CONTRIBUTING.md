# 贡献指南

## 开始之前

先读 [HANDOFF.md](HANDOFF.md) —— 它记录了项目的真实验证状态、已知缺口和设计约束。那里列出的「已知问题」会直接影响你判断某个功能是否真的可用。

```bash
./gradlew testDebugUnitTest     # 应全部通过
./gradlew assembleDebug         # 应产出 APK
```

如果这两条跑不过，先解决环境问题（通常是缺 `local.properties` 里的 SDK 路径），不要急着改代码。

## 代码结构

```
app/src/main/java/cythen/hyperdrop/
├── device/                 设备档案与能力模型
│   ├── DeviceModels.kt     45 款 MOONDROP 机型表（加机型只改这里）
│   ├── OppoModels.kt       OPPO 产品线识别
│   ├── DeviceRegistry.kt   能力合并：声明 → 观察 → 快照 → 用户覆盖
│   ├── CapabilityProfile   能做什么（声明）
│   ├── ControlProfile      怎么做（字节级映射）
│   └── protocol/           GAIA 协议层
│       ├── GaiaTransport   分帧与流解码
│       ├── GaiaCommandTable  每机型的命令字表
│       └── BluetrumPeqCodec  PEQ 编解码
├── pods/
│   ├── DeviceSession.kt    会话主逻辑（约 2000 行，vendor 分流在此）
│   ├── transport/          RFCOMM / GATT 传输层
│   └── oppo/               OPOv1 协议层
├── hook/                   LSPosed 注入点
└── ui/                     Compose / Miuix 界面
```

## 加一个 MOONDROP 机型

1. 在 `DeviceModels.kt` 的 `models` 列表加一条 `inferred(...)`
2. 至少填 `aliases`（用于蓝牙名匹配）和 `pairs`（ANC 档位映射）
3. **只有真机验证过的能力才能声明 `true`**，否则用保守默认值
4. 加一条测试到 `DeviceCapabilitiesTest`

```kotlin
inferred(
    "model_id", "DISPLAY NAME", listOf("bluetooth", "name", "别名"), "image_key",
    pairs = ancPairs,              // 档位映射，来自实测
    path = AncPathKind.ANC_V2,     // 协议路径
    promptTone = true,             // 只在实测支持时打开
    batteryForm = BatteryForm.TWS_THREE_WAY,
    verified = false,              // 没上过真机就保持 false
),
```

如果要让它出现在设置页的「实机验证」分组，需要真机证据。

## 验证标准

本项目的核心原则是**区分实测与推断**：

| 状态 | 含义 | 要求 |
|---|---|---|
| `verified = true` | 真机验证 | 有可复现的抓包或对照实验 |
| `verified = false` | 协议推断 | 按协议规范推测，命令与回显未逐台确认 |

提交时如果声称某能力「支持」，请在 PR 描述里给出证据来源：抓包 hex、对照实验过程，或引用的第三方实测记录（附链接）。

**反面例子**：设备对某个查询返回了可解析的回包，但这不等于它支持该功能。EDGE 2 对任意 0–5 的 ANC 模式值都回读成功，其中只有四档是真实存在的。

## 协议层改动

### 不做字节嗅探

GAIA 帧和 OPOv1 帧都可能以看似合法的头开始。协议选择靠 `DeviceProfile.vendor`，在 `connectPod()` 时一次性设定。

### `commandTable()` 对 OPPO 无意义

OPPO 档案填的是 `ControlProfile.PROBE_FALLBACK`，只为满足接口非空。任何在 OPPO 路径上调用 `commandTable()` 的新代码都是 bug。

### 定点数用原始整数

PEQ 的 Q 值和增益在线上是定点数（1/4096 和 1/60）。`PeqBand` 以 `qRaw` / `gainRaw` 为真相，浮点只是显示派生。用浮点反算会漂 1 LSB，导致"原样写回"字节不一致。

### 传输层的约定

- 一次连接只持有一个 `PodTransportLink`，断开即废弃
- `close()` 必须能打断阻塞中的 `read()`
- 写操作要能处理设备不回应的情况（部分命令设计上就不 ACK）

## 提交信息

使用 [Conventional Commits](https://www.conventionalcommits.org/)：

```
feat(edge2): parametric EQ read/write from real-device captures
fix(oppo): correct the two reserved bytes in OPOv1 framing
docs: record the EDGE 2 transport correction
```

body 里说明**为什么**改，以及**验证到什么程度**。涉及协议的部分请附上原始帧或抓包来源。

## 测试

新增协议逻辑请附带单元测试，优先用真实抓包作为 fixture：

```kotlin
// 好：用实测帧锁住布局
private val capturedResponse = bytes("ff040027" + "001d0b05" + ...)

// 差：自己构造一个"应该是对的"帧再解自己
```

现有参考：
- `OppoProtocolTest` —— 帧布局、分片、重同步
- `BluetrumPeqCodecTest` —— PEQ 编解码与字节级往返
- `Edge2PeqWiringTest` —— 档案 → 命令表 → 帧的端到端比对

## 不要做的事

- 不要在未经真机验证的情况下把能力位设为 `true`
- 不要凭协议文档"看起来合理"就改命令字节 —— 先抓包
- 不要把 `local.properties`、`build/`、`.gradle/` 提交上去
- 不要在 OPPO 路径上调用 GAIA 命令表

## 协议逆向的边界

本项目的协议知识来自对官方 App 的静态分析与真机抓包。如果你要贡献这部分内容：

- 只做**读取与可逆写入**，不在没有备份的情况下写入不可恢复的配置
- 写测试前后各读一次并对比
- 不刷固件

## 提问

- 项目状态与已知问题：[HANDOFF.md](HANDOFF.md)
- 架构决策：[docs/FUSION_MOONDROP_OPPO.md](docs/FUSION_MOONDROP_OPPO.md)
- 逐机型协议：[docs/CONTROL_PROTOCOL_BY_MODEL.md](docs/CONTROL_PROTOCOL_BY_MODEL.md)
