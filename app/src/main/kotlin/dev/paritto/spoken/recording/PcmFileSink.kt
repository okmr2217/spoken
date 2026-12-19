package dev.paritto.spoken.recording

import java.io.Closeable
import java.io.File
import java.io.FileOutputStream

/** 録音した音声の受け手。渡された配列は使い回されるので、後で使うなら写しを取る。 */
fun interface PcmSink {
    fun write(buffer: ByteArray, length: Int)
}

/**
 * 受け取るたびにファイルへ追記する。アプリの中に貯めないので、強制終了してもそこまでの音声が残る。
 * 電源が落ちたときに備えて、[syncEveryBytes] ごとにストレージへの書き込みも終わらせる。
 */
class PcmFileSink(file: File, private val syncEveryBytes: Int = 5 * Pcm.BYTES_PER_SECOND) : PcmSink, Closeable {
    private val out = FileOutputStream(file, true)
    private var unsynced = 0

    override fun write(buffer: ByteArray, length: Int) {
        out.write(buffer, 0, length)
        unsynced += length
        if (unsynced >= syncEveryBytes) {
            out.fd.sync()
            unsynced = 0
        }
    }

    override fun close() {
        out.use { it.fd.sync() }
    }
}
