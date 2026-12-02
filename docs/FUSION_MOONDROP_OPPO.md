# 双协议融合说明（MOONDROP + OPPO）

这份文档记录把 [OppoPods](https://github.com/1812z/OppoPods) 的 OPPO 支持并入
HyperDrop 时做的架构决定，以及过程中发现的、与原文档不一致的协议事实。

---

## 1. 为什么以 HyperDrop 为底

两个仓库同源：OppoPods 从 `Art-Chen/HyperPods`（GPL-3.0）派生，HyperDrop 从
`PuddingPods` 派生，两者的 hook 骨架、Miuix UI 和 libxposed 集成几乎一致，所以融合
本身没有结构性障碍。差异在设备层：

| 维度 | HyperDrop | OppoPods |
|---|---|---|
| 设备抽象 | `DeviceProfile` / `ControlProfile` / `CapabilityProfile` 三层解耦 | `DeviceModelRegistry` 读 JSON，数据结构化但耦合更紧 |
| 协议层 | `GaiaCommandTable` + `GaiaTransport` 分层 | `Packets.kt` + `RfcommController.kt` 两个巨型单文件 |
| 能力门控 | `GET_SUPPORTED_FEATURES` 快照作上限 + `FeatureGate` | 主要靠机型表声明 |
| 逆向文档 | `docs/` 有官方 app smali 一级证据 | 无 |

`DeviceRegistry` 的"声明 → 运行时观察 → 快照上限 → 用户覆盖"四层合并，正好是能安全
塞进第二套协议的位置：新协议只需要提供自己的编解码器，不需要改这套合并逻辑。

## 2. 新增的分层

### 2.1 传输层 `pods/transport/`

原先 `DeviceSession` 硬编码 `createRfcommSocketToServiceRecord`，`PodTransport` 枚举
只赋值不读取。现在：

- `PodTransportLink` —— 只有 `connect` / `write` / `read` / `close` 四个方法的字节流抽象。
- `RfcommTransportLink` —— SPP，先试 insecure 再回落 secure（官方客户端行为）。
- `GattTransportLink` —— BLE GAIA v3，服务 `00001100-d102-11e1-9b23-00025b00a5a5`，
  特征按属性发现而非硬编码，CCCD 写入同步等待，MTU 协商后分片写。
- `PodTransportFactory` —— 按档案声明的顺序尝试，全部失败回落 SPP。

一次连接只持有一个 link 实例；`close()` 必须能打断阻塞中的 `read()`。

### 2.2 厂商分流

`DeviceProfile.vendor: PodVendor` 决定会话用哪套编解码器：

```
vendor == MOONDROP  → GaiaTransport.StreamDecoder + GaiaCommandTable
vendor == OPPO      → OppoPacketFramer + OppoCommandTable/OppoReportParser
```

会话在 `connectPod()` 里根据 `DeviceRegistry.profileFor(name)` 一次性设定 `vendor`，
读取循环按它分派。**不做字节嗅探** —— GAIA 帧和 OPOv1 帧都可能以看似合法的头开始。

### 2.3 OPPO 协议层 `pods/oppo/`

从 OppoPods 移植（GPL-3.0），并补了单元测试：

| 文件 | 职责 |
|---|---|
| `OppoPackets.kt` | 帧构造与字段提取、命令字常量 |
| `OppoPacketFramer.kt` | 流式组帧、分片重组、抗噪声重同步 |
| `OppoCommandTable.kt` | ANC / 电量 / 状态 / 游戏模式 / 空间音频的请求帧 |
| `OppoReport.kt` | 解码结果的类型化表示 |
| `OppoReportParser.kt` | 回包 → 共享状态模型 |

**移植时修正的一个真 bug**：OPOv1 帧在长度字段和命令字之间还有 **2 个保留字节**
（`AA <len> <control> <reserved> <cmd> <seq> <payloadLen> <payload>`）。最初的移植漏
了这两个字节，导致每个字段整体偏移 2，固件会静默丢弃所有帧。`OppoProtocolTest` 用
抓包得到的字节序列锁住了这个布局。

## 3. 关于羽翼 EDGE 2 的重要更正

仓库原文档（`docs/HEADSET_CONNECTION_REFERENCE.md` 与 `docs/CONTROL_PROTOCOL_BY_MODEL.md`）
写的"EDGE / EDGE2 走 GAIA v3 over BLE GATT"是**错的**。

真机实测（[Edge2Pods](https://github.com/Konakonai/Edge2Pods)，固件 1.2.5，另有
EncoDeck 交叉印证）给出的事实：

| 项 | 原文档 | 实测 |
|---|---|---|
| 传输 | BLE GATT | **Classic RFCOMM / SPP channel 1**，无 GAIA BLE service |
| 形态 | 未说明 | **头戴式耳机**（MD-HP-033），单路电量 |
| ANC 路径 | `ac3Pairs` + AudioCuration | **ANC_V2**（feature 0x20），4 档 |
| 档位编码 | OFF→1 / ANC→2 / 通透→4 | **0 关 / 1 基础 / 2 通透 / 3 抗风 / 4 自适应** |
| 提示音 | false | **true**（VOICE 14） |
| 双连 | false | **true**（ONEBRINGTWO 20） |
| 增益 | `gainIdentity` | **顺序未实测**，不声明 |

`DeviceModels.kt` 的 `edge2` 条目已按实测修正，并升为 `verified = true`。

### 3.1 固件行为约束

1. **SET 不回 ACK**。把"没有响应"当成失败是错的，应改轮询 `40 03`。
2. 切换降噪后固件忙约 **2 秒**，期间命令被静默丢弃。
3. 任意 0–5 的值都能回读成功 —— **回读成功不代表模式存在**。
4. 固件单任务，连续快速下发会被丢弃，需要节流。
5. `AUDIO_CURATION cmd 3` 是 ANC_V2 的镜像，不能据此判定走 AudioCuration 路径。
6. **蓝牙不上报充电状态**，官方 App 也不显示，UI 不应渲染充电标志。
7. RFCOMM channel 1，`createRfcommSocketToServiceRecord(SPP)` 能自动解析。

### 3.2 EDGE 1 与 EDGE 2 不是同一套协议

不要互相套用：EDGE 1 是 AudioCuration 三态（`SET [1,2,4]` / `GET [0,1,2]`），EDGE 2
是 ANC_V2 四档。两者只是名字前缀相同。

## 4. 已知限制

- **OPPO 机型能力尚未逐款实测**。当前以保守集为起点（关 / 降噪 / 通透 + 双连），
  更细的档位靠设备回报开放；产品 ID → 机型能力的映射表（OppoPods 的
  `device_models.json`，141 条）还没有接入。
- **GATT 传输路径没有真机验证**。当前已适配的水月雨机型（含 EDGE 2）都走 SPP；
  GATT 是为后续 dual-mode 机型准备的，尚未在硬件上跑过。
- **EDGE 2 的增益、LHDC、PEQ 未确认**。规格书称支持 LHDC，但设备报 0；增益三档
  顺序从未测量。这些能力保持关闭，等实测。

## 5. 测试

```
gradle testDebugUnitTest
```

覆盖：

- `DeviceCapabilitiesTest` —— 45 款档案、verified 数量、EDGE 2 的 ANC_V2 映射与能力
- `OppoModelsTest` —— OPPO 产品线识别，以及不误吞无关设备
- `OppoProtocolTest` —— OPOv1 帧布局、组帧/分片/重同步、电量/ANC/产品 ID 解析
