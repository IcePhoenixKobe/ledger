package com.ledger.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ledger.app.data.local.entity.MonthFixedExpenseEntity
import com.ledger.app.ui.components.ConfirmDeleteDialog
import com.ledger.app.ui.theme.NegativeRed
import com.ledger.app.ui.theme.PositiveGreen
import com.ledger.app.util.FormatUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixedExpensesScreen(
    year: Int,
    month: Int,
    items: List<MonthFixedExpenseEntity>,
    onAdd: suspend (name: String, budget: Int, actual: Int) -> Result<Unit>,
    onUpdate: suspend (id: String, name: String, budget: Int, actual: Int) -> Result<Unit>,
    onMove: (id: String, direction: Int) -> Unit,
    onDelete: (id: String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var showAddDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<MonthFixedExpenseEntity?>(null) }
    var deletingItem by remember { mutableStateOf<MonthFixedExpenseEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("固定支出（${year} 年 ${month} 月）") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "新增固定支出")
            }
        }
    ) { innerPadding ->
        if (items.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("本月尚無固定支出項目", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    val balance = item.budgetAmount - item.actualAmount
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Row {
                                    IconButton(
                                        onClick = { onMove(item.id, -1) },
                                        enabled = index > 0
                                    ) {
                                        Icon(Icons.Default.ArrowUpward, contentDescription = "上移")
                                    }
                                    IconButton(
                                        onClick = { onMove(item.id, 1) },
                                        enabled = index < items.lastIndex
                                    ) {
                                        Icon(Icons.Default.ArrowDownward, contentDescription = "下移")
                                    }
                                    IconButton(onClick = { editingItem = item }) {
                                        Icon(Icons.Default.Edit, contentDescription = "編輯")
                                    }
                                    IconButton(onClick = { deletingItem = item }) {
                                        Icon(Icons.Default.Delete, contentDescription = "刪除")
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("預計：${FormatUtils.formatMoney(item.budgetAmount)}")
                                Text("實際：${FormatUtils.formatMoney(item.actualAmount)}")
                                Text(
                                    text = "結餘：${FormatUtils.formatMoney(balance)}",
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (balance >= 0) PositiveGreen else NegativeRed
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        FixedExpenseFormDialog(
            title = "新增本月固定支出",
            initialName = "",
            initialBudget = "0",
            initialActual = "0",
            onDismiss = { showAddDialog = false },
            onSaveSuspending = onAdd,
            onDone = { showAddDialog = false }
        )
    }

    editingItem?.let { item ->
        FixedExpenseFormDialog(
            title = "修改固定支出",
            initialName = item.name,
            initialBudget = item.budgetAmount.toString(),
            initialActual = item.actualAmount.toString(),
            onDismiss = { editingItem = null },
            onSaveSuspending = { name, budget, actual ->
                onUpdate(item.id, name, budget, actual)
            },
            onDone = { editingItem = null }
        )
    }

    deletingItem?.let { item ->
        ConfirmDeleteDialog(
            title = "刪除固定支出",
            message = "確定要從本月刪除「${item.name}」嗎？（不會影響範本或其他月份）",
            onDismiss = { deletingItem = null },
            onConfirm = {
                onDelete(item.id)
                deletingItem = null
            }
        )
    }
}

@Composable
private fun FixedExpenseFormDialog(
    title: String,
    initialName: String,
    initialBudget: String,
    initialActual: String,
    onDismiss: () -> Unit,
    onSaveSuspending: suspend (String, Int, Int) -> Result<Unit>,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initialName) }
    var budgetText by remember { mutableStateOf(initialBudget) }
    var actualText by remember { mutableStateOf(initialActual) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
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
                        budgetText = it.filter { c -> c.isDigit() }
                        errorText = null
                    },
                    label = { Text("預計金額（≥ 0）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = actualText,
                    onValueChange = {
                        actualText = it.filter { c -> c.isDigit() }
                        errorText = null
                    },
                    label = { Text("實際金額（≥ 0）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val budget = budgetText.toIntOrNull()
                    val actual = actualText.toIntOrNull()
                    if (name.trim().isEmpty()) {
                        errorText = "請輸入名稱"
                        return@Button
                    }
                    if (budget == null || budget < 0 || actual == null || actual < 0) {
                        errorText = "預計與實際金額必須為 ≥ 0 的整數"
                        return@Button
                    }
                    scope.launch {
                        onSaveSuspending(name.trim(), budget, actual)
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
