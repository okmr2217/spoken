package dev.paritto.spoken.recording

/** 録音する音声の形式。16kHz、16bit、モノラルの PCM で、ファイルにはヘッダーを付けない。 */
object Pcm {
    const val SAMPLE_RATE = 16_000
    const val BYTES_PER_SAMPLE = 2
    const val BYTES_PER_SECOND = SAMPLE_RATE * BYTES_PER_SAMPLE

    /** 強制終了などで最後のサンプルが半分だけ書かれていたら、その1バイトは数えない。 */
    fun durationMs(bytes: Long): Long = bytes / BYTES_PER_SAMPLE * 1000 / SAMPLE_RATE
}
