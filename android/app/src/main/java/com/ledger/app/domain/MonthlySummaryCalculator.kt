package com.ledger.app.domain

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.YearMonth

data class JarMetaInput(
    val id: String,
    val name: String,
    val actualMode: String,
    val sortOrder: Int
)

data class CategoryMetaInput(
    val id: String,
    val name: String,
    val jarId: String,
    val sortOrder: Int
)

data class JarAllocationInput(
    val jarId: String,
    val ratioBp: Int
)

data class FixedExpenseInput(
    val id: String = "",
    val name: String,
    val budgetAmount: Int,
    val actualAmount: Int,
    val sortOrder: Int,
    val deleted: Boolean = false
)

data class IncomeInput(
    val amount: Int,
    val deleted: Boolean = false
)

data class ExpenseInput(
    val categoryId: String,
    val amount: Int,
    val deleted: Boolean = false
)

data class MonthlySummaryInput(
    val year: Int,
    val month: Int,
    val dreamActual: Int,
    val jars: List<JarMetaInput>,
    val categories: List<CategoryMetaInput>,
    val jarAllocations: List<JarAllocationInput>,
    val fixedExpenses: List<FixedExpenseInput>,
    val incomes: List<IncomeInput>,
    val expenses: List<ExpenseInput>
)

data class FixedExpenseSummaryItem(
    val id: String,
    val name: String,
    val budgetAmount: Int,
    val actualAmount: Int,
    val balance: Long,
    val sortOrder: Int
)

data class JarSummaryItem(
    val jarId: String,
    val name: String,
    val actualMode: String,
    val ratioBp: Int,
    val allocated: Long,
    val actual: Long,
    val balance: Long,
    val sortOrder: Int
)

data class CategoryTotalItem(
    val categoryId: String,
    val name: String,
    val jarId: String,
    val total: Long,
    val sortOrder: Int
)

data class MonthlySummary(
    val year: Int,
    val month: Int,
    val incomeTotal: Long,
    val fixedExpenses: List<FixedExpenseSummaryItem>,
    val fixedBudgetTotal: Long,
    val fixedActualTotal: Long,
    val fixedBalanceTotal: Long,
    val allocatable: Long,
    val floorThousand: Long,
    val remainder: Long,
    val jars: List<JarSummaryItem>,
    val jarBalanceTotal: Long,
    val totalRemainder: Long,
    val extraSavings: Long,
    val expenseTotal: Long,
    val categoryTotals: List<CategoryTotalItem>,
    val daysInMonth: Int,
    val foodTotal: Long,
    val dailyMealAvg: String,
    val perMealAvg: String
)

/**
 * Pure-function monthly summary calculator following spec Sections 4.4 and 4.5.
 * Produces identical results to the Python server engine on shared/test_vectors/monthly_summary_cases.json.
 */
object MonthlySummaryCalculator {
    private const val TOTAL_BASIS_POINTS = 10_000
    private const val THOUSAND = 1_000L

    fun calculate(input: MonthlySummaryInput): MonthlySummary {
        require(input.month in 1..12) { "月份必須在 1 到 12 之間" }
        require(input.dreamActual >= 0) { "夢想基金實際花費不可為負數" }

        val ratioByJar = input.jarAllocations.associate { it.jarId to it.ratioBp }
        val ratioSum = input.jars.sumOf { ratioByJar[it.id] ?: 0 }
        require(ratioSum == TOTAL_BASIS_POINTS) {
            "六個罐子比例總和必須為 10,000 基點 (100%)，目前為 $ratioSum"
        }

        // 1. 收入合計
        val incomeTotal = input.incomes
            .asSequence()
            .filter { !it.deleted }
            .sumOf { it.amount.toLong() }

        // 2-4. 固定支出預計合計、實際合計、結餘合計
        val activeFixed = input.fixedExpenses
            .filter { !it.deleted }
            .sortedWith(compareBy<FixedExpenseInput> { it.sortOrder }.thenBy { it.name })
            .map { item ->
                val budget = item.budgetAmount.toLong()
                val actual = item.actualAmount.toLong()
                FixedExpenseSummaryItem(
                    id = item.id,
                    name = item.name,
                    budgetAmount = item.budgetAmount,
                    actualAmount = item.actualAmount,
                    balance = budget - actual,
                    sortOrder = item.sortOrder
                )
            }

        val fixedBudgetTotal = activeFixed.sumOf { it.budgetAmount.toLong() }
        val fixedActualTotal = activeFixed.sumOf { it.actualAmount.toLong() }
        val fixedBalanceTotal = activeFixed.sumOf { it.balance }

        // 5. 可分配金額 = 收入合計 - 固定支出預計合計
        val allocatable = incomeTotal - fixedBudgetTotal

        // 6. 千元取整：朝負無窮方向取整到 1,000 的倍數（不可直接用 Kotlin / 截斷）
        val floorThousand = Math.floorDiv(allocatable, THOUSAND) * THOUSAND

        // 7. 千元零頭
        val remainder = allocatable - floorThousand

        // 類別與罐子日常支出統計
        val activeExpenses = input.expenses.filter { !it.deleted }
        val categorySumMap = HashMap<String, Long>()
        for (expense in activeExpenses) {
            categorySumMap[expense.categoryId] =
                (categorySumMap[expense.categoryId] ?: 0L) + expense.amount.toLong()
        }

        val sortedCategories = input.categories.sortedBy { it.sortOrder }
        val categoryTotals = sortedCategories.map { cat ->
            CategoryTotalItem(
                categoryId = cat.id,
                name = cat.name,
                jarId = cat.jarId,
                total = categorySumMap[cat.id] ?: 0L,
                sortOrder = cat.sortOrder
            )
        }
        val expenseTotal = categoryTotals.sumOf { it.total }

        val jarCategorySumMap = HashMap<String, Long>()
        for (cat in categoryTotals) {
            jarCategorySumMap[cat.jarId] = (jarCategorySumMap[cat.jarId] ?: 0L) + cat.total
        }

        // 8-10. 六罐分配額、實際花費、結餘
        val jarSummaries = input.jars
            .sortedBy { it.sortOrder }
            .map { jar ->
                val ratioBp = ratioByJar[jar.id] ?: 0
                // 依規格 4.4 步驟 8：採整數向零截斷
                val allocated = (floorThousand * ratioBp.toLong()) / TOTAL_BASIS_POINTS.toLong()
                val actual = if (jar.actualMode == "manual") {
                    input.dreamActual.toLong()
                } else {
                    jarCategorySumMap[jar.id] ?: 0L
                }
                val balance = allocated - actual
                JarSummaryItem(
                    jarId = jar.id,
                    name = jar.name,
                    actualMode = jar.actualMode,
                    ratioBp = ratioBp,
                    allocated = allocated,
                    actual = actual,
                    balance = balance,
                    sortOrder = jar.sortOrder
                )
            }

        val jarBalanceTotal = jarSummaries.sumOf { it.balance }

        // 11. 總餘 = 千元零頭 + 六個罐子結餘的加總
        val totalRemainder = remainder + jarBalanceTotal

        // 12. 多存 = 固定支出結餘合計 + 總餘
        val extraSavings = fixedBalanceTotal + totalRemainder

        // 4.5 三餐每日平均與每餐平均（ROUND_HALF_UP 至小數第一位）
        val daysInMonth = YearMonth.of(input.year, input.month).lengthOfMonth()
        val foodTotal = categorySumMap["food"] ?: 0L
        val (dailyMealAvg, perMealAvg) = if (foodTotal == 0L) {
            "0.0" to "0.0"
        } else {
            val foodDec = BigDecimal.valueOf(foodTotal)
            val daysDec = BigDecimal.valueOf(daysInMonth.toLong())
            val dailyExact = foodDec.divide(daysDec, MathContext.DECIMAL128)
            val dailyRounded = dailyExact.setScale(1, RoundingMode.HALF_UP).toPlainString()
            val perMealRounded = dailyExact
                .divide(BigDecimal.valueOf(3L), MathContext.DECIMAL128)
                .setScale(1, RoundingMode.HALF_UP)
                .toPlainString()
            dailyRounded to perMealRounded
        }

        return MonthlySummary(
            year = input.year,
            month = input.month,
            incomeTotal = incomeTotal,
            fixedExpenses = activeFixed,
            fixedBudgetTotal = fixedBudgetTotal,
            fixedActualTotal = fixedActualTotal,
            fixedBalanceTotal = fixedBalanceTotal,
            allocatable = allocatable,
            floorThousand = floorThousand,
            remainder = remainder,
            jars = jarSummaries,
            jarBalanceTotal = jarBalanceTotal,
            totalRemainder = totalRemainder,
            extraSavings = extraSavings,
            expenseTotal = expenseTotal,
            categoryTotals = categoryTotals,
            daysInMonth = daysInMonth,
            foodTotal = foodTotal,
            dailyMealAvg = dailyMealAvg,
            perMealAvg = perMealAvg
        )
    }
}
