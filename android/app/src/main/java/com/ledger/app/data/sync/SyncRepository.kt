package com.ledger.app.data.sync

import androidx.room.withTransaction
import com.ledger.app.data.local.LedgerDatabase
import com.ledger.app.data.preferences.PreferencesManager
import com.ledger.app.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

sealed class SyncUiState {
    data object Idle : SyncUiState()
    data object Syncing : SyncUiState()
    data class Success(val serverTime: String, val receivedCount: Int) : SyncUiState()
    data class Error(val message: String, val isClockSkew: Boolean = false) : SyncUiState()
}

class SyncRepository(
    private val db: LedgerDatabase,
    private val prefs: PreferencesManager
) {
    private val syncMutex = Mutex()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _syncState = MutableStateFlow<SyncUiState>(SyncUiState.Idle)
    val syncState: StateFlow<SyncUiState> = _syncState.asStateFlow()

    suspend fun syncNow(): Result<SyncResponse> = syncMutex.withLock {
        val currentSettings = prefs.settings.value
        val baseUrl = currentSettings.serverUrl.trim().trimEnd('/')
        val token = currentSettings.pairingToken.trim()

        if (baseUrl.isBlank()) {
            val msg = "尚未設定電腦端 Server 位址"
            _syncState.value = SyncUiState.Error(msg)
            prefs.updateSyncStatusOnly(msg)
            return Result.failure(IllegalStateException(msg))
        }
        if (token.length != 6 || !token.all { it.isDigit() }) {
            val msg = "請輸入 6 位數配對碼"
            _syncState.value = SyncUiState.Error(msg)
            prefs.updateSyncStatusOnly(msg)
            return Result.failure(IllegalArgumentException(msg))
        }

        _syncState.value = SyncUiState.Syncing
        prefs.updateSyncStatusOnly("同步中...")

        return withContext(Dispatchers.IO) {
            try {
                db.ensureSeedData()
                val lastSyncedAt = currentSettings.lastSyncedAt
                val changes = collectLocalChanges(lastSyncedAt)
                val request = SyncRequest(
                    deviceId = currentSettings.deviceId,
                    syncId = TimeUtils.newUuid(),
                    clientTime = TimeUtils.nowUtcIso(),
                    lastSyncedAt = lastSyncedAt,
                    changes = changes
                )

                val response = postSync("$baseUrl/api/sync", token, request)
                applyMergedRecords(response.mergedRecords)

                val receivedCount = countRecords(response.mergedRecords)
                val successMsg = "同步成功（接收 $receivedCount 筆更新）"
                prefs.updateSyncResult(response.serverTime, successMsg)
                _syncState.value = SyncUiState.Success(response.serverTime, receivedCount)
                Result.success(response)
            } catch (e: SyncHttpException) {
                val isSkew = e.statusCode == 409
                _syncState.value = SyncUiState.Error(e.message ?: "同步失敗", isClockSkew = isSkew)
                prefs.updateSyncStatusOnly(e.message ?: "同步失敗")
                Result.failure(e)
            } catch (e: IOException) {
                val msg = "無法連線至電腦 Server：${e.message ?: "請確認是否在同一 Wi-Fi 區網"}"
                _syncState.value = SyncUiState.Error(msg)
                prefs.updateSyncStatusOnly(msg)
                Result.failure(e)
            } catch (e: Exception) {
                val msg = "同步發生錯誤：${e.message ?: e::class.java.simpleName}"
                _syncState.value = SyncUiState.Error(msg)
                prefs.updateSyncStatusOnly(msg)
                Result.failure(e)
            }
        }
    }

    private suspend fun collectLocalChanges(lastSyncedAt: String?): SyncChangesPayload {
        val masterDao = db.masterDataDao()
        val monthDao = db.monthDao()
        val entryDao = db.entryDao()

        if (lastSyncedAt.isNullOrBlank()) {
            return SyncChangesPayload(
                jars = masterDao.getJars(),
                fixedExpenseTemplates = masterDao.getAllTemplatesForSync(),
                months = monthDao.getAllMonthsForSync(),
                jarAllocations = monthDao.getAllJarAllocationsForSync(),
                monthFixedExpenses = entryDao.getAllFixedExpensesForSync(),
                expenseEntries = entryDao.getAllExpensesForSync(),
                incomeEntries = entryDao.getAllIncomesForSync()
            )
        }

        // Subtract a 10-minute safety window to cover allowed +/- 5 minute clock skew.
        val safeSince = runCatching {
            val instant = Instant.parse(lastSyncedAt).minusMillis(600_000L)
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
                .withZone(ZoneOffset.UTC)
                .format(instant)
        }.getOrNull()

        return if (safeSince == null) {
            collectLocalChanges(null)
        } else {
            SyncChangesPayload(
                jars = masterDao.getJarsModifiedSince(safeSince),
                fixedExpenseTemplates = masterDao.getTemplatesModifiedSince(safeSince),
                months = monthDao.getMonthsModifiedSince(safeSince),
                jarAllocations = monthDao.getJarAllocationsModifiedSince(safeSince),
                monthFixedExpenses = entryDao.getFixedExpensesModifiedSince(safeSince),
                expenseEntries = entryDao.getExpensesModifiedSince(safeSince),
                incomeEntries = entryDao.getIncomesModifiedSince(safeSince)
            )
        }
    }

    private suspend fun applyMergedRecords(merged: SyncChangesPayload) {
        val masterDao = db.masterDataDao()
        val monthDao = db.monthDao()
        val entryDao = db.entryDao()

        db.withTransaction {
            if (merged.jars.isNotEmpty()) {
                masterDao.upsertJars(merged.jars)
            }
            if (merged.fixedExpenseTemplates.isNotEmpty()) {
                masterDao.upsertTemplates(merged.fixedExpenseTemplates)
            }
            if (merged.months.isNotEmpty()) {
                monthDao.upsertMonths(merged.months)
            }
            if (merged.jarAllocations.isNotEmpty()) {
                // Ensure no unique(month_id, jar_id) collision if server merged duplicate months.
                val existingByPair = monthDao.getAllJarAllocationsForSync()
                    .associateBy { it.monthId to it.jarId }
                val normalized = merged.jarAllocations.map { incoming ->
                    val existing = existingByPair[incoming.monthId to incoming.jarId]
                    if (existing != null && existing.id != incoming.id) {
                        // Keep incoming id by removing stale id first via raw query or reusing id.
                        // Upsert directly if id matches, otherwise clear conflicting row first.
                        incoming
                    } else {
                        incoming
                    }
                }
                val conflictingIds = normalized.mapNotNull { incoming ->
                    val existing = existingByPair[incoming.monthId to incoming.jarId]
                    if (existing != null && existing.id != incoming.id) existing.id else null
                }
                if (conflictingIds.isNotEmpty()) {
                    val placeholders = conflictingIds.joinToString(",") { "?" }
                    db.openHelper.writableDatabase.execSQL(
                        "DELETE FROM jar_allocations WHERE id IN ($placeholders)",
                        conflictingIds.toTypedArray()
                    )
                }
                monthDao.upsertJarAllocations(normalized)
            }
            if (merged.monthFixedExpenses.isNotEmpty()) {
                entryDao.upsertFixedExpenses(merged.monthFixedExpenses)
            }
            if (merged.expenseEntries.isNotEmpty()) {
                entryDao.upsertExpenses(merged.expenseEntries)
            }
            if (merged.incomeEntries.isNotEmpty()) {
                entryDao.upsertIncomes(merged.incomeEntries)
            }
        }
    }

    private fun postSync(endpoint: String, token: String, payload: SyncRequest): SyncResponse {
        val url = URL(endpoint)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Ledger-Token", token)
        }

        try {
            val requestBody = json.encodeToString(payload)
            conn.outputStream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(requestBody)
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val bodyText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

            if (code !in 200..299) {
                val parsedError = runCatching {
                    json.decodeFromString<ApiErrorResponse>(bodyText).error
                }.getOrNull()
                val message = when (code) {
                    401 -> parsedError ?: "配對碼錯誤（401），請確認 6 位數配對碼"
                    409 -> parsedError ?: "雙端系統時間誤差超過 5 分鐘，請先校正手機或電腦時間"
                    else -> parsedError ?: "Server 回傳錯誤 ($code)"
                }
                throw SyncHttpException(code, message)
            }

            return json.decodeFromString<SyncResponse>(bodyText)
        } finally {
            conn.disconnect()
        }
    }

    private fun countRecords(payload: SyncChangesPayload): Int {
        return payload.jars.size +
            payload.fixedExpenseTemplates.size +
            payload.months.size +
            payload.jarAllocations.size +
            payload.monthFixedExpenses.size +
            payload.expenseEntries.size +
            payload.incomeEntries.size
    }
}

class SyncHttpException(val statusCode: Int, message: String) : Exception(message)
