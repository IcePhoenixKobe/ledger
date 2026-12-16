# Ledger 專案進度報告 (PROGRESS)

盤點日期：`2026-12-16`  
規格依據：[SPECIFICATION.md](file:///d:/Programing/ledger/docs/SPECIFICATION.md)（v0.5）  
追蹤文件：[REQUIREMENTS.md](file:///d:/Programing/ledger/docs/REQUIREMENTS.md) ｜ [TASKS.md](file:///d:/Programing/ledger/docs/TASKS.md) ｜ [TEST_REPORT.md](file:///d:/Programing/ledger/docs/TEST_REPORT.md)

---

## 1. 總覽統計

| 指標 | 數量 | 佔總需求比例 |
| --- | ---: | ---: |
| **總需求數量** | **35** | 100.0% |
| 已驗證（Verified） | 15 | 42.9% |
| 已實作但未驗證（Implemented） | 12 | 34.3% |
| 開發中（In Progress） | 1 | 2.9% |
| 測試中（Testing） | 0 | 0.0% |
| 尚未開始（Not Started） | 7 | 20.0% |
| 受阻（Blocked） | 0 | 0.0% |

- **整體完成率（嚴格以 Verified 計算）**：`15 / 35 = 42.9%`
- **整體程式實作覆蓋率（Verified + Implemented）**：`27 / 35 = 77.1%`

---

## 2. 各模組完成率

| 模組 | 總需求數 | Verified | Implemented | In Progress | Not Started | Blocked | 嚴格完成率 (Verified) | 程式實作率 (Verified+Impl) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `CORE`（共用規則與基準） | 4 | 4 | 0 | 0 | 0 | 0 | 100.0% | 100.0% |
| `SERVER`（FastAPI + SQLite + Sync） | 9 | 9 | 0 | 0 | 0 | 0 | 100.0% | 100.0% |
| `WEB`（電腦端靜態網頁） | 7 | 0 | 0 | 0 | 7 | 0 | 0.0% | 0.0% |
| `ANDROID`（Offline-First App） | 15 | 2 | 12 | 1 | 0 | 0 | 13.3% | 93.3% |

---

## 3. 尚未實作的功能（Not Started）

- **Web 靜態網頁前端 (`REQ-WEB-01` ~ `REQ-WEB-07`)**：
  - `server/` 底下尚未建立任何 `.html` / `.js` / `.css` 前端檔案（月份、日常支出、收入、固定支出、月結與設定、範本與預設比例、Excel 匯入預覽確認、系統配對資訊頁）。

---

## 4. 規格書與實作對齊狀態

- 已於 `2026-12-16` 更新 [SPECIFICATION.md](file:///d:/Programing/ledger/docs/SPECIFICATION.md) 至 **v0.5**，使其與目前 `server/` 與 `android/` 實作完全對齊（包含 `revision`、`jar_allocations.deleted_at`、`sync_cache`、`api_idempotency`、確定性範本 UUID、應用層唯一性檢查、`/api/health`、`/api/system-info`、`DELETE /api/fixed-expense-templates/{id}` 及 Android 預設當天日期行為）。
- **現有檔案提示**：`server/data/ledger.sqlite` 目前仍缺少較晚加入的 `api_idempotency` 資料表（其餘 9 張表皆存在），下次啟動 Server（執行 `init_schema_and_seed()`）即會自動補建。
- **Android 實機視覺細節觀察**（先前於 Pixel 8a 截圖觀察）：淺色背景下狀態列圖示對比偏低、「搜尋區網 Server」按鈕文字折行（屬 UI 微調項）。

---

## 5. 缺少測試的功能

1. **Android 端缺乏自動化測試覆蓋的項目（12 項 `Implemented`）**：
   - `REQ-AND-01` / `03`：Room Schema、DAO 查詢、離線建月複製上月固定支出／範本帶入、`LedgerRepository` 增刪改與跨月/同名驗證。
   - `REQ-AND-04` ~ `13`：Compose UI 互動測試（月份切換與建月、連記清空聚焦、日期選擇器跨月限制、固定支出排序與刪除確認、明細修改/刪除、月結夢想基金/六罐比例編輯對話框、NSD 探索、JSON 備份輸出格式）。
2. **雙端實機區網端對端測試（`REQ-AND-15`）**：
   - Server 端 `test_sync_and_auth.py` 已通過，但實際 Pixel 8a ↔ 電腦 Server 區網同步流程尚未在實機上端對端驗證。

---

## 6. 目前最重要的待處理事項（Prioritized Next Actions）

1. **【P0】完成 Web 靜態網頁前端（`TASK-WEB-01~07`）**：
   - 依 [SPECIFICATION.md §8](file:///d:/Programing/ledger/docs/SPECIFICATION.md#L543-L588) 實作電腦端網頁與 Excel 匯入預覽確認介面。
2. **【P0】執行 Pixel 8a ↔ 電腦 Server 區網同步端對端實測（`TASK-AND-15`）**：
   - 更新 APK 至 Pixel 8a（含最新預設當天日期變更），啟動電腦 Server（同時補建 `api_idempotency`），完成 mDNS 探索與雙向同步驗收。
3. **【P1】補齊 Android `LedgerRepository` 與 Room DAO 自動化測試（`TASK-AND-01`, `TASK-AND-03`）**。
