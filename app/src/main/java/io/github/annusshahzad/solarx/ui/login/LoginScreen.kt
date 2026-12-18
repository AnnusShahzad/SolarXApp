package io.github.annusshahzad.solarx.ui.login

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.annusshahzad.solarx.R
import io.github.annusshahzad.solarx.ui.theme.LocalSolarXColors
import io.github.annusshahzad.solarx.ui.theme.MonoCodeStyle
import io.github.annusshahzad.solarx.ui.theme.SolarXTheme

@Composable
fun LoginRoute(
    onLoggedIn: () -> Unit,
    viewModel: LoginViewModel = viewModel(factory = LoginViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.isLoggedIn) {
        if (state.isLoggedIn) {
            viewModel.onLoginHandled()
            onLoggedIn()
        }
    }
    LoginScreen(
        state = state,
        onHostChange = viewModel::onHostChange,
        onSerialChange = viewModel::onSerialChange,
        onLogin = viewModel::login,
    )
}

@Composable
fun LoginScreen(
    state: LoginUiState,
    onHostChange: (String) -> Unit,
    onSerialChange: (String) -> Unit,
    onLogin: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val extended = LocalSolarXColors.current
    var showPassword by rememberSaveable { mutableStateOf(false) }

    val submit = {
        focusManager.clearFocus()
        onLogin()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(extended.canvas),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(horizontal = 20.dp, vertical = 28.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_logo),
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.semantics { heading() },
                        )
                        Text(
                            text = stringResource(R.string.login_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.detectedFamily.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.login_last_model_badge, state.detectedFamily),
                        style = MaterialTheme.typography.labelMedium,
                        color = extended.mutedText,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = extended.surfaceElevated,
                    border = BorderStroke(1.dp, extended.hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.login_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        OutlinedTextField(
                            value = state.host,
                            onValueChange = onHostChange,
                            label = { Text(stringResource(R.string.login_host_label)) },
                            supportingText = { Text(stringResource(R.string.login_host_hint)) },
                            singleLine = true,
                            enabled = !state.isLoading,
                            shape = RoundedCornerShape(8.dp),
                            textStyle = MonoCodeStyle.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        OutlinedTextField(
                            value = state.serial,
                            onValueChange = onSerialChange,
                            label = { Text(stringResource(R.string.login_serial_label)) },
                            supportingText = { Text(stringResource(R.string.login_serial_hint)) },
                            singleLine = true,
                            enabled = !state.isLoading,
                            shape = RoundedCornerShape(8.dp),
                            textStyle = MonoCodeStyle.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize),
                            visualTransformation = if (showPassword) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                TextButton(
                                    onClick = { showPassword = !showPassword },
                                    modifier = Modifier.heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = stringResource(
                                            if (showPassword) R.string.hide else R.string.show
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Characters,
                                autoCorrectEnabled = false,
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        state.error?.let { error ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            ) {
                                Text(
                                    text = error.message(state.host.trim()),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                )
                            }
                        }

                        Button(
                            onClick = submit,
                            enabled = !state.isLoading,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                        ) {
                            if (state.isLoading) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Text(
                                        text = stringResource(R.string.login_connecting),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.login_button),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.login_security_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.mutedText,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun LoginError.message(host: String): String = when (this) {
    LoginError.MissingFields -> stringResource(R.string.login_error_missing_fields)
    LoginError.InvalidAddress -> stringResource(R.string.login_error_invalid_address)
    LoginError.SerialHasSpaces -> stringResource(R.string.login_error_serial_spaces)
    LoginError.Unreachable -> stringResource(R.string.login_error_unreachable, host)
    is LoginError.WrongSerial -> if (attemptsRemaining != null) {
        stringResource(R.string.login_error_wrong_serial_attempts, attemptsRemaining)
    } else {
        stringResource(R.string.login_error_wrong_serial)
    }
    is LoginError.LockedOut -> stringResource(R.string.login_error_locked, lockMinutes)
}

@Preview(showBackground = true)
@Composable
private fun LoginScreenPreview() {
    SolarXTheme {
        LoginScreen(
            state = LoginUiState(host = "192.168.10.10", serial = "SXXXXXXXXX"),
            onHostChange = {},
            onSerialChange = {},
            onLogin = {},
        )
    }
}
