package eu.kutscheid.elegoomonitor.presentation.notification

import eu.kutscheid.elegoomonitor.domain.model.PrinterStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PrintCompletionTrackerTest {

    private val now = 1_000_000_000L

    private fun tracked(id: String = "a", seenAt: Long = now - 1) =
        TrackedPrint(id, "Printer $id", seenAt)

    private fun observed(id: String = "a", status: PrinterStatus) =
        ObservedPrinter(id, "Printer $id", status)

    @Test
    fun `starts tracking a printer seen printing`() {
        (val stillTracked, val finished) = PrintCompletionTracker.evaluate(
            emptyList(),
            listOf(observed(status = PrinterStatus.Printing)),
            now
        )
        assertEquals(listOf(TrackedPrint("a", "Printer a", now)), stillTracked)
        assertTrue(finished.isEmpty())
    }

    @Test
    fun `does not notify for a printer that was already complete when first seen`() {
        (val stillTracked, val finished) = PrintCompletionTracker.evaluate(
            emptyList(),
            listOf(observed(status = PrinterStatus.Complete)),
            now
        )
        assertTrue(stillTracked.isEmpty())
        assertTrue(finished.isEmpty())
    }

    @Test
    fun `reports a tracked print that is now complete`() {
        (val stillTracked, val finished) = PrintCompletionTracker.evaluate(
            listOf(tracked()),
            listOf(observed(status = PrinterStatus.Complete)),
            now
        )
        assertEquals(listOf("a"), finished.map { it.printerId })
        assertTrue(stillTracked.isEmpty())
    }

    @Test
    fun `drops a tracked print that was cancelled without notifying`() {
        (val stillTracked, val finished) = PrintCompletionTracker.evaluate(
            listOf(tracked()),
            listOf(observed(status = PrinterStatus.Cancelled)),
            now
        )
        assertTrue(stillTracked.isEmpty())
        assertTrue(finished.isEmpty())
    }

    @Test
    fun `keeps a tracked printer missing from discovery until it is too old`() {
        val recent = PrintCompletionTracker.evaluate(listOf(tracked()), emptyList(), now)
        assertEquals(1, recent.stillTracked.size)

        val stale = tracked(seenAt = now - PrintCompletionTracker.FORGET_AFTER.inWholeMilliseconds)
        assertTrue(
            PrintCompletionTracker.evaluate(
                listOf(stale),
                emptyList(),
                now
            ).stillTracked.isEmpty()
        )
    }

    @Test
    fun `keeps tracking a printer whose status is not known yet`() {
        (val stillTracked, val finished) = PrintCompletionTracker.evaluate(
            listOf(tracked()),
            listOf(observed(status = PrinterStatus.Unknown)),
            now
        )
        assertEquals(listOf(tracked()), stillTracked)
        assertTrue(finished.isEmpty())
    }
}
