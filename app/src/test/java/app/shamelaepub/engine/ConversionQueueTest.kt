package app.shamelaepub.engine

import app.shamelaepub.library.ConvertOptions
import app.shamelaepub.library.LibraryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversionQueueTest {
    private val q = ConversionQueue()
    private val s get() = q.state.value
    private fun job(id: Int, fresh: Boolean = false) = ConversionJob(id, ConvertOptions(), fresh)

    @Test
    fun aSingleBookHasNothingWaitingBehindIt() {
        q.enqueue(job(1))
        assertEquals("wait", s.current!!.phase) // shown at once, before the engine is up
        assertTrue(s.waiting.isEmpty())
        q.startNext()
        assertEquals(1, s.running!!.job.bookId)
        assertTrue(s.waiting.isEmpty())
    }

    @Test
    fun runsOneAtATimeInOrder() {
        q.enqueue(job(1)); q.enqueue(job(2)); q.enqueue(job(3))
        assertEquals(1, q.startNext()!!.bookId)
        assertNull(q.startNext())
        assertEquals(listOf(2, 3), s.waiting.map { it.bookId })
        q.complete(Finished(LibraryEntry(1, "a", createdAt = 0), "network", false))
        assertEquals(2, q.startNext()!!.bookId)
    }

    @Test
    fun theSameWorkIsQueuedOnce() {
        q.enqueue(job(1)); q.enqueue(job(1).copy(title = "known by now"))
        assertEquals(1, s.queue.size)
        q.startNext()
        q.title("العنوان") // the title arriving must not make it look like other work
        q.enqueue(job(1))
        assertTrue(s.queue.isEmpty())
        q.enqueue(job(1, fresh = true))
        assertEquals(1, s.queue.size)
    }

    @Test
    fun aBookCanBeAskedForAgainWhileItsCancelIsUnderWay() {
        q.enqueue(job(1)); q.startNext(); q.cancelCurrent()
        assertTrue(s.running!!.cancelling)
        q.enqueue(job(1))
        q.cancelled()
        assertEquals(1, q.startNext()!!.bookId)
        assertFalse(s.running!!.cancelling)
    }

    @Test
    fun cancellingAWaitingBookLeavesTheRest() {
        q.enqueue(job(1)); q.enqueue(job(2)); q.enqueue(job(3)); q.startNext()
        q.cancel(job(2))
        assertEquals(1, s.running!!.job.bookId)
        assertFalse(s.running!!.cancelling)
        assertEquals(listOf(3), s.queue.map { it.bookId })
    }

    @Test
    fun aFailureStaysWhileTheNextBookRuns() {
        q.enqueue(job(1)); q.enqueue(job(2)); q.startNext()
        q.fail("unreachable")
        q.startNext()
        assertEquals(2, s.running!!.job.bookId)
        assertEquals(1, s.failures.single().job.bookId)
        q.enqueue(job(1)) // trying again clears it
        assertTrue(s.failures.isEmpty())
    }

    @Test
    fun aFailureBeforeTheEngineStartsTakesTheNextBook() {
        q.enqueue(job(1)); q.enqueue(job(2))
        assertEquals(1, q.fail("engine")!!.job.bookId)
        assertEquals(listOf(2), s.queue.map { it.bookId })
        assertNull(ConversionQueue().fail("engine"))
    }

    @Test
    fun failingEverythingNeverLeavesAnythingRunning() {
        q.enqueue(job(1)); q.enqueue(job(2)); q.startNext()
        q.failAll("time_limit")
        assertNull(s.current)
        assertEquals(listOf(1, 2), s.failures.map { it.job.bookId })
        q.dismiss(s.failures[0])
        assertEquals(1, s.failures.size)
    }

    @Test
    fun aCancelledBookIsNotReportedAsFailed() {
        q.enqueue(job(1)); q.startNext(); q.cancelCurrent()
        q.failAll("interrupted")
        assertEquals(ConversionState(), s)
    }

    @Test
    fun progressWithNothingRunningIsIgnored() {
        q.progress("pages", 1, 2)
        q.title("x")
        assertEquals(ConversionState(), s)
    }
}
