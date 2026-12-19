package dev.paritto.spoken.recording

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext

data class Playback(val sessionId: Long, val positionMs: Long = 0, val failed: Boolean = false)

/**
 * 保存した音声の確認用の再生。メインスレッドから呼ぶ。
 * Android 17 は画面が見えないアプリの再生を黙って止めるので、画面が隠れたら [stop] を呼ぶ。
 */
class SessionPlayer(context: Context, private val scope: CoroutineScope) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val _playback = MutableStateFlow<Playback?>(null)
    val playback: StateFlow<Playback?> = _playback.asStateFlow()
    private var job: Job? = null

    fun play(session: Session) {
        stop()
        _playback.value = Playback(session.id)
        job = scope.launch {
            val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener {
                    if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop()
                }
                .build()
            audioManager.requestAudioFocus(focus)
            try {
                playFile(session.audioFile) { _playback.value = Playback(session.id, it) }
                _playback.value = null
            } catch (_: IOException) {
                _playback.value = Playback(session.id, failed = true)
            } finally {
                audioManager.abandonAudioFocusRequest(focus)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _playback.value = null
    }

    /** [onPosition] はメインスレッドで呼ぶ。取り消したあとに古い位置を書かないようにするため。 */
    private suspend fun playFile(file: File, onPosition: (Long) -> Unit) = withContext(Dispatchers.IO) {
        val track = openTrack()
        try {
            track.play()
            var written = 0L
            file.inputStream().use { input ->
                val buffer = ByteArray(Pcm.BYTES_PER_SECOND / 10)
                while (true) {
                    val read = input.readNBytes(buffer, 0, buffer.size)
                    val length = read - read % Pcm.BYTES_PER_SAMPLE
                    if (length == 0) break
                    if (track.write(buffer, 0, length) != length) throw IOException("playback failed")
                    coroutineContext.ensureActive()
                    written += length
                    val position = framesToMs(track.playbackHeadPosition.toLong())
                    withContext(Dispatchers.Main) { onPosition(position) }
                }
            }
            // stop() は、書き込み済みの音声を最後まで鳴らしてから止まる
            val remaining = Pcm.durationMs(written) - framesToMs(track.playbackHeadPosition.toLong())
            track.stop()
            delay(remaining.coerceAtLeast(0) + TAIL_MARGIN_MS)
        } catch (e: IllegalStateException) {
            // 取り消し（CancellationException）もこの型なので、そのまま通す
            if (e is CancellationException) throw e
            throw IOException("playback failed", e)
        } finally {
            track.release()
        }
    }

    private fun openTrack(): AudioTrack = try {
        AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(Pcm.SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(Pcm.BYTES_PER_SECOND / 2)
            .build()
    } catch (e: RuntimeException) {
        throw IOException("cannot open audio output", e)
    }

    private fun framesToMs(frames: Long) = frames * 1000 / Pcm.SAMPLE_RATE

    private companion object {
        const val TAIL_MARGIN_MS = 200L
    }
}
