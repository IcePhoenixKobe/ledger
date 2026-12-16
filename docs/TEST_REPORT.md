# Ledger 測試與驗證報告 (TEST_REPORT)

報告日期：`2026-12-16`  
測試範圍：專案現有自動化測試（Android JUnit + Server pytest）與可追溯驗證證據

---

## 1. 自動化測試執行結果

### 1.1 Server `pytest` 測試套件

- **執行指令**：
  ```powershell
  Set-Location "d:\Programing\ledger\server"
  .\.venv\Scripts\python.exe -m pytest -v
  ```
- **執行結果**：**21 passed, 1 warning in 1.18s**（`0` skipped、`0` failed）

| 測試檔案 | 測試數 | 結果 | 涵蓋需求 |
| --- | ---: | --- | --- |
| `tests/test_api_crud.py` | 4 | **PASS** | `REQ-SRV-01` ~ `REQ-SRV-05` |
| `tests/test_monthly_summary.py` | 7 | **PASS** | `REQ-CORE-01` ~ `REQ-CORE-04`, `REQ-SRV-09` |
| `tests/test_sync_and_auth.py` | 7 | **PASS** | `REQ-SRV-07`, `REQ-SRV-08`, `REQ-SRV-09` |
| `tests/test_xlsx_import.py` | 3 | **PASS** | `REQ-SRV-06`, `REQ-SRV-09` |

### 1.2 Android JVM 單元測試

- **執行指令**：
  ```powershell
  Set-Location "d:\Programing\ledger\android"
  .\gradlew.bat testDebugUnitTest assembleDebug --no-daemon --console=plain
  ```
- **執行結果**：**BUILD SUCCESSFUL in 46s**（`6` tests、`0` skipped、`0` failures、`0` errors）
- **測試報告檔**：
  - `android/app/build/test-results/testDebugUnitTest/TEST-com.ledger.app.domain.MonthlySummaryCalculatorTest.xml`
  - `android/app/build/test-results/testDebugUnitTest/TEST-com.ledger.app.util.TimeUtilsTest.xml`

| 測試類別 | 測試案例 | 結果 | 耗時 | 對應需求 |
| --- | --- | --- | ---: | --- |
| `MonthlySummaryCalculatorTest` | `matchesAllSharedTestVectors` | **PASS** | 0.081s | `REQ-CORE-01`, `REQ-CORE-03`, `REQ-CORE-04`, `REQ-AND-02` |
| `MonthlySummaryCalculatorTest` | `rejectsNegativeDreamActual` | **PASS** | 0.003s | `REQ-AND-02` |
| `MonthlySummaryCalculatorTest` | `rejectsJarRatioSumNot10000` | **PASS** | 0.005s | `REQ-AND-02` |
| `TimeUtilsTest` | `dateBelongsToYearMonth` | **PASS** | 0.003s | `REQ-AND-14` |
| `TimeUtilsTest` | `defaultDateForMonthUsesTodayWhenInSameMonth` | **PASS** | 0.000s | `REQ-AND-06`（日期工具）, `REQ-AND-14` |
| `TimeUtilsTest` | `previousCalendarMonthWrapsYear` | **PASS** | 0.000s | `REQ-AND-14` |

---

## 2. 其他可追溯驗證證據

| 驗證項目 | 驗證方式與證據 | 對應需求 | 結論 |
| --- | --- | --- | --- |
| Android Debug APK 建置與目標 SDK | `gradlew assembleDebug` 成功產生 [app-debug.apk](file:///d:/Programing/ledger/android/app/build/outputs/apk/debug/app-debug.apk)；實機 `adb shell dumpsys package com.ledger.app` 輸出 `versionCode=1 minSdk=29 targetSdk=35 versionName=0.4.0`。 | `REQ-AND-14` | **Verified** |
| Android Manifest 權限檢查 | 檢查 [AndroidManifest.xml](file:///d:/Programing/ledger/android/app/src/main/AndroidManifest.xml)：僅宣告 `INTERNET` 與 `ACCESS_NETWORK_STATE`，且 `MainActivity` 設定 `android:screenOrientation="portrait"`。 | `REQ-AND-14` | **Verified** |
| Pixel 8a 實機畫面與計算顯示檢查（2026-12-03） | 連線 Pixel 8a（`43051JEKB12192`）啟動 App 並擷取 4 張截圖，確認實機月結計算數值與 §4.4–4.5 公式吻合。 | `REQ-AND-02`（輔證）；`REQ-AND-05/09/10` 維持 `Implemented` | **部分佐證** |

---

## 3. 尚未測試的功能清單

1. **Android Room DAO 與 `LedgerRepository` 整合測試**：建月複製上月固定支出／範本、跨月修改日期拒絕、固定支出同名拒絕、軟刪除 Tombstone 行為、JSON 備份檔案輸出完整性。
2. **Android UI 互動測試**：月份切換與建月對話框、記支出連記清空聚焦、記收入、固定支出排序調整與刪除確認、明細編輯與刪除確認、月結夢想基金與六罐比例修改對話框、NSD 探索流程。
3. **Android ↔ Server 實機區網雙向同步端對端測試**（`REQ-AND-15`）：Server 端測試已通過，實機與電腦連線整合測試待執行。
4. **Web 靜態網頁前端**（`REQ-WEB-01` ~ `REQ-WEB-07`）：尚未實作。
