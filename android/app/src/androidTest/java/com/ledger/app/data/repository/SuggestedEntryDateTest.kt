package com.ledger.app.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ledger.app.data.local.LedgerDatabase
import com.ledger.app.data.local.SeedData
import com.ledger.app.data.local.entity.ExpenseEntryEntity
import com.ledger.app.data.local.entity.IncomeEntryEntity
import com.ledger.app.data.local.entity.MonthEntity
import com.ledger.app.util.TimeUtils
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class SuggestedEntryDateTest {
    private lateinit var database: LedgerDatabase
    private lateinit var repository: LedgerRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, LedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            database.masterDataDao().upsertJars(SeedData.defaultJars)
            database.masterDataDao().upsertCategories(SeedData.defaultCategories)
        }
        repository = LedgerRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun suggestedDateUsesMostRecentlyUpdatedActiveEntryPerType() = runBlocking {
        val month = month(2026, 5)
        database.monthDao().upsertMonth(month)
        database.entryDao().upsertExpense(expense("expense-old", month.id, "2026-05-30", "2026-05-01T10:00:00Z"))
        database.entryDao().upsertExpense(expense("expense-new", month.id, "2026-05-04", "2026-05-02T10:00:00Z"))
        database.entryDao().upsertIncome(income("income-old", month.id, "2026-05-29", "2026-05-01T11:00:00Z"))
        database.entryDao().upsertIncome(income("income-new", month.id, "2026-05-06", "2026-05-03T11:00:00Z"))

        assertEquals("2026-05-04", repository.getSuggestedDateForExpense(month))
        assertEquals("2026-05-06", repository.getSuggestedDateForIncome(month))
    }

    @Test
    fun deletedMostRecentEntryFallsBackToMostRecentlyUpdatedActiveEntry() = runBlocking {
        val month = month(2026, 5)
        database.monthDao().upsertMonth(month)
        database.entryDao().upsertExpense(expense("expense-old", month.id, "2026-05-30", "2026-05-01T10:00:00Z"))
        database.entryDao().upsertExpense(
            expense("expense-new", month.id, "2026-05-04", "2026-05-02T10:00:00Z")
                .copy(deletedAt = "2026-05-03T10:00:00Z")
        )

        assertEquals("2026-05-30", repository.getSuggestedDateForExpense(month))
    }

    @Test
    fun emptyMonthUsesTodayForCurrentMonthAndFirstForOtherMonths() = runBlocking {
        val today = TimeUtils.todayLocal()
        val currentMonth = month(today.year, today.monthValue)
        val otherMonth = month(2020, 1)
        database.monthDao().upsertMonths(listOf(currentMonth, otherMonth))

        assertEquals(today.toString(), repository.getSuggestedDateForExpense(currentMonth))
        assertEquals(today.toString(), repository.getSuggestedDateForIncome(currentMonth))
        assertEquals(LocalDate.of(2020, 1, 1).toString(), repository.getSuggestedDateForExpense(otherMonth))
        assertEquals(LocalDate.of(2020, 1, 1).toString(), repository.getSuggestedDateForIncome(otherMonth))
    }

    private fun month(year: Int, month: Int) = MonthEntity(
        id = "$year-$month",
        year = year,
        month = month,
        createdAt = "2026-01-01T00:00:00Z",
        updatedAt = "2026-01-01T00:00:00Z"
    )

    private fun expense(id: String, monthId: String, date: String, updatedAt: String) =
        ExpenseEntryEntity(
            id = id,
            monthId = monthId,
            spentOn = date,
            categoryId = SeedData.CATEGORY_FOOD,
            title = id,
            amount = 10,
            sortOrder = 1,
            updatedAt = updatedAt
        )

    private fun income(id: String, monthId: String, date: String, updatedAt: String) =
        IncomeEntryEntity(
            id = id,
            monthId = monthId,
            receivedOn = date,
            title = id,
            amount = 10,
            sortOrder = 1,
            updatedAt = updatedAt
        )
}
