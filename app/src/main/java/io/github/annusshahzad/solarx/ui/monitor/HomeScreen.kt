package io.github.annusshahzad.solarx.ui.monitor

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.annusshahzad.solarx.R
import io.github.annusshahzad.solarx.ui.theme.LocalSolarXColors

private enum class Tab(@StringRes val label: Int) {
    Dashboard(R.string.tab_dashboard),
    History(R.string.tab_history),
    Details(R.string.tab_details),
    Settings(R.string.tab_settings),
}

@Composable
fun HomeRoute(
    onChangeInverter: () -> Unit,
    viewModel: MonitorViewModel = viewModel(factory = MonitorViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.Dashboard) }
    var historySection by rememberSaveable { mutableStateOf(HistorySection.POWER) }
    var detailsSection by rememberSaveable { mutableStateOf<String?>(null) }
    val extended = LocalSolarXColors.current
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* alerts no-op when notifications are disabled */ }

    BackHandler(enabled = tab != Tab.Dashboard) { tab = Tab.Dashboard }

    Scaffold(
        containerColor = extended.canvas,
        bottomBar = {
            Column {
                HorizontalDivider(thickness = 1.dp, color = extended.hairline)
                NavigationBar(
                    containerColor = extended.surfaceElevated,
                    tonalElevation = 0.dp,
                ) {
                    Tab.entries.forEach { item ->
                        NavigationBarItem(
                            selected = tab == item,
                            onClick = { tab = item },
                            icon = { Icon(item.icon(), contentDescription = null) },
                            label = {
                                Text(
                                    text = stringResource(item.label),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                unselectedIconColor = extended.mutedText,
                                unselectedTextColor = extended.mutedText,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        when (tab) {
            Tab.Dashboard -> DashboardScreen(
                state = state,
                contentPadding = padding,
                onOpenAlarms = {
                    historySection = HistorySection.ALARMS
                    tab = Tab.History
                    viewModel.loadAlarmHistory()
                },
                onOpenSettings = { tab = Tab.Settings },
                onNodeClick = { node ->
                    detailsSection = when (node) {
                        FlowNode.SOLAR -> "pv"
                        FlowNode.BATTERY -> "battery"
                        FlowNode.GRID -> "grid"
                        FlowNode.HOME -> "device"
                    }
                    tab = Tab.Details
                },
                onReauthenticate = onChangeInverter,
            )
            Tab.History -> HistoryScreen(
                state = state,
                selectedSection = historySection,
                onSelectSection = { section ->
                    historySection = section
                    if (section == HistorySection.ALARMS && state.alarmHistory.isEmpty() && !state.isLoadingAlarms) {
                        viewModel.loadAlarmHistory()
                    }
                },
                onFetchAlarms = viewModel::loadAlarmHistory,
                contentPadding = padding,
            )
            Tab.Details -> DetailsScreen(
                state = state,
                contentPadding = padding,
                targetSection = detailsSection,
                onTargetConsumed = { detailsSection = null },
                onReauthenticate = onChangeInverter,
            )
            Tab.Settings -> SettingsScreen(
                state = state,
                onAlertEnabledChange = viewModel::setGridAlertEnabled,
                onThresholdChange = viewModel::setGridAlertThreshold,
                onPollIntervalSubmit = viewModel::trySetPollIntervalMs,
                onThemeModeChange = viewModel::setThemeMode,
                onClearHistory = viewModel::clearLocalHistory,
                onChangeInverter = onChangeInverter,
                contentPadding = padding,
                onEnsureNotificationPermission = {
                    if (Build.VERSION.SDK_INT >= 33) {
                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
            )
        }
    }
}

@Composable
private fun Tab.icon(): ImageVector = when (this) {
    Tab.Dashboard -> ImageVector.vectorResource(R.drawable.baseline_dashboard_24)
    Tab.History -> ImageVector.vectorResource(R.drawable.ic_tab_history)
    Tab.Details -> ImageVector.vectorResource(R.drawable.baseline_info_24)
    Tab.Settings -> ImageVector.vectorResource(R.drawable.baseline_settings_24)
}
