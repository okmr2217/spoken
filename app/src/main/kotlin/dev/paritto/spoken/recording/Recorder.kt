package dev.paritto.spoken.recording

import java.io.Closeable
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** マイクを開けない、または読めない。 */
class MicException(message: String, cause: Throwable? = null) : Exception(message, cause)

interface PcmSource : Closeable {
    /**
     * 読んだバイト数を返す。[blocking] なら [buffer] が埋まるまで待ち、
     * そうでなければ今あるぶんだけ読む。読めなければ [MicException]。
     */
    fun read(buffer: ByteArray, blocking: Boolean): Int
}

enum class RecordingFailure { MICROPHONE, STORAGE }

/**
 * [stop] が立つまで、マイクから読んで [sink] に渡し続ける。無音でも止めない。
 * マイクの読み取りに失敗したら開き直し、[MAX_FAILURES] 回続けて失敗したときだけ諦める。
 */
class Recorder(
    private val openSource: () -> PcmSource,
    private val sink: PcmSink,
    private val stop: AtomicBoolean,
    private val onProgress: (totalBytes: Long) -> Unit,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    private val buffer = ByteArray(CHUNK_BYTES)
    private var total = 0L
    private var failures = 0

    /** 止めるまで戻らない。自分で止めたときは null を返す。 */
    fun run(): RecordingFailure? {
        while (!stop.get()) {
            try {
                openSource().use(::readUntilStopped)
                return null
            } catch (_: MicException) {
                if (stop.get()) return null
                if (++failures >= MAX_FAILURES) return RecordingFailure.MICROPHONE
                sleep(RETRY_DELAY_MS)
            } catch (_: IOException) {
                return RecordingFailure.STORAGE
            }
        }
        return null
    }

    private fun readUntilStopped(source: PcmSource) {
        while (true) {
            // 止めたあとは、読み残しているぶんを取り切ってから終える
            val stopping = stop.get()
            val length = source.read(buffer, blocking = !stopping)
            if (length > 0) {
                failures = 0
                sink.write(buffer, length)
                total += length
                onProgress(total)
            }
            if (stopping && length < buffer.size) return
            if (!stopping && length == 0) throw MicException("read returned no data")
        }
    }

    companion object {
        /** 100ミリ秒ぶん */
        const val CHUNK_BYTES = Pcm.BYTES_PER_SECOND / 10
        const val MAX_FAILURES = 5
        private const val RETRY_DELAY_MS = 200L
    }
}
