package com.ledger.app.ui.screens

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ledger.app.data.local.entity.CategoryEntity
import com.ledger.app.data.local.entity.ExpenseEntryEntity
import com.ledger.app.data.local.entity.IncomeEntryEntity
import com.ledger.app.data.local.entity.MonthEntity
import com.ledger.app.ui.components.ConfirmDeleteDialog
import com.ledger.app.ui.components.MonthRestrictedDatePickerField
import com.ledger.app.util.FormatUtils
import kotlinx.coroutines.launch

@Composable
fun EntriesScreen(
    month: MonthEntity?,
    categories: List<CategoryEntity>,
    expenses: List<ExpenseEntryEntity>,
    incomes: List<IncomeEntryEntity>,
    onUpdateExpense: suspend (id: String, spentOn: String, categoryId: String, title: String, amount: Int) -> Result<Unit>,
    onDeleteExpense: (String) -> Unit,
    onUpdateIncome: suspend (id: String, receivedOn: String, title: String, amount: Int) -> Result<Unit>,
    onDeleteIncome: (String) -> Unit
) {
    if (month == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("請先至「記帳」分頁建立該月份", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    var selectedSegment by remember { mutableIntStateOf(0) } // 0 = 日常支出, 1 = 收入
    val categoryMap = remember(categories) { categories.associateBy { it.id } }
    val expenseListState = rememberLazyListState()
    val incomeListState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val activeListState = if (selectedSegment == 0) expenseListState else incomeListState
    val activeItemCount = if (selectedSegment == 0) expenses.size else incomes.size
    val showScrollToBottom by remember(activeListState, activeItemCount) {
        derivedStateOf {
            activeItemCount > 0 && activeListState.canScrollForward
        }
    }

    var editingExpense by remember { mutableStateOf<ExpenseEntryEntity?>(null) }
    var deletingExpense by remember { mutableStateOf<ExpenseEntryEntity?>(null) }
    var editingIncome by remember { mutableStateOf<IncomeEntryEntity?>(null) }
    var deletingIncome by remember { mutableStateOf<IncomeEntryEntity?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedSegment == 0,
                onClick = { selectedSegment = 0 },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
            ) {
                Text("日常支出 (${expenses.size})")
            }
            SegmentedButton(
                selected = selectedSegment == 1,
                onClick = { selectedSegment = 1 },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
            ) {
                Text("收入 (${incomes.size})")
            }
        }

        Spacer(Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (selectedSegment == 0) {
                if (expenses.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("本月尚無日常支出", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        state = expenseListState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 72.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(expenses, key = { it.id }) { item ->
                            val catName = categoryMap[item.categoryId]?.name ?: item.categoryId
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${item.spentOn} · $catName",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = FormatUtils.formatMoney(item.amount),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        IconButton(onClick = { editingExpense = item }) {
                                            Icon(Icons.Default.Edit, contentDescription = "修改")
                                        }
                                        IconButton(onClick = { deletingExpense = item }) {
                                            Icon(Icons.Default.Delete, contentDescription = "刪除")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (incomes.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("本月尚無收入紀錄", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        state = incomeListState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 72.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(incomes, key = { it.id }) { item ->
                            Card(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.receivedOn,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = item.title,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = FormatUtils.formatMoney(item.amount),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        IconButton(onClick = { editingIncome = item }) {
                                            Icon(Icons.Default.Edit, contentDescription = "修改")
                                        }
                                        IconButton(onClick = { deletingIncome = item }) {
                                            Icon(Icons.Default.Delete, contentDescription = "刪除")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showScrollToBottom,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 8.dp, end = 4.dp)
            ) {
                SmallFloatingActionButton(
                    onClick = {
                        scope.launch {
                            if (activeItemCount > 0) {
                                activeListState.animateScrollToItem(activeItemCount - 1)
                            }
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Icon(
                        imageVector = Icons.Default.VerticalAlignBottom,
                        contentDescription = "捲動到最底部"
                    )
                }
            }
        }
    }

    editingExpense?.let { item ->
        EditExpenseDialog(
            year = month.year,
            month = month.month,
            categories = categories,
            expense = item,
            onDismiss = { editingExpense = null },
            onSave = { spentOn, catId, title, amount ->
                onUpdateExpense(item.id, spentOn, catId, title, amount)
            },
            onDone = { editingExpense = null }
        )
    }

    deletingExpense?.let { item ->
        ConfirmDeleteDialog(
            title = "刪除日常支出",
            message = "確定要刪除「${item.spentOn} ${item.title} (${FormatUtils.formatMoney(item.amount)} 元)」嗎？",
            onDismiss = { deletingExpense = null },
            onConfirm = {
                onDeleteExpense(item.id)
                deletingExpense = null
            }
        )
    }

    editingIncome?.let { item ->
        EditIncomeDialog(
            year = month.year,
            month = month.month,
            income = item,
            onDismiss = { editingIncome = null },
            onSave = { receivedOn, title, amount ->
                onUpdateIncome(item.id, receivedOn, title, amount)
            },
            onDone = { editingIncome = null }
        )
    }

    deletingIncome?.let { item ->
        ConfirmDeleteDialog(
            title = "刪除收入",
            message = "確定要刪除「${item.receivedOn} ${item.title} (${FormatUtils.formatMoney(item.amount)} 元)」嗎？",
            onDismiss = { deletingIncome = null },
            onConfirm = {
                onDeleteIncome(item.id)
                deletingIncome = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditExpenseDialog(
    year: Int,
    month: Int,
    categories: List<CategoryEntity>,
    expense: ExpenseEntryEntity,
    onDismiss: () -> Unit,
    onSave: suspend (String, String, String, Int) -> Result<Unit>,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var spentOn by remember { mutableStateOf(expense.spentOn) }
    var categoryId by remember { mutableStateOf(expense.categoryId) }
    var expanded by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf(expense.title) }
    var amountText by remember { mutableStateOf(expense.amount.toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val selectedCatName = categories.firstOrNull { it.id == categoryId }?.name ?: ""

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改日常支出") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MonthRestrictedDatePickerField(
                    label = "日期",
                    selectedDate = spentOn,
                    year = year,
                    month = month,
                    onDateSelected = {
                        spentOn = it
                        errorText = null
                    }
                )
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = !expanded }
                ) {
                    OutlinedTextField(
                        value = selectedCatName,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("類別") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        categories.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat.name) },
                                onClick = {
                                    categoryId = cat.id
                                    expanded = false
                                }
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        errorText = null
                    },
                    label = { Text("項目") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("金額") },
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
                    val amount = amountText.toIntOrNull()
                    if (title.trim().isEmpty()) {
                        errorText = "項目不可為空白"
                        return@Button
                    }
                    if (amount == null || amount <= 0) {
                        errorText = "金額必須大於 0"
                        return@Button
                    }
                    scope.launch {
                        onSave(spentOn, categoryId, title.trim(), amount)
                            .onSuccess { onDone() }
                            .onFailure { errorText = it.message ?: "修改失敗" }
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
private fun EditIncomeDialog(
    year: Int,
    month: Int,
    income: IncomeEntryEntity,
    onDismiss: () -> Unit,
    onSave: suspend (String, String, Int) -> Result<Unit>,
    onDone: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var receivedOn by remember { mutableStateOf(income.receivedOn) }
    var title by remember { mutableStateOf(income.title) }
    var amountText by remember { mutableStateOf(income.amount.toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改收入") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MonthRestrictedDatePickerField(
                    label = "日期",
                    selectedDate = receivedOn,
                    year = year,
                    month = month,
                    onDateSelected = {
                        receivedOn = it
                        errorText = null
                    }
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        errorText = null
                    },
                    label = { Text("項目") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = {
                        amountText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("金額") },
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
                    val amount = amountText.toIntOrNull()
                    if (title.trim().isEmpty()) {
                        errorText = "項目不可為空白"
                        return@Button
                    }
                    if (amount == null || amount <= 0) {
                        errorText = "金額必須大於 0"
                        return@Button
                    }
                    scope.launch {
                        onSave(receivedOn, title.trim(), amount)
                            .onSuccess { onDone() }
                            .onFailure { errorText = it.message ?: "修改失敗" }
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
