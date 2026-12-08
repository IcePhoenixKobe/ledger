# Ledger 專案進度報告 (PROGRESS)

盤點日期：`2026-12-08`  
規格依據：[規格計畫書.md](file:///d:/Programing/ledger/docs/規格計畫書.md)（v0.4）  
追蹤文件：[REQUIREMENTS.md](file:///d:/Programing/ledger/docs/REQUIREMENTS.md) ｜ [TASKS.md](file:///d:/Programing/ledger/docs/TASKS.md) ｜ [TEST_REPORT.md](file:///d:/Programing/ledger/docs/TEST_REPORT.md)

---

## 1. 總覽統計

| 指標 | 數量 | 佔總需求比例 |
| --- | ---: | ---: |
| **總需求數量** | **35** | 100.0% |
| 已驗證（Verified） | 15 | 42.9% |
| 已實作但未驗證（Implemented） | 13 | 37.1% |
| 開發中（In Progress） | 0 | 0.0% |
| 測試中（Testing） | 0 | 0.0% |
| 尚未開始（Not Started） | 7 | 20.0% |
| 受阻（Blocked） | 0 | 0.0% |

- **整體完成率（嚴格以 Verified 計算）**：`15 / 35 = 42.9%`
- **整體程式實作覆蓋率（Verified + Implemented）**：`28 / 35 = 80.0%`

---

## 2. 各模組完成率

| 模組 | 總需求數 | Verified | Implemented | In Progress | Not Started | Blocked | 嚴格完成率 (Verified) | 程式實作率 (Verified+Impl) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `CORE`（共用規則與基準） | 4 | 4 | 0 | 0 | 0 | 0 | 100.0% | 100.0% |
| `SERVER`（FastAPI + SQLite + Sync） | 9 | 9 | 0 | 0 | 0 | 0 | 100.0% | 100.0% |
| `WEB`（電腦端靜態網頁） | 7 | 0 | 0 | 0 | 7 | 0 | 0.0% | 0.0% |
| `ANDROID`（Offline-First App） | 15 | 2 | 13 | 0 | 0 | 0 | 13.3% | 100.0% |

---

## 3. 尚未實作的功能（Not Started）

依 [規格計畫書.md](file:///d:/Programing/ledger/docs/規格計畫書.md) 第 8 節，`server/static/` 下的電腦端 Web 靜態網頁前端尚未建立：

1. **Web 靜態網頁 (`REQ-WEB-01` ~ `REQ-WEB-07`)**：
   - 月份清單／建立、日常支出、收入、固定支出、月結／該月設定、範本與預設比例、Excel 匯入預覽確認、系統配對資訊頁。

---

## 4. 已實作但不符合規格的功能（Spec Discrepancies）

經逐行比對現行程式碼與 [規格計畫書.md](file:///d:/Programing/ledger/docs/規格計畫書.md) v0.4，**目前未發現核心計算邏輯或資料模型違反規格的實作**；僅記錄以下細節與介面觀察：

1. **Android 端尚無「刪除整個月份」UI**（非規格違反，屬邊界說明）：`REQ-SRV-02`（§7.1）定義了 `DELETE /api/months/{id}`，而 §9.1 Android 規格僅要求切換／建立月份與刪除明細／固定支出，因此 Android 目前未提供整月刪除操作。
2. **Android 實機視覺細節觀察**（先前於 Pixel 8a 截圖觀察）：
   - 頂部系統狀態列在淺色背景下的對比度偏低。
   - 「設定」分頁中「搜尋區網 Server」按鈕文字因寬度限制折成兩行。
   （以上為 UI 呈現微調項，不影響功能正確性。）

---

## 5. 缺少測試的功能

1. **Android 端缺乏自動化測試覆蓋的項目（12 項 `Implemented`）**：
   - `REQ-AND-01` / `03`：Room Schema、DAO 查詢、離線建月複製上月固定支出／範本帶入、`LedgerRepository` 增刪改與跨月/同名驗證（目前僅測試核心純函式與 `TimeUtils`，尚未撰寫 Room / Repository 測試）。
   - `REQ-AND-04` ~ `13`：Compose UI 互動測試（月份切換與建月、連記清空聚焦、日期選擇器跨月限制、固定支出排序與刪除確認、明細修改/刪除、月結夢想基金/六罐比例編輯對話框、NSD 探索、JSON 備份輸出格式）。
2. **待進行之實機端對端整合測試（1 項 `Implemented`）**：
   - Android ↔ Server 區網雙向同步整合測試（`REQ-AND-15`）：Server `pytest` 端點已驗證完成，待以 Pixel 8a 進行區網聯測。

---

## 6. 目前最重要的待處理事項（Prioritized Next Actions）

1. **【P0】進行 Android ↔ Server 區網雙向同步實機聯測（`TASK-AND-15`）**：
   - 啟動 `server/run.py`，讓 Pixel 8a 透過 mDNS 探索或手動輸入區網位址與 6 位數配對碼進行首次同步驗證。
2. **【P1】建置 Web 靜態網頁與 Excel 匯入預覽確認介面（`TASK-WEB-01~07`）**：
   - 完成電腦端操作與舊 `YYYYMM.xlsx` 匯入流程。
3. **【P1】補齊 Android `LedgerRepository` 與 Room DAO 自動化測試（`TASK-AND-01`, `TASK-AND-03`）**：
   - 驗證離線建月複製規則、軟刪除 Tombstone 與異常輸入攔截。
