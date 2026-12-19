package dev.paritto.spoken.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.paritto.spoken.R
import dev.paritto.spoken.recording.Playback
import dev.paritto.spoken.recording.RecordingService
import dev.paritto.spoken.recording.RecordingState
import dev.paritto.spoken.recording.Session
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** [BLOCKED] は、システムが許可の画面をもう出さない状態。端末の設定から許可してもらう。 */
enum class MicPermission { GRANTED, NEEDED, BLOCKED }

@Composable
fun RecordScreen(
    state: RecordingState,
    micPermission: MicPermission,
    notificationsAllowed: Boolean,
    sessions: List<Session>,
    playback: Playback?,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onPlay: (Session) -> Unit,
    onStopPlayback: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
                        TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.open_settings)) }
                    }
                }
                item {
                    when (state) {
                        is RecordingState.Idle -> IdlePanel(state, micPermission, onStart, onOpenAppSettings)
                        RecordingState.Starting -> BodyText(stringResource(R.string.recording_starting))
                        is RecordingState.Active -> ActivePanel(state, onStop)
                    }
                }
                if (!notificationsAllowed && micPermission == MicPermission.GRANTED) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BodyText(stringResource(R.string.notifications_denied))
                            OutlinedButton(onClick = onOpenNotificationSettings) {
                                Text(stringResource(R.string.open_notification_settings))
                            }
                        }
                    }
                }
                if (state is RecordingState.Idle && sessions.isNotEmpty()) {
                    item {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        Text(stringResource(R.string.sessions_title), style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = stringResource(R.string.sessions_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(sessions, key = { it.id }) { session ->
                        SessionRow(session, playback?.takeIf { it.sessionId == session.id }, onPlay, onStopPlayback)
                    }
                }
            }
        }
    }
}

@Composable
private fun IdlePanel(
    state: RecordingState.Idle,
    micPermission: MicPermission,
    onStart: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 録音の結果は、読み上げでも伝わるようにする
        Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            if (state.failure != null) {
                BodyText(
                    stringResource(RecordingService.failureText(state.failure)),
                    color = MaterialTheme.colorScheme.error,
                )
                if (state.saved) BodyText(stringResource(R.string.error_recording_partial))
            } else if (state.saved) {
                BodyText(stringResource(R.string.recording_saved), color = MaterialTheme.colorScheme.primary)
            }
        }
        when (micPermission) {
            MicPermission.GRANTED -> BigButton(stringResource(R.string.recording_start), onStart)
            MicPermission.NEEDED -> {
                BodyText(stringResource(R.string.microphone_needed))
                BigButton(stringResource(R.string.microphone_request), onStart)
            }
            MicPermission.BLOCKED -> {
                BodyText(stringResource(R.string.microphone_denied))
                BigButton(stringResource(R.string.open_app_settings), onOpenAppSettings)
            }
        }
    }
}

@Composable
private fun ActivePanel(state: RecordingState.Active, onStop: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.recording_active),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            text = formatDuration(state.recordedMs),
            // 数字の幅をそろえて、時間が進んでも揺れないようにする
            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
        )
        if (state.silenced) {
            BodyText(
                stringResource(R.string.recording_silenced),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        BigButton(
            text = stringResource(if (state.stopping) R.string.recording_stopping else R.string.recording_stop),
            onClick = onStop,
            enabled = !state.stopping,
            container = MaterialTheme.colorScheme.error,
            content = MaterialTheme.colorScheme.onError,
        )
        BodyText(stringResource(R.string.recording_continues))
    }
}

@Composable
private fun SessionRow(
    session: Session,
    playback: Playback?,
    onPlay: (Session) -> Unit,
    onStopPlayback: () -> Unit,
) {
    val playing = playback != null && !playback.failed
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BodyText(formatStartedAt(session.id))
            val length = formatDuration(session.durationMs)
            Text(
                text = if (playing) "${formatDuration(playback.positionMs)} / $length" else length,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (playback?.failed == true) {
                Text(
                    text = stringResource(R.string.session_play_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        OutlinedButton(onClick = { if (playing) onStopPlayback() else onPlay(session) }) {
            Text(stringResource(if (playing) R.string.session_stop else R.string.session_play))
        }
    }
}

@Composable
private fun BodyText(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodyLarge, color = color)
}

@Composable
private fun BigButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}

private val startedAtFormat = DateTimeFormatter.ofPattern("M月d日 H:mm")

private fun formatStartedAt(epochMs: Long): String =
    startedAtFormat.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
