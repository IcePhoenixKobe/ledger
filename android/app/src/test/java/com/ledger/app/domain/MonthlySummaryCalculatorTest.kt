package com.ledger.app.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

@Serializable
private data class TestVectorsFile(
    @SerialName("schema_version")
    val schemaVersion: Int,
    val jars: List<VectorJarMeta>,
    val categories: List<VectorCategoryMeta>,
    val cases: List<VectorCase>
)

@Serializable
private data class VectorJarMeta(
    val id: String,
    val name: String,
    @SerialName("actual_mode")
    val actualMode: String,
    @SerialName("sort_order")
    val sortOrder: Int
)

@Serializable
private data class VectorCategoryMeta(
    val id: String,
    val name: String,
    @SerialName("jar_id")
    val jarId: String,
    @SerialName("sort_order")
    val sortOrder: Int
)

@Serializable
private data class VectorCase(
    val name: String,
    val description: String,
    val input: VectorInput,
    val expected: VectorExpected
)

@Serializable
private data class VectorInput(
    val year: Int,
    val month: Int,
    @SerialName("dream_actual")
    val dreamActual: Int,
    @SerialName("jar_allocations")
    val jarAllocations: List<VectorJarAllocation>,
    @SerialName("fixed_expenses")
    val fixedExpenses: List<VectorFixedExpense>,
    val incomes: List<VectorIncome>,
    val expenses: List<VectorExpense>
)

@Serializable
private data class VectorJarAllocation(
    @SerialName("jar_id")
    val jarId: String,
    @SerialName("ratio_bp")
    val ratioBp: Int
)

@Serializable
private data class VectorFixedExpense(
    val name: String,
    @SerialName("budget_amount")
    val budgetAmount: Int,
    @SerialName("actual_amount")
    val actualAmount: Int,
    @SerialName("sort_order")
    val sortOrder: Int,
    val deleted: Boolean = false
)

@Serializable
private data class VectorIncome(
    val amount: Int,
    val deleted: Boolean = false
)

@Serializable
private data class VectorExpense(
    @SerialName("category_id")
    val categoryId: String,
    val amount: Int,
    val deleted: Boolean = false
)

@Serializable
private data class VectorExpected(
    @SerialName("income_total")
    val incomeTotal: Long,
    @SerialName("fixed_budget_total")
    val fixedBudgetTotal: Long,
    @SerialName("fixed_actual_total")
    val fixedActualTotal: Long,
    @SerialName("fixed_balance_total")
    val fixedBalanceTotal: Long,
    val allocatable: Long,
    @SerialName("floor_thousand")
    val floorThousand: Long,
    val remainder: Long,
    val jars: List<VectorExpectedJar>,
    @SerialName("jar_balance_total")
    val jarBalanceTotal: Long,
    @SerialName("total_remainder")
    val totalRemainder: Long,
    @SerialName("extra_savings")
    val extraSavings: Long,
    @SerialName("expense_total")
    val expenseTotal: Long,
    @SerialName("category_totals")
    val categoryTotals: Map<String, Long>,
    @SerialName("days_in_month")
    val daysInMonth: Int,
    @SerialName("food_total")
    val foodTotal: Long,
    @SerialName("daily_meal_avg")
    val dailyMealAvg: String,
    @SerialName("per_meal_avg")
    val perMealAvg: String
)

@Serializable
private data class VectorExpectedJar(
    @SerialName("jar_id")
    val jarId: String,
    @SerialName("ratio_bp")
    val ratioBp: Int,
    val allocated: Long,
    val actual: Long,
    val balance: Long
)

class MonthlySummaryCalculatorTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun loadTestVectors(): TestVectorsFile {
        val propPath = System.getProperty("ledger.testVectorsPath")
        val candidates = listOfNotNull(
            propPath?.let(::File),
            File("../shared/test_vectors/monthly_summary_cases.json"),
            File("../../shared/test_vectors/monthly_summary_cases.json")
        )
        val file = candidates.firstOrNull { it.exists() }
            ?: error("Cannot find shared/test_vectors/monthly_summary_cases.json in ${candidates.map { it.absolutePath }}")
        return json.decodeFromString(file.readText(Charsets.UTF_8))
    }

    @Test
    fun matchesAllSharedTestVectors() {
        val vectors = loadTestVectors()
        assertTrue("Test vectors should not be empty", vectors.cases.isNotEmpty())

        val jars = vectors.jars.map {
            JarMetaInput(it.id, it.name, it.actualMode, it.sortOrder)
        }
        val categories = vectors.categories.map {
            CategoryMetaInput(it.id, it.name, it.jarId, it.sortOrder)
        }

        for (case in vectors.cases) {
            val actual = MonthlySummaryCalculator.calculate(
                MonthlySummaryInput(
                    year = case.input.year,
                    month = case.input.month,
                    dreamActual = case.input.dreamActual,
                    jars = jars,
                    categories = categories,
                    jarAllocations = case.input.jarAllocations.map {
                        JarAllocationInput(it.jarId, it.ratioBp)
                    },
                    fixedExpenses = case.input.fixedExpenses.map {
                        FixedExpenseInput(
                            name = it.name,
                            budgetAmount = it.budgetAmount,
                            actualAmount = it.actualAmount,
                            sortOrder = it.sortOrder,
                            deleted = it.deleted
                        )
                    },
                    incomes = case.input.incomes.map {
                        IncomeInput(it.amount, it.deleted)
                    },
                    expenses = case.input.expenses.map {
                        ExpenseInput(it.categoryId, it.amount, it.deleted)
                    }
                )
            )

            val exp = case.expected
            assertEquals("${case.name}: incomeTotal", exp.incomeTotal, actual.incomeTotal)
            assertEquals("${case.name}: fixedBudgetTotal", exp.fixedBudgetTotal, actual.fixedBudgetTotal)
            assertEquals("${case.name}: fixedActualTotal", exp.fixedActualTotal, actual.fixedActualTotal)
            assertEquals("${case.name}: fixedBalanceTotal", exp.fixedBalanceTotal, actual.fixedBalanceTotal)
            assertEquals("${case.name}: allocatable", exp.allocatable, actual.allocatable)
            assertEquals("${case.name}: floorThousand", exp.floorThousand, actual.floorThousand)
            assertEquals("${case.name}: remainder", exp.remainder, actual.remainder)
            assertEquals("${case.name}: jarBalanceTotal", exp.jarBalanceTotal, actual.jarBalanceTotal)
            assertEquals("${case.name}: totalRemainder", exp.totalRemainder, actual.totalRemainder)
            assertEquals("${case.name}: extraSavings", exp.extraSavings, actual.extraSavings)
            assertEquals("${case.name}: expenseTotal", exp.expenseTotal, actual.expenseTotal)
            assertEquals("${case.name}: daysInMonth", exp.daysInMonth, actual.daysInMonth)
            assertEquals("${case.name}: foodTotal", exp.foodTotal, actual.foodTotal)
            assertEquals("${case.name}: dailyMealAvg", exp.dailyMealAvg, actual.dailyMealAvg)
            assertEquals("${case.name}: perMealAvg", exp.perMealAvg, actual.perMealAvg)

            val actualCategoryMap = actual.categoryTotals.associate { it.categoryId to it.total }
            assertEquals("${case.name}: categoryTotals", exp.categoryTotals, actualCategoryMap)

            assertEquals("${case.name}: jar count", exp.jars.size, actual.jars.size)
            exp.jars.forEach { expectedJar ->
                val actualJar = actual.jars.first { it.jarId == expectedJar.jarId }
                assertEquals("${case.name} ${expectedJar.jarId} ratio", expectedJar.ratioBp, actualJar.ratioBp)
                assertEquals("${case.name} ${expectedJar.jarId} allocated", expectedJar.allocated, actualJar.allocated)
                assertEquals("${case.name} ${expectedJar.jarId} actual", expectedJar.actual, actualJar.actual)
                assertEquals("${case.name} ${expectedJar.jarId} balance", expectedJar.balance, actualJar.balance)
            }
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsJarRatioSumNot10000() {
        val vectors = loadTestVectors()
        MonthlySummaryCalculator.calculate(
            MonthlySummaryInput(
                year = 2026,
                month = 4,
                dreamActual = 0,
                jars = vectors.jars.map { JarMetaInput(it.id, it.name, it.actualMode, it.sortOrder) },
                categories = vectors.categories.map { CategoryMetaInput(it.id, it.name, it.jarId, it.sortOrder) },
                jarAllocations = listOf(
                    JarAllocationInput("freedom", 5000),
                    JarAllocationInput("education", 500),
                    JarAllocationInput("dream", 300),
                    JarAllocationInput("play", 200),
                    JarAllocationInput("living", 3000),
                    JarAllocationInput("charity", 100)
                ),
                fixedExpenses = emptyList(),
                incomes = emptyList(),
                expenses = emptyList()
            )
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeDreamActual() {
        val vectors = loadTestVectors()
        MonthlySummaryCalculator.calculate(
            MonthlySummaryInput(
                year = 2026,
                month = 4,
                dreamActual = -1,
                jars = vectors.jars.map { JarMetaInput(it.id, it.name, it.actualMode, it.sortOrder) },
                categories = vectors.categories.map { CategoryMetaInput(it.id, it.name, it.jarId, it.sortOrder) },
                jarAllocations = listOf(
                    JarAllocationInput("freedom", 5000),
                    JarAllocationInput("education", 500),
                    JarAllocationInput("dream", 300),
                    JarAllocationInput("play", 200),
                    JarAllocationInput("living", 3900),
                    JarAllocationInput("charity", 100)
                ),
                fixedExpenses = emptyList(),
                incomes = emptyList(),
                expenses = emptyList()
            )
        )
    }
}
