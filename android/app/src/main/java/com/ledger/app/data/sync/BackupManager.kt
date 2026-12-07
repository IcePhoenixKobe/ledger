package com.ledger.app.data.sync

import android.content.Context
import android.net.Uri
import com.ledger.app.BuildConfig
import com.ledger.app.data.local.LedgerDatabase
import com.ledger.app.util.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class BackupManager(
    private val context: Context,
    private val db: LedgerDatabase
) {
    private val json = Json {
        prettyPrint = true
        encodeDefaults = true
    }

    suspend fun exportToUri(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            db.ensureSeedData()
            val masterDao = db.masterDataDao()
            val monthDao = db.monthDao()
            val entryDao = db.entryDao()

            val payload = LedgerBackupPayload(
                exportedAt = TimeUtils.nowUtcIso(),
                appVersion = BuildConfig.VERSION_NAME,
                jars = masterDao.getJars(),
                categories = masterDao.getCategories(),
                fixedExpenseTemplates = masterDao.getAllTemplatesForSync(),
                months = monthDao.getAllMonthsForSync(),
                jarAllocations = monthDao.getAllJarAllocationsForSync(),
                monthFixedExpenses = entryDao.getAllFixedExpensesForSync(),
                expenseEntries = entryDao.getAllExpensesForSync(),
                incomeEntries = entryDao.getAllIncomesForSync()
            )

            val encoded = json.encodeToString(payload)
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                    writer.write(encoded)
                }
            } ?: error("無法寫入選擇的檔案位置")

            payload.expenseEntries.size + payload.incomeEntries.size + payload.months.size
        }
    }
}
