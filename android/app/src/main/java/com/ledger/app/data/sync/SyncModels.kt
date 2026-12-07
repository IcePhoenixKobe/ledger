package com.ledger.app.data.sync

import com.ledger.app.data.local.entity.CategoryEntity
import com.ledger.app.data.local.entity.ExpenseEntryEntity
import com.ledger.app.data.local.entity.FixedExpenseTemplateEntity
import com.ledger.app.data.local.entity.IncomeEntryEntity
import com.ledger.app.data.local.entity.JarAllocationEntity
import com.ledger.app.data.local.entity.JarEntity
import com.ledger.app.data.local.entity.MonthEntity
import com.ledger.app.data.local.entity.MonthFixedExpenseEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SyncChangesPayload(
    val jars: List<JarEntity> = emptyList(),
    @SerialName("fixed_expense_templates")
    val fixedExpenseTemplates: List<FixedExpenseTemplateEntity> = emptyList(),
    val months: List<MonthEntity> = emptyList(),
    @SerialName("jar_allocations")
    val jarAllocations: List<JarAllocationEntity> = emptyList(),
    @SerialName("month_fixed_expenses")
    val monthFixedExpenses: List<MonthFixedExpenseEntity> = emptyList(),
    @SerialName("expense_entries")
    val expenseEntries: List<ExpenseEntryEntity> = emptyList(),
    @SerialName("income_entries")
    val incomeEntries: List<IncomeEntryEntity> = emptyList()
)

@Serializable
data class SyncRequest(
    @SerialName("device_id")
    val deviceId: String,
    @SerialName("sync_id")
    val syncId: String,
    @SerialName("client_time")
    val clientTime: String,
    @SerialName("last_synced_at")
    val lastSyncedAt: String?,
    val changes: SyncChangesPayload
)

@Serializable
data class SyncResponse(
    @SerialName("server_time")
    val serverTime: String,
    @SerialName("clock_skew_ms")
    val clockSkewMs: Long = 0,
    @SerialName("merged_records")
    val mergedRecords: SyncChangesPayload
)

@Serializable
data class ApiErrorResponse(
    val error: String
)

@Serializable
data class LedgerBackupPayload(
    @SerialName("exported_at")
    val exportedAt: String,
    @SerialName("app_version")
    val appVersion: String,
    val jars: List<JarEntity>,
    val categories: List<CategoryEntity>,
    @SerialName("fixed_expense_templates")
    val fixedExpenseTemplates: List<FixedExpenseTemplateEntity>,
    val months: List<MonthEntity>,
    @SerialName("jar_allocations")
    val jarAllocations: List<JarAllocationEntity>,
    @SerialName("month_fixed_expenses")
    val monthFixedExpenses: List<MonthFixedExpenseEntity>,
    @SerialName("expense_entries")
    val expenseEntries: List<ExpenseEntryEntity>,
    @SerialName("income_entries")
    val incomeEntries: List<IncomeEntryEntity>
)
