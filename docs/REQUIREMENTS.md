# Ledger 完整需求清單 (REQUIREMENTS)

依據規格文件：[規格計畫書.md](file:///d:/Programing/ledger/docs/規格計畫書.md)（版本 `0.4`，日期 `2026-12-02`）  
盤點日期：`2026-12-07`

---

## 狀態定義

- **Not Started**：尚未開始實作。
- **In Progress**：部分模組已實作（例如雙端需求僅完成一端），尚未完整實作。
- **Implemented**：已完成程式實作，但尚無自動化測試或端對端驗收證據。
- **Testing**：正在進行測試驗證。
- **Verified**：已具備可追溯之自動化測試或實機/整合驗收證據且符合規格。
- **Blocked**：因前置相依模組未完成而受阻，無法驗證。

---

## 一、 共用核心規則與測試基準 (`REQ-CORE`)

| ID | 需求名稱 | 規格來源 | 驗收條件 (Acceptance Criteria) | 目前狀態 |
| --- | --- | --- | --- | --- |
| `REQ-CORE-01` | 共用月結測試基準 (`monthly_summary_cases.json`) | §5 (L219–221), §12.1 (L659–670) | 1. 存在 `shared/test_vectors/monthly_summary_cases.json`。<br>2. 涵蓋基準案例、負可分配金額、非閏年 2 月、閏年 2 月、全零月份、固定支出超支與軟刪除過濾。<br>3. 數值與 §4.4–4.5 數學定義一致。 | **Verified** |
| `REQ-CORE-02` | 金額整數元與三種帳目隔離規則 | §4 (L81–143) | 1. 所有金額以整數元（`INTEGER`）儲存與計算，日常金額 `> 0`、固定支出 `>= 0`。<br>2. 收入、日常支出、固定支出三者分表不混用。<br>3. 雙端均強制檢核。 | **In Progress**（Android 已實作；Server 未開始） |
| `REQ-CORE-03` | 月結 12 步驟純函式計算規則 | §4.4 (L145–189) | 1. 依序計算收入合計、固定支出預計/實際/結餘、可分配金額、負向千元取整（`floorDiv`）、零頭、六罐分配（基點向零截斷）、實際花費、結餘、總餘與多存。<br>2. 雙端計算結果與 `monthly_summary_cases.json` 100% 一致。 | **In Progress**（Android 已 Verified；Server 未開始） |
| `REQ-CORE-04` | 三餐每日與每餐平均計算規則 | §4.5 (L190–197) | 1. 依該月真實日曆天數（含閏年 2 月 29 天）計算。<br>2. 先算未捨入每日平均再除以 3，以標準半進位（`ROUND_HALF_UP`）至小數第一位；餐飲為 0 時顯示 `0.0`。 | **In Progress**（Android 已 Verified；Server 未開始） |

---

## 二、 Python FastAPI Server (`REQ-SRV`)

| ID | 需求名稱 | 規格來源 | 驗收條件 (Acceptance Criteria) | 目前狀態 |
| --- | --- | --- | --- | --- |
| `REQ-SRV-01` | Server SQLite 資料表與種子資料 | §6.1–6.9 (L246–373), §11 | 1. 資料庫位於 `server/data/ledger.sqlite`。<br>2. 具備 `jars`、`categories`、`fixed_expense_templates`、`months`、`jar_allocations`、`month_fixed_expenses`、`expense_entries`、`income_entries`。<br>3. 可同步表採用 UUIDv4 主鍵、`updated_at`、`deleted_at`、`revision`。<br>4. 種子資料含六罐、九類與預設兩項固定支出範本。 | **Not Started** |
| `REQ-SRV-02` | 主資料與月份管理 API | §7.1 (L378–393) | 1. 實作 `/api/categories`、`GET/PUT /api/jars`、`GET/POST/PATCH /api/fixed-expense-templates`、`GET/POST/GET{id}/PATCH{id}/DELETE{id} /api/months`。<br>2. `GET /api/months` 回傳含 `extra_savings`。<br>3. 六罐總和非 10,000 回傳 `422`；重複範本名稱回傳 `409`。 | **Not Started** |
| `REQ-SRV-03` | 日常收支 API 與跨月日期規則 | §7.2 (L394–413) | 1. 實作 `/api/months/{id}/expenses`、`incomes` 之 CRUD（軟刪除）。<br>2. 新增省略日期時依規則帶入最後一筆日期或今天/1 日。<br>3. 新增或 `PATCH` 修改日期跨月時回傳 `422`。 | **Not Started** |
| `REQ-SRV-04` | 該月固定支出 API | §7.3 (L414–422) | 1. 實作 `/api/months/{id}/fixed-expenses` 及 `/api/fixed-expenses/{id}` 的 CRUD（軟刪除）。<br>2. 支援修改 `name`、`budget_amount`、`actual_amount`、`sort_order`。<br>3. 同月同名回傳 `409`。 | **Not Started** |
| `REQ-SRV-05` | 月結查詢 API | §7.4 (L423–428) | 1. `GET /api/months/{id}/summary` 回傳 §4.4–4.5 所有欄位、固定支出逐項與六罐明細。 | **Not Started** |
| `REQ-SRV-06` | Excel 匯入預覽與寫入 (`POST /api/import/xlsx`) | §7.5 (L429–460) | 1. 支援 `dry_run` 與 `replace`。<br>2. 檢查工作表「支出項目」「收入項目」與標題列，支援單表匯入。<br>3. 自動過濾空白列與小計列並記錄 `skipped_rows`。<br>4. 實作日期繼承、月份判定與異常列號 `422` 拒絕。 | **Not Started** |
| `REQ-SRV-07` | 區網配對碼安全與 mDNS 服務廣播 | §5.1, §7.6.1, §11 | 1. 初次啟動自動產生 6 位數配對碼存於 `server/data/config.json`。<br>2. `/api/sync` 及非 `127.0.0.1` 請求強制驗證 `X-Ledger-Token`，錯誤回傳 `401`。<br>3. 廣播 `_ledger._tcp.local.` mDNS 服務供手機探索。 | **Not Started** |
| `REQ-SRV-08` | 區網雙向同步引擎 (`POST /api/sync`) | §7.6.2–7.6.3 (L471–542) | 1. `sync_id` 冪等快取。<br>2. `client_time` 與 `server_time` 誤差 > 5 分鐘回傳 `409`。<br>3. `jars` 與 `fixed_expense_templates` 以手機端為準。<br>4. 明細採 `updated_at` / `revision` LWW（含軟刪除）。<br>5. 同 `(year, month)` 重複建立時去重合併且不遺失明細。 | **Not Started** |
| `REQ-SRV-09` | Server 自動化測試套件 (`pytest`) | §12.1 (L657–682) | 1. 通過 `monthly_summary_cases.json` 全部案例。<br>2. 覆蓋 §12.1 第 6–9 項（`422` 驗證、建月帶入、Excel 匯入預覽與例外、雙向同步衝突與 `401`/`409`）。 | **Not Started** |

---

## 三、 Web 靜態網頁前端 (`REQ-WEB`)

| ID | 需求名稱 | 規格來源 | 驗收條件 (Acceptance Criteria) | 目前狀態 |
| --- | --- | --- | --- | --- |
| `REQ-WEB-01` | 月份清單與建立月份頁 | §8.1 (L551) | 顯示已有月份、收入/日常支出/固定支出預計合計與多存，並可建立指定年月。 | **Not Started** |
| `REQ-WEB-02` | 日常支出頁 | §8.1 (L552), §8.3 | 表格顯示與上方快速新增，儲存後焦點回到項目或金額，類別以餐飲為首，失敗保留表單並顯示錯誤。 | **Not Started** |
| `REQ-WEB-03` | 收入與固定支出頁 | §8.1 (L553–554) | 支援收入增刪改；固定支出支援修改預計/實際/排序、新增與刪除該月項目。 | **Not Started** |
| `REQ-WEB-04` | 月結與該月設定頁 | §8.1 (L555–556), §8.2 | 呈現四區塊所有數字、千分位與負數格式；可修改夢想基金實際花費與六罐比例。 | **Not Started** |
| `REQ-WEB-05` | 固定支出範本與六罐預設比例頁 | §8.1 (L557) | 可維護固定支出範本與預設六罐比例。 | **Not Started** |
| `REQ-WEB-06` | Excel 匯入預覽與確認頁 | §8.1 (L558) | 選擇 `xlsx` 先呼叫 `dry_run=true` 顯示預覽與警告，使用者確認後才呼叫 `dry_run=false` 寫入。 | **Not Started** |
| `REQ-WEB-07` | 系統資訊頁 | §8.1 (L559) | 顯示本機區網 IP、埠號與 6 位數配對碼供手機連線設定。 | **Not Started** |

---

## 四、 Android Offline-First App (`REQ-AND`)

| ID | 需求名稱 | 規格來源 | 驗收條件 (Acceptance Criteria) | 目前狀態 |
| --- | --- | --- | --- | --- |
| `REQ-AND-01` | Room 本地資料庫 Schema 與種子資料 | §6.1–6.9, §9 | 1. Room 具備 8 張對應資料表與外鍵/索引。<br>2. 採用 UUIDv4 主鍵、`updated_at`、`deleted_at`、`revision` 與 `@Upsert`。<br>3. 首次啟動自動寫入六罐、九類與固定支出範本種子資料。 | **Implemented** |
| `REQ-AND-02` | Kotlin 純函式月結引擎 | §4.4, §4.5, §5, §12.1 | 1. 實作無 Android 框架依賴的 `MonthlySummaryCalculator`。<br>2. 通過 `shared/test_vectors/monthly_summary_cases.json` 全部案例及異常參數單元測試。 | **Verified** |
| `REQ-AND-03` | 離線建立月份與固定支出／比例帶入 | §4.3, §6.5, §9.1 | 1. 若上個日曆月存在則複製上月固定支出，否則依啟用中範本建立。<br>2. 快照當時 `jars.default_ratio_bp` 至 `jar_allocations`。<br>3. 無網路時可正常執行。 | **Implemented** |
| `REQ-AND-04` | 頂部月份切換器與建立新月份介面 | §9.1 (L595, L599) | 1. 預設進入今天所屬月份；未建立時顯示引導按鈕。<br>2. 點擊可切換至任一已存在月份或建立任意年月。 | **Implemented** |
| `REQ-AND-05` | 本月（記帳）總覽畫面 | §9.1 (L600) | 1. 顯示收入合計、日常支出合計、固定支出預計合計、多存與右上角同步狀態圖示。<br>2. 提供記一筆支出、記一筆收入、管理固定支出入口。 | **Implemented** |
| `REQ-AND-06` | 記一筆支出畫面 | §4.1, §7.2, §9.1 (L601) | 1. 日期限定於該月且預設最後一筆日期。<br>2. 類別下拉以餐飲為首並記住上次類別。<br>3. 儲存後清空項目與金額並留在此頁方便連記；失敗顯示原因。 | **Implemented** |
| `REQ-AND-07` | 記一筆收入畫面 | §4.2, §7.2, §9.1 (L602) | 1. 日期限定於該月，項目自由填寫，金額為正整數。<br>2. 儲存直接寫入 Room 並即時更新月結。 | **Implemented** |
| `REQ-AND-08` | 該月固定支出管理畫面 | §4.3, §7.3, §9.1 (L603), §9.2 | 1. 顯示預計、實際、結餘。<br>2. 支援修改金額與名稱、調整排序、新增該月項目、刪除前確認。 | **Implemented** |
| `REQ-AND-09` | 明細畫面（日常支出與收入） | §7.2, §9.1 (L604), §9.2 | 1. 分段顯示日常支出與收入，不混入固定支出。<br>2. 修改時日期限制於該月內；刪除前顯示確認對話框。 | **Implemented** |
| `REQ-AND-10` | 月結畫面與該月設定（夢想／比例） | §4.4, §4.5, §8.2, §9.1 (L605) | 1. 直向呈現完整月結數字與九大類別加總（含 0）。<br>2. 可修改該月 `dream_actual` 與六罐比例（檢查總和 10,000 基點），儲存後立即重算。 | **Implemented** |
| `REQ-AND-11` | 區網連線設定與 NSD 探索 | §5.1, §7.6.1, §9.1 (L606–609) | 1. 支援 `_ledger._tcp.` NSD 探索與手動輸入 IP/Port、6 位數配對碼。<br>2. 顯示最後同步時間與狀態，支援手動立即同步與切回前景自動同步開關。 | **Implemented** |
| `REQ-AND-12` | 主資料管理（預設六罐比例與範本） | §2.1, §9.1 (L610) | 1. 可編輯六罐預設比例（驗證總和 10,000）。<br>2. 可新增、修改、啟用/停用固定支出範本。 | **Implemented** |
| `REQ-AND-13` | 本地 JSON 帳本備份匯出 | §9.1 (L612), §11 | 1. 透過系統檔案選擇器 (SAF) 匯出包含 8 張資料表的完整 JSON 備份檔。 | **Implemented** |
| `REQ-AND-14` | Android 非功能規範 | §9.2 (L614–625) | 1. `minSdk >= 29`、直向鎖定、金額數字鍵盤。<br>2. 權限僅含 `INTERNET` 與 `ACCESS_NETWORK_STATE`。<br>3. 日期工具與跨月檢核通過單元測試。 | **Verified** |
| `REQ-AND-15` | 雙端區網同步整合與衝突解決驗證 | §7.6, §9.1, §12.1#9, §12.2 | 1. 實測手機離線增刪改後與 Server `POST /api/sync` 合併一致。<br>2. 驗證 `401` 配對失敗、`409` 時鐘誤差、主資料手機優先與雙端同時建月合併。 | **Blocked**（受阻於 `REQ-SRV-07`/`08` 尚未建立） |
