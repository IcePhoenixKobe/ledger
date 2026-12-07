package com.ledger.app.ui.screens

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ledger.app.data.repository.MonthOverview
import com.ledger.app.ui.theme.NegativeRed
import com.ledger.app.ui.theme.PositiveGreen
import com.ledger.app.util.FormatUtils

@Composable
fun HomeScreen(
    selectedYear: Int,
    selectedMonth: Int,
    overview: MonthOverview?,
    onCreateMonth: () -> Unit,
    onOpenQuickExpense: () -> Unit,
    onOpenQuickIncome: () -> Unit,
    onOpenFixedExpenses: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (overview == null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                )
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "${selectedYear} 年 ${selectedMonth} 月尚未建立",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "建立月份後即可離線記帳，系統會自動帶入上個月或範本的固定支出與六罐預設比例。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = onCreateMonth,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.AddCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("建立 ${selectedYear} 年 ${selectedMonth} 月")
                    }
                }
            }
            return
        }

        val summary = overview.summary
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${summary.year} 年 ${summary.month} 月概覽",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                SummaryMetricRow("收入合計", FormatUtils.formatMoney(summary.incomeTotal))
                SummaryMetricRow("日常支出合計", FormatUtils.formatMoney(summary.expenseTotal))
                SummaryMetricRow("固定支出預計合計", FormatUtils.formatMoney(summary.fixedBudgetTotal))
                HorizontalDivider()
                SummaryMetricRow(
                    label = "多存",
                    value = FormatUtils.formatMoney(summary.extraSavings),
                    valueColor = if (summary.extraSavings >= 0) PositiveGreen else NegativeRed,
                    bold = true
                )
            }
        }

        Text(
            text = "快速記帳與管理",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        ActionEntryCard(
            icon = Icons.Default.ShoppingCart,
            title = "記一筆支出",
            subtitle = "餐飲、生活、交通等九類日常支出（離線即時重算）",
            onClick = onOpenQuickExpense
        )

        ActionEntryCard(
            icon = Icons.Default.AttachMoney,
            title = "記一筆收入",
            subtitle = "薪資、補助、投資入帳等收入明細",
            onClick = onOpenQuickIncome
        )

        ActionEntryCard(
            icon = Icons.AutoMirrored.Filled.ReceiptLong,
            title = "管理固定支出",
            subtitle = "孝親費、就學貸款與本月固定支出預計／實際金額",
            onClick = onOpenFixedExpenses
        )

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SummaryMetricRow(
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
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal
        )
        Text(
            text = value,
            style = if (bold) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
    }
}

@Composable
private fun ActionEntryCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
