package dev.paritto.spoken.recording

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 1回の発話。[id] は録音を始めた時刻（エポックミリ秒）で、フォルダの名前にもなる。 */
data class Session(val id: Long, val audioFile: File, val durationMs: Long)

/**
 * セッションごとに `<root>/<id>/audio.pcm` を置く。
 * 文字起こしと整形の結果も、後の段階で同じフォルダに足す。
 */
class SessionStore(private val root: File, private val now: () -> Long = System::currentTimeMillis) {

    /** 空のセッションを作る。作れなければ [IOException]。 */
    fun create(): Session {
        if (!root.isDirectory && !root.mkdirs() && !root.isDirectory) throw IOException("cannot create session root")
        var id = now()
        while (dir(id).exists()) id++
        if (!dir(id).mkdir()) throw IOException("cannot create session directory")
        return load(id)
    }

    /** 音声のあるセッションを、新しい順に返す。 */
    fun list(): List<Session> = all().filter { it.durationMs > 0 }

    /**
     * 残す量を超えたセッションと、音声が空のセッションを消す。
     * 録音中には呼ばない。[justRecordedId] は、時計が戻って古く見えても消さない。
     */
    fun prune(justRecordedId: Long?) {
        val (empty, recorded) = all().partition { it.durationMs == 0L }
        val expired = expiredIds(recorded.map { it.id }, now()) - setOfNotNull(justRecordedId)
        (empty.map { it.id } + expired).forEach { dir(it).deleteRecursively() }
    }

    private fun all(): List<Session> = root.listFiles().orEmpty()
        .filter { it.isDirectory }
        .mapNotNull { it.name.toLongOrNull() }
        .sortedDescending()
        .map(::load)

    private fun load(id: Long): Session {
        val audio = File(dir(id), AUDIO_FILE)
        return Session(id, audio, Pcm.durationMs(audio.length()))
    }

    private fun dir(id: Long) = File(root, id.toString())

    companion object {
        const val KEEP_COUNT = 20
        val KEEP_MS = TimeUnit.DAYS.toMillis(7)
        private const val AUDIO_FILE = "audio.pcm"

        /** 最新 [keepCount] 件と7日分の、多いほうを残す。どちらにも入らないものを返す。 */
        fun expiredIds(ids: List<Long>, now: Long, keepCount: Int = KEEP_COUNT): List<Long> =
            ids.sortedDescending().drop(keepCount).filter { it < now - KEEP_MS }
    }
}
