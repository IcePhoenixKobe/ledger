package com.ledger.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ledger.app.BuildConfig
import com.ledger.app.data.local.entity.FixedExpenseTemplateEntity
import com.ledger.app.data.local.entity.JarEntity
import com.ledger.app.data.preferences.AppSettings
import com.ledger.app.data.sync.DiscoveredServer
import com.ledger.app.data.sync.SyncUiState
import com.ledger.app.ui.theme.NegativeRed
import com.ledger.app.ui.theme.PositiveGreen
import com.ledger.app.util.FormatUtils
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun SettingsScreen(
    settings: AppSettings,
    syncState: SyncUiState,
    isScanning: Boolean,
    discoveredServers: List<DiscoveredServer>,
    nsdError: String?,
    jars: List<JarEntity>,
    templates: List<FixedExpenseTemplateEntity>,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onSaveConnection: (serverUrl: String, pairingToken: String) -> Unit,
    onSyncNow: () -> Unit,
    onToggleAutoSync: (Boolean) -> Unit,
    onUpdateDefaultJarRatios: suspend (Map<String, Int>) -> Result<Unit>,
    onAddTemplate: suspend (name: String, defaultBudget: Int) -> Result<Unit>,
    onUpdateTemplate: suspend (id: String, name: String, defaultBudget: Int, active: Boolean) -> Result<Unit>,
    onExportBackupUri: (android.net.Uri) -> Unit
) {
    var serverUrlInput by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var tokenInput by remember(settings.pairingToken) { mutableStateOf(settings.pairingToken) }
    var showDefaultJarsDialog by remember { mutableStateOf(false) }
    var showTemplatesDialog by remember { mutableStateOf(false) }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            onExportBackupUri(uri)
        }
    }

    DisposableEffect(Unit) {
        onDispose { onStopDiscovery() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. 區網連線設定
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("區網連線設定", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedTextField(
                    value = serverUrlInput,
                    onValueChange = { serverUrlInput = it },
                    label = { Text("電腦端 Server 位址（例如 http://192.168.1.10:8000）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = tokenInput,
                    onValueChange = { tokenInput = it.filter { ch -> ch.isDigit() }.take(6) },
                    label = { Text("6 位數配對碼") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { if (isScanning) onStopDiscovery() else onStartDiscovery() },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (isScanning) "停止搜尋" else "搜尋區網 Server")
                    }
                    Button(
                        onClick = { onSaveConnection(serverUrlInput, tokenInput) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("儲存設定")
                    }
                }
                if (nsdError != null) {
                    Text(nsdError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (discoveredServers.isNotEmpty()) {
                    HorizontalDivider()
                    Text("已發現的電腦端 Server（點擊套用）：", style = MaterialTheme.typography.labelMedium)
                    discoveredServers.forEach { srv ->
                        ListItem(
                            headlineContent = { Text(srv.serviceName) },
                            supportingContent = { Text(srv.baseUrl) },
                            modifier = Modifier.clickable {
                                serverUrlInput = srv.baseUrl
                            }
                        )
                    }
                }
            }
        }

        // 2. 同步控制
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("同步控制", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("最後同步時間：${settings.lastSyncedAt ?: "尚未同步"}", style = MaterialTheme.typography.bodySmall)
                val statusColor = when (syncState) {
                    is SyncUiState.Success -> PositiveGreen
                    is SyncUiState.Error -> NegativeRed
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text("目前狀態：${settings.lastSyncStatus}", color = statusColor, style = MaterialTheme.typography.bodyMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("切回前景且連上區網時自動同步", modifier = Modifier.weight(1f))
                    Switch(
                        checked = settings.autoSyncOnResume,
                        onCheckedChange = onToggleAutoSync
                    )
                }
                Button(
                    onClick = {
                        onSaveConnection(serverUrlInput, tokenInput)
                        onSyncNow()
                    },
                    enabled = syncState !is SyncUiState.Syncing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (syncState is SyncUiState.Syncing) "同步中..." else "立即同步")
                }
            }
        }

        // 3. 主資料管理（同步時以手機端為準）
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("主資料管理（同步時以手機端為準）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedButton(
                    onClick = { showDefaultJarsDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("設定六罐預設比例")
                }
                OutlinedButton(
                    onClick = { showTemplatesDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("管理固定支出範本 (${templates.size})")
                }
            }
        }

        // 4. 本地備份
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("本地備份", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = "將手機本地完整帳本匯出為 JSON 備份檔，避免未同步前資料遺失。",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = {
                        val fileName = "ledger-backup-${LocalDate.now()}.json"
                        backupLauncher.launch(fileName)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Backup, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("匯出 JSON 帳本備份")
                }
            }
        }

        // 5. 說明資訊
        Text(
            text = "Ledger v${BuildConfig.VERSION_NAME} · 最低支援 Android 10 (API 29) · 離線優先雙向同步版",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
    }

    if (showDefaultJarsDialog) {
        DefaultJarRatiosDialog(
            jars = jars,
            onDismiss = { showDefaultJarsDialog = false },
            onSave = onUpdateDefaultJarRatios
        )
    }

    if (showTemplatesDialog) {
        TemplatesManagementDialog(
            templates = templates,
            onDismiss = { showTemplatesDialog = false },
            onAdd = onAddTemplate,
            onUpdate = onUpdateTemplate
        )
    }
}

@Composable
private fun DefaultJarRatiosDialog(
    jars: List<JarEntity>,
    onDismiss: () -> Unit,
    onSave: suspend (Map<String, Int>) -> Result<Unit>
) {
    val scope = rememberCoroutineScope()
    val ratioInputs = remember(jars) {
        mutableStateMapOf<String, String>().apply {
            jars.forEach { put(it.id, it.defaultRatioBp.toString()) }
        }
    }
    var errorText by remember { mutableStateOf<String?>(null) }
    val currentSum = jars.sumOf { ratioInputs[it.id]?.toIntOrNull() ?: 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("設定六罐預設比例") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "僅套用至之後新建立的月份（總和須為 10,000 基點；目前：$currentSum）",
                    style = MaterialTheme.typography.labelMedium
                )
                jars.forEach { jar ->
                    OutlinedTextField(
                        value = ratioInputs[jar.id] ?: "0",
                        onValueChange = { input ->
                            ratioInputs[jar.id] = input.filter { ch -> ch.isDigit() }
                            errorText = null
                        },
                        label = { Text("${jar.name} (基點)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (errorText != null) {
                    Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val map = LinkedHashMap<String, Int>()
                    for (jar in jars) {
                        val v = ratioInputs[jar.id]?.toIntOrNull()
                        if (v == null || v !in 0..10_000) {
                            errorText = "${jar.name} 必須介於 0 到 10,000"
                            return@Button
                        }
                        map[jar.id] = v
                    }
                    scope.launch {
                        onSave(map)
                            .onSuccess { onDismiss() }
                            .onFailure { errorText = it.message ?: "儲存失敗" }
                    }
                }
            ) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun TemplatesManagementDialog(
    templates: List<FixedExpenseTemplateEntity>,
    onDismiss: () -> Unit,
    onAdd: suspend (String, Int) -> Result<Unit>,
    onUpdate: suspend (String, String, Int, Boolean) -> Result<Unit>
) {
    var editing by remember { mutableStateOf<FixedExpenseTemplateEntity?>(null) }
    var showAdd by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("固定支出範本")
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = "新增範本")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                templates.forEach { tpl ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tpl.name, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = "預設 ${FormatUtils.formatMoney(tpl.defaultBudget)} · ${if (tpl.active == 1) "啟用中" else "已停用"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { editing = tpl }) {
                            Icon(Icons.Default.Edit, contentDescription = "編輯範本")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("關閉") }
        }
    )

    if (showAdd) {
        TemplateEditDialog(
            dialogTitle = "新增固定支出範本",
            initialName = "",
            initialBudget = "0",
            initialActive = true,
            onDismiss = { showAdd = false },
            onSave = { name, budget, _ ->
                onAdd(name, budget)
            },
            onDone = { showAdd = false }
        )
    }

    editing?.let { tpl ->
        TemplateEditDialog(
            dialogTitle = "修改固定支出範本",
            initialName = tpl.name,
            initialBudget = tpl.defaultBudget.toString(),
            initialActive = tpl.active == 1,
            onDismiss = { editing = null },
            onSave = { name, budget, active ->
                onUpdate(tpl.id, name, budget, active)
            },
            onDone = { editing = null }
        )
    }
}

@Composable
private fun TemplateEditDialog(
    dialogTitle: String,
    initialName: String,
    initialBudget: String,
    initialActive: Boolean,
    onDismiss: () -> Unit,
    onSave: suspend (String, Int, Boolean) -> Result<Unit>,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initialName) }
    var budgetText by remember { mutableStateOf(initialBudget) }
    var active by remember { mutableStateOf(initialActive) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorText = null
                    },
                    label = { Text("名稱") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = budgetText,
                    onValueChange = {
                        budgetText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("預設預計金額（≥ 0）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("啟用中（新月份自動帶入）")
                    Switch(checked = active, onCheckedChange = { active = it })
                }
                if (errorText != null) {
                    Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val budget = budgetText.toIntOrNull()
                    if (name.trim().isEmpty()) {
                        errorText = "請輸入名稱"
                        return@Button
                    }
                    if (budget == null || budget < 0) {
                        errorText = "預設預計金額不可為負數"
                        return@Button
                    }
                    scope.launch {
                        onSave(name.trim(), budget, active)
                            .onSuccess { onDone() }
                            .onFailure { errorText = it.message ?: "儲存失敗" }
                    }
                }
            ) {
                Text("儲存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
