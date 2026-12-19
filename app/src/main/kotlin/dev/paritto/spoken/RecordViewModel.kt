package dev.paritto.spoken

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.paritto.spoken.recording.RecordingState
import dev.paritto.spoken.recording.Session
import dev.paritto.spoken.recording.SessionPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RecordViewModel(private val app: SpokenApp) : ViewModel() {
    private val player = SessionPlayer(app, viewModelScope)
    private val _sessions = MutableStateFlow<List<Session>>(emptyList())

    val recordingState: StateFlow<RecordingState> = app.recordingState.asStateFlow()
    val sessions: StateFlow<List<Session>> = _sessions.asStateFlow()
    val playback = player.playback

    init {
        viewModelScope.launch {
            // 録音が終わるたびに読み直す
            recordingState.collect { state ->
                if (state is RecordingState.Idle) {
                    _sessions.value = withContext(Dispatchers.IO) { app.sessionStore.list() }
                }
            }
        }
    }

    fun play(session: Session) {
        if (recordingState.value is RecordingState.Idle) player.play(session)
    }

    fun stopPlayback() = player.stop()
}
