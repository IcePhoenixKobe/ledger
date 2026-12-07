package com.ledger.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.ledger.app.ui.LedgerViewModel
import com.ledger.app.ui.components.MonthSwitcherBar
import com.ledger.app.ui.screens.EntriesScreen
import com.ledger.app.ui.screens.FixedExpensesScreen
import com.ledger.app.ui.screens.HomeScreen
import com.ledger.app.ui.screens.QuickExpenseScreen
import com.ledger.app.ui.screens.QuickIncomeScreen
import com.ledger.app.ui.screens.SettingsScreen
import com.ledger.app.ui.screens.SummaryScreen
import com.ledger.app.ui.theme.LedgerTheme

private object Routes {
    const val HOME = "home"
    const val ENTRIES = "entries"
    const val SUMMARY = "summary"
    const val SETTINGS = "settings"
    const val QUICK_EXPENSE = "quick_expense"
    const val QUICK_INCOME = "quick_income"
    const val FIXED_EXPENSES = "fixed_expenses"
}

class MainActivity : ComponentActivity() {
    private val viewModel: LedgerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LedgerTheme {
                LedgerAppRoot(viewModel)
            }
        }
    }
}

@Composable
private fun LedgerAppRoot(viewModel: LedgerViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    val selectedYearMonth by viewModel.selectedYearMonth.collectAsStateWithLifecycle()
    val months by viewModel.months.collectAsStateWithLifecycle()
    val currentMonth by viewModel.currentMonth.collectAsStateWithLifecycle()
    val monthOverview by viewModel.monthOverview.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val jars by viewModel.jars.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val expenses by viewModel.expenses.collectAsStateWithLifecycle()
    val incomes by viewModel.incomes.collectAsStateWithLifecycle()
    val fixedExpenses by viewModel.fixedExpenses.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanningServers.collectAsStateWithLifecycle()
    val discoveredServers by viewModel.discoveredServers.collectAsStateWithLifecycle()
    val nsdError by viewModel.nsdError.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.toastMessages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.tryAutoSyncOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Routes.HOME

    val showBottomBar = currentRoute in setOf(
        Routes.HOME,
        Routes.ENTRIES,
        Routes.SUMMARY,
        Routes.SETTINGS
    )
    val showMonthBar = currentRoute in setOf(
        Routes.HOME,
        Routes.ENTRIES,
        Routes.SUMMARY
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    NavigationBarItem(
                        selected = currentRoute == Routes.HOME,
                        onClick = {
                            navController.navigate(Routes.HOME) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.EditNote, contentDescription = "記帳") },
                        label = { Text("記帳") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.ENTRIES,
                        onClick = {
                            navController.navigate(Routes.ENTRIES) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = "明細") },
                        label = { Text("明細") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.SUMMARY,
                        onClick = {
                            navController.navigate(Routes.SUMMARY) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.BarChart, contentDescription = "月結") },
                        label = { Text("月結") }
                    )
                    NavigationBarItem(
                        selected = currentRoute == Routes.SETTINGS,
                        onClick = {
                            navController.navigate(Routes.SETTINGS) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "設定") },
                        label = { Text("設定") }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            if (showMonthBar) {
                MonthSwitcherBar(
                    selectedYear = selectedYearMonth.first,
                    selectedMonth = selectedYearMonth.second,
                    monthExists = currentMonth != null,
                    months = months,
                    syncState = syncState,
                    onSelectMonth = { y, m -> viewModel.selectYearMonth(y, m) },
                    onCreateMonth = { y, m -> viewModel.createAndSelectMonth(y, m) },
                    onSyncClick = { viewModel.syncNow() }
                )
            }

            NavHost(
                navController = navController,
                startDestination = Routes.HOME
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        selectedYear = selectedYearMonth.first,
                        selectedMonth = selectedYearMonth.second,
                        overview = monthOverview,
                        onCreateMonth = {
                            viewModel.createAndSelectMonth(
                                selectedYearMonth.first,
                                selectedYearMonth.second
                            )
                        },
                        onOpenQuickExpense = { navController.navigate(Routes.QUICK_EXPENSE) },
                        onOpenQuickIncome = { navController.navigate(Routes.QUICK_INCOME) },
                        onOpenFixedExpenses = { navController.navigate(Routes.FIXED_EXPENSES) }
                    )
                }

                composable(Routes.QUICK_EXPENSE) {
                    QuickExpenseScreen(
                        year = selectedYearMonth.first,
                        month = selectedYearMonth.second,
                        categories = categories,
                        initialCategoryId = settings.lastUsedCategoryId,
                        loadSuggestedDate = { viewModel.getSuggestedExpenseDate() },
                        onSaveExpense = { spentOn, catId, title, amount ->
                            viewModel.addExpense(spentOn, catId, title, amount)
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.QUICK_INCOME) {
                    QuickIncomeScreen(
                        year = selectedYearMonth.first,
                        month = selectedYearMonth.second,
                        loadSuggestedDate = { viewModel.getSuggestedIncomeDate() },
                        onSaveIncome = { receivedOn, title, amount ->
                            viewModel.addIncome(receivedOn, title, amount)
                        },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.FIXED_EXPENSES) {
                    FixedExpensesScreen(
                        year = selectedYearMonth.first,
                        month = selectedYearMonth.second,
                        items = fixedExpenses,
                        onAdd = { name, budget, actual ->
                            viewModel.addFixedExpense(name, budget, actual)
                        },
                        onUpdate = { id, name, budget, actual ->
                            viewModel.updateFixedExpense(id, name, budget, actual)
                        },
                        onMove = { id, dir -> viewModel.moveFixedExpense(id, dir) },
                        onDelete = { id -> viewModel.deleteFixedExpense(id) },
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(Routes.ENTRIES) {
                    EntriesScreen(
                        month = currentMonth,
                        categories = categories,
                        expenses = expenses,
                        incomes = incomes,
                        onUpdateExpense = { id, spentOn, catId, title, amount ->
                            viewModel.updateExpense(id, spentOn, catId, title, amount)
                        },
                        onDeleteExpense = { id -> viewModel.deleteExpense(id) },
                        onUpdateIncome = { id, receivedOn, title, amount ->
                            viewModel.updateIncome(id, receivedOn, title, amount)
                        },
                        onDeleteIncome = { id -> viewModel.deleteIncome(id) }
                    )
                }

                composable(Routes.SUMMARY) {
                    SummaryScreen(
                        overview = monthOverview,
                        onUpdateMonthSettings = { dreamActual, ratios ->
                            viewModel.updateMonthSettings(dreamActual, ratios)
                        }
                    )
                }

                composable(Routes.SETTINGS) {
                    SettingsScreen(
                        settings = settings,
                        syncState = syncState,
                        isScanning = isScanning,
                        discoveredServers = discoveredServers,
                        nsdError = nsdError,
                        jars = jars,
                        templates = templates,
                        onStartDiscovery = { viewModel.startServerDiscovery() },
                        onStopDiscovery = { viewModel.stopServerDiscovery() },
                        onSaveConnection = { url, token ->
                            viewModel.saveConnectionSettings(url, token)
                        },
                        onSyncNow = { viewModel.syncNow() },
                        onToggleAutoSync = { enabled -> viewModel.setAutoSyncOnResume(enabled) },
                        onUpdateDefaultJarRatios = { ratios ->
                            viewModel.updateDefaultJarRatios(ratios)
                        },
                        onAddTemplate = { name, budget ->
                            viewModel.addTemplate(name, budget)
                        },
                        onUpdateTemplate = { id, name, budget, active ->
                            viewModel.updateTemplate(id, name, budget, active)
                        },
                        onExportBackupUri = { uri -> viewModel.exportBackup(uri) }
                    )
                }
            }
        }
    }
}
