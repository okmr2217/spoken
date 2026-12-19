package dev.paritto.spoken.recording

/** 録音の状態。[RecordingService] が更新し、画面はこれを描くだけにする。 */
sealed interface RecordingState {
    /** [saved] は、直前の録音で音声が残ったか。[failure] は、自分で止めたのではないときの理由。 */
    data class Idle(val saved: Boolean = false, val failure: RecordingFailure? = null) : RecordingState

    data object Starting : RecordingState

    /** [recordedMs] は、ファイルに書き終えた音声の長さ。 */
    data class Active(
        val recordedMs: Long = 0,
        val silenced: Boolean = false,
        val stopping: Boolean = false,
    ) : RecordingState
}
