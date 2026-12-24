# 月度財務分析 Dashboard 子任務與測試 Case 清單 (`DASHBOARD_TASKS`)

依據規格文件：[DASHBOARD SPECIFICATION.md](file:///d:/Programing/ledger/docs/DASHBOARD%20SPECIFICATION.md)  
建立日期：`2026-12-24`  
狀態：**後端 API（`DASH-02`、`DASH-03`）已完成並通過 `pytest`，待進入前端圖表實作（`DASH-04` ~ `DASH-08`）**

---

## 一、已確認之統計口徑決策

以下決策已於 `2026-12-24` 確認，作為後端統計引擎與前端圖表的唯一依據：

| 編號 | 決策項目 | 已確認口徑 |
| --- | --- | --- |
| `D-01` | 「投資」類別（`investment`） | **不排除**。本帳本中紀錄的是買書、工具等實質消費支出，計入 `FA-CHART-002`、`005`、`006`。 |
| `D-02` | 固定支出（`month_fixed_expenses`） | **計入總支出與儲蓄率**，採 **日常支出合計 + 固定支出實際金額合計（`fixed_actual_total`）**。 |
| `D-03` | `FA-CHART-004` 六罐分配額 | 直接採用月結純函式算出的 **`jars[].allocated`**（無獨立分配轉帳紀錄表）。 |
| `D-04` | 退款／取消／轉帳／信用卡還款／未分類 | **沿用現有資料模型，不新增欄位**。有效紀錄一律以 `deleted_at IS NULL` 過濾；金額強制正整數；類別固定九類。 |
| `D-05` | 前端圖表函式庫 | **採用本地靜態檔**（如置於 `server/static/vendor/`），維持單機離線可用、不依賴外網 CDN。 |
| `D-06` | 圖表數量修正 | 本次實作範圍為 **`FA-CHART-001` ~ `FA-CHART-006` 共 6 張圖表**。 |
| `D-07` | `FA-CHART-001` 長條數 | **3 根並列長條**：收入（綠）、支出（紅）、結餘（藍），Tooltip 顯示月份、收入、支出、結餘。 |
| `D-08` | `FA-CHART-006` 堆疊系列 | **僅堆疊 9 類日常支出**（與 `FA-CHART-002` 分類口徑一致），副標題註明「不含固定支出」。 |
| `D-09` | `FA-CHART-004` 圓環中心 | 顯示 **`sum(jars[].allocated)`**，確保圓環中心數字與各區塊加總完全相等。 |

---

## 二、規劃新增之後端 API

均掛載於 `/api`，沿用 `require_local_or_token` 驗證（本機免驗證、區網需帶 `X-Ledger-Token`），統一回傳 UTF-8 JSON，錯誤格式 `{"error": "..."}`。

### 1. `GET /api/dashboard/monthly-trends`

- **Query 參數**：
  - `start_month`（選填，`YYYY-MM`）
  - `end_month`（選填，`YYYY-MM`）
  - 省略時預設為**以 `Asia/Taipei` 今天為結束月的最近 12 個月**。
  - 格式錯誤（如 `2026-13`）或 `start_month > end_month` 回傳 `422`。
- **用途**：一次供應 `FA-CHART-001`（收支結餘比較）、`FA-CHART-005`（儲蓄率趨勢）、`FA-CHART-006`（各消費類別趨勢）。
- **回傳結構草案**：

```json
{
  "currency": "TWD",
  "start_month": "2026-01",
  "end_month": "2026-12",
  "categories": [
    { "id": "food", "name": "餐飲", "sort_order": 1 }
  ],
  "months": [
    {
      "month": "2026-12",
      "month_id": "uuid-or-null",
      "has_month": true,
      "is_partial": true,
      "income": 43700,
      "daily_expense": 27000,
      "fixed_budget": 5000,
      "fixed_actual": 5000,
      "total_expense": 32000,
      "balance": 11700,
      "savings_rate": 26.8,
      "category_totals": {
        "food": 12000,
        "shopping": 0,
        "living": 5000,
        "transport": 2000,
        "entertainment": 1000,
        "medical": 0,
        "investment": 3000,
        "learning": 2000,
        "charity": 2000
      }
    }
  ]
}
```

- **邊界規則**：
  - `has_month = false`（尚未建立該月）：金額與 `savings_rate` 為 `null`，前端保留空值不誤顯示為 `0`。
  - `has_month = true` 但無交易：金額為 `0`；`income == 0` 時 `savings_rate` 為 `null`（前端顯示 `N/A`）。
  - `savings_rate = (income - total_expense) / income * 100`，以 `Decimal` + `ROUND_HALF_UP` 取至小數第一位（`DECIMAL128` 精度 34 位）。
  - `is_partial`：若該月等於或晚於 `Asia/Taipei` 今天所屬月份則為 `true`。

### 2. `GET /api/months/{month_id}/daily-expenses`

- **用途**：供應 `FA-CHART-003`（每日支出趨勢圖）。
- **權限與錯誤**：找不到 `month_id`（或已軟刪除）回傳 `404`。
- **回傳結構草案**：

```json
{
  "currency": "TWD",
  "month_id": "uuid",
  "year": 2026,
  "month": 12,
  "is_partial": true,
  "cutoff_date": "2026-12-24",
  "daily_expense_total": 18500,
  "days": [
    { "date": "2026-12-01", "amount": 500 },
    { "date": "2026-12-02", "amount": 1200 },
    { "date": "2026-12-03", "amount": 0 }
  ]
}
```

- **邊界規則**：
  - 僅統計 `expense_entries`（`deleted_at IS NULL`），不含無日期的固定支出。
  - 歷史月份：`days` 補齊該月真實天數（28/29/30/31 天），無消費日補 `0`。
  - 當月（`Asia/Taipei`）：`cutoff_date` 為今天，**未來日期不列入**（不誤顯示為已發生的 `0`）。
  - 若查詢未來月份：`days` 為空陣列 `[]`，`daily_expense_total` 為 `0`。

### 3. 重用既有 API（不需新增）

- `FA-CHART-002`（支出分類圓環圖）：重用 `GET /api/months/{month_id}/summary`（`category_totals`、`expense_total`）。
- `FA-CHART-004`（六罐子資金分配圖）：重用 `GET /api/months/{month_id}/summary`（`jars[].ratio_bp`、`jars[].allocated`、`floor_thousand`）。

---

## 三、子任務拆解（Tasks）

| Task ID | 階段 | 任務說明 | 依賴（Blocked by） | 預期異動檔案 | 驗收重點 |
| --- | --- | --- | --- | --- | --- |
| `DASH-01` | 規格對齊（**Done**） | 定案剩餘 3 個呈現細節，並更新 `DASHBOARD SPECIFICATION.md` 同步已確認口徑。 | — | `docs/DASHBOARD SPECIFICATION.md`、`docs/DASHBOARD_TASKS.md` | 無模糊或自相矛盾條目 |
| `DASH-02` | 後端核心（**Verified**） | 新增 Dashboard 純函式統計模組（跨月區間產生、儲蓄率 `ROUND_HALF_UP`、每日支出補零與 `Asia/Taipei` 裁切）。 | `DASH-01` | [dashboard.py](file:///d:/Programing/ledger/server/app/domain/dashboard.py) | 無 DB 依賴、純函式易測試 |
| `DASH-03` | 後端 API（**Verified**） | 新增 `GET /api/dashboard/monthly-trends` 與 `GET /api/months/{id}/daily-expenses`，整合 `LedgerService` 與路由驗證。 | `DASH-02` | [ledger_service.py](file:///d:/Programing/ledger/server/app/services/ledger_service.py)、[router.py](file:///d:/Programing/ledger/server/app/api/router.py) | 參數驗證 `422`、查無月份 `404`、區網 `401`（`test_dashboard.py` 10/10 通過） |
| `DASH-04` | 前端基礎 | 放置本地化圖表函式庫（如 `chart.umd.min.js`）至 `server/static/vendor/`；新增「財務分析」導覽與 `#/dashboard` 路由；實作篩選列與空狀態／錯誤重試 UI。 | `DASH-03` | `server/static/vendor/*`、`index.html`、`styles.css`、`app.js`、`views-dashboard.js` | 完全離線可用、RWD 版面 |
| `DASH-05` | Phase 1 圖表 | 實作 `FA-CHART-001`（收支結餘比較）、`FA-CHART-002`（支出分類圓環 + 點擊分類篩選/導向明細）、`FA-CHART-003`（每日支出趨勢）。 | `DASH-04` | `server/static/views-dashboard.js`、`views-entries.js`（若需支援分類篩選參數） | 千分位、固定配色、Tooltip 正確 |
| `DASH-06` | Phase 2 圖表 | 實作 `FA-CHART-004`（六罐子資金分配圓環圖，採用 `jars[].allocated`，0 元保留標籤）。 | `DASH-04` | `server/static/views-dashboard.js` | 固定顏色、圓環中心金額正確 |
| `DASH-07` | Phase 3 & 4 圖表 | 實作 `FA-CHART-005`（每月儲蓄率折線圖、0% 參考線、負值、`N/A`、暫估標記）與 `FA-CHART-006`（每月各類別堆疊長條圖 + 圖例切換與分類篩選）。 | `DASH-04` | `server/static/views-dashboard.js` | 儲蓄率與分類總數一致性 |
| `DASH-08` | 測試與文件 | 補齊 `server/tests/test_dashboard.py`、擴充 `test_web_static.py`；進行瀏覽器端對端視覺與離線測試；更新 `REQUIREMENTS.md`、`TASKS.md`、`PROGRESS.md`。 | `DASH-05`、`DASH-06`、`DASH-07` | `server/tests/test_dashboard.py`、`server/tests/test_web_static.py`、`docs/*.md` | `pytest` 全綠、頁面無 console error |

---

## 四、測試 Case 清單

### A. 後端自動化測試（`server/tests/test_dashboard.py`）

#### 1. `GET /api/dashboard/monthly-trends`

| Case ID | 測試情境 | 預期結果 |
| --- | --- | --- |
| `TC-DASH-API-01` | 省略 `start_month` / `end_month` | 預設回傳以 `Asia/Taipei` 今天為結束月的連續 12 個月。 |
| `TC-DASH-API-02` | 指定起迄區間，混合「有交易月」「已建月無交易」「未建月」 | 有交易月回傳正確金額；已建無交易月 `has_month=true` 且金額為 `0`、`savings_rate=null`；未建月 `has_month=false` 且金額與 `savings_rate` 皆為 `null`。 |
| `TC-DASH-API-03` | `total_expense` 與 `balance` 口徑驗證 | 存在日常支出（含 `investment` 投資類別）與固定支出（預計 `5,000`、實際 `4,000`）時，`total_expense = daily_expense + fixed_actual`（採 `4,000` 非 `5,000`），`balance = income - total_expense`。 |
| `TC-DASH-API-04` | 儲蓄率計算（正常值與 `ROUND_HALF_UP`） | 收入 `43,700`、總支出 `32,000` → `savings_rate = 26.8`；驗證 `0.05` 邊界採標準半進位而非銀行家捨入。 |
| `TC-DASH-API-05` | 儲蓄率邊界（負值與零收入） | 總支出 > 收入時 `savings_rate < 0`；收入為 `0` 時 `savings_rate = null`（不可為 `0.0`）。 |
| `TC-DASH-API-06` | `is_partial` 當月標記 | 歷史月份 `is_partial=false`；當月與未來月份 `is_partial=true`。 |
| `TC-DASH-API-07` | 跨月分類一致性與軟刪除過濾 | 任一有資料月份的 9 類 `category_totals` 加總等於 `daily_expense`；已軟刪除（`deleted_at` 非空）之收入／日常支出／固定支出皆不計入。 |
| `TC-DASH-API-08` | 無效查詢參數驗證 | `start_month > end_month`、格式非 `YYYY-MM`、月份為 `00` 或 `13` 皆回傳 `422`。 |
| `TC-DASH-API-09` | 區網安全驗證 | 非 `127.0.0.1` 請求缺少或帶錯 `X-Ledger-Token` 回傳 `401`；帶正確 Token 回傳 `200`。 |

#### 2. `GET /api/months/{month_id}/daily-expenses`

| Case ID | 測試情境 | 預期結果 |
| --- | --- | --- |
| `TC-DASH-DAY-01` | 歷史月份（31 天、30 天、非閏年 2 月 28 天、閏年 2 月 29 天） | 回傳完整日曆天數，`is_partial=false`，無消費日補 `0`，同日多筆正確加總。 |
| `TC-DASH-DAY-02` | 當前月份（固定 mock `Asia/Taipei` 今天為 `2026-12-15`） | `is_partial=true`，`days` 僅回傳 `2026-12-01` ~ `2026-12-15`，未來日期不列入。 |
| `TC-DASH-DAY-03` | 固定支出與軟刪除隔離 | 固定支出不混入每日明細；軟刪除日常支出不計入。 |
| `TC-DASH-DAY-04` | 一致性檢核 | `daily_expense_total` 與 `sum(d.amount for d in days)` 及 `GET /api/months/{id}/summary` 的 `expense_total` 三者完全相等。 |
| `TC-DASH-DAY-05` | 查無月份與權限驗證 | 不存在或已軟刪除 `month_id` 回傳 `404`；非本機無 Token 回傳 `401`。 |

#### 3. 靜態資源測試（`server/tests/test_web_static.py`）

| Case ID | 測試情境 | 預期結果 |
| --- | --- | --- |
| `TC-DASH-STATIC-01` | 載入 `index.html` 與新增 JS／圖表函式庫 | `/` 回傳 `200` 且包含新增腳本；`/static/vendor/*` 與 `/static/views-dashboard.js` 皆回傳 `200` 且內容非空。 |

### B. 前端互動與視覺驗證（瀏覽器端對端）

| Case ID | 驗證項目 | 預期結果 |
| --- | --- | --- |
| `TC-DASH-UI-01` | 六張圖表渲染與類型 | `001` Grouped Bar、`002` Donut、`003` Line、`004` Donut、`005` Line、`006` Stacked Bar 均正確繪製，無 JS Console Error。 |
| `TC-DASH-UI-02` | 數字與百分比格式 | 金額統一千分位（如 `43,700`）、儲蓄率與圓環占比至少小數 1 位（如 `26.8%`）。 |
| `TC-DASH-UI-03` | 篩選聯動 | 切換指定月份會更新 `002`、`003`、`004`；切換起迄區間會更新 `001`、`005`、`006`。 |
| `TC-DASH-UI-04` | 空狀態與 `N/A` 處理 | 無資料月份顯示友善空狀態；未建月份不誤顯示為 `0`；收入為 `0` 時儲蓄率顯示 `N/A`。 |
| `TC-DASH-UI-05` | 互動功能 | `002` 點擊分類可查看該分類明細；`006` 支援圖例顯示／隱藏與分類篩選；`005` 含 0% 參考線且可顯示負值與當月暫估標示。 |
| `TC-DASH-UI-06` | 響應式與離線可用 | 寬螢幕多欄、窄視窗（`< 720px`）單欄無溢出破版；斷網狀態下所有圖表仍能完整載入。 |
