# HyperDrop

**為 Xiaomi HyperOS 提供系統級耳機控制：MOONDROP（水月雨）與 OPPO 雙生態**

一個 LSPosed 模組同時驅動兩家耳機。協定層完全隔離，UI 與系統整合共用同一份狀態模型。

[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS%203%2B-orange?style=flat-square)](https://hyperos.mi.com)
[![License](https://img.shields.io/badge/License-GPL%20v3-blue?style=flat-square)](../../LICENSE)

[简体中文](../../README.md) | [English](README_en.md) | 繁體中文

---

## 支援範圍

| 生態 | 協定 | 傳輸 | 機型 |
|---|---|---|---|
| MOONDROP / 水月雨 | Qualcomm GAIA v3 / v4 | RFCOMM (SPP)；BLE GATT 已實作但未經實機驗證 | 45 款檔案，其中 17 款實機驗證 |
| OPPO / OnePlus / realme | OPOv1 | RFCOMM (SPP) | 依產品線識別，統一使用保守能力檔案 |

> 未經實機驗證的機型只顯示保守能力集。各機型協定細節見 [docs/](../../docs/)。

## 功能

**降噪與音質**
- 降噪模式：關閉 / 通透 / 基礎降噪 / 自適應降噪 / 抗風噪，依機型能力顯示
- 5 段參數等化（PEQ）：協定層已打通並在 EDGE 2 實測，介面入口尚未提供
- LHDC / LC3 / LDAC 編碼開關（依機型支援）
- 增益三檔、提示音開關與音量（MOONDROP）

**電量與狀態**
- 左耳 / 右耳 / 充電盒三路電量；頭戴式機型為單路
- 耳機端切換降噪後自動同步，並一併刷新電量
- 狀態刷新按鈕，立即回讀裝置真實狀態

**系統整合**
- 超級島（HyperOS Focus Notification）
- 融合裝置中心耳機卡片
- 系統藍牙設定頁與進階耳機頁
- 快捷彈窗與獨立詳情頁

**OPPO 專屬**
- 降噪、電量、雙裝置連線已透過 OPOv1 接通
- 遊戲模式、Hi-Res、空間音訊、通透人聲增強：命令表已實作，尚未接入工作階段與介面

## 架構

```
                  ┌────────────────────────────────────┐
   HyperOS 整合    │  超級島 / 融合裝置中心 / 設定頁      │
                  └────────────────┬───────────────────┘
                                   │ 統一狀態模型（電量 / ANC / 編碼）
                  ┌────────────────▼───────────────────┐
                  │          DeviceSession             │
                  │   vendor 分流 · 重連 · 讓出控制      │
                  └───────┬────────────────┬───────────┘
          GAIA 編解碼     │                │    OPOv1 編解碼
                  ┌───────▼──────┐  ┌──────▼──────────┐
                  │ GaiaCommand  │  │ OppoPackets     │
                  │ Table        │  │ OppoPacketFramer│
                  └───────┬──────┘  └──────┬──────────┘
                  ┌───────▼────────────────▼───────────┐
                  │          PodTransportLink          │
                  │     RFCOMM (SPP)  │   GATT (LE)    │
                  └────────────────────────────────────┘
```

- 工作階段依裝置檔案的 `vendor` 選定編解碼器，**不做位元組嗅探**
- 傳輸層依檔案宣告順序嘗試，全部失敗後回落 SPP；目前所有檔案都只宣告 SPP，GATT 路徑尚未在實機執行過
- 一次連線只持有一個 `PodTransportLink`，斷線即廢棄

## 已驗證機型

**羽翼 EDGE 2（MD-HP-033）** —— 2026-12 實機實測：

| 項目 | 結論 |
|---|---|
| 形態 | 頭戴式耳機，非 TWS；單路電量，無充電盒 |
| 傳輸 | Classic RFCOMM / SPP channel 1（**無** BLE GATT 服務） |
| 晶片 | Bluetrum BT8931H，控制協定為 Qualcomm GAIA v3 |
| 降噪 | ANC_V2，模式位元組 `0` 關 / `1` 基礎 / `2` 通透 / `3` 抗風 / `4` 自適應 |
| 參數等化 | 5 段 PEQ 讀寫（feature `0x05`，GET `0x0A05` / SET `0x0A06`） |
| 提示音 / 雙連 | 支援 |
| 充電狀態 | 藍牙不回報，官方 App 亦不顯示 |
| 編碼 | LDAC 可用；LHDC 回報 0（規格書稱支援，待確認）；無 LC3 |

> EDGE 2 韌體對任意 0–5 的模式值都回讀成功，因此「能讀回」不等於「該模式存在」。模組只暴露實測存在的四檔。

其餘已驗證機型與協定細節見 [docs/CONTROL_PROTOCOL_BY_MODEL.md](../../docs/CONTROL_PROTOCOL_BY_MODEL.md)。

## 安裝

**需求**
- 小米裝置，HyperOS（Android 15+；超級島相關功能需 HyperOS 3+）
- LSPosed API ≥ 101

**步驟**
1. 安裝 APK
2. 在 LSPosed 中啟用模組並勾選建議作用域
3. 重啟作用域或裝置
4. 連線支援的耳機 —— 裝置清單會標註該裝置使用 `MOONDROP · GAIA` 或 `OPPO · OPOv1`

## 與官方 App 共存

水月雨官方 App 與 HyperDrop 會爭用同一 SPP / GAIA 控制通道。若希望在官方 App 執行時由 HyperDrop 讓出控制：

1. 在 HyperDrop 設定中開啟 **官方 App 執行時退避**
2. 在 LSPosed 中將 `com.moondroplab.moondrop.moondrop_app` 加入模組作用域
3. 重啟裝置使作用域生效

開啟後，官方 App 程序存活且耳機已連線時，HyperDrop 會釋放 RFCOMM 通道並隱藏狀態卡片；強制停止官方 App 後約 12 秒自動恢復。

## 建置

```bash
# 需要 Android SDK；local.properties 不入庫
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug          # 產出於 app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # 單元測試
```

環境：AGP 9.1.0 · Kotlin 2.4.21 · compileSdk 37 · minSdk 35 · LSPosed API 101.0.1

## 倉庫導覽

| 文件 | 內容 |
|---|---|
| [HANDOFF.md](../../HANDOFF.md) | 專案目前狀態、已知問題、接手須知 |
| [FUSION_MOONDROP_OPPO.md](../../docs/FUSION_MOONDROP_OPPO.md) | 雙協定融合的架構決策 |
| [CONTROL_PROTOCOL_BY_MODEL.md](../../docs/CONTROL_PROTOCOL_BY_MODEL.md) | 逐機型協定結論 |
| [HEADSET_CONNECTION_REFERENCE.md](../../docs/HEADSET_CONNECTION_REFERENCE.md) | 連線層參考（LE 位址探索、GATT 序列化） |

## 致謝

**上游專案**
- [HyperPods](https://github.com/Art-Chen/HyperPods)（GPL-3.0）— 最早的 HyperOS 耳機整合基礎
- [PuddingPods](https://github.com/lingbai-rong/PuddingPods) — HyperDrop 的直接前身
- [OppoPods](https://github.com/1812z/OppoPods)（GPL-3.0）— `pods/oppo/` 的 OPOv1 協定堆疊來源

**協定與適配資料**
- [Edge2Pods](https://github.com/Konakonai/Edge2Pods)（MIT）— 羽翼 EDGE 2 實機協定實測，ANC 與 PEQ 資料來源
- [MiuixMoondrop](https://github.com/huime180/MiuixMoondrop) — 多機型適配資料與能力定義
- [HyperOriG](https://github.com/KiriChen-Wind/HyperOriG) — HyperOS 多程序接入與裝置卡實作參考
- [HyperEars](https://github.com/silverpoetry/HyperEars) — Pill 系列與 Robin 的實機抓包協定

**UI 與基礎庫**
- [Miuix](https://github.com/YuKongA/miuix)（Apache-2.0）— HyperOS 風格 Compose 元件

## 貢獻者

- **[C1-000](https://github.com/C1-000)** — 專案作者。61 個提交：上游協定逆向、45 款機型檔案、模組主體。
- **[Nanawwa](https://github.com/Nanawwa)** — 雙協定重構：傳輸層抽象、OPPO OPOv1 接入、EDGE 2 適配與 PEQ 實作，6 個提交。
- **[lingbai-rong](https://github.com/lingbai-rong)** — PuddingPods 基礎，3 個提交。

歷史提交裡同一人用過多個郵件與署名，倉庫根目錄的 [.mailmap](../../.mailmap) 已將它們歸併為同一身份，`git shortlog -sne` 與 GitHub 提交列表都會按人顯示。想參與貢獻請先讀 [CONTRIBUTING.md](../../CONTRIBUTING.md)。

## 授權

[GPL-3.0](../../LICENSE)

本專案包含自 OppoPods 移植的程式碼（`pods/oppo/`），同樣以 GPL-3.0 發佈。
