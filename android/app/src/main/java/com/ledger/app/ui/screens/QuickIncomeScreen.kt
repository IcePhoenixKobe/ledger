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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ledger.app.ui.components.MonthRestrictedDatePickerField
import com.ledger.app.ui.theme.PositiveGreen
import com.ledger.app.util.FormatUtils
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickIncomeScreen(
    year: Int,
    month: Int,
    loadSuggestedDate: suspend () -> String,
    onSaveIncome: suspend (receivedOn: String, title: String, amount: Int) -> Result<Unit>,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()

    var dateText by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var amountText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var savedBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(year, month) {
        dateText = loadSuggestedDate()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("記一筆收入（${year} 年 ${month} 月）") },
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

            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    errorMessage = null
                },
                label = { Text("項目（例如：薪資、補助、股息）") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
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
                        onSaveIncome(dateText, capturedTitle, amount)
                            .onSuccess {
                                savedBanner = "已儲存收入：$capturedTitle (${FormatUtils.formatMoney(amount)} 元)"
                                title = ""
                                amountText = ""
                                errorMessage = null
                            }
                            .onFailure { err ->
                                savedBanner = null
                                errorMessage = err.message ?: "儲存失敗"
                            }
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("儲存收入")
            }
        }
    }
}
