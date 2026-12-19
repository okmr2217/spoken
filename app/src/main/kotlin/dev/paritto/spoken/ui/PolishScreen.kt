package dev.paritto.spoken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.paritto.spoken.PolishUiState
import dev.paritto.spoken.R
import dev.paritto.spoken.polish.PolishError

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PolishScreen(
    state: PolishUiState,
    canReplace: Boolean,
    onReplace: (String) -> Unit,
    onCopy: (String) -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onClose: () -> Unit,
) {
    // 背景を暗くする幕。外側のタップでは何もしない（結果を失うため）
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .safeDrawingPadding()
            .padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                // 本文だけがスクロールし、ボタンは常に画面内に残る
                Box(modifier = Modifier.weight(1f, fill = false)) {
                    when (state) {
                        PolishUiState.Loading -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            CircularProgressIndicator()
                            Text(stringResource(R.string.polish_loading), style = MaterialTheme.typography.bodyLarge)
                        }

                        is PolishUiState.Done -> SelectionContainer {
                            Text(
                                text = state.text,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                            )
                        }

                        is PolishUiState.Failed -> Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Text(
                                text = errorText(state.error),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    when (state) {
                        PolishUiState.Loading -> OutlinedButton(onClick = onClose) {
                            Text(stringResource(R.string.polish_close))
                        }

                        is PolishUiState.Done -> {
                            if (canReplace) {
                                Button(onClick = { onReplace(state.text) }) {
                                    Text(stringResource(R.string.polish_replace))
                                }
                            }
                            if (canReplace) {
                                OutlinedButton(onClick = { onCopy(state.text) }) {
                                    Text(stringResource(R.string.polish_copy))
                                }
                            } else {
                                Button(onClick = { onCopy(state.text) }) {
                                    Text(stringResource(R.string.polish_copy))
                                }
                            }
                            OutlinedButton(onClick = onClose) { Text(stringResource(R.string.polish_close)) }
                        }

                        is PolishUiState.Failed -> {
                            Button(onClick = onRetry) { Text(stringResource(R.string.polish_retry)) }
                            if (needsSettings(state.error)) {
                                OutlinedButton(onClick = onOpenSettings) {
                                    Text(stringResource(R.string.polish_open_settings))
                                }
                            }
                            OutlinedButton(onClick = onClose) { Text(stringResource(R.string.polish_close)) }
                        }
                    }
                }
            }
        }
    }
}

private fun needsSettings(error: PolishError) =
    error == PolishError.MissingKey || error == PolishError.InvalidKey || error == PolishError.KeyUnreadable

@Composable
private fun errorText(error: PolishError): String = when (error) {
    PolishError.MissingKey -> stringResource(R.string.error_missing_key)
    PolishError.KeyUnreadable -> stringResource(R.string.error_key_unreadable)
    PolishError.InvalidKey -> stringResource(R.string.error_invalid_key)
    PolishError.InsufficientCredit -> stringResource(R.string.error_insufficient_credit)
    PolishError.Forbidden -> stringResource(R.string.error_forbidden)
    PolishError.RateLimited -> stringResource(R.string.error_rate_limited)
    PolishError.ProviderUnavailable -> stringResource(R.string.error_provider_unavailable)
    PolishError.Timeout -> stringResource(R.string.error_timeout)
    PolishError.Network -> stringResource(R.string.error_network)
    PolishError.Truncated -> stringResource(R.string.error_truncated)
    PolishError.EmptyResult -> stringResource(R.string.error_empty_result)
    PolishError.BadResponse -> stringResource(R.string.error_bad_response)
    is PolishError.Other -> buildString {
        append(
            if (error.code != null) stringResource(R.string.error_other_with_code, error.code)
            else stringResource(R.string.error_other),
        )
        error.message?.let { append("\n").append(it) }
        append("\n").append(stringResource(R.string.error_other_hint))
    }
}
