package com.ledger.app.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ledger.app.LedgerApplication
import com.ledger.app.data.local.entity.CategoryEntity
import com.ledger.app.data.local.entity.ExpenseEntryEntity
import com.ledger.app.data.local.entity.FixedExpenseTemplateEntity
import com.ledger.app.data.local.entity.IncomeEntryEntity
import com.ledger.app.data.local.entity.JarAllocationEntity
import com.ledger.app.data.local.entity.JarEntity
import com.ledger.app.data.local.entity.MonthEntity
import com.ledger.app.data.local.entity.MonthFixedExpenseEntity
import com.ledger.app.data.preferences.AppSettings
import com.ledger.app.data.repository.MonthOverview
import com.ledger.app.data.sync.DiscoveredServer
import com.ledger.app.data.sync.NsdDiscoveryHelper
import com.ledger.app.data.sync.SyncUiState
import com.ledger.app.util.TimeUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class LedgerViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LedgerApplication
    private val repo = app.ledgerRepository
    private val prefs = app.preferencesManager
    private val syncRepo = app.syncRepository
    private val backupManager = app.backupManager
    private val nsdHelper = NsdDiscoveryHelper(application)

    private val today = TimeUtils.todayLocal()
    private val _selectedYearMonth = MutableStateFlow(today.year to today.monthValue)
    val selectedYearMonth: StateFlow<Pair<Int, Int>> = _selectedYearMonth.asStateFlow()

    val settings: StateFlow<AppSettings> = prefs.settings
    val syncState: StateFlow<SyncUiState> = syncRepo.syncState

    val isScanningServers: StateFlow<Boolean> = nsdHelper.isScanning
    val discoveredServers: StateFlow<List<DiscoveredServer>> = nsdHelper.servers
    val nsdError: StateFlow<String?> = nsdHelper.errorMessage

    val jars: StateFlow<List<JarEntity>> = repo.observeJars()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<CategoryEntity>> = repo.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val templates: StateFlow<List<FixedExpenseTemplateEntity>> = repo.observeTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val months: StateFlow<List<MonthEntity>> = repo.observeActiveMonths()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val currentMonth: StateFlow<MonthEntity?> = combine(months, selectedYearMonth) { list, ym ->
        list.firstOrNull { it.year == ym.first && it.month == ym.second }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val monthOverview: StateFlow<MonthOverview?> = currentMonth.flatMapLatest { month ->
        repo.observeMonthOverview(month?.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val expenses: StateFlow<List<ExpenseEntryEntity>> = currentMonth.flatMapLatest { month ->
        if (month == null) flowOf(emptyList()) else repo.observeExpenses(month.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val incomes: StateFlow<List<IncomeEntryEntity>> = currentMonth.flatMapLatest { month ->
        if (month == null) flowOf(emptyList()) else repo.observeIncomes(month.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val fixedExpenses: StateFlow<List<MonthFixedExpenseEntity>> = currentMonth.flatMapLatest { month ->
        if (month == null) flowOf(emptyList()) else repo.observeFixedExpenses(month.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val jarAllocations: StateFlow<List<JarAllocationEntity>> = currentMonth.flatMapLatest { month ->
        if (month == null) flowOf(emptyList()) else repo.observeJarAllocations(month.id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _toastMessages = MutableSharedFlow<String>()
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
        }
    }

    fun selectYearMonth(year: Int, month: Int) {
        _selectedYearMonth.value = year to month
    }

    fun createAndSelectMonth(year: Int, month: Int) {
        viewModelScope.launch {
            runCatching {
                repo.createOrGetMonth(year, month)
            }.onSuccess {
                _selectedYearMonth.value = year to month
                _toastMessages.emit("已開啟 ${year} 年 ${month} 月")
            }.onFailure { err ->
                _toastMessages.emit(err.message ?: "建立月份失敗")
            }
        }
    }

    suspend fun getSuggestedExpenseDate(): String {
        val month = currentMonth.value ?: return TimeUtils.todayLocal().toString()
        prefs.getLastExpenseDate()?.takeIf {
            TimeUtils.isDateInYearMonth(it, month.year, month.month)
        }?.let { return it }
        return repo.getSuggestedDateForExpense(month)
    }

    suspend fun getSuggestedIncomeDate(): String {
        val month = currentMonth.value ?: return TimeUtils.todayLocal().toString()
        prefs.getLastIncomeDate()?.takeIf {
            TimeUtils.isDateInYearMonth(it, month.year, month.month)
        }?.let { return it }
        return repo.getSuggestedDateForIncome(month)
    }

    suspend fun addExpense(
        spentOn: String,
        categoryId: String,
        title: String,
        amount: Int
    ): Result<Unit> {
        val month = currentMonth.value
            ?: return Result.failure(IllegalStateException("請先建立該月份"))
        return runCatching {
            repo.addExpense(month.id, spentOn, categoryId, title, amount)
            prefs.updateLastExpenseDate(spentOn)
            prefs.updateLastUsedCategory(categoryId)
        }
    }

    suspend fun updateExpense(
        id: String,
        spentOn: String,
        categoryId: String,
        title: String,
        amount: Int
    ): Result<Unit> = runCatching {
        repo.updateExpense(id, spentOn, categoryId, title, amount)
    }

    fun deleteExpense(id: String) {
        viewModelScope.launch {
            runCatching { repo.deleteExpense(id) }
                .onSuccess { _toastMessages.emit("已刪除支出") }
                .onFailure { _toastMessages.emit(it.message ?: "刪除失敗") }
        }
    }

    suspend fun addIncome(
        receivedOn: String,
        title: String,
        amount: Int
    ): Result<Unit> {
        val month = currentMonth.value
            ?: return Result.failure(IllegalStateException("請先建立該月份"))
        return runCatching {
            repo.addIncome(month.id, receivedOn, title, amount)
            prefs.updateLastIncomeDate(receivedOn)
        }
    }

    suspend fun updateIncome(
        id: String,
        receivedOn: String,
        title: String,
        amount: Int
    ): Result<Unit> = runCatching {
        repo.updateIncome(id, receivedOn, title, amount)
    }

    fun deleteIncome(id: String) {
        viewModelScope.launch {
            runCatching { repo.deleteIncome(id) }
                .onSuccess { _toastMessages.emit("已刪除收入") }
                .onFailure { _toastMessages.emit(it.message ?: "刪除失敗") }
        }
    }

    suspend fun addFixedExpense(name: String, budgetAmount: Int, actualAmount: Int): Result<Unit> {
        val month = currentMonth.value
            ?: return Result.failure(IllegalStateException("請先建立該月份"))
        return runCatching {
            repo.addMonthFixedExpense(month.id, name, budgetAmount, actualAmount)
        }
    }

    suspend fun updateFixedExpense(
        id: String,
        name: String,
        budgetAmount: Int,
        actualAmount: Int
    ): Result<Unit> = runCatching {
        repo.updateMonthFixedExpense(id, name, budgetAmount, actualAmount)
    }

    fun moveFixedExpense(id: String, direction: Int) {
        viewModelScope.launch {
            runCatching { repo.moveMonthFixedExpense(id, direction) }
        }
    }

    fun deleteFixedExpense(id: String) {
        viewModelScope.launch {
            runCatching { repo.deleteMonthFixedExpense(id) }
                .onSuccess { _toastMessages.emit("已刪除固定支出") }
                .onFailure { _toastMessages.emit(it.message ?: "刪除失敗") }
        }
    }

    suspend fun updateMonthSettings(dreamActual: Int, jarRatiosBp: Map<String, Int>): Result<Unit> {
        val month = currentMonth.value
            ?: return Result.failure(IllegalStateException("請先建立該月份"))
        return runCatching {
            repo.updateMonthSettings(month.id, dreamActual, jarRatiosBp)
        }
    }

    suspend fun updateDefaultJarRatios(jarRatiosBp: Map<String, Int>): Result<Unit> = runCatching {
        repo.updateDefaultJarRatios(jarRatiosBp)
    }

    suspend fun addTemplate(name: String, defaultBudget: Int): Result<Unit> = runCatching {
        repo.addTemplate(name, defaultBudget)
    }

    suspend fun updateTemplate(
        id: String,
        name: String,
        defaultBudget: Int,
        active: Boolean
    ): Result<Unit> = runCatching {
        repo.updateTemplate(id, name, defaultBudget, active)
    }

    fun saveConnectionSettings(serverUrl: String, pairingToken: String) {
        prefs.updateConnection(serverUrl, pairingToken)
        viewModelScope.launch {
            _toastMessages.emit("已儲存區網連線設定")
        }
    }

    fun setAutoSyncOnResume(enabled: Boolean) {
        prefs.updateAutoSyncOnResume(enabled)
    }

    fun startServerDiscovery() {
        nsdHelper.startDiscovery()
    }

    fun stopServerDiscovery() {
        nsdHelper.stopDiscovery()
    }

    fun syncNow() {
        viewModelScope.launch {
            val result = syncRepo.syncNow()
            result.onSuccess {
                _toastMessages.emit("同步完成")
            }.onFailure { err ->
                _toastMessages.emit(err.message ?: "同步失敗")
            }
        }
    }

    fun tryAutoSyncOnResume() {
        val current = settings.value
        if (!current.autoSyncOnResume) return
        if (current.serverUrl.isBlank() || current.pairingToken.length != 6) return
        if (!isOnWifi()) return
        if (syncState.value is SyncUiState.Syncing) return
        viewModelScope.launch {
            syncRepo.syncNow()
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            backupManager.exportToUri(uri)
                .onSuccess { count ->
                    _toastMessages.emit("已匯出備份（共 $count 筆月與收支紀錄）")
                }
                .onFailure { err ->
                    _toastMessages.emit("匯出失敗：${err.message}")
                }
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    override fun onCleared() {
        super.onCleared()
        nsdHelper.stopDiscovery()
    }
}
