package dev.paritto.spoken.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.paritto.spoken.R
import dev.paritto.spoken.SettingsNotice
import dev.paritto.spoken.SettingsViewModel
import dev.paritto.spoken.settings.KeyState

@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.headlineMedium)

                Text(stringResource(R.string.section_openrouter_key), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(
                        when (viewModel.keyState) {
                            KeyState.NOT_SET -> R.string.key_state_not_set
                            KeyState.SAVED -> R.string.key_state_saved
                            KeyState.UNREADABLE -> R.string.key_state_unreadable
                            null -> R.string.key_state_loading
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                )
                OutlinedTextField(
                    value = viewModel.keyInput,
                    onValueChange = viewModel::onKeyInput,
                    label = { Text(stringResource(R.string.key_input_label)) },
                    supportingText = { Text(stringResource(R.string.key_help)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = viewModel::saveKey, enabled = viewModel.keyInput.isNotBlank()) {
                        Text(stringResource(R.string.key_save))
                    }
                    OutlinedButton(
                        onClick = { confirmDelete = true },
                        enabled = viewModel.keyState != KeyState.NOT_SET && viewModel.keyState != null,
                    ) {
                        Text(stringResource(R.string.key_delete))
                    }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

                Text(stringResource(R.string.section_polish), style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = viewModel.model,
                    onValueChange = viewModel::onModel,
                    label = { Text(stringResource(R.string.model_label)) },
                    supportingText = { Text(stringResource(R.string.model_help)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    enabled = viewModel.loaded,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = viewModel.prompt,
                    onValueChange = viewModel::onPrompt,
                    label = { Text(stringResource(R.string.prompt_label)) },
                    supportingText = { Text(stringResource(R.string.prompt_help)) },
                    minLines = 6,
                    maxLines = 16,
                    enabled = viewModel.loaded,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedButton(onClick = viewModel::resetPrompt, enabled = viewModel.loaded) {
                    Text(stringResource(R.string.prompt_reset))
                }
                OutlinedTextField(
                    value = viewModel.glossary,
                    onValueChange = viewModel::onGlossary,
                    label = { Text(stringResource(R.string.glossary_label)) },
                    supportingText = { Text(stringResource(R.string.glossary_help)) },
                    minLines = 4,
                    maxLines = 12,
                    enabled = viewModel.loaded,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(onClick = viewModel::saveSettings, enabled = viewModel.isDirty) {
                    Text(stringResource(R.string.settings_save))
                }

                // 保存の結果は、読み上げでも伝わるようにする
                Box(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    viewModel.notice?.let {
                        Text(
                            text = stringResource(noticeText(it)),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (it in failureNotices) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                        )
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.key_delete_title)) },
            text = { Text(stringResource(R.string.key_delete_message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    viewModel.deleteKey()
                }) { Text(stringResource(R.string.key_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private val failureNotices = setOf(
    SettingsNotice.KEY_SAVE_FAILED,
    SettingsNotice.KEY_DELETE_FAILED,
    SettingsNotice.SETTINGS_SAVE_FAILED,
)

private fun noticeText(notice: SettingsNotice): Int = when (notice) {
    SettingsNotice.KEY_SAVED -> R.string.notice_key_saved
    SettingsNotice.KEY_DELETED -> R.string.notice_key_deleted
    SettingsNotice.SETTINGS_SAVED -> R.string.notice_settings_saved
    SettingsNotice.KEY_SAVE_FAILED -> R.string.notice_key_save_failed
    SettingsNotice.KEY_DELETE_FAILED -> R.string.notice_key_delete_failed
    SettingsNotice.SETTINGS_SAVE_FAILED -> R.string.notice_settings_save_failed
}
