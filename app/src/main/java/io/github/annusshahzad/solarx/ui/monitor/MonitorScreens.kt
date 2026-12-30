package io.github.annusshahzad.solarx.ui.monitor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.annusshahzad.solarx.R
import io.github.annusshahzad.solarx.data.InverterReading
import io.github.annusshahzad.solarx.data.InverterSnapshot
import io.github.annusshahzad.solarx.data.ModeCategory
import io.github.annusshahzad.solarx.data.ThirdDeviceTelemetry
import io.github.annusshahzad.solarx.ui.theme.LocalSolarXColors
import io.github.annusshahzad.solarx.ui.theme.MonoCodeStyle
import kotlin.math.abs

@Composable
fun DashboardScreen(
    state: MonitorUiState,
    contentPadding: PaddingValues,
    animate: Boolean = true,
    onOpenAlarms: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onNodeClick: (FlowNode) -> Unit = {},
    onReauthenticate: () -> Unit = {},
) {
    val extended = LocalSolarXColors.current
    var showThirdDeviceDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(extended.canvas)
            .padding(contentPadding),
    ) {
        StatusBanners(state = state, onReauthenticate = onReauthenticate)
        val snapshot = state.snapshot
        if (snapshot == null) {
            WaitingForData(Modifier.weight(1f))
            return@Column
        }

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val roomy = maxHeight >= EnergyFlowMinHeight + 230.dp
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (roomy) Modifier else Modifier.verticalScroll(rememberScrollState()))
                    .padding(horizontal = 18.dp),
            ) {
                Spacer(Modifier.height(10.dp))
                HomeHeader(
                    snapshot = snapshot,
                    hasActiveAlarms = snapshot.activeAlarms.isNotEmpty(),
                    onOpenAlarms = onOpenAlarms,
                    onOpenSettings = onOpenSettings,
                )

                Box(
                    modifier = Modifier
                        .then(if (roomy) Modifier.weight(1f) else Modifier.height(EnergyFlowMinHeight))
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    EnergyFlowDiagram(
                        snapshot = snapshot,
                        animate = animate,
                        onNodeClick = onNodeClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = EnergyFlowMinHeight, max = 420.dp)
                            .padding(vertical = 8.dp),
                    )
                }

                snapshot.thirdDevice?.let { third ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = extended.surfaceElevated,
                        border = BorderStroke(1.dp, extended.hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clickable { showThirdDeviceDialog = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.third_device_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = UnitFormatter.formatPower(third.totalPowerW).combined,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }

                YieldLedger(snapshot = snapshot)
                Spacer(Modifier.height(14.dp))
            }
        }

        if (showThirdDeviceDialog && snapshot.thirdDevice != null) {
            ThirdDeviceDialog(
                third = snapshot.thirdDevice,
                onDismiss = { showThirdDeviceDialog = false },
            )
        }
    }
}

@Composable
private fun HomeHeader(
    snapshot: InverterSnapshot,
    hasActiveAlarms: Boolean,
    onOpenAlarms: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val extended = LocalSolarXColors.current
    val (pillBg, pillText) = modePillColors(snapshot.modeCategory)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                Text(
                    text = snapshot.familyName.ifBlank { stringResource(R.string.home_title) },
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusDot(color = pillText)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = pillBg,
                    ) {
                        Text(
                            text = snapshot.runModeLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = pillText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Box {
                    IconButton(
                        onClick = onOpenAlarms,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_flow_alarm),
                            contentDescription = stringResource(R.string.cd_alarms),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(23.dp),
                        )
                    }
                    if (hasActiveAlarms) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 10.dp, end = 10.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.error),
                        )
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_flow_more),
                        contentDescription = stringResource(R.string.cd_more_settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(23.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = gridSummaryLine(snapshot),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        snapshot.battery?.socPercent?.let { soc ->
            val temp = snapshot.battery.temperatureC?.let { UnitFormatter.formatDecimal(it, 1) }
            Text(
                text = if (temp != null) {
                    stringResource(R.string.home_summary_battery, soc, temp)
                } else {
                    stringResource(R.string.home_summary_battery_soc, soc)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun gridSummaryLine(snapshot: InverterSnapshot): String {
    if (snapshot.isEps) {
        return stringResource(R.string.home_summary_eps)
    }
    val exchange = UnitFormatter.formatPower(abs(snapshot.displayedGridW)).combined
    return when {
        snapshot.displayedGridW > 0 -> stringResource(R.string.home_summary_export, exchange)
        snapshot.displayedGridW < 0 -> stringResource(R.string.home_summary_import, exchange)
        else -> stringResource(R.string.home_summary_balanced)
    }
}

@Composable
private fun YieldLedger(snapshot: InverterSnapshot) {
    val extended = LocalSolarXColors.current
    val today = UnitFormatter.formatEnergy(snapshot.yieldTodayKwh)
    val total = UnitFormatter.formatEnergy(snapshot.yieldTotalKwh)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = extended.surfaceElevated,
        border = BorderStroke(1.dp, extended.hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusDot(extended.solar)
                        Text(
                            text = stringResource(R.string.today_yield),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(today.value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(today.unit, style = MaterialTheme.typography.labelMedium, color = extended.mutedText, modifier = Modifier.padding(bottom = 2.dp))
                    }
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(48.dp)
                        .background(extended.hairline),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusDot(extended.grid)
                        Text(
                            text = stringResource(R.string.total_yield),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(total.value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(total.unit, style = MaterialTheme.typography.labelMedium, color = extended.mutedText, modifier = Modifier.padding(bottom = 2.dp))
                    }
                }
            }

            if (snapshot.feedInEnergyKwh > 0.0 || snapshot.consumeEnergyKwh > 0.0) {
                InstrumentDivider()
                val exported = UnitFormatter.formatEnergy(snapshot.feedInEnergyKwh)
                val consumed = UnitFormatter.formatEnergy(snapshot.consumeEnergyKwh)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "${stringResource(R.string.feed_in_energy)}: ${exported.combined}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "${stringResource(R.string.consume_energy)}: ${consumed.combined}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun DetailsScreen(
    state: MonitorUiState,
    contentPadding: PaddingValues,
    targetSection: String? = null,
    onTargetConsumed: () -> Unit = {},
    onReauthenticate: () -> Unit = {},
) {
    val extended = LocalSolarXColors.current
    val listState = rememberLazyListState()

    LaunchedEffect(targetSection, state.snapshot) {
        val index = when (targetSection) {
            "pv" -> 0
            "battery" -> 1
            "grid" -> 2
            "device" -> 4
            else -> null
        }
        if (index != null && state.snapshot != null) {
            listState.animateScrollToItem(index)
            onTargetConsumed()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(extended.canvas)
            .padding(contentPadding),
    ) {
        ScreenHeader(
            title = stringResource(R.string.details_title),
            subtitle = state.snapshot?.let {
                "${it.familyName} · Type ${it.inverterType} · ${it.protocolMode.displayName}"
            },
        )
        StatusBanners(state = state, onReauthenticate = onReauthenticate)

        val snapshot = state.snapshot
        if (snapshot == null) {
            WaitingForData(Modifier.weight(1f))
            return@Column
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "pv") {
                if (snapshot.hasPv) {
                    InstrumentSection(title = stringResource(R.string.section_pv)) {
                        Text(
                            text = UnitFormatter.formatPower(snapshot.solarW).combined,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.label_pv_total),
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.mutedText,
                        )
                        snapshot.pvStrings.forEach { pv ->
                            InstrumentDivider()
                            KeyValueRow(
                                label = stringResource(R.string.label_pv_string, pv.index),
                                value = "${UnitFormatter.formatPower(pv.powerW).combined}  (${UnitFormatter.formatDecimal(pv.voltageV)} V · ${UnitFormatter.formatDecimal(pv.currentA)} A)",
                            )
                        }
                    }
                }
            }
            item(key = "battery") {
                snapshot.battery?.let { bat ->
                    InstrumentSection(title = stringResource(R.string.section_battery)) {
                        val stateWord = when {
                            bat.powerW > 0 -> stringResource(R.string.label_battery_charging)
                            bat.powerW < 0 -> stringResource(R.string.label_battery_discharging)
                            else -> stringResource(R.string.label_battery_idle)
                        }
                        KeyValueRow(
                            label = stringResource(R.string.label_battery_power),
                            value = "${UnitFormatter.formatPower(bat.powerW).combined} · $stateWord",
                            bold = true,
                        )
                        bat.socPercent?.let { soc ->
                            InstrumentDivider()
                            Text(
                                text = stringResource(R.string.label_battery_soc),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LinearProgressIndicator(
                                progress = { soc.coerceIn(0, 100) / 100f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = extended.battery,
                                trackColor = extended.surfaceTonal,
                            )
                            Text(
                                text = "$soc%",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        bat.voltageV?.let { v ->
                            InstrumentDivider()
                            KeyValueRow(stringResource(R.string.label_battery_voltage), "${UnitFormatter.formatDecimal(v)} V")
                        }
                        bat.temperatureC?.let { t ->
                            InstrumentDivider()
                            KeyValueRow(stringResource(R.string.label_battery_temp), "${UnitFormatter.formatDecimal(t)} °C")
                        }
                        bat.secondPack?.let { p2 ->
                            InstrumentDivider()
                            val p2Summary = buildList {
                                p2.socPercent?.let { add("$it%") }
                                p2.powerW?.let { add(UnitFormatter.formatPower(it).combined) }
                                p2.voltageV?.let { add("${UnitFormatter.formatDecimal(it)} V") }
                            }.joinToString(" · ")
                            if (p2Summary.isNotBlank()) {
                                KeyValueRow(stringResource(R.string.label_battery_pack2), p2Summary)
                            }
                        }
                    }
                }
            }
            item(key = "grid") {
                InstrumentSection(title = stringResource(R.string.section_grid)) {
                    val gridDir = when {
                        snapshot.isEps -> stringResource(R.string.details_eps_islanded)
                        snapshot.displayedGridW < 0 -> stringResource(R.string.from_grid)
                        snapshot.displayedGridW > 0 -> stringResource(R.string.to_grid)
                        else -> stringResource(R.string.grid_idle)
                    }
                    Text(
                        text = UnitFormatter.formatPower(snapshot.displayedGridW).combined,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (snapshot.isEps) {
                            gridDir
                        } else {
                            "$gridDir · ${stringResource(R.string.label_grid_exchange)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = extended.mutedText,
                    )
                    InstrumentDivider()
                    KeyValueRow(
                        label = stringResource(R.string.label_inverter_ac),
                        value = UnitFormatter.formatPower(snapshot.gridW).combined,
                    )
                    snapshot.gridPhases.forEach { phase ->
                        InstrumentDivider()
                        val freq = phase.frequencyHz?.let { " · ${UnitFormatter.formatDecimal(it, 2)} Hz" }.orEmpty()
                        KeyValueRow(
                            label = "Grid ${phase.phase}",
                            value = "${UnitFormatter.formatDecimal(phase.voltageV)} V · ${UnitFormatter.formatDecimal(phase.currentA)} A$freq",
                        )
                    }
                }
            }
            item(key = "eps") {
                if (snapshot.epsPhases.isNotEmpty()) {
                    InstrumentSection(title = stringResource(R.string.section_eps)) {
                        snapshot.epsPhases.forEachIndexed { idx, eps ->
                            if (idx > 0) InstrumentDivider()
                            KeyValueRow(
                                label = eps.phase,
                                value = "${UnitFormatter.formatPower(eps.powerW).combined} (${UnitFormatter.formatDecimal(eps.voltageV)} V · ${UnitFormatter.formatDecimal(eps.currentA)} A)",
                            )
                        }
                    }
                }
            }
            item(key = "device") {
                InstrumentSection(title = stringResource(R.string.section_device)) {
                    KeyValueRow(stringResource(R.string.label_model), snapshot.familyName, bold = true)
                    InstrumentDivider()
                    KeyValueRow(stringResource(R.string.label_type_id), "Type ${snapshot.inverterType}")
                    InstrumentDivider()
                    KeyValueRow(stringResource(R.string.label_protocol), snapshot.protocolMode.displayName)
                    if (snapshot.inverterSn.isNotBlank()) {
                        InstrumentDivider()
                        KeyValueRow(stringResource(R.string.label_inverter_sn), snapshot.inverterSn, monoValue = true)
                    }
                    if (snapshot.moduleSn.isNotBlank()) {
                        InstrumentDivider()
                        KeyValueRow(stringResource(R.string.label_module_sn), snapshot.moduleSn, monoValue = true)
                    }
                    if (snapshot.dspVersion.isNotBlank() || snapshot.armVersion.isNotBlank()) {
                        InstrumentDivider()
                        KeyValueRow(
                            label = stringResource(R.string.label_firmware),
                            value = listOf(snapshot.dspVersion, snapshot.armVersion)
                                .filter { it.isNotBlank() }
                                .joinToString(" / "),
                            monoValue = true,
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(10.dp)) }
        }
    }
}

/** Kept for compatibility with legacy helper callers. */
@Composable
internal fun TelemetryCard(
    title: String,
    accent: Color,
    content: @Composable () -> Unit,
) {
    InstrumentSection(title = title, content = content)
}

@Composable
internal fun gridLabel(reading: InverterReading): String =
    stringResource(if (reading.gridW < 0) R.string.from_grid else R.string.to_grid)

@Composable
private fun modePillColors(category: ModeCategory): Pair<Color, Color> {
    val extended = LocalSolarXColors.current
    return when (category) {
        ModeCategory.NORMAL -> extended.statusNormalBg to extended.statusNormalText
        ModeCategory.EPS -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.primary
        ModeCategory.FAULT -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.error
        ModeCategory.WAITING, ModeCategory.STANDBY, ModeCategory.UPDATE ->
            MaterialTheme.colorScheme.surfaceContainerHigh to MaterialTheme.colorScheme.onSurfaceVariant
    }
}

@Composable
private fun StatusBanners(state: MonitorUiState, onReauthenticate: () -> Unit) {
    if (state.sessionExpired) {
        Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.session_expired_banner),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onReauthenticate) {
                    Text(stringResource(R.string.sign_in_again))
                }
            }
        }
    }
    if (!state.isOnline) {
        Banner(
            text = stringResource(R.string.offline_banner),
            container = MaterialTheme.colorScheme.errorContainer,
            content = MaterialTheme.colorScheme.onErrorContainer,
        )
    }
    if (state.isGridAlertActive) {
        Banner(
            text = stringResource(
                R.string.grid_alert_banner,
                state.snapshot!!.gridImportW,
                state.gridAlert.thresholdW,
            ),
            container = MaterialTheme.colorScheme.error,
            content = MaterialTheme.colorScheme.onError,
        )
    }
}

@Composable
private fun Banner(text: String, container: Color, content: Color) {
    Text(
        text = text,
        color = content,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .background(container)
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun WaitingForData(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CircularProgressIndicator(strokeWidth = 3.dp)
            Text(
                text = stringResource(R.string.waiting_for_data),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ThirdDeviceDialog(third: ThirdDeviceTelemetry, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.third_device_label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyValueRow("Total Power", UnitFormatter.formatPower(third.totalPowerW).combined, bold = true)
                third.totalYieldKwh?.let { KeyValueRow("Total Yield", UnitFormatter.formatEnergy(it).combined) }
                third.generatorPowerW?.let { KeyValueRow("Generator Power", UnitFormatter.formatPower(it).combined) }
                third.generatorEnergyKwh?.let { KeyValueRow("Generator Energy", UnitFormatter.formatEnergy(it).combined) }
                third.solarInverterPowerW?.let { KeyValueRow("External PV Power", UnitFormatter.formatPower(it).combined) }
                third.solarInverterEnergyKwh?.let { KeyValueRow("External PV Energy", UnitFormatter.formatEnergy(it).combined) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
        },
    )
}
