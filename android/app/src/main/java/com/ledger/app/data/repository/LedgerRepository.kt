package com.ledger.app.data.repository

import androidx.room.withTransaction
import com.ledger.app.data.local.LedgerDatabase
import com.ledger.app.data.local.entity.CategoryEntity
import com.ledger.app.data.local.entity.ExpenseEntryEntity
import com.ledger.app.data.local.entity.FixedExpenseTemplateEntity
import com.ledger.app.data.local.entity.IncomeEntryEntity
import com.ledger.app.data.local.entity.JarAllocationEntity
import com.ledger.app.data.local.entity.JarEntity
import com.ledger.app.data.local.entity.MonthEntity
import com.ledger.app.data.local.entity.MonthFixedExpenseEntity
import com.ledger.app.domain.CategoryMetaInput
import com.ledger.app.domain.ExpenseInput
import com.ledger.app.domain.FixedExpenseInput
import com.ledger.app.domain.IncomeInput
import com.ledger.app.domain.JarAllocationInput
import com.ledger.app.domain.JarMetaInput
import com.ledger.app.domain.MonthlySummary
import com.ledger.app.domain.MonthlySummaryCalculator
import com.ledger.app.domain.MonthlySummaryInput
import com.ledger.app.util.TimeUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate

data class MonthOverview(
    val month: MonthEntity,
    val summary: MonthlySummary
)

class LedgerRepository(private val db: LedgerDatabase) {
    private val masterDao = db.masterDataDao()
    private val monthDao = db.monthDao()
    private val entryDao = db.entryDao()

    fun observeJars(): Flow<List<JarEntity>> = masterDao.observeJars()

    fun observeCategories(): Flow<List<CategoryEntity>> = masterDao.observeCategories()

    fun observeTemplates(): Flow<List<FixedExpenseTemplateEntity>> =
        masterDao.observeActiveAndInactiveTemplates()

    fun observeActiveMonths(): Flow<List<MonthEntity>> = monthDao.observeActiveMonths()

    fun observeExpenses(monthId: String): Flow<List<ExpenseEntryEntity>> =
        entryDao.observeExpensesForMonth(monthId)

    fun observeIncomes(monthId: String): Flow<List<IncomeEntryEntity>> =
        entryDao.observeIncomesForMonth(monthId)

    fun observeFixedExpenses(monthId: String): Flow<List<MonthFixedExpenseEntity>> =
        entryDao.observeFixedExpensesForMonth(monthId)

    fun observeJarAllocations(monthId: String): Flow<List<JarAllocationEntity>> =
        monthDao.observeJarAllocationsForMonth(monthId)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeMonthOverview(monthId: String?): Flow<MonthOverview?> {
        if (monthId == null) return flowOf(null)
        return monthDao.observeMonthById(monthId).flatMapLatest { monthEntity ->
            if (monthEntity == null) {
                flowOf(null)
            } else {
                combine(
                    masterDao.observeJars(),
                    masterDao.observeCategories(),
                    monthDao.observeJarAllocationsForMonth(monthEntity.id),
                    entryDao.observeFixedExpensesForMonth(monthEntity.id),
                    entryDao.observeIncomesForMonth(monthEntity.id),
                    entryDao.observeExpensesForMonth(monthEntity.id)
                ) { flows ->
                    @Suppress("UNCHECKED_CAST")
                    val jars = flows[0] as List<JarEntity>
                    @Suppress("UNCHECKED_CAST")
                    val categories = flows[1] as List<CategoryEntity>
                    @Suppress("UNCHECKED_CAST")
                    val allocations = flows[2] as List<JarAllocationEntity>
                    @Suppress("UNCHECKED_CAST")
                    val fixedExpenses = flows[3] as List<MonthFixedExpenseEntity>
                    @Suppress("UNCHECKED_CAST")
                    val incomes = flows[4] as List<IncomeEntryEntity>
                    @Suppress("UNCHECKED_CAST")
                    val expenses = flows[5] as List<ExpenseEntryEntity>

                    if (jars.isEmpty() || allocations.size < jars.size) {
                        null
                    } else {
                        val summary = MonthlySummaryCalculator.calculate(
                            MonthlySummaryInput(
                                year = monthEntity.year,
                                month = monthEntity.month,
                                dreamActual = monthEntity.dreamActual,
                                jars = jars.map {
                                    JarMetaInput(it.id, it.name, it.actualMode, it.sortOrder)
                                },
                                categories = categories.map {
                                    CategoryMetaInput(it.id, it.name, it.jarId, it.sortOrder)
                                },
                                jarAllocations = allocations.map {
                                    JarAllocationInput(it.jarId, it.ratioBp)
                                },
                                fixedExpenses = fixedExpenses.map {
                                    FixedExpenseInput(
                                        id = it.id,
                                        name = it.name,
                                        budgetAmount = it.budgetAmount,
                                        actualAmount = it.actualAmount,
                                        sortOrder = it.sortOrder,
                                        deleted = it.deletedAt != null
                                    )
                                },
                                incomes = incomes.map {
                                    IncomeInput(amount = it.amount, deleted = it.deletedAt != null)
                                },
                                expenses = expenses.map {
                                    ExpenseInput(
                                        categoryId = it.categoryId,
                                        amount = it.amount,
                                        deleted = it.deletedAt != null
                                    )
                                }
                            )
                        )
                        MonthOverview(monthEntity, summary)
                    }
                }
            }
        }
    }

    suspend fun ensureSeeded() {
        db.ensureSeedData()
    }

    suspend fun createOrGetMonth(year: Int, month: Int): MonthEntity {
        require(month in 1..12) { "月份必須介於 1 至 12" }
        db.ensureSeedData()
        return db.withTransaction {
            val existing = monthDao.getActiveMonthByYearMonth(year, month)
            if (existing != null) {
                return@withTransaction existing
            }
            val now = TimeUtils.nowUtcIso()
            val monthId = TimeUtils.newUuid()
            val newMonth = MonthEntity(
                id = monthId,
                year = year,
                month = month,
                dreamActual = 0,
                createdAt = now,
                updatedAt = now,
                deletedAt = null,
                revision = 1
            )
            monthDao.upsertMonth(newMonth)

            val jars = masterDao.getJars()
            val allocations = jars.map { jar ->
                JarAllocationEntity(
                    id = TimeUtils.newUuid(),
                    monthId = monthId,
                    jarId = jar.id,
                    ratioBp = jar.defaultRatioBp,
                    updatedAt = now,
                    deletedAt = null,
                    revision = 1
                )
            }
            monthDao.upsertJarAllocations(allocations)

            val (prevYear, prevMonth) = TimeUtils.previousYearMonth(year, month)
            val previousMonthEntity = monthDao.getActiveMonthByYearMonth(prevYear, prevMonth)
            val fixedToInsert = if (previousMonthEntity != null) {
                entryDao.getFixedExpensesForMonth(previousMonthEntity.id).map { prev ->
                    MonthFixedExpenseEntity(
                        id = TimeUtils.newUuid(),
                        monthId = monthId,
                        templateId = prev.templateId,
                        name = prev.name,
                        budgetAmount = prev.budgetAmount,
                        actualAmount = prev.actualAmount,
                        sortOrder = prev.sortOrder,
                        updatedAt = now,
                        deletedAt = null,
                        revision = 1
                    )
                }
            } else {
                masterDao.getEnabledTemplates().map { tpl ->
                    MonthFixedExpenseEntity(
                        id = TimeUtils.newUuid(),
                        monthId = monthId,
                        templateId = tpl.id,
                        name = tpl.name,
                        budgetAmount = tpl.defaultBudget,
                        actualAmount = tpl.defaultBudget,
                        sortOrder = tpl.sortOrder,
                        updatedAt = now,
                        deletedAt = null,
                        revision = 1
                    )
                }
            }
            if (fixedToInsert.isNotEmpty()) {
                entryDao.upsertFixedExpenses(fixedToInsert)
            }
            newMonth
        }
    }

    suspend fun getSuggestedDateForExpense(monthEntity: MonthEntity): String {
        val last = entryDao.getLastExpenseDateForMonth(monthEntity.id)
        if (last != null) return last
        val today = TimeUtils.todayLocal()
        return if (today.year == monthEntity.year && today.monthValue == monthEntity.month) {
            today.toString()
        } else {
            LocalDate.of(monthEntity.year, monthEntity.month, 1).toString()
        }
    }

    suspend fun getSuggestedDateForIncome(monthEntity: MonthEntity): String {
        val last = entryDao.getLastIncomeDateForMonth(monthEntity.id)
        if (last != null) return last
        val today = TimeUtils.todayLocal()
        return if (today.year == monthEntity.year && today.monthValue == monthEntity.month) {
            today.toString()
        } else {
            LocalDate.of(monthEntity.year, monthEntity.month, 1).toString()
        }
    }

    suspend fun addExpense(
        monthId: String,
        spentOn: String?,
        categoryId: String,
        title: String,
        amount: Int
    ) {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "項目不可為空白" }
        require(amount > 0) { "金額必須為大於 0 的整數" }
        val monthEntity = monthDao.getMonthById(monthId)
            ?.takeIf { it.deletedAt == null }
            ?: error("找不到指定月份")

        val resolvedDate = if (spentOn.isNullOrBlank()) {
            getSuggestedDateForExpense(monthEntity)
        } else {
            spentOn.trim()
        }
        require(TimeUtils.isDateInYearMonth(resolvedDate, monthEntity.year, monthEntity.month)) {
            "日期必須屬於 ${monthEntity.year} 年 ${monthEntity.month} 月"
        }

        val categories = masterDao.getCategories()
        require(categories.any { it.id == categoryId }) { "無效的支出類別" }

        val now = TimeUtils.nowUtcIso()
        val sortOrder = entryDao.getMaxExpenseSortOrderForDate(monthId, resolvedDate) + 1
        entryDao.upsertExpense(
            ExpenseEntryEntity(
                id = TimeUtils.newUuid(),
                monthId = monthId,
                spentOn = resolvedDate,
                categoryId = categoryId,
                title = trimmedTitle,
                amount = amount,
                sortOrder = sortOrder,
                updatedAt = now,
                deletedAt = null,
                revision = 1
            )
        )
    }

    suspend fun updateExpense(
        id: String,
        spentOn: String,
        categoryId: String,
        title: String,
        amount: Int
    ) {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "項目不可為空白" }
        require(amount > 0) { "金額必須為大於 0 的整數" }
        val existing = entryDao.getExpenseById(id)
            ?.takeIf { it.deletedAt == null }
            ?: error("找不到該筆日常支出")
        val monthEntity = monthDao.getMonthById(existing.monthId)
            ?.takeIf { it.deletedAt == null }
            ?: error("找不到所屬月份")

        require(TimeUtils.isDateInYearMonth(spentOn.trim(), monthEntity.year, monthEntity.month)) {
            "日期已超出所屬月份，請在目標月份重新建立"
        }
        val categories = masterDao.getCategories()
        require(categories.any { it.id == categoryId }) { "無效的支出類別" }

        entryDao.upsertExpense(
            existing.copy(
                spentOn = spentOn.trim(),
                categoryId = categoryId,
                title = trimmedTitle,
                amount = amount,
                updatedAt = TimeUtils.nowUtcIso(),
                revision = existing.revision + 1
            )
        )
    }

    suspend fun deleteExpense(id: String) {
        val existing = entryDao.getExpenseById(id) ?: return
        if (existing.deletedAt != null) return
        val now = TimeUtils.nowUtcIso()
        entryDao.upsertExpense(
            existing.copy(
                deletedAt = now,
                updatedAt = now,
                revision = existing.revision + 1
            )
        )
    }

    suspend fun addIncome(
        monthId: String,
        receivedOn: String?,
        title: String,
        amount: Int
    ) {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "項目不可為空白" }
        require(amount > 0) { "金額必須為大於 0 的整數" }
        val monthEntity = monthDao.getMonthById(monthId)
            ?.takeIf { it.deletedAt == null }
            ?: error("找不到指定月份")

        val resolvedDate = if (receivedOn.isNullOrBlank()) {
            getSuggestedDateForIncome(monthEntity)
        } else {
            receivedOn.trim()
        }
        require(TimeUtils.isDateInYearMonth(resolvedDate, monthEntity.year, monthEntity.month)) {
            "日期必須屬於 ${monthEntity.year} 年 ${monthEntity.month} 月"
        }

        val now = TimeUtils.nowUtcIso()
        val sortOrder = entryDao.getMaxIncomeSortOrderForDate(monthId, resolvedDate) + 1
        entryDao.upsertIncome(
            IncomeEntryEntity(
                id = TimeUtils.newUuid(),
                monthId = monthId,
                receivedOn = resolvedDate,
                title = trimmedTitle,
                amount = amount,
                sortOrder = sortOrder,
                updatedAt = now,
                deletedAt = null,
                revision = 1
            )
        )
    }

    suspend fun updateIncome(
        id: String,
        receivedOn: String,
        title: String,
        amount: Int
    ) {
        val trimmedTitle = title.trim()
        require(trimmedTitle.isNotEmpty()) { "項目不可為空白" }
        require(amount > 0) { "金額必須為大於 0 的整數" }
        val existing = entryDao.getIncomeById(id)
            ?.takeIf { it.deletedAt == null }
            ?: error("找不到該筆收入")
        val monthEntity = monthDao.getMonthById(existing.monthId)
            ?.takeIf { it.deletedAt == null }
            ?: error("找不到所屬月份")

        require(TimeUtils.isDateInYearMonth(receivedOn.trim(), monthEntity.year, monthEntity.month)) {
            "日期已超出所屬月份，請在目標月份重新建立"
        }

        entryDao.upsertIncome(
            existing.copy(
                receivedOn = receivedOn.trim(),
                title = trimmedTitle,
                amount = amount,
                updatedAt = TimeUtils.nowUtcIso(),
                revision = existing.revision + 1
            )
        )
    }

    suspend fun deleteIncome(id: String) {
        val existing = entryDao.getIncomeById(id) ?: return
        if (existing.deletedAt != null) return
        val now = TimeUtils.nowUtcIso()
        entryDao.upsertIncome(
            existing.copy(
                deletedAt = now,
                updatedAt = now,
                revision = existing.revision + 1
            )
        )
    }

    suspend fun addMonthFixedExpense(
        monthId: String,
        name: String,
        budgetAmount: Int,
        actualAmount: Int
    ) {
        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "固定支出名稱不可為空白" }
        require(budgetAmount >= 0 && actualAmount >= 0) { "預計與實際金額不可為負數" }
        monthDao.getMonthById(monthId)?.takeIf { it.deletedAt == null }
            ?: error("找不到指定月份")

        val existingByName = entryDao.getFixedExpenseByName(monthId, trimmedName)
        require(existingByName == null) { "該月已存在同名固定支出「$trimmedName」" }

        val currentItems = entryDao.getFixedExpensesForMonth(monthId)
        val nextOrder = (currentItems.maxOfOrNull { it.sortOrder } ?: 0) + 1
        val now = TimeUtils.nowUtcIso()
        entryDao.upsertFixedExpense(
            MonthFixedExpenseEntity(
                id = TimeUtils.newUuid(),
                monthId = monthId,
                templateId = null,
                name = trimmedName,
                budgetAmount = budgetAmount,
                actualAmount = actualAmount,
                sortOrder = nextOrder,
                updatedAt = now,
                deletedAt = null,
                revision = 1
            )
        )
    }

    suspend fun updateMonthFixedExpense(
        id: String,
        name: String,
        budgetAmount: Int,
        actualAmount: Int,
        sortOrder: Int? = null
    ) {
        val trimmedName = name.trim()
        require(trimmedName.isNotEmpty()) { "固定支出名稱不可為空白" }
        require(budgetAmount >= 0 && actualAmount >= 0) { "預計與實際金額不可為負數" }

        val existing = entryDao.getFixedExpenseById(id)
            ?.takeIf { it.deletedAt == null }
            ?: error("找不到該項固定支出")
        val duplicate = entryDao.getFixedExpenseByName(existing.monthId, trimmedName)
        require(duplicate == null || duplicate.id == existing.id) {
            "該月已存在同名固定支出「$trimmedName」"
        }

        entryDao.upsertFixedExpense(
            existing.copy(
                name = trimmedName,
                budgetAmount = budgetAmount,
                actualAmount = actualAmount,
                sortOrder = sortOrder ?: existing.sortOrder,
                updatedAt = TimeUtils.nowUtcIso(),
                revision = existing.revision + 1
            )
        )
    }

    suspend fun moveMonthFixedExpense(id: String, direction: Int) {
        val target = entryDao.getFixedExpenseById(id)?.takeIf { it.deletedAt == null } ?: return
        val list = entryDao.getFixedExpensesForMonth(target.monthId)
        val idx = list.indexOfFirst { it.id == id }
        val swapIdx = idx + direction
        if (idx < 0 || swapIdx !in list.indices) return
        val other = list[swapIdx]
        val now = TimeUtils.nowUtcIso()
        db.withTransaction {
            entryDao.upsertFixedExpenses(
                listOf(
                    target.copy(sortOrder = other.sortOrder, updatedAt = now, revision = target.revision + 1),
                    other.copy(sortOrder = target.sortOrder, updatedAt = now, revision = other.revision + 1)
                )
            )
        }
    }

    suspend fun deleteMonthFixedExpense(id: String) {
        val existing = entryDao.getFixedExpenseById(id) ?: return
        if (existing.deletedAt != null) return
        val now = TimeUtils.nowUtcIso()
        entryDao.upsertFixedExpense(
            existing.copy(
                deletedAt = now,
                updatedAt = now,
                revision = existing.revision + 1
            )
        )
    }

    suspend fun updateMonthSettings(
        monthId: String,
        dreamActual: Int,
        jarRatiosBp: Map<String, Int>
    ) {
        require(dreamActual >= 0) { "夢想基金實際花費不可為負數" }
        val ratioSum = jarRatiosBp.values.sum()
        require(ratioSum == 10_000) { "六個罐子比例總和必須為 100% (10,000 基點)，目前為 $ratioSum" }
        require(jarRatiosBp.values.all { it in 0..10_000 }) { "罐子比例必須介於 0% 至 100%" }

        db.withTransaction {
            val monthEntity = monthDao.getMonthById(monthId)
                ?.takeIf { it.deletedAt == null }
                ?: error("找不到指定月份")
            val now = TimeUtils.nowUtcIso()
            monthDao.upsertMonth(
                monthEntity.copy(
                    dreamActual = dreamActual,
                    updatedAt = now,
                    revision = monthEntity.revision + 1
                )
            )

            val currentAllocations = monthDao.getJarAllocationsForMonth(monthId)
            val updatedAllocations = currentAllocations.map { alloc ->
                val newRatio = jarRatiosBp[alloc.jarId] ?: alloc.ratioBp
                if (newRatio != alloc.ratioBp) {
                    alloc.copy(
                        ratioBp = newRatio,
                        updatedAt = now,
                        revision = alloc.revision + 1
                    )
                } else {
                    alloc
                }
            }
            monthDao.upsertJarAllocations(updatedAllocations)
        }
    }

    suspend fun updateDefaultJarRatios(jarRatiosBp: Map<String, Int>) {
        require(jarRatiosBp.values.all { it in 0..10_000 }) { "罐子比例必須介於 0% 至 100%" }
        val jars = masterDao.getJars()
        val updated = jars.map { jar ->
            val newRatio = jarRatiosBp[jar.id] ?: jar.defaultRatioBp
            jar.copy(
                defaultRatioBp = newRatio,
                updatedAt = TimeUtils.nowUtcIso(),
                revision = jar.revision + 1
            )
        }
        val sum = updated.sumOf { it.defaultRatioBp }
        require(sum == 10_000) { "六個罐子預設比例總和必須為 100% (10,000 基點)，目前為 $sum" }
        masterDao.upsertJars(updated)
    }

    suspend fun addTemplate(name: String, defaultBudget: Int) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "範本名稱不可為空白" }
        require(defaultBudget >= 0) { "預設預計金額不可為負數" }
        val existing = masterDao.getActiveTemplateByName(trimmed)
        require(existing == null) { "已存在同名範本「$trimmed」" }

        val templates = masterDao.getAllTemplatesForSync().filter { it.deletedAt == null }
        val nextOrder = (templates.maxOfOrNull { it.sortOrder } ?: 0) + 1
        val now = TimeUtils.nowUtcIso()
        masterDao.upsertTemplate(
            FixedExpenseTemplateEntity(
                id = TimeUtils.newUuid(),
                name = trimmed,
                defaultBudget = defaultBudget,
                sortOrder = nextOrder,
                active = 1,
                updatedAt = now,
                deletedAt = null,
                revision = 1
            )
        )
    }

    suspend fun updateTemplate(
        id: String,
        name: String,
        defaultBudget: Int,
        active: Boolean
    ) {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "範本名稱不可為空白" }
        require(defaultBudget >= 0) { "預設預計金額不可為負數" }
        val existing = masterDao.getTemplateById(id)
            ?.takeIf { it.deletedAt == null }
            ?: error("找不到固定支出範本")
        val duplicate = masterDao.getActiveTemplateByName(trimmed)
        require(duplicate == null || duplicate.id == existing.id) {
            "已存在同名範本「$trimmed」"
        }
        masterDao.upsertTemplate(
            existing.copy(
                name = trimmed,
                defaultBudget = defaultBudget,
                active = if (active) 1 else 0,
                updatedAt = TimeUtils.nowUtcIso(),
                revision = existing.revision + 1
            )
        )
    }
}
