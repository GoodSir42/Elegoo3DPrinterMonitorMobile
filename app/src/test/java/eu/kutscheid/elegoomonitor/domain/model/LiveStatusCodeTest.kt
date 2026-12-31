package eu.kutscheid.elegoomonitor.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** The websocket (protocol V3) `PrintInfo.Status` codes, as the printer's own web UI labels them. */
class LiveStatusCodeTest {

    private val idle = listOf(0)
    private val jobRunning = listOf(1)

    @Test
    fun `codes 0 and 1 depend on whether a job is running`() {
        assertEquals(PrinterStatus.Ready, PrinterStatus.fromLiveStatusCode(0, idle))
        assertEquals(PrinterStatus.Preparing, PrinterStatus.fromLiveStatusCode(0, jobRunning))
        assertEquals(PrinterStatus.Cancelling, PrinterStatus.fromLiveStatusCode(1, idle))
        assertEquals(PrinterStatus.Preparing, PrinterStatus.fromLiveStatusCode(1, jobRunning))
    }

    @Test
    fun `job codes map to their status`() {
        val expected = mapOf(
            5 to PrinterStatus.Pausing,
            6 to PrinterStatus.Paused,
            7 to PrinterStatus.Cancelling,
            8 to PrinterStatus.Cancelled,
            9 to PrinterStatus.Complete,
            10 to PrinterStatus.Preparing,
            12 to PrinterStatus.Printing,
            13 to PrinterStatus.Printing,
            14 to PrinterStatus.Cancelled,
            15 to PrinterStatus.Preparing,
            16 to PrinterStatus.Preparing,
            18 to PrinterStatus.Preparing,
            19 to PrinterStatus.Preparing,
            20 to PrinterStatus.Preparing,
            21 to PrinterStatus.Preparing,
        )
        expected.forEach { [code, status] ->
            assertEquals("code $code", status, PrinterStatus.fromLiveStatusCode(code, jobRunning))
        }
    }

    @Test
    fun `codes the web UI does not know stay unknown`() {
        listOf(2, 3, 4, 11, 17, 22, null).forEach { code ->
            assertEquals(
                "code $code",
                PrinterStatus.Unknown,
                PrinterStatus.fromLiveStatusCode(code, jobRunning)
            )
        }
    }
}
