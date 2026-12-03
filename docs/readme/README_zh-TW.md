# HybridPods

**一個 LSPosed 模組，同時驅動水月雨（MOONDROP）與 OPPO 兩家的耳機**

[![Platform](https://img.shields.io/badge/Platform-Android-green?style=flat-square&logo=android)](https://android.com)
[![LSPosed](https://img.shields.io/badge/Framework-LSPosed-blueviolet?style=flat-square)](https://github.com/LSPosed/LSPosed)
[![HyperOS](https://img.shields.io/badge/ROM-HyperOS%203%2B-orange?style=flat-square)](https://hyperos.mi.com)
[![License](https://img.shields.io/badge/License-GPL%20v3-blue?style=flat-square)](../../LICENSE)

[English](README_en.md) | [简体中文](../README.md) | 繁體中文

---

## 這是什麼

HyperPods 系（HyperDrop / PuddingPods / OppoPods）一直分成兩條線：水月雨那條走 Qualcomm GAIA，
OPPO 那條走 OPOv1，各做一個模組，裝了兩個就會互相搶控制通道。HybridPods 把兩條線併進同一個
模組：**插入哪家的耳機，就用哪家的協定**，介面與系統整合只有一套。

兩邊的協定實作都保留了各自的原樣，沒有為了「統一」而改寫：
- 水月雨側來自 [HyperDrop](https://github.com/C1-000/HyperDrop)，GAIA 握手、能力控管、PEQ 都是原實作
- OPPO 側來自 [OppoPods](https://github.com/1812z/OppoPods)，工作階段層依它的 `RfcommController` 逐條移植

## 支援範圍

| 生態 | 協定 | 傳輸 | 機型 |
|---|---|---|---|
| MOONDROP / 水月雨 | Qualcomm GAIA v3 / v4 | RFCOMM (SPP) | 45 款設定檔，其中 17 款實機驗證 |
| OPPO / OnePlus / realme | OPOv1 | RFCOMM (SPP) + LE Audio 位址解析 | 141 款機型表；產品 ID 決定能力 |

> 未經實機驗證的機型只顯示保守能力集。協定與機型細節見 [docs/](../../docs/)。

## 功能

**降噪**
- 關閉 / 通透 / 基礎降噪，依機型能力顯示
- 水月雨：依機型檔案顯示降噪檔位（如 EDGE 2 的抗風噪、自適應）
- OPPO：官方四檔（智慧 / 輕度 / 中度 / 深度）+ 自適應獨立按鈕
- 通透模式下的人聲增強

**音質**
- 5 段參數等化（PEQ）：水月雨 EDGE 2 實測讀寫
- EQ 預設與自訂槽位（OPPO，依機型表）
- LHDC / LC3 / LDAC 編碼開關（依機型支援）
- 遊戲模式、Hi-Res 開關（OPPO）
- 空間音訊（固定 / 頭部追蹤）

**電量與狀態**
- 左 / 右 / 充電盒三路電量；頭戴式為單路
- 配戴偵測（部分機型）
- 耳機端切換降噪後自動同步，並重新整理電量
- 狀態重新整理按鈕，立即回讀裝置真實狀態

**系統整合**
- 超級島（HyperOS Focus Notification）
- 融合裝置中心耳機卡片（含遊戲模式卡片）
- 系統藍牙設定頁與進階耳機頁
- 快捷彈出視窗與獨立詳細頁
- 狀態列耳機電量圖示

**OPPO 專屬**
- LE Audio（LC3）連線與雙耳穩定性處理
- A2DP 取樣率 / 位元深度參數
- 設定頁的「高解析音訊 / LHDC」開關解鎖
- 歡律圖片匯入、線上圖片下載、3D 模型
- 驗配：貼合檢測與聽力增強

**水月雨專屬**
- 增益三檔、LED、提示音與音量、頭部追蹤
- 官方 App 執行時讓出（可與官方 App 共存）

## 架構

```
                  ┌──────────────────────────────────────────────────────────────────────────┐
                  │   HyperOS 整合                                                           │
                  └───────────────────────────┬──────────────────────────────────────────────┘
                                              │ 統一狀態模型（電量 / ANC / 編碼）
                  ┌───────────────────────────▼──────────────────────────────────────────────┐
                  │                             DeviceSession                                │
                  │  connectPod 時按 profile.vendor 分流                                     │
                  └─────────────────┬───────────────────────────────────────┬────────────────┘
                 vendor == MOONDROP │                                       │ vendor == OPPO
                  ┌─────────────────▼─────────────────┐   ┌─────────────────▼────────────────┐
                  │  GAIA 工作階段                    │   │  OppoSession                     │
                  │（原 HyperDrop）                   │   │（原 RfcommController）           │
                  └─────────────────┬─────────────────┘   └─────────────────┬────────────────┘
                  ┌─────────────────▼───────────────────────────────────────▼────────────────┐
                  │                            PodTransportLink                              │
                  │                          RFCOMM (SPP) / GATT                             │
                  └──────────────────────────────────────────────────────────────────────────┘
```

- 工作階段依裝置檔案的 `vendor` 選定編解碼器，**不做位元組嗅探**
- 兩家的 socket 順序不同：水月雨先試 insecure，OPPO 先試 secure（各自官方 App 的行為）
- 一次連線只持有一個 `PodTransportLink`，斷線即廢棄

## 安裝

**需求**
- 小米裝置，HyperOS（Android 15+；超級島相關功能需 HyperOS 3+）
- LSPosed API ≥ 102

**步驟**
1. 安裝 APK
2. 在 LSPosed 中啟用模組並勾選建議作用域
3. 重新啟動作用域或重新啟動手機
4. 連線支援的耳機 —— 裝置清單會標註該裝置使用 `MOONDROP · GAIA` 或 `OPPO · OPOv1`

## 與水月雨官方 App 共存

水月雨官方 App 與模組會爭用同一 SPP / GAIA 控制通道。若希望在官方 App 執行時由模組讓出控制：

1. 在設定中開啟 **官方 App 執行時讓出**
2. 在 LSPosed 中將 `com.moondroplab.moondrop.moondrop_app` 加入本模組作用域
3. 重新啟動手機使作用域生效

開啟後，官方 App 處理程序存活且耳機已連線時，模組會釋放 RFCOMM 通道並隱藏狀態卡片；強制停止官方 App 後約 12 秒自動恢復。

## 建置

```bash
# 需要 Android SDK；local.properties 不納入版控
echo "sdk.dir=/path/to/Android/Sdk" > local.properties

./gradlew assembleDebug          # 產出於 app/build/outputs/apk/debug/
./gradlew testDebugUnitTest      # 執行完整單元測試
./gradlew assembleDebug          # 建置可本機安裝的 Debug APK
./gradlew assembleRelease       # 建置最佳化 Release 版本
```

環境：AGP 9.5.3 · Gradle 9.6.1 · Kotlin 2.4.21 · JDK 25 · compileSdk 37 · minSdk 35 · LSPosed API 102.0.0

## 儲存庫導覽

| 文件 | 內容 |
|---|---|
| [HANDOFF.md](../../HANDOFF.md) | 專案目前狀態、已知問題、接手須知 |
| [docs/FUSION_MOONDROP_OPPO.md](../../docs/FUSION_MOONDROP_OPPO.md) | 雙協定融合的架構決策與理由 |
| [docs/CONTROL_PROTOCOL_BY_MODEL.md](../../docs/CONTROL_PROTOCOL_BY_MODEL.md) | 逐機型控制協定結論 |
| [docs/HEADSET_CONNECTION_REFERENCE.md](../../docs/HEADSET_CONNECTION_REFERENCE.md) | 連線層參考（LE 位址探索、GATT 序列化） |
| [CONTRIBUTING.md](../../CONTRIBUTING.md) | 貢獻指南：驗證標準、協定改動限制 |
| [PUDDING_ADAPTATION.md](../../PUDDING_ADAPTATION.md) | 布丁 PUDDING 的完整適配記錄 |

## 致謝

本專案由兩條開源血脈合併而成，兩邊都以 GPL-3.0 發佈：

**直接前身**
- [HyperDrop](https://github.com/C1-000/HyperDrop) — 水月雨側的基礎：45 款機型設定檔、GAIA 協定逆向、超級島與系統整合
- [OppoPods](https://github.com/1812z/OppoPods) — OPPO 側的基礎：OPOv1 協定堆疊、LE Audio、驗配、141 款機型表

**水月雨血脈**
- [PuddingPods](https://github.com/lingbai-rong/PuddingPods) — HyperDrop 的直接前身，布丁機型適配
- [HyperOriG](https://github.com/KiriChen-Wind/HyperOriG) — 多程序接入、Focus Island 與裝置卡參考
- [Edge2Pods](https://github.com/Konakonai/Edge2Pods) — EDGE 2 真機協定實測，ANC 與 PEQ 資料來源

**OPPO 血脈**
- [OppoPods](https://github.com/Leaf-lsgtky/OppoPods) — OppoPods 的上游
- [OPPOLeaConnect](https://github.com/Leaf-lsgtky/OPPOLeaConnect) — LE Audio 連線、策略修正與雙耳穩定性

**共同基礎**
- [HyperPods](https://github.com/Art-Chen/HyperPods) — 兩條血脈共同的起點
- [Miuix](https://github.com/YuKongA/miuix) — HyperOS 風格 Compose 元件

## 授權

[GPL-3.0](../../LICENSE)

本專案包含來自 HyperDrop 與 OppoPods 的程式碼，兩者同樣以 GPL-3.0 發佈。
