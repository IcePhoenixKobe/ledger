# Ledger 開發任務追蹤表 (TASKS)

最後盤點日期：`2026-12-16`  
規格依據：[SPECIFICATION.md](file:///d:/Programing/ledger/docs/SPECIFICATION.md)（v0.5）

---

## 一、 共用基準與核心 (`CORE`)

| Task ID | Req ID | 任務說明 | 對應檔案 / 位置 | 狀態 | 備註 / 缺失說明 |
| --- | --- | --- | --- | --- | --- |
| `TASK-CORE-01` | `REQ-CORE-01` | 建立與驗證 `monthly_summary_cases.json` | [monthly_summary_cases.json](file:///d:/Programing/ledger/shared/test_vectors/monthly_summary_cases.json) | **Verified** | Android JUnit 與 Server pytest 皆通過 |
| `TASK-CORE-02` | `REQ-CORE-02` | 雙端整數元與三帳目隔離規範落地 | Android：[LedgerEntities.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/data/local/entity/LedgerEntities.kt) / Server：[database.py](file:///d:/Programing/ledger/server/app/db/database.py) | **Verified** | 雙端皆已實作並通過驗證 |
| `TASK-CORE-03` | `REQ-CORE-03` | 雙端月結 12 步驟純函式對齊 | Android：[MonthlySummaryCalculator.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/domain/MonthlySummaryCalculator.kt) / Server：[summary.py](file:///d:/Programing/ledger/server/app/domain/summary.py) | **Verified** | 雙端皆通過 `monthly_summary_cases.json` |
| `TASK-CORE-04` | `REQ-CORE-04` | 雙端三餐平均 (`HALF_UP`) 對齊 | Android：[MonthlySummaryCalculator.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/domain/MonthlySummaryCalculator.kt) / Server：[summary.py](file:///d:/Programing/ledger/server/app/domain/summary.py) | **Verified** | 雙端皆通過 `HALF_UP` 測試 |

---

## 二、 Python FastAPI Server (`SRV`)

| Task ID | Req ID | 任務說明 | 對應檔案 / 位置 | 狀態 | 備註 / 缺失說明 |
| --- | --- | --- | --- | --- | --- |
| `TASK-SRV-01` | `REQ-SRV-01` | 建立 `server/` 專案、SQLite Schema 與種子資料 | [database.py](file:///d:/Programing/ledger/server/app/db/database.py), [seed.py](file:///d:/Programing/ledger/server/app/db/seed.py) | **Verified** | 含 `sync_cache`、`api_idempotency`（既有 `ledger.sqlite` 需重啟 Server 補建 `api_idempotency`） |
| `TASK-SRV-02` | `REQ-SRV-02` | 實作主資料與月份 API (`/api/categories`, `jars`, `templates`, `months`, `health`, `system-info`) | [router.py](file:///d:/Programing/ledger/server/app/api/router.py), [ledger_service.py](file:///d:/Programing/ledger/server/app/services/ledger_service.py) | **Verified** | `test_api_crud.py`、`test_sync_and_auth.py` 通過 |
| `TASK-SRV-03` | `REQ-SRV-03` | 實作日常收支 API 與跨月日期 `422` 拒絕 | [router.py](file:///d:/Programing/ledger/server/app/api/router.py), [ledger_service.py](file:///d:/Programing/ledger/server/app/services/ledger_service.py) | **Verified** | 含 `Idempotency-Key` 防連點與跨月測試 |
| `TASK-SRV-04` | `REQ-SRV-04` | 實作固定支出 CRUD 與 `sort_order` 調整 API | [router.py](file:///d:/Programing/ledger/server/app/api/router.py), [ledger_service.py](file:///d:/Programing/ledger/server/app/services/ledger_service.py) | **Verified** | `test_api_crud.py` 通過 |
| `TASK-SRV-05` | `REQ-SRV-05` | 實作 `GET /api/months/{id}/summary` | [router.py](file:///d:/Programing/ledger/server/app/api/router.py), [summary.py](file:///d:/Programing/ledger/server/app/domain/summary.py) | **Verified** | `test_api_crud.py` 驗證通過 |
| `TASK-SRV-06` | `REQ-SRV-06` | 實作 Excel 匯入預覽 (`dry_run=true`) 與寫入 (`POST /api/import/xlsx`) | [xlsx_import.py](file:///d:/Programing/ledger/server/app/services/xlsx_import.py) | **Verified** | `test_xlsx_import.py` 3/3 通過 |
| `TASK-SRV-07` | `REQ-SRV-07` | 實作 `config.json` 6 位數配對碼驗證與 mDNS 廣播 | [config_service.py](file:///d:/Programing/ledger/server/app/services/config_service.py), [mdns_service.py](file:///d:/Programing/ledger/server/app/services/mdns_service.py) | **Verified** | `test_sync_and_auth.py` 通過 |
| `TASK-SRV-08` | `REQ-SRV-08` | 實作 `POST /api/sync` 雙向合併引擎 | [sync_service.py](file:///d:/Programing/ledger/server/app/services/sync_service.py) | **Verified** | `test_sync_and_auth.py` 7/7 通過 |
| `TASK-SRV-09` | `REQ-SRV-09` | 建立 Server `pytest` 單元與整合測試 | [server/tests](file:///d:/Programing/ledger/server/tests) | **Verified** | 21/21 pytest 通過 |

---

## 三、 Web 靜態網頁前端 (`WEB`)

| Task ID | Req ID | 任務說明 | 對應檔案 / 位置 | 狀態 | 備註 / 缺失說明 |
| --- | --- | --- | --- | --- | --- |
| `TASK-WEB-01` | `REQ-WEB-01` | 月份清單與建立月份頁面 | [views-months.js](file:///d:/Programing/ledger/server/static/views-months.js) | **Implemented** | 含收入／支出／固定支出預計合計與多存，待瀏覽器實測 |
| `TASK-WEB-02` | `REQ-WEB-02` | 日常支出表格與快速新增頁面 | [views-entries.js](file:///d:/Programing/ledger/server/static/views-entries.js) | **Implemented** | 含連續記帳焦點返回、`Idempotency-Key` 與跨月日期限制，待瀏覽器實測 |
| `TASK-WEB-03` | `REQ-WEB-03` | 收入與固定支出管理頁面 | [views-entries.js](file:///d:/Programing/ledger/server/static/views-entries.js) | **Implemented** | 含排序調整（上移/下移與編輯）及結餘顯示，待瀏覽器實測 |
| `TASK-WEB-04` | `REQ-WEB-04` | 月結與該月設定頁面 | [views-summary.js](file:///d:/Programing/ledger/server/static/views-summary.js) | **Implemented** | 四區塊、千分位、九類加總、夢想基金與六罐比例，待瀏覽器實測 |
| `TASK-WEB-05` | `REQ-WEB-05` | 固定支出範本與預設比例設定頁面 | [views-settings.js](file:///d:/Programing/ledger/server/static/views-settings.js) | **Implemented** | 含同步以手機端為準之提示與啟用/停用/編輯/刪除，待瀏覽器實測 |
| `TASK-WEB-06` | `REQ-WEB-06` | Excel 匯入預覽確認頁面 | [views-settings.js](file:///d:/Programing/ledger/server/static/views-settings.js) | **Implemented** | 先 `dry_run=true` 顯示預覽與警告，再確認寫入，待瀏覽器實測 |
| `TASK-WEB-07` | `REQ-WEB-07` | 系統資訊頁面（IP、埠號、配對碼） | [views-settings.js](file:///d:/Programing/ledger/server/static/views-settings.js) | **Implemented** | 含一鍵複製 IP、網址與配對碼，待瀏覽器實測 |

---

## 四、 Android App (`AND`)

| Task ID | Req ID | 任務說明 | 對應檔案 / 位置 | 狀態 | 備註 / 缺失說明 |
| --- | --- | --- | --- | --- | --- |
| `TASK-AND-01` | `REQ-AND-01` | Room 資料表、DAO、種子資料建置 | [LedgerDatabase.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/data/local/LedgerDatabase.kt), [LedgerDaos.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/data/local/dao/LedgerDaos.kt), [SeedData.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/data/local/SeedData.kt) | **Implemented** | 缺 Room DAO/建表自動化測試 |
| `TASK-AND-02` | `REQ-AND-02` | Kotlin 月結純函式引擎實作與驗證 | [MonthlySummaryCalculator.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/domain/MonthlySummaryCalculator.kt), [MonthlySummaryCalculatorTest.kt](file:///d:/Programing/ledger/android/app/src/test/java/com/ledger/app/domain/MonthlySummaryCalculatorTest.kt) | **Verified** | JUnit 3/3 通過 |
| `TASK-AND-03` | `REQ-AND-03` | 離線建月、固定支出帶入與驗證邏輯 | [LedgerRepository.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/data/repository/LedgerRepository.kt) | **Implemented** | 缺 `LedgerRepository` 單元／整合測試 |
| `TASK-AND-04` | `REQ-AND-04` | 頂部月份切換器與建立月份對話框 | [CommonComponents.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/components/CommonComponents.kt) | **Implemented** | 實機已見頂部月份列，未做切換/建月腳本驗證 |
| `TASK-AND-05` | `REQ-AND-05` | 本月（記帳）總覽畫面 | [HomeScreen.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/screens/HomeScreen.kt) | **Implemented** | 實機已見首頁截圖渲染正確，按鈕導覽待 UI 驗證 |
| `TASK-AND-06` | `REQ-AND-06` | 記一筆支出畫面（連記、記憶類別、預設當天） | [QuickExpenseScreen.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/screens/QuickExpenseScreen.kt), [TimeUtils.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/util/TimeUtils.kt) | **Implemented** | `defaultDateForMonth` 已單元測試，缺 UI 操作驗證 |
| `TASK-AND-07` | `REQ-AND-07` | 記一筆收入畫面（預設當天） | [QuickIncomeScreen.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/screens/QuickIncomeScreen.kt) | **Implemented** | 缺 UI 自動化／實機操作驗證 |
| `TASK-AND-08` | `REQ-AND-08` | 該月固定支出管理畫面 | [FixedExpensesScreen.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/screens/FixedExpensesScreen.kt) | **Implemented** | 缺新增／修改／排序／刪除確認實測 |
| `TASK-AND-09` | `REQ-AND-09` | 明細分段清單、修改與刪除確認 | [EntriesScreen.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/screens/EntriesScreen.kt) | **Implemented** | 實機已見支出列表顯示，修改／刪除流程待測 |
| `TASK-AND-10` | `REQ-AND-10` | 月結畫面與夢想基金／六罐比例編輯 | [SummaryScreen.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/screens/SummaryScreen.kt) | **Implemented** | 實機已見前段數字與實際計算相符，編輯對話框待測 |
| `TASK-AND-11` | `REQ-AND-11` | 區網連線設定、NSD 探索與前景自動同步 | [SettingsScreen.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/screens/SettingsScreen.kt), [NsdDiscoveryHelper.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/data/sync/NsdDiscoveryHelper.kt), [MainActivity.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/MainActivity.kt) | **Implemented** | 待實機與電腦 Server 連線實測 |
| `TASK-AND-12` | `REQ-AND-12` | 主資料管理（預設比例與固定支出範本） | [SettingsScreen.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/ui/screens/SettingsScreen.kt) | **Implemented** | 缺對話框操作實測 |
| `TASK-AND-13` | `REQ-AND-13` | 本地 JSON 帳本備份匯出 (SAF) | [BackupManager.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/data/sync/BackupManager.kt) | **Implemented** | 缺匯出檔案內容驗證 |
| `TASK-AND-14` | `REQ-AND-14` | Android 非功能規範與日期工具測試 | [AndroidManifest.xml](file:///d:/Programing/ledger/android/app/src/main/AndroidManifest.xml), [build.gradle.kts](file:///d:/Programing/ledger/android/app/build.gradle.kts), [TimeUtilsTest.kt](file:///d:/Programing/ledger/android/app/src/test/java/com/ledger/app/util/TimeUtilsTest.kt) | **Verified** | `TimeUtilsTest` 3/3 通過 + 實機 `dumpsys` 驗證 `minSdk=29` |
| `TASK-AND-15` | `REQ-AND-15` | 雙端區網 `POST /api/sync` 整合與衝突實測 | [SyncRepository.kt](file:///d:/Programing/ledger/android/app/src/main/java/com/ledger/app/data/sync/SyncRepository.kt), [sync_service.py](file:///d:/Programing/ledger/server/app/services/sync_service.py) | **In Progress** | Server 端同步測試已通過；待 Pixel 8a ↔ 電腦區網端對端實測 |
