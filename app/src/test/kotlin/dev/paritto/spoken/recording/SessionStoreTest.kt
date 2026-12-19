package dev.paritto.spoken.recording

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

private const val DAY = 24 * 60 * 60 * 1000L
private const val NOW = 1_800_000_000_000L

class SessionStoreTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var root: File
    private var clock = NOW
    private lateinit var store: SessionStore

    @Before
    fun setUp() {
        root = File(tmp.root, "sessions")
        store = SessionStore(root) { clock }
    }

    private fun add(at: Long, bytes: Int = Pcm.BYTES_PER_SECOND): Session {
        clock = at
        val session = store.create()
        session.audioFile.writeBytes(ByteArray(bytes))
        clock = NOW
        return session
    }

    private fun ids() = store.list().map { it.id }

    @Test
    fun emptyWhenNothingRecorded() {
        assertEquals(emptyList<Session>(), store.list())
        store.prune(null)
    }

    @Test
    fun listsNewestFirstWithDuration() {
        add(NOW - 2000, bytes = Pcm.BYTES_PER_SECOND * 3)
        add(NOW - 1000)
        assertEquals(listOf(NOW - 1000, NOW - 2000), ids())
        assertEquals(listOf(1000L, 3000L), store.list().map { it.durationMs })
    }

    @Test
    fun sameMillisecondGetsAnotherId() {
        assertEquals(listOf(NOW, NOW + 1), listOf(store.create().id, store.create().id))
    }

    @Test
    fun createFailsWhenRootCannotBeMade() {
        root.writeText("not a directory")
        assertThrows(IOException::class.java) { store.create() }
    }

    @Test
    fun truncatedFileIsStillUsable() {
        // 最後のサンプルが1バイトだけ書かれて終わった場合
        add(NOW - 1000, bytes = Pcm.BYTES_PER_SECOND + 1)
        assertEquals(1000L, store.list().single().durationMs)
    }

    @Test
    fun pruneRemovesSessionsWithoutAudio() {
        val noAudio = add(NOW - 3000, bytes = 0)
        val halfSample = add(NOW - 2000, bytes = 1)
        val recorded = add(NOW)
        store.prune(recorded.id)
        assertFalse(noAudio.audioFile.parentFile!!.exists())
        assertFalse(halfSample.audioFile.parentFile!!.exists())
        assertEquals(listOf(NOW), ids())
    }

    @Test
    fun keepsEverythingWithinSevenDaysEvenOverTwenty() {
        repeat(30) { add(NOW - 6 * DAY - it) }
        store.prune(null)
        assertEquals(30, ids().size)
    }

    @Test
    fun keepsTwentyEvenWhenOld() {
        val old = (1L..25L).map { add(NOW - 30 * DAY - it).id }
        val recorded = add(NOW)
        store.prune(recorded.id)
        assertEquals(listOf(NOW) + old.take(19), ids())
    }

    @Test
    fun failedRecordingDoesNotPushOutOldOne() {
        val old = (1L..20L).map { add(NOW - 30 * DAY - it).id }
        store.create()
        store.prune(null)
        assertEquals(old, ids())
    }

    @Test
    fun justRecordedSessionSurvivesClockGoingBack() {
        repeat(25) { add(NOW + it) }
        val recorded = add(NOW - 30 * DAY)
        store.prune(recorded.id)
        assertTrue(recorded.id in ids())
    }

    @Test
    fun ignoresUnknownFiles() {
        add(NOW - 1000)
        File(root, "memo.txt").writeText("x")
        File(root, "other").mkdir()
        store.prune(null)
        assertEquals(1, ids().size)
        assertTrue(File(root, "memo.txt").exists())
        assertTrue(File(root, "other").exists())
    }

    @Test
    fun sevenDayBoundary() {
        val ids = listOf(NOW, NOW - SessionStore.KEEP_MS, NOW - SessionStore.KEEP_MS - 1)
        assertEquals(listOf(NOW - SessionStore.KEEP_MS - 1), SessionStore.expiredIds(ids, NOW, keepCount = 0))
    }
}
