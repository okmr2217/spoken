package dev.paritto.spoken.recording

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/** [reads] を順に返す。最後まで読んだら [stop] を立て、以後は [backlog] を返す。 */
private class FakeSource(
    private val reads: ArrayDeque<() -> Int>,
    private val stop: AtomicBoolean,
    private val backlog: ArrayDeque<Int> = ArrayDeque(),
) : PcmSource {
    var closed = false
    private var next: Byte = 1

    override fun read(buffer: ByteArray, blocking: Boolean): Int {
        val length = if (blocking) reads.removeFirst()() else backlog.removeFirstOrNull() ?: 0
        if (blocking && reads.isEmpty()) stop.set(true)
        buffer.fill(next++, 0, length)
        return length
    }

    override fun close() {
        closed = true
    }
}

class RecorderTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val chunk = Recorder.CHUNK_BYTES
    private val stop = AtomicBoolean(false)
    private val written = ByteArrayOutputStream()
    private val progress = mutableListOf<Long>()
    private val sink = PcmSink { buffer, length -> written.write(buffer, 0, length) }

    private fun recorder(sink: PcmSink = this.sink, open: () -> PcmSource) =
        Recorder(open, sink, stop, { progress += it }, sleep = {})

    @Test
    fun writesEverythingIncludingBacklogAfterStop() {
        val source = FakeSource(ArrayDeque(List(3) { { chunk } }), stop, ArrayDeque(listOf(chunk, 10)))
        assertNull(recorder { source }.run())
        assertEquals(4 * chunk + 10, written.size())
        assertEquals((4 * chunk + 10).toLong(), progress.last())
        // 順番どおりで、抜けがない
        assertArrayEquals(
            byteArrayOf(1, 2, 3, 4, 5),
            List(5) { written.toByteArray()[it * chunk] }.toByteArray(),
        )
        assertTrue(source.closed)
    }

    @Test
    fun reopensMicrophoneAndContinues() {
        val broken = FakeSource(ArrayDeque(listOf({ chunk }, { throw MicException("dead") })), stop)
        val sources = ArrayDeque(listOf(broken, FakeSource(ArrayDeque(List(2) { { chunk } }), stop)))
        assertNull(recorder { sources.removeFirst() }.run())
        assertTrue(broken.closed)
        assertEquals(3 * chunk, written.size())
    }

    @Test
    fun givesUpAfterRepeatedOpenFailures() {
        var opened = 0
        val result = recorder {
            opened++
            throw MicException("busy")
        }.run()
        assertEquals(RecordingFailure.MICROPHONE, result)
        assertEquals(Recorder.MAX_FAILURES, opened)
    }

    @Test
    fun failureCountResetsOnceAudioArrives() {
        var opened = 0
        val result = recorder {
            if (++opened == 20) stop.set(true)
            FakeSource(ArrayDeque(listOf({ chunk }, { throw MicException("dead") }, { 0 })), stop)
        }.run()
        assertNull(result)
        assertEquals(20, opened)
    }

    @Test
    fun emptyBlockingReadIsTreatedAsFailure() {
        val result = recorder { FakeSource(ArrayDeque(listOf({ 0 }, { 0 })), stop) }.run()
        assertEquals(RecordingFailure.MICROPHONE, result)
    }

    @Test
    fun stopsWhenStorageFails() {
        val source = FakeSource(ArrayDeque(List(3) { { chunk } }), stop)
        val result = recorder(sink = { _, _ -> throw IOException("full") }) { source }.run()
        assertEquals(RecordingFailure.STORAGE, result)
        assertTrue(source.closed)
    }

    @Test
    fun microphoneErrorAfterStopIsNotAFailure() {
        var opened = 0
        val result = recorder {
            if (++opened == Recorder.MAX_FAILURES) stop.set(true)
            throw MicException("busy")
        }.run()
        assertNull(result)
    }

    @Test
    fun stopBeforeStartRecordsNothing() {
        stop.set(true)
        assertNull(recorder { error("must not open") }.run())
        assertEquals(0, written.size())
    }

    @Test
    fun fileSinkAppendsWithoutWaitingForClose() {
        val file = File(tmp.root, "audio.pcm").apply { writeBytes(byteArrayOf(9)) }
        val sink = PcmFileSink(file, syncEveryBytes = 4)
        // 閉じる前でも、書いたぶんはファイルにある（強制終了しても残る）
        sink.write(byteArrayOf(1, 2, 3, 4), 2)
        assertArrayEquals(byteArrayOf(9, 1, 2), file.readBytes())
        sink.write(byteArrayOf(5, 6, 7, 8), 4)
        assertArrayEquals(byteArrayOf(9, 1, 2, 5, 6, 7, 8), file.readBytes())
        sink.close()
        assertEquals(7L, file.length())
    }
}
