package eu.kutscheid.elegoomonitor.presentation.notification

import eu.kutscheid.elegoomonitor.domain.model.PrinterStatus
import eu.kutscheid.elegoomonitor.domain.model.isActivePrint
import kotlinx.serialization.Serializable
import kotlin.time.Duration.Companion.days

/** A print the widget refresh has seen running and is waiting to see finish. */
@Serializable
data class TrackedPrint(
    val printerId: String,
    val printerName: String,
    /** Last refresh in which the printer was seen at all, to eventually forget vanished printers. */
    val lastSeenAtEpochMs: Long,
)

/** The bits of a discovered printer the tracker cares about. */
data class ObservedPrinter(
    val id: String,
    val name: String,
    val status: PrinterStatus,
)

data class TrackingResult(
    val stillTracked: List<TrackedPrint>,
    val finished: List<TrackedPrint>,
)

/**
 * Pure transition logic: compares the prints seen running in earlier refreshes against the current
 * discovery snapshot. Only a print that was seen running and is now reported as [PrinterStatus.Complete]
 * counts as finished, so a printer that is already idle when first discovered never notifies.
 */
object PrintCompletionTracker {

    /** How long a tracked printer may be missing from discovery before it is forgotten. */
    val FORGET_AFTER = 1.days

    fun evaluate(
        tracked: List<TrackedPrint>,
        observed: List<ObservedPrinter>,
        nowEpochMs: Long,
    ): TrackingResult {
        val observedById = observed.associateBy { it.id }
        val stillTracked = mutableListOf<TrackedPrint>()
        val finished = mutableListOf<TrackedPrint>()

        tracked.forEach { print ->
            val current = observedById[print.printerId]
            when {
                // The discovery window can end before every printer answered (or before a
                // websocket printer sent its first status): keep waiting a while.
                current == null || current.status == PrinterStatus.Unknown -> {
                    if (nowEpochMs - print.lastSeenAtEpochMs < FORGET_AFTER.inWholeMilliseconds) {
                        stillTracked += print
                    }
                }

                current.status == PrinterStatus.Complete ->
                    finished += print.copy(
                        printerName = current.name,
                        lastSeenAtEpochMs = nowEpochMs
                    )

                current.status.isActivePrint ->
                    stillTracked += print.copy(
                        printerName = current.name,
                        lastSeenAtEpochMs = nowEpochMs
                    )

                // Cancelled, back to ready, unknown…: the print ended without completing.
                else -> Unit
            }
        }

        val trackedIds = tracked.map { it.printerId }.toSet()
        observed
            .filter { (val id, val status) -> status.isActivePrint && id !in trackedIds }
            .forEach { (val id, val name) -> stillTracked += TrackedPrint(id, name, nowEpochMs) }

        return TrackingResult(stillTracked, finished)
    }
}
