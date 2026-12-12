package com.ledger.app.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.ledger.app.data.local.SeedData
import com.ledger.app.util.TimeUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AppSettings(
    val deviceId: String,
    val serverUrl: String,
    val pairingToken: String,
    val lastSyncedAt: String?,
    val lastSyncStatus: String,
    val lastUsedCategoryId: String,
    val autoSyncOnResume: Boolean
)

class PreferencesManager(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("ledger_prefs", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun loadSettings(): AppSettings {
        var deviceId = prefs.getString(KEY_DEVICE_ID, null)
        if (deviceId.isNullOrBlank()) {
            deviceId = TimeUtils.newUuid()
            prefs.edit().putString(KEY_DEVICE_ID, deviceId).apply()
        }
        return AppSettings(
            deviceId = deviceId,
            serverUrl = prefs.getString(KEY_SERVER_URL, "") ?: "",
            pairingToken = prefs.getString(KEY_PAIRING_TOKEN, "") ?: "",
            lastSyncedAt = prefs.getString(KEY_LAST_SYNCED_AT, null),
            lastSyncStatus = prefs.getString(KEY_LAST_SYNC_STATUS, "尚未同步") ?: "尚未同步",
            lastUsedCategoryId = prefs.getString(KEY_LAST_CATEGORY_ID, SeedData.CATEGORY_FOOD)
                ?: SeedData.CATEGORY_FOOD,
            autoSyncOnResume = prefs.getBoolean(KEY_AUTO_SYNC_ON_RESUME, true)
        )
    }

    fun updateConnection(serverUrl: String, pairingToken: String) {
        val normalizedUrl = serverUrl.trim().trimEnd('/')
        val normalizedToken = pairingToken.trim()
        prefs.edit()
            .putString(KEY_SERVER_URL, normalizedUrl)
            .putString(KEY_PAIRING_TOKEN, normalizedToken)
            .apply()
        _settings.value = loadSettings()
    }

    fun updateSyncResult(lastSyncedAt: String?, status: String) {
        prefs.edit().apply {
            if (lastSyncedAt != null) {
                putString(KEY_LAST_SYNCED_AT, lastSyncedAt)
            }
            putString(KEY_LAST_SYNC_STATUS, status)
        }.apply()
        _settings.value = loadSettings()
    }

    fun updateSyncStatusOnly(status: String) {
        prefs.edit().putString(KEY_LAST_SYNC_STATUS, status).apply()
        _settings.value = loadSettings()
    }

    fun updateLastUsedCategory(categoryId: String) {
        prefs.edit().putString(KEY_LAST_CATEGORY_ID, categoryId).apply()
        _settings.value = loadSettings()
    }

    fun getLastExpenseDate(): String? = prefs.getString(KEY_LAST_EXPENSE_DATE, null)

    fun getLastIncomeDate(): String? = prefs.getString(KEY_LAST_INCOME_DATE, null)

    fun updateLastExpenseDate(date: String) {
        prefs.edit().putString(KEY_LAST_EXPENSE_DATE, date).apply()
    }

    fun updateLastIncomeDate(date: String) {
        prefs.edit().putString(KEY_LAST_INCOME_DATE, date).apply()
    }

    fun updateAutoSyncOnResume(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SYNC_ON_RESUME, enabled).apply()
        _settings.value = loadSettings()
    }

    companion object {
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_PAIRING_TOKEN = "pairing_token"
        private const val KEY_LAST_SYNCED_AT = "last_synced_at"
        private const val KEY_LAST_SYNC_STATUS = "last_sync_status"
        private const val KEY_LAST_CATEGORY_ID = "last_category_id"
        private const val KEY_LAST_EXPENSE_DATE = "last_expense_date"
        private const val KEY_LAST_INCOME_DATE = "last_income_date"
        private const val KEY_AUTO_SYNC_ON_RESUME = "auto_sync_on_resume"
    }
}
