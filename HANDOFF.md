# 项目状态交接（HANDOFF）

> 最后更新：2026-12-03
> 读者：接手这个仓库的 agent 或开发者。
> 目标：让你在 10 分钟内知道"现在是什么状态、哪里能信、哪里是空的、下一步该干什么"。

---

## 1. 一句话现状

HyperDrop 已从"只支持水月雨 GAIA"改造成**双厂商模块**（MOONDROP GAIA + OPPO OPOv1），
架构和协议层可编译、单测全过、能出 APK。但**OPPO 侧只接通了 ANC / 电量 / 状态查询三条
链路**，其余控件仍是 GAIA 专用路径；**GATT 传输从未上过真机**。

⚠️ 接手第一件事：读 §6「已知问题」，那里列的坑会直接影响你判断"功能是否可用"。

---

## 2. 仓库与分支状态

| 项 | 值 |
|---|---|
| 当前分支 | `main` |
| HEAD | `git log -1` 查看；融合主体是 `ff370cf`，其后为 HANDOFF、PEQ 与文档整理 |
| 上游（只读） | `origin` → https://github.com/C1-000/HyperDrop （**无写权限**） |
| 自己的远程 | `nanawwa` → https://github.com/Nanawwa/HyperDrop |
| Release | `v1.3.0-dual`，附 `app-debug.apk`（debug 签名，54 MB） |

**注意**：`Nanawwa/HyperDrop` **不是 GitHub fork**（`fork: false`, `parent: null`）。它是
独立仓库，只是推了相同的历史。因此：

- 无法用 GitHub 的 fork-PR 流程向 `C1-000/HyperDrop` 提 PR
- 没有 "Sync fork" 按钮，同步上游要手动 `git fetch origin && git merge`
- PR #1 是**同仓库内部**的分支合并（自己提、自己合），不是对上游的贡献

若日后要给上游提 PR，必须先 `gh repo fork C1-000/HyperDrop` 建真正的 fork。

---

## 3. 从哪些提交开始（血统）

```
7a5bf67  fix: restore temporary focus island carrier... (1.2.2fix1)   ← 上游最后状态
ff370cf  feat: unify MOONDROP (GAIA) and OPPO (OPOv1) control...     ← 融合主体（24 文件）
c0ce9f5  Merge pull request #1 ...                                    ← 合并提交
...      docs: add HANDOFF.md and wire OPPO dual-connection switch   ← HANDOFF + P0 修复
```

`ff370cf` 是唯一一个"融合"提交，24 个文件、+2039 / -76 行。要 review 或回滚，
只看这一个提交即可：

```bash
git show ff370cf --stat
git revert -m 1 c0ce9f5     # 回滚融合，回到 7a5bf67
# HANDOFF 那个提交是独立的，可单独 revert
```

---

## 4. 代码结构：新增了什么

### 4.1 传输层 `pods/transport/`（全新，4 个文件 545 行）

| 文件 | 职责 | 验证状态 |
|---|---|---|
| `PodTransportLink.kt` | 字节流抽象：`connect` / `write` / `read` / `close` | 编译通过 |
| `RfcommTransportLink.kt` | SPP，先 insecure 再回落 secure | 编译通过；与原有逻辑等价 |
| `GattTransportLink.kt` | BLE GAIA v3，特征按属性发现、CCCD 同步等待、MTU 分片 | ⚠️ **从未上真机** |
| `PodTransportFactory.kt` | 按档案顺序尝试，全失败回落 SPP | 编译通过 |

改造前 `DeviceSession` 硬编码 `createRfcommSocketToServiceRecord`，`PodTransport` 枚举
只赋值不读取。现在 `DeviceSession` 只持有 `link: PodTransportLink?`。

### 4.2 OPPO 协议 `pods/oppo/`（全新，5 个文件 580 行）

从 [1812z/OppoPods](https://github.com/1812z/OppoPods) 移植（GPL-3.0，README 已标注归属）。

| 文件 | 职责 |
|---|---|
| `OppoPackets.kt` | 帧构造、命令字常量、ANC 值常量 |
| `OppoPacketFramer.kt` | 流式组帧、分片重组、抗噪声重同步 |
| `OppoCommandTable.kt` | ANC / 电量 / 状态 / 游戏模式 / 空间音频 / Hi-Res 请求帧 |
| `OppoReport.kt` | 解码结果类型 |
| `OppoReportParser.kt` | 回包 → 共享状态模型（`NoiseControlMode` 等） |

**移植时修掉的真 bug**：OPOv1 在长度字段和命令字之间有 **2 个保留字节**
（`AA <len> <control> <reserved> <cmd> <seq> <payloadLen> <payload>`）。最初的移植漏了它们，
导致所有字段偏移 2、固件静默丢帧。`OppoProtocolTest` 用抓包字节锁住了布局。

### 4.3 厂商分流

- 新增 `device/PodVendor.kt`：`MOONDROP` / `OPPO`
- `DeviceProfile.vendor` 默认 `MOONDROP`；`DeviceProfileSpec` 支持覆盖
- `DeviceRegistry.profileFor()` / `isSupported()` 认识 OPPO 名称
- `DeviceSession.vendor` 在 `connectPod()` 时按档案设定，**不做字节嗅探**，读取循环据此分派

### 4.4 EDGE 2 档案修正（重要）

`DeviceModels.kt` 的 `edge2` 条目已按真机数据重写并升为 `verified = true`：

```kotlin
inferred(
    "edge2", "MOONDROP EDGE 2", listOf("edge2", "edgeii", "羽翼edge2"), "moondrop_edge_2",
    pairs = edge2Pairs,          // ANC_V2 identity：0/1/2/3/4
    path = AncPathKind.ANC_V2,
    promptTone = true,
    dualConnection = true,
    batteryForm = BatteryForm.SINGLE_DEVICE,
    verified = true,
)
```

依据：Edge2Pods 真机实测（fw 1.2.5），详见 `docs/FUSION_MOONDROP_OPPO.md` §3。

### 4.5 EDGE 2 参数均衡（PEQ）

新增 `device/protocol/BluetrumPeqCodec.kt`，实现 `bluetrum` 布局的 5 段 PEQ 编解码：

```
[start:u8][end:u8][preGain:s16 BE][band record x N]        N = end - start + 1
band record (7B): freq:u16  q*4096:u16  filter:u8  gain*60:s16
```

GAIA feature `0x05`（music processing），GET `0x0A05` / SET `0x0A06`。

链路：`DeviceModels`（`peq = true`）→ `CapabilityProfile.peqSupported` →
`ControlProfile.generic(peqSupported)` → `GenericGaiaCommandTable.queryPeq/setPeq` →
`DeviceSession.queryPeq/writePeq` → 广播 `ACTION_PODS_PEQ_CHANGED`。

**两个设计要点，改代码前必读**：

1. **`PeqBand` 以原始定点数为真相**（`qRaw` / `gainRaw`），`q` / `gainDb` 是派生视图。
   原因：设备存的是 5324/4096 ≈ 1.2998，报告里写"1.3"是显示值；拿 1.3 反算会漂 1 LSB，
   导致"原样写回"字节不一致。构造请优先用 `qRaw` / `gainRaw`。
2. **`filter` 默认 0 而非 13**。写入时 13（PARAMETRIC）被接受，但设备读回归一到 0，
   用 13 做默认会让未改动的写入改变字节。

**固件行为**：SET `0x0A06` **不回任何响应**（不是失败）；写后约 600 ms 内固件忙，
回读太早会拿到旧值；判生效只能靠回读。

---

## 5. 验证状态（哪些能信）

### 能信

```bash
gradle testDebugUnitTest    # 单元测试全过
gradle assembleDebug        # 构建通过，产出 app-debug.apk
```

已覆盖：
- `DeviceCapabilitiesTest` —— 45 款档案、verified 数量（17）、EDGE 2 的 ANC_V2 映射与能力
- `OppoProtocolTest` —— 帧布局逐字节、分片、重同步、电量/ANC/产品 ID 解析、畸形包
- `OppoModelsTest` —— OPPO 产品线识别，且不误吞 `Sony XM5` / `Unknown TWS` 之类
- `BluetrumPeqCodecTest` —— 用真实抓包帧验证 PEQ 解码、预增益符号、写回字节一致、命令字
- `Edge2PeqWiringTest` —— 档案 → 命令表 → 帧的端到端字节比对，以及"无 PEQ 的机型拒绝发命令"

### 不能信（没验证）

| 项 | 状态 |
|---|---|
| GATT 传输 | **零真机验证**，代码路径从未执行过 |
| OPPO 真机 | **零真机验证**，只在 JVM 上测过编解码 |
| EDGE 2 增益 / LHDC | 未确认，能力保持关闭 |
| EDGE 2 PEQ | **已实测**（见 §4.5），读写均验证 |
| PEQ 与 ANC 并存 | 探测包只测了 EQ，未验证同时下发 ANC 与 PEQ 是否互相干扰 |
| OPPO 机型差异 | 141 款机型表未接入，全部走同一套保守能力 |

---

## 6. 已知问题（接手必读）

### 6.1 【高】OPPO 侧大部分控件仍走 GAIA 路径

`DeviceSession` 里只有 7 处 `vendor == PodVendor.OPPO` 分支：

```
1059  connectPod             → OPPO 走固定查询序列，跳过 GAIA 握手
1221  startPacketReader      → OPPO 用 OppoPacketFramer
1795  setDualConnection      → OPPO 用 OppoCommandTable.setDualConnection
1890  setANCMode             → OPPO 用 OppoCommandTable
1933  queryBatterySequence   → OPPO 用 queryBattery
1971  sendStatusQueryPackets → OPPO 用固定查询集
（另有一处 vendor 字段声明/注释）
```

以下方法**仍是 GAIA-only**，在 OPPO 设备上会走到 `commandTable()`（GAIA 表）：

```
setGainLevel, setLedEnabled, setPromptTone, setPromptVolume,
setLhdc, setLc3, setLdac,
setSpatialAudioMode, setHeadTracking, setTransparencyVocalEnhancement,
cycleAnc
```

**为什么目前走不到**：OPPO 的 `conservativeCaps` 把这些能力全关了（`gainSupported=false`、
`ledSupported=false`、`spatialAudioSupported=false`、`promptToneSupported=false` …），
UI 不渲染这些控件，所以点不到。

**已修掉的那个可触发 bug**：`setDualConnection` 原本是唯一暴露的例子 ——
`conservativeCaps` 里 `dualConnectionSupported = true`，开关会显示，点下去却往 OPPO
socket 上写 GAIA 帧。现已加 OPPO 分支走 `OppoCommandTable.setDualConnection`，
单测与构建均通过。

**风险提醒**：如果以后给 OPPO 档案打开上述任何一个能力位（§6.3 的能力观察机制会这么做），
对应的 setter 必须先补 OPPO 分支，否则就是同一个 bug 的复现。

### 6.2 【高】`OppoCommandTable` 里有一半函数没人调用

已写好但未接入 `DeviceSession`：

```
setGameMode, setSpatialAudio, setTransparencyVocal, setHiRes
```

（`setDualConnection` 已接入，见 §6.1。）

它们不需要重写，只需要在 `DeviceSession` 对应方法里加 `if (vendor == PodVendor.OPPO)` 分支。
注意 `setGameMode` / `setHiRes` 在 MOONDROP 侧没有对应方法 —— 需要先在 `DeviceSession`
里加公开方法，再挂到 UI。

### 6.3 【中】OPPO 能力不随设备回报开放

`DeviceRegistry.detectDeviceCapabilities()` 的观察/门控逻辑是 GAIA feature 语义
（`CapabilityProfile.F_*` 常量）。OPPO 侧没有 invoke 这条路径 —— `OppoReport` 里的
`Feature` 事件只发广播，不写 `DeviceRegistry`。

结果：OPPO 耳机永远停在 `conservativeCaps`，即使它实际支持 ANC 强度分级。
要支持需要给 OPPO 设计一套"回包→能力"的观察机制（类似 `recordObservedFeatures`）。

### 6.4 【中】OPPO 机型表未接入

OppoPods 的 `app/src/main/assets/device_models.json` 有 141 条机型（产品 ID → 功能路由），
其中 `noiseReductionMode` 数组带 `protocolIndex`，可用于确定每款的 ANC 档位。

当前 `OppoModels.genericProfile()` 对所有 OPPO 耳机返回同一个 `oppo_generic` 档案。
产品 ID 已经能读出来（`OppoReport.ProductId`），但只写日志，没有反查机型。

### 6.5 【低】`GattTransportLink` 的 MTU 时序

`requestMtu()` 在 `connect()` 返回后才调用，而 `write()` 可能在此之前发生。
若首帧大于 20 字节且 MTU 尚未协商完成，会被分片成多个 20 字节包 —— 对 GAIA 无害
（framer 会重组），但对端可能不接受。没有真机验证，暂不修。

### 6.6 文档里的历史错误已修

原 `docs/HEADSET_CONNECTION_REFERENCE.md` 和 `docs/CONTROL_PROTOCOL_BY_MODEL.md` 曾声称
EDGE / EDGE 2 走 BLE GATT。已加更正注记并修正表格。**如果看到别处还有"EDGE 走 BLE"
的表述，那是没改干净的残留。**

---

## 7. 关键设计约束（改代码前必读）

1. **协议选择靠 `vendor`，不做字节嗅探。** GAIA 帧和 OPOv1 帧都可能以看似合法的头开始，
   嗅探会误判。`vendor` 在 `connectPod()` 一次性设定。

2. **`DeviceProfile.commandTable` 对 OPPO 是无意义的。** OPPO 档案填的是
   `ControlProfile.PROBE_FALLBACK`，只为满足接口非空。任何新代码若在 OPPO 路径上调用
   `commandTable()`，都是 bug。

3. **一次连接只持有一个 `PodTransportLink`。** 断开即废弃，重连新建。不要在 link 上缓存状态。

4. **`close()` 必须能打断阻塞的 `read()`。** RFCOMM 靠关 socket，GATT 靠往队列塞 EOF。

5. **EDGE 2 的固件对任意 0–5 都回读成功。** "能读回" ≠ "该模式存在"。只暴露实测的 4 档。

6. **EDGE 2 蓝牙不上报充电状态。** 不要给它渲染充电标志（官方 App 也不显示）。

---

## 8. 下一步建议（按优先级）

| 优先级 | 任务 | 预估 |
|---|---|---|
| ~~P0~~ | ~~修 §6.1 的双连开关 bug~~ —— **已完成** | — |
| P0 | 用真机验证 OPPO 耳机：连上、切 ANC、看电量、抓 `RfcommLog` | 需要硬件 |
| P1 | 验证 PEQ 与 ANC 能否在同一次连接里交替下发（探测包只测了 EQ） | 需要硬件 |
| P1 | 把 `OppoCommandTable` 里 4 个未接入的命令接进 `DeviceSession` | 半天 |
| P1 | PEQ 的 UI：目前只有会话层的读写与广播，还没有编辑器界面 | 1 天 |
| P1 | 接入 OPPO 141 款机型表，用产品 ID 反查能力 | 1–2 天 |
| P2 | 给 OPPO 设计能力观察机制（对标 GAIA 的 `recordObservedFeatures`） | 2–3 天 |
| P2 | GATT 真机验证（需要 dual-mode 水月雨机型，如 GA2 / EDGE 1） | 需要硬件 |
| P3 | 考虑改真 fork，或向上游提 PR | 视需求 |

---

## 9. 环境与构建

```bash
# SDK 路径（local.properties 已被 gitignore，需自行创建，填本机 Android SDK 路径）
# local.properties:
#   sdk.dir=<your Android SDK path>

# 构建与测试都用项目自带的 wrapper（或本机缓存的同版本 Gradle）
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

- AGP 9.1.0 / Kotlin 2.4.21 / compileSdk 37 / minSdk 35
- LSPosed API 101.0.1
- 构建需要联网（插件仓库），`--offline` 会失败

---

## 10. 相关文件索引

| 想看什么 | 去哪 |
|---|---|
| 双协议架构与决策理由 | `docs/FUSION_MOONDROP_OPPO.md` |
| EDGE 2 真机协议细节 | `docs/FUSION_MOONDROP_OPPO.md` §3、`docs/CONTROL_PROTOCOL_BY_MODEL.md` |
| 水月雨 GAIA 适配 | `PUDDING_ADAPTATION.md`、`docs/` 其余文件 |
| 设备档案 | `app/src/main/java/cythen/hyperdrop/device/DeviceModels.kt` |
| OPPO 名称匹配 | `app/src/main/java/cythen/hyperdrop/device/OppoModels.kt` |
| 会话主逻辑 | `app/src/main/java/cythen/hyperdrop/pods/DeviceSession.kt`（约 2000 行） |
| OPPO 协议 | `app/src/main/java/cythen/hyperdrop/pods/oppo/` |
| 传输层 | `app/src/main/java/cythen/hyperdrop/pods/transport/` |
| EDGE 2 PEQ 编解码 | `app/src/main/java/cythen/hyperdrop/device/protocol/BluetrumPeqCodec.kt` |
| PEQ 真机抓包与证据 | 探测包 `EDGE-PROBE-RESULTS.md`（外部交付，未入库） |

---

## 11. 快速自检

接手后先跑这两条，任一条失败说明环境没配好，别急着改代码：

```bash
cd HyperDrop
./gradlew testDebugUnitTest     # 全绿，BUILD SUCCESSFUL
./gradlew assembleDebug         # 应产出 app/build/outputs/apk/debug/app-debug.apk
```

然后确认这三件事与文档一致：

```bash
grep -c "PodVendor.OPPO" app/src/main/java/cythen/hyperdrop/pods/DeviceSession.kt  # 应为 7
grep -A8 '"edge2"' app/src/main/java/cythen/hyperdrop/device/DeviceModels.kt        # 应见 peq = true
grep -A6 '"edge2"' app/src/main/java/cythen/hyperdrop/device/DeviceModels.kt       # 应见 ANC_V2 + verified = true
gh api repos/Nanawwa/HyperDrop --jq '.fork'                                       # 应为 false（不是 fork）
```
