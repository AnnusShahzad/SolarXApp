package io.github.annusshahzad.solarx.ui.monitor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.annusshahzad.solarx.R
import io.github.annusshahzad.solarx.data.SettingsRepository
import io.github.annusshahzad.solarx.ui.theme.LocalSolarXColors
import io.github.annusshahzad.solarx.ui.theme.MonoCodeStyle
import io.github.annusshahzad.solarx.ui.theme.ThemeMode

/** Parses the threshold typed by the user, or returns null if it is not a positive whole number. */
fun parseThreshold(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it > 0 }

/** Parses a poll interval in ms within [SettingsRepository.MIN_POLL_MS]..[SettingsRepository.MAX_POLL_MS]. */
fun parsePollIntervalMs(text: String): Int? =
    text.trim().toIntOrNull()?.takeIf {
        it in SettingsRepository.MIN_POLL_MS..SettingsRepository.MAX_POLL_MS
    }

@Composable
fun SettingsScreen(
    state: MonitorUiState,
    onAlertEnabledChange: (Boolean) -> Unit,
    onThresholdChange: (Int) -> Unit,
    onPollIntervalSubmit: (String) -> Boolean,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    onClearHistory: () -> Unit,
    onChangeInverter: () -> Unit,
    contentPadding: PaddingValues,
    onEnsureNotificationPermission: () -> Unit = {},
) {
    val extended = LocalSolarXColors.current
    var editingThreshold by rememberSaveable { mutableStateOf(false) }
    var editingPoll by rememberSaveable { mutableStateOf(false) }
    var confirmClearHistory by rememberSaveable { mutableStateOf(false) }
    val gridAlert = state.gridAlert

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(extended.canvas)
            .padding(contentPadding),
    ) {
        ScreenHeader(stringResource(R.string.tab_settings))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            InstrumentSection(title = stringResource(R.string.settings_section_monitoring)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = gridAlert.enabled,
                            role = Role.Switch,
                            onValueChange = { enabled ->
                                if (enabled) onEnsureNotificationPermission()
                                onAlertEnabledChange(enabled)
                            },
                        )
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_alert_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.settings_alert_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = gridAlert.enabled, onCheckedChange = null)
                }

                if (gridAlert.enabled) {
                    InstrumentDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { editingThreshold = true }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_threshold_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.watts, gridAlert.thresholdW),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = extended.mutedText,
                            )
                        }
                    }
                }

                InstrumentDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable {
                            onEnsureNotificationPermission()
                            editingPoll = true
                        }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_poll_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.settings_poll_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_poll_value_ms, state.pollIntervalMs),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = extended.mutedText,
                        )
                    }
                }
            }

            InstrumentSection(title = stringResource(R.string.settings_section_appearance)) {
                Text(
                    text = stringResource(R.string.settings_theme_title),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                SegmentedControl(
                    options = listOf(
                        ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                        ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                        ThemeMode.DARK to stringResource(R.string.settings_theme_dark),
                    ),
                    selected = state.themeMode,
                    onSelect = onThemeModeChange,
                )
            }

            InstrumentSection(title = stringResource(R.string.settings_section_device)) {
                val snap = state.snapshot
                val session = state.session
                KeyValueRow(
                    label = stringResource(R.string.label_model),
                    value = snap?.familyName ?: stringResource(R.string.settings_detecting),
                    bold = true,
                )
                if (snap != null) {
                    InstrumentDivider()
                    KeyValueRow(stringResource(R.string.label_type_id), "Type ${snap.inverterType}")
                }
                InstrumentDivider()
                KeyValueRow(
                    label = stringResource(R.string.label_protocol),
                    value = session?.protocolMode?.displayName ?: snap?.protocolMode?.displayName ?: "--",
                )
                if (state.hostAddress.isNotBlank()) {
                    InstrumentDivider()
                    KeyValueRow(
                        label = stringResource(R.string.settings_endpoint),
                        value = session?.baseUrl?.toString()?.removeSuffix("/") ?: state.hostAddress,
                        monoValue = true,
                    )
                }
                if (session != null) {
                    InstrumentDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (session.usesHttps) {
                                stringResource(R.string.settings_transport_https)
                            } else {
                                stringResource(R.string.settings_transport_http)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (session.encryptionEnabled) {
                                stringResource(R.string.settings_transport_aes)
                            } else {
                                stringResource(R.string.settings_transport_plain)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!session.token.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.settings_transport_token),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            InstrumentSection(title = stringResource(R.string.settings_section_data)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { confirmClearHistory = true }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_clear_history),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            text = stringResource(R.string.settings_clear_history_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
                InstrumentDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(onClick = onChangeInverter)
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.settings_change_inverter),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.settings_change_inverter_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }

    if (editingThreshold) {
        ThresholdDialog(
            initial = gridAlert.thresholdW,
            onDismiss = { editingThreshold = false },
            onSave = {
                onThresholdChange(it)
                editingThreshold = false
            },
        )
    }

    if (editingPoll) {
        PollIntervalDialog(
            initialMs = state.pollIntervalMs,
            onDismiss = { editingPoll = false },
            onSubmit = { raw ->
                if (onPollIntervalSubmit(raw)) {
                    editingPoll = false
                    true
                } else {
                    false
                }
            },
        )
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text(stringResource(R.string.settings_clear_history)) },
            text = { Text(stringResource(R.string.settings_clear_history_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearHistory()
                        confirmClearHistory = false
                    },
                ) { Text(stringResource(R.string.clear)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun ThresholdDialog(initial: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial.toString()) }
    val threshold = parseThreshold(text)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_threshold_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.settings_threshold_dialog_text))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    suffix = { Text("W") },
                    isError = threshold == null,
                    supportingText = { if (threshold == null) Text(stringResource(R.string.settings_threshold_error)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { threshold?.let(onSave) }),
                    textStyle = MonoCodeStyle.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { threshold?.let(onSave) }, enabled = threshold != null) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
private fun PollIntervalDialog(
    initialMs: Int,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Boolean,
) {
    var text by rememberSaveable { mutableStateOf(initialMs.toString()) }
    var showError by rememberSaveable { mutableStateOf(false) }
    val parsed = parsePollIntervalMs(text)

    fun attemptSave() {
        val ok = onSubmit(text)
        showError = !ok
        if (ok) return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_poll_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        R.string.settings_poll_dialog_text,
                        SettingsRepository.MIN_POLL_MS,
                        SettingsRepository.MAX_POLL_MS,
                    ),
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        showError = false
                    },
                    singleLine = true,
                    suffix = { Text(stringResource(R.string.unit_ms)) },
                    isError = showError || (text.isNotBlank() && parsed == null),
                    supportingText = {
                        if (showError || (text.isNotBlank() && parsed == null)) {
                            Text(stringResource(R.string.settings_poll_error))
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { attemptSave() }),
                    textStyle = MonoCodeStyle.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { attemptSave() }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
