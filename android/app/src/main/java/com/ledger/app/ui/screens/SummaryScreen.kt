package com.ledger.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ledger.app.data.repository.MonthOverview
import com.ledger.app.ui.theme.NegativeRed
import com.ledger.app.ui.theme.PositiveGreen
import com.ledger.app.util.FormatUtils
import kotlinx.coroutines.launch

@Composable
fun SummaryScreen(
    overview: MonthOverview?,
    onUpdateMonthSettings: suspend (dreamActual: Int, jarRatiosBp: Map<String, Int>) -> Result<Unit>
) {
    if (overview == null) {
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

    val summary = overview.summary
    var showMonthSettingsDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 三餐平均
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("三餐費用平均（本月 ${summary.daysInMonth} 天）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                KeyValueRow("餐飲日常支出合計", FormatUtils.formatMoney(summary.foodTotal))
                KeyValueRow("三餐費用每日平均", summary.dailyMealAvg)
                KeyValueRow("三餐費用每餐平均", summary.perMealAvg)
            }
        }

        // 2. 收入與固定支出
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("收入與固定支出", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                KeyValueRow("收入合計", FormatUtils.formatMoney(summary.incomeTotal), bold = true)
                HorizontalDivider()
                if (summary.fixedExpenses.isEmpty()) {
                    Text("本月無固定支出", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    summary.fixedExpenses.forEach { item ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.name, fontWeight = FontWeight.SemiBold)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("預計 ${FormatUtils.formatMoney(item.budgetAmount)}", style = MaterialTheme.typography.bodySmall)
                                Text("實際 ${FormatUtils.formatMoney(item.actualAmount)}", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = "結餘 ${FormatUtils.formatMoney(item.balance)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = balanceColor(item.balance)
                                )
                            }
                        }
                    }
                    HorizontalDivider()
                    KeyValueRow("固定支出預計合計", FormatUtils.formatMoney(summary.fixedBudgetTotal))
                    KeyValueRow("固定支出實際合計", FormatUtils.formatMoney(summary.fixedActualTotal))
                    KeyValueRow(
                        "固定支出結餘合計",
                        FormatUtils.formatMoney(summary.fixedBalanceTotal),
                        valueColor = balanceColor(summary.fixedBalanceTotal),
                        bold = true
                    )
                }
                HorizontalDivider()
                KeyValueRow("可分配金額", FormatUtils.formatMoney(summary.allocatable), bold = true)
                KeyValueRow("千元取整", FormatUtils.formatMoney(summary.floorThousand))
                KeyValueRow("千元零頭", FormatUtils.formatMoney(summary.remainder))
            }
        }

        // 3. 六個罐子
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("六個罐子", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = { showMonthSettingsDialog = true }) {
                        Icon(Icons.Default.Tune, contentDescription = null)
                        Text(" 修改夢想／比例")
                    }
                }
                summary.jars.forEach { jar ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${jar.name} (${FormatUtils.formatRatioBp(jar.ratioBp)})",
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "結餘 ${FormatUtils.formatMoney(jar.balance)}",
                                    fontWeight = FontWeight.Bold,
                                    color = balanceColor(jar.balance)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("分配 ${FormatUtils.formatMoney(jar.allocated)}", style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = if (jar.actualMode == "manual") {
                                        "實際(手填) ${FormatUtils.formatMoney(jar.actual)}"
                                    } else {
                                        "實際 ${FormatUtils.formatMoney(jar.actual)}"
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. 總餘與多存
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("結餘總覽", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                KeyValueRow("六罐結餘合計", FormatUtils.formatMoney(summary.jarBalanceTotal), valueColor = balanceColor(summary.jarBalanceTotal))
                KeyValueRow("總餘（零頭 + 六罐結餘）", FormatUtils.formatMoney(summary.totalRemainder), valueColor = balanceColor(summary.totalRemainder))
                HorizontalDivider()
                KeyValueRow(
                    label = "多存（固定結餘 + 總餘）",
                    value = FormatUtils.formatMoney(summary.extraSavings),
                    valueColor = balanceColor(summary.extraSavings),
                    bold = true
                )
            }
        }

        // 5. 日常支出類別加總
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("日常支出類別加總", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                summary.categoryTotals.forEach { cat ->
                    KeyValueRow(cat.name, FormatUtils.formatMoney(cat.total))
                }
                HorizontalDivider()
                KeyValueRow("日常支出合計", FormatUtils.formatMoney(summary.expenseTotal), bold = true)
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showMonthSettingsDialog) {
        MonthSettingsDialog(
            overview = overview,
            onDismiss = { showMonthSettingsDialog = false },
            onSave = onUpdateMonthSettings
        )
    }
}

@Composable
private fun MonthSettingsDialog(
    overview: MonthOverview,
    onDismiss: () -> Unit,
    onSave: suspend (Int, Map<String, Int>) -> Result<Unit>
) {
    val scope = rememberCoroutineScope()
    var dreamActualText by remember { mutableStateOf(overview.month.dreamActual.toString()) }
    val ratioInputs = remember(overview.summary.jars) {
        mutableStateMapOf<String, String>().apply {
            overview.summary.jars.forEach { put(it.jarId, it.ratioBp.toString()) }
        }
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    val currentSum = overview.summary.jars.sumOf { ratioInputs[it.jarId]?.toIntOrNull() ?: 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改 ${overview.month.year} 年 ${overview.month.month} 月設定") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = dreamActualText,
                    onValueChange = {
                        dreamActualText = it.filter { ch -> ch.isDigit() }
                        errorText = null
                    },
                    label = { Text("夢想基金實際花費（手填）") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                HorizontalDivider()
                Text(
                    text = "本月六罐比例（基點，100 = 1%，總和須為 10,000；目前：$currentSum）",
                    style = MaterialTheme.typography.labelMedium
                )
                overview.summary.jars.forEach { jar ->
                    OutlinedTextField(
                        value = ratioInputs[jar.jarId] ?: "0",
                        onValueChange = { input ->
                            ratioInputs[jar.jarId] = input.filter { ch -> ch.isDigit() }
                            errorText = null
                        },
                        label = { Text("${jar.name} (基點)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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
                    val dream = dreamActualText.toIntOrNull()
                    if (dream == null || dream < 0) {
                        errorText = "夢想基金實際花費不可為負數"
                        return@Button
                    }
                    val ratioMap = LinkedHashMap<String, Int>()
                    for (jar in overview.summary.jars) {
                        val v = ratioInputs[jar.jarId]?.toIntOrNull()
                        if (v == null || v !in 0..10_000) {
                            errorText = "${jar.name} 比例必須介於 0 到 10,000"
                            return@Button
                        }
                        ratioMap[jar.jarId] = v
                    }
                    scope.launch {
                        onSave(dream, ratioMap)
                            .onSuccess { onDismiss() }
                            .onFailure { errorText = it.message ?: "更新失敗" }
                    }
                }
            ) {
                Text("儲存並重算")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun KeyValueRow(
    label: String,
    value: String,
    valueColor: Color = Color.Unspecified,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = value,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = valueColor
        )
    }
}

private fun balanceColor(value: Long): Color = if (value >= 0) PositiveGreen else NegativeRed
