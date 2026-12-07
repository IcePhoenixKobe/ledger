package com.ledger.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.ledger.app.data.local.entity.CategoryEntity
import com.ledger.app.data.local.entity.ExpenseEntryEntity
import com.ledger.app.data.local.entity.FixedExpenseTemplateEntity
import com.ledger.app.data.local.entity.IncomeEntryEntity
import com.ledger.app.data.local.entity.JarAllocationEntity
import com.ledger.app.data.local.entity.JarEntity
import com.ledger.app.data.local.entity.MonthEntity
import com.ledger.app.data.local.entity.MonthFixedExpenseEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MasterDataDao {
    @Query("SELECT * FROM jars ORDER BY sort_order ASC")
    fun observeJars(): Flow<List<JarEntity>>

    @Query("SELECT * FROM jars ORDER BY sort_order ASC")
    suspend fun getJars(): List<JarEntity>

    @Query("SELECT * FROM jars WHERE updated_at > :since ORDER BY sort_order ASC")
    suspend fun getJarsModifiedSince(since: String): List<JarEntity>

    @Upsert
    suspend fun upsertJars(jars: List<JarEntity>)

    @Query("SELECT * FROM categories ORDER BY sort_order ASC")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY sort_order ASC")
    suspend fun getCategories(): List<CategoryEntity>

    @Upsert
    suspend fun upsertCategories(categories: List<CategoryEntity>)

    @Query("SELECT * FROM fixed_expense_templates WHERE deleted_at IS NULL ORDER BY sort_order ASC, name ASC")
    fun observeActiveAndInactiveTemplates(): Flow<List<FixedExpenseTemplateEntity>>

    @Query("SELECT * FROM fixed_expense_templates WHERE deleted_at IS NULL AND active = 1 ORDER BY sort_order ASC, name ASC")
    suspend fun getEnabledTemplates(): List<FixedExpenseTemplateEntity>

    @Query("SELECT * FROM fixed_expense_templates ORDER BY sort_order ASC")
    suspend fun getAllTemplatesForSync(): List<FixedExpenseTemplateEntity>

    @Query("SELECT * FROM fixed_expense_templates WHERE updated_at > :since ORDER BY sort_order ASC")
    suspend fun getTemplatesModifiedSince(since: String): List<FixedExpenseTemplateEntity>

    @Query("SELECT * FROM fixed_expense_templates WHERE id = :id LIMIT 1")
    suspend fun getTemplateById(id: String): FixedExpenseTemplateEntity?

    @Query("SELECT * FROM fixed_expense_templates WHERE deleted_at IS NULL AND name = :name LIMIT 1")
    suspend fun getActiveTemplateByName(name: String): FixedExpenseTemplateEntity?

    @Upsert
    suspend fun upsertTemplates(templates: List<FixedExpenseTemplateEntity>)

    @Upsert
    suspend fun upsertTemplate(template: FixedExpenseTemplateEntity)
}

@Dao
interface MonthDao {
    @Query("SELECT * FROM months WHERE deleted_at IS NULL ORDER BY year DESC, month DESC")
    fun observeActiveMonths(): Flow<List<MonthEntity>>

    @Query("SELECT * FROM months WHERE deleted_at IS NULL ORDER BY year DESC, month DESC")
    suspend fun getActiveMonths(): List<MonthEntity>

    @Query("SELECT * FROM months WHERE deleted_at IS NULL AND year = :year AND month = :month LIMIT 1")
    suspend fun getActiveMonthByYearMonth(year: Int, month: Int): MonthEntity?

    @Query("SELECT * FROM months WHERE id = :id LIMIT 1")
    suspend fun getMonthById(id: String): MonthEntity?

    @Query("SELECT * FROM months WHERE id = :id AND deleted_at IS NULL LIMIT 1")
    fun observeMonthById(id: String): Flow<MonthEntity?>

    @Query("SELECT * FROM months")
    suspend fun getAllMonthsForSync(): List<MonthEntity>

    @Query("SELECT * FROM months WHERE updated_at > :since")
    suspend fun getMonthsModifiedSince(since: String): List<MonthEntity>

    @Upsert
    suspend fun upsertMonth(month: MonthEntity)

    @Upsert
    suspend fun upsertMonths(months: List<MonthEntity>)

    @Query("SELECT * FROM jar_allocations WHERE month_id = :monthId AND deleted_at IS NULL")
    fun observeJarAllocationsForMonth(monthId: String): Flow<List<JarAllocationEntity>>

    @Query("SELECT * FROM jar_allocations WHERE month_id = :monthId AND deleted_at IS NULL")
    suspend fun getJarAllocationsForMonth(monthId: String): List<JarAllocationEntity>

    @Query("SELECT * FROM jar_allocations")
    suspend fun getAllJarAllocationsForSync(): List<JarAllocationEntity>

    @Query("SELECT * FROM jar_allocations WHERE updated_at > :since")
    suspend fun getJarAllocationsModifiedSince(since: String): List<JarAllocationEntity>

    @Upsert
    suspend fun upsertJarAllocations(allocations: List<JarAllocationEntity>)
}

@Dao
interface EntryDao {
    @Query(
        "SELECT * FROM month_fixed_expenses " +
            "WHERE month_id = :monthId AND deleted_at IS NULL " +
            "ORDER BY sort_order ASC, name ASC"
    )
    fun observeFixedExpensesForMonth(monthId: String): Flow<List<MonthFixedExpenseEntity>>

    @Query(
        "SELECT * FROM month_fixed_expenses " +
            "WHERE month_id = :monthId AND deleted_at IS NULL " +
            "ORDER BY sort_order ASC, name ASC"
    )
    suspend fun getFixedExpensesForMonth(monthId: String): List<MonthFixedExpenseEntity>

    @Query("SELECT * FROM month_fixed_expenses WHERE id = :id LIMIT 1")
    suspend fun getFixedExpenseById(id: String): MonthFixedExpenseEntity?

    @Query(
        "SELECT * FROM month_fixed_expenses " +
            "WHERE month_id = :monthId AND deleted_at IS NULL AND name = :name LIMIT 1"
    )
    suspend fun getFixedExpenseByName(monthId: String, name: String): MonthFixedExpenseEntity?

    @Query("SELECT * FROM month_fixed_expenses")
    suspend fun getAllFixedExpensesForSync(): List<MonthFixedExpenseEntity>

    @Query("SELECT * FROM month_fixed_expenses WHERE updated_at > :since")
    suspend fun getFixedExpensesModifiedSince(since: String): List<MonthFixedExpenseEntity>

    @Upsert
    suspend fun upsertFixedExpense(item: MonthFixedExpenseEntity)

    @Upsert
    suspend fun upsertFixedExpenses(items: List<MonthFixedExpenseEntity>)

    @Query(
        "SELECT * FROM expense_entries " +
            "WHERE month_id = :monthId AND deleted_at IS NULL " +
            "ORDER BY spent_on ASC, sort_order ASC, id ASC"
    )
    fun observeExpensesForMonth(monthId: String): Flow<List<ExpenseEntryEntity>>

    @Query(
        "SELECT * FROM expense_entries " +
            "WHERE month_id = :monthId AND deleted_at IS NULL " +
            "ORDER BY spent_on ASC, sort_order ASC, id ASC"
    )
    suspend fun getExpensesForMonth(monthId: String): List<ExpenseEntryEntity>

    @Query("SELECT * FROM expense_entries WHERE id = :id LIMIT 1")
    suspend fun getExpenseById(id: String): ExpenseEntryEntity?

    @Query(
        "SELECT spent_on FROM expense_entries " +
            "WHERE month_id = :monthId AND deleted_at IS NULL " +
            "ORDER BY spent_on DESC, sort_order DESC, id DESC LIMIT 1"
    )
    suspend fun getLastExpenseDateForMonth(monthId: String): String?

    @Query(
        "SELECT COALESCE(MAX(sort_order), 0) FROM expense_entries " +
            "WHERE month_id = :monthId AND spent_on = :spentOn"
    )
    suspend fun getMaxExpenseSortOrderForDate(monthId: String, spentOn: String): Int

    @Query("SELECT * FROM expense_entries")
    suspend fun getAllExpensesForSync(): List<ExpenseEntryEntity>

    @Query("SELECT * FROM expense_entries WHERE updated_at > :since")
    suspend fun getExpensesModifiedSince(since: String): List<ExpenseEntryEntity>

    @Upsert
    suspend fun upsertExpense(entry: ExpenseEntryEntity)

    @Upsert
    suspend fun upsertExpenses(entries: List<ExpenseEntryEntity>)

    @Query(
        "SELECT * FROM income_entries " +
            "WHERE month_id = :monthId AND deleted_at IS NULL " +
            "ORDER BY received_on ASC, sort_order ASC, id ASC"
    )
    fun observeIncomesForMonth(monthId: String): Flow<List<IncomeEntryEntity>>

    @Query(
        "SELECT * FROM income_entries " +
            "WHERE month_id = :monthId AND deleted_at IS NULL " +
            "ORDER BY received_on ASC, sort_order ASC, id ASC"
    )
    suspend fun getIncomesForMonth(monthId: String): List<IncomeEntryEntity>

    @Query("SELECT * FROM income_entries WHERE id = :id LIMIT 1")
    suspend fun getIncomeById(id: String): IncomeEntryEntity?

    @Query(
        "SELECT received_on FROM income_entries " +
            "WHERE month_id = :monthId AND deleted_at IS NULL " +
            "ORDER BY received_on DESC, sort_order DESC, id DESC LIMIT 1"
    )
    suspend fun getLastIncomeDateForMonth(monthId: String): String?

    @Query(
        "SELECT COALESCE(MAX(sort_order), 0) FROM income_entries " +
            "WHERE month_id = :monthId AND received_on = :receivedOn"
    )
    suspend fun getMaxIncomeSortOrderForDate(monthId: String, receivedOn: String): Int

    @Query("SELECT * FROM income_entries")
    suspend fun getAllIncomesForSync(): List<IncomeEntryEntity>

    @Query("SELECT * FROM income_entries WHERE updated_at > :since")
    suspend fun getIncomesModifiedSince(since: String): List<IncomeEntryEntity>

    @Upsert
    suspend fun upsertIncome(entry: IncomeEntryEntity)

    @Upsert
    suspend fun upsertIncomes(entries: List<IncomeEntryEntity>)

    @Query("UPDATE expense_entries SET deleted_at = :now, updated_at = :now, revision = revision + 1 WHERE month_id = :monthId AND deleted_at IS NULL")
    suspend fun softDeleteExpensesForMonth(monthId: String, now: String)

    @Query("UPDATE income_entries SET deleted_at = :now, updated_at = :now, revision = revision + 1 WHERE month_id = :monthId AND deleted_at IS NULL")
    suspend fun softDeleteIncomesForMonth(monthId: String, now: String)

    @Query("UPDATE month_fixed_expenses SET deleted_at = :now, updated_at = :now, revision = revision + 1 WHERE month_id = :monthId AND deleted_at IS NULL")
    suspend fun softDeleteFixedExpensesForMonth(monthId: String, now: String)
}
