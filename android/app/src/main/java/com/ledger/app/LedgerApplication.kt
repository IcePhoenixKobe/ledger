package com.ledger.app

import android.app.Application
import com.ledger.app.data.local.LedgerDatabase
import com.ledger.app.data.preferences.PreferencesManager
import com.ledger.app.data.repository.LedgerRepository
import com.ledger.app.data.sync.BackupManager
import com.ledger.app.data.sync.SyncRepository

class LedgerApplication : Application() {
    val database: LedgerDatabase by lazy { LedgerDatabase.getInstance(this) }
    val preferencesManager: PreferencesManager by lazy { PreferencesManager(this) }
    val ledgerRepository: LedgerRepository by lazy { LedgerRepository(database) }
    val syncRepository: SyncRepository by lazy { SyncRepository(database, preferencesManager) }
    val backupManager: BackupManager by lazy { BackupManager(this, database) }
}
