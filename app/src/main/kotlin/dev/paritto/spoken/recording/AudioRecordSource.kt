package dev.paritto.spoken.recording

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import androidx.annotation.RequiresPermission

/** 端末のマイク。ほかのアプリや通話がマイクを使い、音が入らなくなったら [onSilenced] で知らせる。 */
class AudioRecordSource @RequiresPermission(Manifest.permission.RECORD_AUDIO) constructor(
    context: Context,
    onSilenced: (Boolean) -> Unit,
) : PcmSource {
    @SuppressLint("MissingPermission") // 許可はコンストラクタの注釈で求めているが、lint はここまで見ない
    private val record: AudioRecord = open(context)
    private val silenceCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            configs.firstOrNull()?.let { onSilenced(it.isClientSilenced) }
        }
    }

    init {
        try {
            record.registerAudioRecordingCallback(Runnable::run, silenceCallback)
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw MicException("recording did not start")
        } catch (e: IllegalStateException) {
            close()
            throw MicException("cannot start recording", e)
        } catch (e: MicException) {
            close()
            throw e
        }
    }

    override fun read(buffer: ByteArray, blocking: Boolean): Int {
        val mode = if (blocking) AudioRecord.READ_BLOCKING else AudioRecord.READ_NON_BLOCKING
        val result = record.read(buffer, 0, buffer.size, mode)
        if (result < 0) throw MicException("read failed: $result")
        return result
    }

    override fun close() {
        record.unregisterAudioRecordingCallback(silenceCallback)
        // release() は録音も止める
        record.release()
    }

    private companion object {
        /** 書き込みが一時的に遅れても取りこぼさないように、4秒ぶん持つ。 */
        const val BUFFER_BYTES = 4 * Pcm.BYTES_PER_SECOND

        @RequiresPermission(Manifest.permission.RECORD_AUDIO)
        fun open(context: Context): AudioRecord = try {
            AudioRecord.Builder()
                .setContext(context)
                .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(Pcm.SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(BUFFER_BYTES)
                .build()
        } catch (e: RuntimeException) {
            // 開けないときは UnsupportedOperationException などになる
            throw MicException("cannot open microphone", e)
        }
    }
}
