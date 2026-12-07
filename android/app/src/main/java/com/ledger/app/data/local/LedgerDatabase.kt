package com.ledger.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.ledger.app.data.local.dao.EntryDao
import com.ledger.app.data.local.dao.MasterDataDao
import com.ledger.app.data.local.dao.MonthDao
import com.ledger.app.data.local.entity.CategoryEntity
import com.ledger.app.data.local.entity.ExpenseEntryEntity
import com.ledger.app.data.local.entity.FixedExpenseTemplateEntity
import com.ledger.app.data.local.entity.IncomeEntryEntity
import com.ledger.app.data.local.entity.JarAllocationEntity
import com.ledger.app.data.local.entity.JarEntity
import com.ledger.app.data.local.entity.MonthEntity
import com.ledger.app.data.local.entity.MonthFixedExpenseEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        JarEntity::class,
        CategoryEntity::class,
        FixedExpenseTemplateEntity::class,
        MonthEntity::class,
        JarAllocationEntity::class,
        MonthFixedExpenseEntity::class,
        ExpenseEntryEntity::class,
        IncomeEntryEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun masterDataDao(): MasterDataDao
    abstract fun monthDao(): MonthDao
    abstract fun entryDao(): EntryDao

    suspend fun ensureSeedData() {
        val dao = masterDataDao()
        if (dao.getJars().isEmpty()) {
            dao.upsertJars(SeedData.defaultJars)
        }
        if (dao.getCategories().isEmpty()) {
            dao.upsertCategories(SeedData.defaultCategories)
        }
        if (dao.getAllTemplatesForSync().isEmpty()) {
            dao.upsertTemplates(SeedData.defaultFixedExpenseTemplates)
        }
    }

    companion object {
        @Volatile
        private var instance: LedgerDatabase? = null

        fun getInstance(context: Context): LedgerDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext).also { instance = it }
            }
        }

        private fun buildDatabase(appContext: Context): LedgerDatabase {
            lateinit var db: LedgerDatabase
            db = Room.databaseBuilder(
                appContext,
                LedgerDatabase::class.java,
                "ledger.sqlite"
            )
                .addCallback(object : Callback() {
                    override fun onCreate(supportDb: SupportSQLiteDatabase) {
                        super.onCreate(supportDb)
                        CoroutineScope(Dispatchers.IO).launch {
                            db.ensureSeedData()
                        }
                    }
                })
                .build()
            return db
        }
    }
}
