package com.ledger.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ledger.app.data.local.entity.CategoryEntity
import com.ledger.app.ui.components.MonthRestrictedDatePickerField
import com.ledger.app.ui.theme.PositiveGreen
import com.ledger.app.util.FormatUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickExpenseScreen(
    year: Int,
    month: Int,
    categories: List<CategoryEntity>,
    initialCategoryId: String,
    loadSuggestedDate: suspend () -> String,
    onSaveExpense: suspend (spentOn: String, categoryId: String, title: String, amount: Int) -> Result<Unit>,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val titleFocusRequester = remember { FocusRequester() }

    var dateText by remember { mutableStateOf("") }
    var selectedCategoryId by remember(initialCategoryId, categories) {
        val valid = categories.firstOrNull { it.id == initialCategoryId } ?: categories.firstOrNull()
        mutableStateOf(valid?.id ?: initialCategoryId)
    }
    var categoryExpanded by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var savedBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(year, month) {
        dateText = loadSuggestedDate()
    }

    val selectedCategoryName = categories.firstOrNull { it.id == selectedCategoryId }?.name ?: ""

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("記一筆支出（${year} 年 ${month} 月）") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (dateText.isNotBlank()) {
                MonthRestrictedDatePickerField(
                    label = "日期",
                    selectedDate = dateText,
                    year = year,
                    month = month,
                    onDateSelected = { dateText = it }
                )
            }

            ExposedDropdownMenuBox(
                expanded = categoryExpanded,
                onExpandedChange = { categoryExpanded = !categoryExpanded }
            ) {
                OutlinedTextField(
                    value = selectedCategoryName,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("類別") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = categoryExpanded) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                )
                ExposedDropdownMenu(
                    expanded = categoryExpanded,
                    onDismissRequest = { categoryExpanded = false }
                ) {
                    categories.forEach { cat ->
                        DropdownMenuItem(
                            text = { Text(cat.name) },
                            onClick = {
                                selectedCategoryId = cat.id
                                categoryExpanded = false
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    errorMessage = null
                },
                label = { Text("項目（例如：早餐、午餐、車票）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(titleFocusRequester)
            )

            OutlinedTextField(
                value = amountText,
                onValueChange = { input ->
                    amountText = input.filter { it.isDigit() }
                    errorMessage = null
                },
                label = { Text("金額（新台幣整數元）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (errorMessage != null) {
                Text(
                    text = errorMessage!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            if (savedBanner != null) {
                Text(
                    text = savedBanner!!,
                    color = PositiveGreen,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Button(
                onClick = {
                    val amount = amountText.toIntOrNull()
                    if (title.trim().isEmpty()) {
                        errorMessage = "請輸入項目名稱"
                        return@Button
                    }
                    if (amount == null || amount <= 0) {
                        errorMessage = "金額必須為大於 0 的整數"
                        return@Button
                    }
                    val capturedTitle = title.trim()
                    scope.launch {
                        onSaveExpense(dateText, selectedCategoryId, capturedTitle, amount)
                            .onSuccess {
                                savedBanner = "已儲存：$selectedCategoryName - $capturedTitle (${FormatUtils.formatMoney(amount)} 元)"
                                title = ""
                                amountText = ""
                                errorMessage = null
                                runCatching { titleFocusRequester.requestFocus() }
                            }
                            .onFailure { err ->
                                savedBanner = null
                                errorMessage = err.message ?: "儲存失敗"
                            }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("儲存（留在此頁繼續記）")
            }
        }
    }
}
