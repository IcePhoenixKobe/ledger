# Ledger 測試與驗證報告 (TEST_REPORT)

報告日期：`2026-12-08`  
測試範圍：專案現有自動化測試與可追溯驗證證據盤點

---

## 1. 自動化測試執行結果

### 1.1 Android JVM 單元測試

- **執行指令**：
  ```powershell
  Set-Location "d:\Programing\ledger\android"
  .\gradlew.bat testDebugUnitTest --rerun-tasks --no-daemon --console=plain
  ```
- **執行結果**：**BUILD SUCCESSFUL in 41s**（26 tasks executed；`5` tests、`0` skipped、`0` failures、`0` errors）
- **測試報告檔**：
  - `android/app/build/test-results/testDebugUnitTest/TEST-com.ledger.app.domain.MonthlySummaryCalculatorTest.xml`
  - `android/app/build/test-results/testDebugUnitTest/TEST-com.ledger.app.util.TimeUtilsTest.xml`

| 測試類別 | 測試案例 | 結果 | 耗時 | 對應需求 |
| --- | --- | --- | ---: | --- |
| `MonthlySummaryCalculatorTest` | `matchesAllSharedTestVectors` | **PASS** | 0.094s | `REQ-CORE-01`, `REQ-CORE-03`, `REQ-CORE-04`, `REQ-AND-02` |
| `MonthlySummaryCalculatorTest` | `rejectsNegativeDreamActual` | **PASS** | 0.002s | `REQ-AND-02` |
| `MonthlySummaryCalculatorTest` | `rejectsJarRatioSumNot10000` | **PASS** | 0.005s | `REQ-AND-02` |
| `TimeUtilsTest` | `dateBelongsToYearMonth` | **PASS** | 0.003s | `REQ-AND-14` |
| `TimeUtilsTest` | `previousCalendarMonthWrapsYear` | **PASS** | 0.000s | `REQ-AND-14` |

### 1.2 Server `pytest` 自動化測試

- **執行指令**：
  ```powershell
  Set-Location "d:\Programing\ledger"
  server\.venv\Scripts\python.exe -m pytest server\tests -v
  ```
- **執行結果**：**18 passed in 0.98s**（`18` passed、`0` failed、`0` skipped）
- **測試檔案**：
  - [test_monthly_summary.py](file:///d:/Programing/ledger/server/tests/test_monthly_summary.py)（7 tests：`monthly_summary_cases.json` 全數 5 組 + `HALF_UP` 邊界 + 非法參數驗證，對應 `REQ-CORE-01/03/04`, `REQ-SRV-09`）
  - [test_api_crud.py](file:///d:/Programing/ledger/server/tests/test_api_crud.py)（3 tests：主資料與 `422`/`409`、建月帶入與複製、日常收支預設日期與跨月 `422`、固定支出與月結查詢，對應 `REQ-CORE-02`, `REQ-SRV-01~05`）
  - [test_xlsx_import.py](file:///d:/Programing/ledger/server/tests/test_xlsx_import.py)（2 tests：`dry_run` 預覽與 `replace` 寫入、空白/小計列過濾、單表匯入與各項 `422` 例外拒絕，對應 `REQ-SRV-06`）
  - [test_sync_and_auth.py](file:///d:/Programing/ledger/server/tests/test_sync_and_auth.py)（6 tests：6 位數配對碼與 `401` 驗證、時鐘誤差 `409`、冪等快取、LWW 雙向合併含軟刪除與復活、主資料手機優先、同年月重複建月去重合併、mDNS `_ledger._tcp.local.` 廣播註冊，對應 `REQ-SRV-07/08`）

---

## 2. 其他可追溯驗證證據

| 驗證項目 | 驗證方式與證據 | 對應需求 | 結論 |
| --- | --- | --- | --- |
| Android Debug APK 建置與目標 SDK | `gradlew assembleDebug` 成功產生 [app-debug.apk](file:///d:/Programing/ledger/android/app/build/outputs/apk/debug/app-debug.apk)；實機 `adb shell dumpsys package com.ledger.app` 輸出 `versionCode=1 minSdk=29 targetSdk=35 versionName=0.4.0`。 | `REQ-AND-14` | **Verified** |
| Android Manifest 權限檢查 | 檢查 [AndroidManifest.xml](file:///d:/Programing/ledger/android/app/src/main/AndroidManifest.xml)：僅宣告 `INTERNET` 與 `ACCESS_NETWORK_STATE`，且 `MainActivity` 設定 `android:screenOrientation="portrait"`。 | `REQ-AND-14` | **Verified** |
| Pixel 8a 實機畫面與計算顯示檢查（2026-12-03） | 連線 Pixel 8a（`43051JEKB12192`）啟動 App 並擷取 4 張截圖（記帳總覽、日常支出明細、月結前段、設定頁）：實機 `2026 年 12 月` 月結顯示餐飲合計 `426`、每日平均 `13.7`、每餐平均 `4.6`、可分配 `-3,047`、千元取整 `-4,000`、千元零頭 `953`、多存 `-9,684`，與 §4.4–4.5 公式吻合。 | `REQ-AND-02`（輔證）；`REQ-AND-05/09/10` 僅限畫面渲染，尚缺操作測試故維持 `Implemented` | **部分佐證** |

---

## 3. 尚未測試的功能清單

1. **Android Room DAO 與 `LedgerRepository` 整合測試**：建月複製上月固定支出／範本、跨月修改日期拒絕、固定支出同名拒絕、軟刪除 Tombstone 行為、JSON 備份檔案輸出完整性。
2. **Android UI 互動測試**：月份切換與建月對話框、記支出連記清空聚焦、記收入、固定支出排序調整與刪除確認、明細編輯與刪除確認、月結夢想基金與六罐比例修改對話框、NSD 探索流程。
3. **Web 前端與雙端實機同步整合測試**（`REQ-WEB-01` ~ `REQ-WEB-07`、`REQ-AND-15`）：Web 前端尚未建立；Android ↔ Server 實機區網聯測待執行。
