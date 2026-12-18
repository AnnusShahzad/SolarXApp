package io.github.annusshahzad.solarx.ui.monitor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.annusshahzad.solarx.R
import io.github.annusshahzad.solarx.data.AlarmEntry
import io.github.annusshahzad.solarx.data.DailyEnergyRecord
import io.github.annusshahzad.solarx.data.PowerSample
import io.github.annusshahzad.solarx.ui.theme.LocalSolarXColors
import io.github.annusshahzad.solarx.ui.theme.MonoCodeStyle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class HistorySection { POWER, DAILY, ALARMS }

/** Signed chart scale helper for unit tests. */
internal fun signedPowerScale(samples: List<PowerSample>): Int {
    val peak = samples.maxOfOrNull { s ->
        maxOf(s.solarW, s.loadW, abs(s.gridW), abs(s.batteryW))
    } ?: 0
    return peak.coerceAtLeast(500)
}

@Composable
fun HistoryScreen(
    state: MonitorUiState,
    selectedSection: HistorySection,
    onSelectSection: (HistorySection) -> Unit,
    onFetchAlarms: () -> Unit,
    contentPadding: PaddingValues,
) {
    val extended = LocalSolarXColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(extended.canvas)
            .padding(contentPadding),
    ) {
        ScreenHeader(
            title = stringResource(R.string.history_title),
            subtitle = state.snapshot?.familyName,
        )

        SegmentedControl(
            options = listOf(
                HistorySection.POWER to stringResource(R.string.history_tab_curve),
                HistorySection.DAILY to stringResource(R.string.history_tab_daily),
                HistorySection.ALARMS to if (state.allAlarms.isNotEmpty()) {
                    "${stringResource(R.string.history_tab_alarms)} (${state.allAlarms.size})"
                } else {
                    stringResource(R.string.history_tab_alarms)
                },
            ),
            selected = selectedSection,
            onSelect = onSelectSection,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (selectedSection) {
                HistorySection.POWER -> PowerCurveSection(state)
                HistorySection.DAILY -> DailyYieldSection(state.dailyEnergy)
                HistorySection.ALARMS -> AlarmsSection(
                    alarms = state.allAlarms,
                    isLoading = state.isLoadingAlarms,
                    hasError = state.alarmError,
                    onFetchAlarms = onFetchAlarms,
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PowerCurveSection(state: MonitorUiState) {
    val extended = LocalSolarXColors.current
    val snapshot = state.snapshot

    if (snapshot != null) {
        val today = UnitFormatter.formatEnergy(snapshot.yieldTodayKwh)
        val total = UnitFormatter.formatEnergy(snapshot.yieldTotalKwh)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = extended.surfaceElevated,
            border = BorderStroke(1.dp, extended.hairline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(modifier = Modifier.padding(14.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(extended.solar)
                        Text(stringResource(R.string.today_yield), style = MaterialTheme.typography.labelSmall, color = extended.mutedText)
                    }
                    Text(today.combined, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                }
                Box(Modifier.size(width = 1.dp, height = 40.dp).background(extended.hairline))
                Column(
                    modifier = Modifier.weight(1f).padding(start = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(extended.grid)
                        Text(stringResource(R.string.total_yield), style = MaterialTheme.typography.labelSmall, color = extended.mutedText)
                    }
                    Text(total.combined, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                }
            }
        }
    }

    InstrumentSection(title = stringResource(R.string.history_today_curve_title)) {
        Text(
            text = stringResource(R.string.history_curve_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = extended.mutedText,
        )

        if (state.todaySamples.size < 2) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.history_curve_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            var selectedIndex by rememberSaveable { mutableIntStateOf(-1) }
            PowerLineChart(
                samples = state.todaySamples,
                selectedIndex = selectedIndex,
                onSelectIndex = { selectedIndex = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
            )
            if (selectedIndex in state.todaySamples.indices) {
                val sample = state.todaySamples[selectedIndex]
                Text(
                    text = "${formatTimeLabel(sample.timestampMs)} · S ${UnitFormatter.formatPower(sample.solarW).combined} · H ${UnitFormatter.formatPower(sample.loadW).combined} · G ${UnitFormatter.formatPower(sample.gridW).combined} · B ${UnitFormatter.formatPower(sample.batteryW).combined}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatTimeLabel(state.todaySamples.first().timestampMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.mutedText,
                )
                Text(
                    text = formatTimeLabel(state.todaySamples.last().timestampMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = extended.mutedText,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                LegendChip(stringResource(R.string.solar), extended.solar)
                LegendChip(stringResource(R.string.home_label), MaterialTheme.colorScheme.onSurface)
                LegendChip(stringResource(R.string.grid), extended.grid)
                LegendChip(stringResource(R.string.battery), extended.battery)
            }
        }
    }
}

@Composable
private fun PowerLineChart(
    samples: List<PowerSample>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = LocalSolarXColors.current
    val loadColor = MaterialTheme.colorScheme.onSurface
    val maxWatts = remember(samples) { signedPowerScale(samples) }

    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "+${UnitFormatter.formatPower(maxWatts).combined}",
                style = MaterialTheme.typography.labelSmall,
                color = extended.mutedText,
            )
            Text(
                text = stringResource(R.string.history_axis_zero),
                style = MaterialTheme.typography.labelSmall,
                color = extended.mutedText,
            )
            Text(
                text = "-${UnitFormatter.formatPower(maxWatts).combined}",
                style = MaterialTheme.typography.labelSmall,
                color = extended.mutedText,
            )
        }
        Spacer(Modifier.height(4.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(samples) {
                    detectTapGestures { offset ->
                        if (samples.isEmpty()) return@detectTapGestures
                        val idx = ((offset.x / size.width) * (samples.size - 1))
                            .roundToInt()
                            .coerceIn(0, samples.lastIndex)
                        onSelectIndex(idx)
                    }
                },
        ) {
            val w = size.width
            val h = size.height
            val midY = h / 2f
            val gridColor = extended.trackInactive

            drawLine(gridColor.copy(alpha = 0.7f), Offset(0f, midY), Offset(w, midY), 1.dp.toPx())
            drawLine(gridColor.copy(alpha = 0.35f), Offset(0f, h * 0.25f), Offset(w, h * 0.25f), 1.dp.toPx())
            drawLine(gridColor.copy(alpha = 0.35f), Offset(0f, h * 0.75f), Offset(w, h * 0.75f), 1.dp.toPx())

            fun yFor(watts: Int): Float {
                val norm = (watts.toFloat() / maxWatts.toFloat()).coerceIn(-1f, 1f)
                return midY - norm * (midY - 6.dp.toPx())
            }

            fun drawSeries(selector: (PowerSample) -> Int, color: Color, signed: Boolean) {
                val path = Path()
                samples.forEachIndexed { idx, sample ->
                    val x = if (samples.size == 1) w / 2f else (idx.toFloat() / (samples.size - 1)) * w
                    val value = if (signed) selector(sample) else abs(selector(sample))
                    val y = yFor(value)
                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            // Soft solar area above zero when positive
            val solarFill = Path()
            samples.forEachIndexed { idx, sample ->
                val x = if (samples.size == 1) w / 2f else (idx.toFloat() / (samples.size - 1)) * w
                val y = yFor(sample.solarW.coerceAtLeast(0))
                if (idx == 0) {
                    solarFill.moveTo(x, midY)
                    solarFill.lineTo(x, y)
                } else {
                    solarFill.lineTo(x, y)
                }
            }
            if (samples.isNotEmpty()) {
                val lastX = if (samples.size == 1) w / 2f else w
                solarFill.lineTo(lastX, midY)
                solarFill.close()
                drawPath(solarFill, color = extended.solar.copy(alpha = 0.12f))
            }

            drawSeries({ it.gridW }, extended.grid, signed = true)
            drawSeries({ it.batteryW }, extended.battery, signed = true)
            drawSeries({ it.loadW }, loadColor.copy(alpha = 0.7f), signed = false)
            drawSeries({ it.solarW }, extended.solar, signed = false)

            if (selectedIndex in samples.indices) {
                val x = if (samples.size == 1) w / 2f else (selectedIndex.toFloat() / (samples.size - 1)) * w
                drawLine(extended.hairline, Offset(x, 0f), Offset(x, h), 1.dp.toPx())
            }
        }
    }
}

@Composable
private fun DailyYieldSection(records: List<DailyEnergyRecord>) {
    val extended = LocalSolarXColors.current
    var rangeDays by rememberSaveable { mutableIntStateOf(7) }
    var selectedIndex by rememberSaveable { mutableIntStateOf(-1) }
    val visible = records.takeLast(rangeDays)

    InstrumentSection(title = stringResource(R.string.history_daily_title)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RangeChip(stringResource(R.string.history_days_7), selected = rangeDays == 7) { rangeDays = 7 }
            RangeChip(stringResource(R.string.history_days_30), selected = rangeDays == 30) { rangeDays = 30 }
        }

        if (visible.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.history_daily_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val maxKwh = visible.maxOf { it.yieldTodayKwh }.coerceAtLeast(1.0)
            Text(
                text = UnitFormatter.formatEnergy(maxKwh).combined,
                style = MaterialTheme.typography.labelSmall,
                color = extended.mutedText,
            )
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(165.dp)
                    .padding(top = 8.dp)
                    .pointerInput(visible) {
                        detectTapGestures { offset ->
                            val slot = size.width / visible.size
                            val idx = (offset.x / slot).toInt().coerceIn(0, visible.lastIndex)
                            selectedIndex = idx
                        }
                    },
            ) {
                val barSlot = size.width / visible.size
                val barW = (barSlot * 0.56f).coerceIn(8.dp.toPx(), 28.dp.toPx())
                visible.forEachIndexed { i, rec ->
                    val frac = (rec.yieldTodayKwh / maxKwh).toFloat().coerceIn(0.04f, 1f)
                    val barH = frac * (size.height - 8.dp.toPx())
                    val left = i * barSlot + (barSlot - barW) / 2f
                    drawRoundRect(
                        color = if (i == selectedIndex) extended.grid else extended.grid.copy(alpha = 0.75f),
                        topLeft = Offset(left, size.height - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                visible.forEach { rec ->
                    Text(
                        text = formatShortDate(rec.dateIso),
                        style = MaterialTheme.typography.labelSmall,
                        color = extended.mutedText,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (selectedIndex in visible.indices) {
                val rec = visible[selectedIndex]
                Text(
                    text = stringResource(
                        R.string.history_selected_day,
                        rec.dateIso,
                        UnitFormatter.formatEnergy(rec.yieldTodayKwh).combined,
                        UnitFormatter.formatPower(rec.peakSolarW).combined,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            visible.asReversed().forEachIndexed { idx, rec ->
                if (idx > 0) InstrumentDivider()
                KeyValueRow(
                    label = rec.dateIso,
                    value = "${UnitFormatter.formatEnergy(rec.yieldTodayKwh).combined}  ·  Peak ${UnitFormatter.formatPower(rec.peakSolarW).combined}",
                )
            }
        }
    }
}

@Composable
private fun AlarmsSection(
    alarms: List<AlarmEntry>,
    isLoading: Boolean,
    hasError: Boolean,
    onFetchAlarms: () -> Unit,
) {
    val extended = LocalSolarXColors.current

    InstrumentSection(title = stringResource(R.string.history_alarms_title)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.history_alarms_hint),
                style = MaterialTheme.typography.labelSmall,
                color = extended.mutedText,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(
                onClick = onFetchAlarms,
                enabled = !isLoading,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                if (isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text(
                        text = stringResource(R.string.history_alarms_fetch),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        if (hasError) {
            Text(
                text = stringResource(R.string.history_alarms_error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (alarms.isEmpty() && !isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.history_alarms_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            alarms.forEachIndexed { idx, alarm ->
                if (idx > 0) InstrumentDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = alarm.description,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (alarm.active) {
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                ) {
                                    Text(
                                        text = stringResource(R.string.history_active_alarm),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                    )
                                }
                            }
                        }
                        if (alarm.timestamp.isNotBlank()) {
                            Text(
                                text = alarm.timestamp,
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.mutedText,
                            )
                        }
                    }
                    Text(
                        text = "#${alarm.code}",
                        style = MonoCodeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendChip(label: String, color: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        StatusDot(color)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RangeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val extended = LocalSolarXColors.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else extended.hairline),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// Fixed zone/locale so Paparazzi goldens match CI (system default would flip HH:mm labels).
private val TimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC)
private val ShortDateFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d", Locale.US)

private fun formatTimeLabel(timestampMs: Long): String =
    Instant.ofEpochMilli(timestampMs).atZone(ZoneOffset.UTC).format(TimeFormatter)

private fun formatShortDate(dateIso: String): String = runCatching {
    LocalDate.parse(dateIso).format(ShortDateFormatter)
}.getOrDefault(dateIso.takeLast(5))
