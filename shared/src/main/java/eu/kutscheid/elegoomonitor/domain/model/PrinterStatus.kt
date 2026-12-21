package eu.kutscheid.elegoomonitor.domain.model

import eu.kutscheid.elegoomonitor.domain.model.PrinterStatus.Companion.MACHINE_PRINTING
import eu.kutscheid.elegoomonitor.shared.R
import kotlinx.serialization.Serializable

@Serializable
enum class PrinterStatus {
    Ready,
    Preparing,
    Printing,
    Retracting,
    Exposing,
    Lifting,
    Pausing,
    Paused,
    Cancelling,
    Finalizing,
    Cancelled,
    Complete,
    Unknown;

    companion object {
        /** Maps an SDCP `PrintInfo.Status` code (from either the UDP or websocket payload) to a status. */
        fun fromStatusCode(code: Int?): PrinterStatus = when (code) {
            0 -> Ready
            1 -> Printing
            2 -> Retracting
            3 -> Exposing
            4 -> Lifting
            5, 6 -> Pausing
            7 -> Paused
            9 -> Cancelling
            12 -> Finalizing
            13 -> Cancelled
            16 -> Complete
            else -> Unknown
        }

        /**
         * Maps the `PrintInfo.Status` code of the websocket status feed (protocol V3, e.g. the
         * Centauri Carbon) to a status. These codes differ from the UDP ones in [fromStatusCode].
         *
         * [machineStates] is the frame's `CurrentStatus` list. Codes 0 and 1 mean different things
         * depending on whether it contains [MACHINE_PRINTING]: while a job runs they are
         * preparation steps, otherwise "waiting" and "stopping".
         *
         * Taken from how the printer's own web UI labels the codes. It never labels 7, but only
         * checks it next to pausing (5) and resuming (12) to disable the pause and stop buttons; it
         * is assumed to be the stop in progress.
         */
        fun fromLiveStatusCode(code: Int?, machineStates: List<Int> = emptyList()): PrinterStatus {
            val jobRunning = MACHINE_PRINTING in machineStates
            return when (code) {
                0 -> if (jobRunning) Preparing else Ready
                1 -> if (jobRunning) Preparing else Cancelling
                5 -> Pausing
                6 -> Paused
                7 -> Cancelling
                8, 14 -> Cancelled
                9 -> Complete
                // Checking the file before it starts.
                10 -> Preparing
                // Resuming after a pause or a power loss.
                12 -> Printing
                13 -> Printing
                // Preparation steps the web UI shows as one "loading" state.
                15, 16, 18, 19, 20, 21 -> Preparing
                else -> Unknown
            }
        }

        /** `CurrentStatus` entry of the websocket feed meaning a print job is active. */
        private const val MACHINE_PRINTING = 1

    }
}

/**
 * Statuses that represent a print currently in progress — what the phone widget and the watch
 * complication both treat as "active".
 */
val PrinterStatus.isActivePrint: Boolean
    get() = when (this) {
        PrinterStatus.Preparing,
        PrinterStatus.Printing,
        PrinterStatus.Retracting,
        PrinterStatus.Exposing,
        PrinterStatus.Lifting,
        PrinterStatus.Pausing,
        PrinterStatus.Paused,
        PrinterStatus.Finalizing -> true

        PrinterStatus.Ready,
        PrinterStatus.Cancelling,
        PrinterStatus.Cancelled,
        PrinterStatus.Complete,
        PrinterStatus.Unknown -> false
    }

/**
 * String resource for a status label, usable outside Compose. Lives here rather than in each app so
 * the phone UI, the phone widget and the watch all resolve the same translated labels.
 */
fun PrinterStatus.labelResId(): Int = when (this) {
    PrinterStatus.Ready -> R.string.printer_status_ready
    PrinterStatus.Preparing -> R.string.printer_status_preparing
    PrinterStatus.Printing -> R.string.printer_status_printing
    PrinterStatus.Retracting -> R.string.printer_status_retracting
    PrinterStatus.Exposing -> R.string.printer_status_exposing
    PrinterStatus.Lifting -> R.string.printer_status_lifting
    PrinterStatus.Pausing -> R.string.printer_status_pausing
    PrinterStatus.Paused -> R.string.printer_status_paused
    PrinterStatus.Cancelling -> R.string.printer_status_cancelling
    PrinterStatus.Finalizing -> R.string.printer_status_finalizing
    PrinterStatus.Cancelled -> R.string.printer_status_cancelled
    PrinterStatus.Complete -> R.string.printer_status_complete
    PrinterStatus.Unknown -> R.string.printer_status_unknown
}
