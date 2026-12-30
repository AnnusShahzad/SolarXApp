package io.github.annusshahzad.solarx.ui.monitor

import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.annusshahzad.solarx.R
import io.github.annusshahzad.solarx.data.InverterSnapshot
import io.github.annusshahzad.solarx.ui.theme.LocalSolarXColors
import kotlin.math.abs
import kotlin.math.min

/** Interactive node targets on the 4-node diamond flow diagram. */
enum class FlowNode { SOLAR, BATTERY, GRID, HOME }

/** Active visual pulse along one of the 6 bus-bar tracks. */
internal data class ActiveTrack(
    val id: TrackId,
    val reverse: Boolean,
    val color: Color,
)

internal enum class TrackId {
    SOLAR_HOME,
    BATTERY_GRID,
    SOLAR_BATTERY,
    SOLAR_GRID,
    BATTERY_HOME,
    GRID_HOME,
}

/**
 * Computes which of the 6 clean bus-bar tracks should illuminate and in which direction
 * the electricity comet should travel, based on real-time signed powers.
 */
internal fun resolveActiveTracks(
    snapshot: InverterSnapshot,
    solarColor: Color,
    batteryColor: Color,
    gridColor: Color,
): List<ActiveTrack> {
    val solarW = snapshot.solarW.coerceAtLeast(0)
    val batteryW = if (snapshot.hasBattery) snapshot.batteryW else 0
    val gridExchangeW = if (snapshot.isEps) 0 else snapshot.displayedGridW
    val loadW = snapshot.displayedLoadW

    return buildList {
        if (solarW > 0 && loadW > 0) {
            add(ActiveTrack(TrackId.SOLAR_HOME, reverse = false, color = solarColor))
        }
        if (snapshot.hasBattery && solarW > 0 && batteryW > 0) {
            add(ActiveTrack(TrackId.SOLAR_BATTERY, reverse = false, color = solarColor))
        }
        if (solarW > 0 && gridExchangeW > 0) {
            add(ActiveTrack(TrackId.SOLAR_GRID, reverse = false, color = solarColor))
        }
        if (snapshot.hasBattery && batteryW < 0 && loadW > 0) {
            add(ActiveTrack(TrackId.BATTERY_HOME, reverse = false, color = batteryColor))
        }
        if (snapshot.hasBattery && batteryW < 0 && gridExchangeW > 0 && solarW < gridExchangeW) {
            add(ActiveTrack(TrackId.BATTERY_GRID, reverse = false, color = batteryColor))
        }
        if (gridExchangeW < 0 && loadW > 0) {
            add(ActiveTrack(TrackId.GRID_HOME, reverse = false, color = gridColor))
        }
        if (snapshot.hasBattery && gridExchangeW < 0 && batteryW > 0 && batteryW > solarW) {
            add(ActiveTrack(TrackId.BATTERY_GRID, reverse = true, color = gridColor))
        }
    }
}

/** Compatibility overload for unit tests that only care about track IDs. */
internal fun resolveActiveTracks(snapshot: InverterSnapshot): List<ActiveTrack> =
    resolveActiveTracks(
        snapshot = snapshot,
        solarColor = Color(0xFFC46D00),
        batteryColor = Color(0xFF047857),
        gridColor = Color(0xFF1D56B8),
    )

@Composable
fun EnergyFlowDiagram(
    snapshot: InverterSnapshot,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    onNodeClick: (FlowNode) -> Unit = {},
) {
    val context = LocalContext.current
    val reducedMotion = remember(animate) {
        !animate || Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }
    val progress = if (!reducedMotion) {
        rememberInfiniteTransition(label = "energy_flow").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2_400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "comet_progress",
        )
    } else {
        FixedCometProgress
    }

    val extended = LocalSolarXColors.current
    val activeTracks = resolveActiveTracks(
        snapshot = snapshot,
        solarColor = extended.solar,
        batteryColor = extended.battery,
        gridColor = extended.grid,
    )
    val activeById = activeTracks.associateBy { it.id }

    val solarMetric = UnitFormatter.formatPower(snapshot.solarW)
    val batteryMetric = UnitFormatter.formatPower(snapshot.batteryW)
    val gridMetric = UnitFormatter.formatPower(snapshot.displayedGridW)
    val homeMetric = UnitFormatter.formatPower(snapshot.displayedLoadW)

    BoxWithConstraints(modifier = modifier) {
        val cardSize = minOf(
            106.dp,
            (maxWidth - 28.dp) / 3.05f,
            (maxHeight - 56.dp) / 3.15f,
        ).coerceAtLeast(84.dp)

        val showBattery = snapshot.hasBattery

        Layout(
            content = {
                FlowNodeSlot(
                    label = stringResource(R.string.solar),
                    caption = when {
                        snapshot.solarW > 0 -> stringResource(R.string.from_solar)
                        else -> stringResource(R.string.flow_idle)
                    },
                    labelAbove = true,
                ) {
                    FlowInstrumentCard(
                        size = cardSize,
                        value = solarMetric.value,
                        unit = solarMetric.unit,
                        contentDesc = stringResource(
                            R.string.cd_flow_node,
                            stringResource(R.string.solar),
                            solarMetric.combined,
                        ),
                        accentRim = if (snapshot.solarW > 0) extended.solar.copy(alpha = 0.45f) else extended.hairline,
                        onClick = { onNodeClick(FlowNode.SOLAR) },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_flow_solar),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                FlowNodeSlot(
                    label = stringResource(R.string.battery),
                    caption = when {
                        !showBattery -> null
                        snapshot.batteryW > 0 -> stringResource(R.string.flow_charge)
                        snapshot.batteryW < 0 -> stringResource(R.string.flow_discharge)
                        else -> stringResource(R.string.flow_idle)
                    },
                    labelAbove = true,
                ) {
                    if (showBattery) {
                        FlowInstrumentCard(
                            size = cardSize,
                            value = batteryMetric.value,
                            unit = batteryMetric.unit,
                            contentDesc = stringResource(
                                R.string.cd_flow_node,
                                stringResource(R.string.battery),
                                batteryMetric.combined,
                            ),
                            accentRim = if (snapshot.batteryW != 0) extended.battery.copy(alpha = 0.45f) else extended.hairline,
                            onClick = { onNodeClick(FlowNode.BATTERY) },
                        ) {
                            BatterySocIcon(
                                socPercent = snapshot.battery?.socPercent,
                                color = MaterialTheme.colorScheme.onSurface,
                                fillColor = if (snapshot.batteryW != 0) extended.battery.copy(alpha = 0.18f) else Color.Transparent,
                            )
                        }
                    } else {
                        Spacer(Modifier.size(1.dp))
                    }
                }

                FlowNodeSlot(
                    label = stringResource(R.string.grid),
                    caption = when {
                        snapshot.isEps -> stringResource(R.string.flow_eps)
                        snapshot.displayedGridW > 0 -> stringResource(R.string.flow_export)
                        snapshot.displayedGridW < 0 -> stringResource(R.string.flow_import)
                        else -> stringResource(R.string.flow_idle)
                    },
                    labelAbove = true,
                ) {
                    FlowInstrumentCard(
                        size = cardSize,
                        value = gridMetric.value,
                        unit = gridMetric.unit,
                        contentDesc = stringResource(
                            R.string.cd_flow_node,
                            stringResource(R.string.grid),
                            gridMetric.combined,
                        ),
                        accentRim = if (snapshot.displayedGridW != 0) extended.grid.copy(alpha = 0.45f) else extended.hairline,
                        onClick = { onNodeClick(FlowNode.GRID) },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_flow_grid),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                FlowNodeSlot(
                    label = stringResource(R.string.home_label),
                    caption = null,
                    labelAbove = false,
                ) {
                    FlowInstrumentCard(
                        size = cardSize,
                        value = homeMetric.value,
                        unit = homeMetric.unit,
                        contentDesc = stringResource(
                            R.string.cd_flow_node,
                            stringResource(R.string.home_label),
                            homeMetric.combined,
                        ),
                        accentRim = extended.hairline,
                        onClick = { onNodeClick(FlowNode.HOME) },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_flow_home),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val cardPx = cardSize.toPx()
                    val halfCard = cardPx / 2f
                    val labelBandPx = 28.dp.toPx()
                    val padH = 10.dp.toPx()

                    val cx = size.width / 2f
                    val solarCenterY = labelBandPx + halfCard
                    val homeCenterY = size.height - labelBandPx - halfCard
                    val cy = (solarCenterY + homeCenterY) / 2f
                    val batteryCenterX = padH + halfCard
                    val gridCenterX = size.width - padH - halfCard

                    val solarBottom = solarCenterY + halfCard - 2.dp.toPx()
                    val homeTop = homeCenterY - halfCard + 2.dp.toPx()
                    val batteryRight = batteryCenterX + halfCard - 2.dp.toPx()
                    val gridLeft = gridCenterX - halfCard + 2.dp.toPx()

                    val maxLane = min((gridLeft - cx) * 0.42f, (cy - solarBottom) * 0.42f)
                    val lane = min(19.dp.toPx(), maxLane.coerceAtLeast(8.dp.toPx()))
                    val radius = min(26.dp.toPx(), (gridLeft - cx - lane).coerceAtLeast(10.dp.toPx()))

                    val pathSolarHome = Path().apply {
                        moveTo(cx, solarBottom)
                        lineTo(cx, homeTop)
                    }
                    val pathBatteryGrid = Path().apply {
                        moveTo(batteryRight, cy)
                        lineTo(gridLeft, cy)
                    }
                    val pathSolarBattery = Path().apply {
                        moveTo(cx - lane, solarBottom)
                        lineTo(cx - lane, cy - lane - radius)
                        quadraticTo(cx - lane, cy - lane, cx - lane - radius, cy - lane)
                        lineTo(batteryRight, cy - lane)
                    }
                    val pathSolarGrid = Path().apply {
                        moveTo(cx + lane, solarBottom)
                        lineTo(cx + lane, cy - lane - radius)
                        quadraticTo(cx + lane, cy - lane, cx + lane + radius, cy - lane)
                        lineTo(gridLeft, cy - lane)
                    }
                    val pathBatteryHome = Path().apply {
                        moveTo(batteryRight, cy + lane)
                        lineTo(cx - lane - radius, cy + lane)
                        quadraticTo(cx - lane, cy + lane, cx - lane, cy + lane + radius)
                        lineTo(cx - lane, homeTop)
                    }
                    val pathGridHome = Path().apply {
                        moveTo(gridLeft, cy + lane)
                        lineTo(cx + lane + radius, cy + lane)
                        quadraticTo(cx + lane, cy + lane, cx + lane, cy + lane + radius)
                        lineTo(cx + lane, homeTop)
                    }

                    val allTracks = buildList {
                        add(TrackId.SOLAR_HOME to pathSolarHome)
                        add(TrackId.SOLAR_GRID to pathSolarGrid)
                        add(TrackId.GRID_HOME to pathGridHome)
                        if (showBattery) {
                            add(TrackId.BATTERY_GRID to pathBatteryGrid)
                            add(TrackId.SOLAR_BATTERY to pathSolarBattery)
                            add(TrackId.BATTERY_HOME to pathBatteryHome)
                        }
                    }

                    val measures = allTracks.associate { (id, path) ->
                        id to PathMeasure().apply { setPath(path, false) }
                    }

                    val inactiveStroke = Stroke(
                        width = 1.4.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val activeStroke = Stroke(
                        width = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    val tailMinPx = 22.dp.toPx()
                    val tailMaxPx = 56.dp.toPx()
                    val headHaloPx = 7.dp.toPx()
                    val headCorePx = 2.6.dp.toPx()

                    onDrawBehind {
                        for ((id, path) in allTracks) {
                            if (id !in activeById) {
                                drawPath(path, color = extended.trackInactive, style = inactiveStroke)
                            }
                        }
                        val p = progress.value
                        for ((id, path) in allTracks) {
                            val active = activeById[id] ?: continue
                            drawPath(path, color = active.color.copy(alpha = 0.72f), style = activeStroke)
                            val measure = measures[id] ?: continue
                            if (reducedMotion) {
                                drawStaticArrow(measure, active.reverse, active.color)
                            } else {
                                drawFlowComet(
                                    measure = measure,
                                    progress = p,
                                    reverse = active.reverse,
                                    color = active.color,
                                    tailMinPx = tailMinPx,
                                    tailMaxPx = tailMaxPx,
                                    headHaloPx = headHaloPx,
                                    headCorePx = headCorePx,
                                )
                            }
                        }
                    }
                },
        ) { measurables, constraints ->
            val cardPx = cardSize.toPx()
            val halfCard = cardPx / 2f
            val labelBandPx = 28.dp.toPx()
            val padH = 10.dp.toPx()

            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val cx = width / 2f
            val solarCenterY = labelBandPx + halfCard
            val homeCenterY = height - labelBandPx - halfCard
            val cy = (solarCenterY + homeCenterY) / 2f
            val batteryCenterX = padH + halfCard
            val gridCenterX = width - padH - halfCard

            val loose = Constraints()
            val placeables = measurables.map { it.measure(loose) }

            layout(width, height) {
                val solarP = placeables[0]
                solarP.place(
                    x = (cx - solarP.width / 2f).toInt(),
                    y = (solarCenterY + halfCard - solarP.height).toInt(),
                )
                if (showBattery) {
                    val batP = placeables[1]
                    batP.place(
                        x = (batteryCenterX - batP.width / 2f).toInt(),
                        y = (cy + halfCard - batP.height).toInt(),
                    )
                }
                val gridP = placeables[2]
                gridP.place(
                    x = (gridCenterX - gridP.width / 2f).toInt(),
                    y = (cy + halfCard - gridP.height).toInt(),
                )
                val homeP = placeables[3]
                homeP.place(
                    x = (cx - homeP.width / 2f).toInt(),
                    y = (homeCenterY - halfCard).toInt(),
                )
            }
        }
    }
}

private fun DrawScope.drawStaticArrow(measure: PathMeasure, reverse: Boolean, color: Color) {
    val length = measure.length
    if (length <= 1f) return
    val headDist = if (reverse) length * 0.72f else length * 0.72f
    val pos = measure.getPosition(headDist.coerceIn(0f, length))
    drawCircle(color = color.copy(alpha = 0.9f), radius = 4.dp.toPx(), center = pos)
    drawCircle(color = Color.White.copy(alpha = 0.55f), radius = 1.6.dp.toPx(), center = pos)
}

private fun DrawScope.drawFlowComet(
    measure: PathMeasure,
    progress: Float,
    reverse: Boolean,
    color: Color,
    tailMinPx: Float,
    tailMaxPx: Float,
    headHaloPx: Float,
    headCorePx: Float,
) {
    val length = measure.length
    if (length <= 1f) return

    val tailLength = (length * 0.28f).coerceIn(tailMinPx, min(tailMaxPx, length * 0.7f))
    val travel = length + tailLength
    val rawHead = progress * travel
    val steps = 12

    fun distAt(d: Float): Float = if (reverse) (length - d).coerceIn(0f, length) else d.coerceIn(0f, length)

    val entryAlpha = (rawHead / (tailLength * 0.45f)).coerceIn(0f, 1f)
    val exitAlpha = ((travel - rawHead) / (tailLength * 0.45f)).coerceIn(0f, 1f)
    val envelope = min(entryAlpha, exitAlpha)
    if (envelope <= 0.01f) return

    val coreMinPx = 1.2.dp.toPx()
    val coreMaxPx = 4.6.dp.toPx()
    val glowMinPx = 2.4.dp.toPx()
    val glowMaxPx = 9.2.dp.toPx()

    for (i in 0 until steps) {
        val f0 = i.toFloat() / steps
        val f1 = (i + 1).toFloat() / steps
        val d0 = rawHead - tailLength * (1f - f0)
        val d1 = rawHead - tailLength * (1f - f1)
        if (d1 <= 0f || d0 >= length) continue

        val p0 = measure.getPosition(distAt(d0))
        val p1 = measure.getPosition(distAt(d1))
        val t = f1
        val taper = t * t

        drawLine(
            color = color.copy(alpha = (taper * 0.28f * envelope).coerceIn(0f, 1f)),
            start = p0,
            end = p1,
            strokeWidth = glowMinPx + taper * (glowMaxPx - glowMinPx),
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color.copy(alpha = ((0.18f + t * 0.82f) * envelope).coerceIn(0f, 1f)),
            start = p0,
            end = p1,
            strokeWidth = coreMinPx + taper * (coreMaxPx - coreMinPx),
            cap = StrokeCap.Round,
        )
    }

    if (rawHead in 0f..length) {
        val headPos = measure.getPosition(distAt(rawHead))
        drawCircle(
            color = color.copy(alpha = 0.24f * envelope),
            radius = headHaloPx * 0.85f,
            center = headPos,
        )
        drawCircle(
            color = color.copy(alpha = 0.96f * envelope),
            radius = headCorePx * 1.05f,
            center = headPos,
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.55f * envelope),
            radius = headCorePx * 0.45f,
            center = headPos,
        )
    }
}

@Composable
private fun FlowNodeSlot(
    label: String,
    caption: String?,
    labelAbove: Boolean,
    card: @Composable () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (labelAbove) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (!caption.isNullOrBlank()) {
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = LocalSolarXColors.current.mutedText,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        card()
        if (!labelAbove) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun FlowInstrumentCard(
    size: Dp,
    value: String,
    unit: String,
    contentDesc: String,
    accentRim: Color,
    onClick: () -> Unit,
    iconContent: @Composable () -> Unit,
) {
    val extended = LocalSolarXColors.current
    val shape = RoundedCornerShape(16.dp)
    Surface(
        modifier = Modifier
            .size(size)
            .semantics { contentDescription = contentDesc }
            .clickable(onClick = onClick),
        shape = shape,
        color = extended.surfaceElevated,
        border = BorderStroke(1.dp, accentRim),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            iconContent()
            Spacer(Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = if (size < 94.dp) 18.sp else 21.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = extended.mutedText,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun BatterySocIcon(
    socPercent: Int?,
    color: Color,
    fillColor: Color,
) {
    Box(
        modifier = Modifier.size(width = 34.dp, height = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 1.5.dp.toPx()
            val nubW = 2.6.dp.toPx()
            val nubH = size.height * 0.44f
            val bodyW = size.width - nubW - 1.dp.toPx()
            val radius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())

            if (socPercent != null && socPercent > 0 && fillColor != Color.Transparent) {
                val fillW = ((bodyW - stroke * 2) * (socPercent.coerceIn(0, 100) / 100f)).coerceAtLeast(0f)
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset(stroke, stroke),
                    size = Size(fillW, size.height - stroke * 2),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                )
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(bodyW - stroke, size.height - stroke),
                cornerRadius = radius,
                style = Stroke(width = stroke),
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(bodyW + 0.8.dp.toPx(), (size.height - nubH) / 2f),
                size = Size(nubW, nubH),
                cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx()),
            )
        }
        Text(
            text = socPercent?.toString() ?: "--",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = color,
            modifier = Modifier.padding(end = 3.dp),
            maxLines = 1,
        )
    }
}

val EnergyFlowMinHeight = 360.dp

private val FixedCometProgress: State<Float> = object : State<Float> {
    override val value = 0.42f
}
