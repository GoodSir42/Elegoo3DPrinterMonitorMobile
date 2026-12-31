package eu.kutscheid.elegoomonitor.presentation.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import co.touchlab.kermit.Logger
import eu.kutscheid.elegoomonitor.data.wear.WearInterest
import eu.kutscheid.elegoomonitor.data.wear.WearSyncPublisher
import eu.kutscheid.elegoomonitor.domain.DataRepository
import eu.kutscheid.elegoomonitor.domain.model.FullPrinterEntity
import eu.kutscheid.elegoomonitor.presentation.notification.ObservedPrinter
import eu.kutscheid.elegoomonitor.presentation.notification.PrintCompletionNotifier
import eu.kutscheid.elegoomonitor.presentation.widget.PrinterWidgetScheduler.INTERVAL
import eu.kutscheid.elegoomonitor.shared.sync.PrintSnapshot
import io.ktor.utils.io.CancellationException
import org.koin.android.annotation.KoinWorker
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Does a single quick discovery fetch, writes the active prints into the widget's Glance state and
 * publishes the leading one to any paired watch, then schedules the next run. WorkManager's real
 * periodic minimum is 15 minutes, so a ~10-minute cadence is achieved by a self-rescheduling one-time
 * job. The OS may still stretch the interval under Doze.
 *
 * The watch shares this fetch rather than scanning for itself, which would keep its radio awake far
 * longer than a watch battery tolerates.
 */
@KoinWorker
class WidgetUpdateWorker(
    context: Context,
    params: WorkerParameters,
    private val dataRepository: DataRepository,
    private val completionNotifier: PrintCompletionNotifier,
    private val wearSyncPublisher: WearSyncPublisher,
) : CoroutineWorker(context, params) {

    private val logger = Logger.withTag("WIDGET")
    override suspend fun doWork(): Result {
        val capturedAt = Clock.System.now().toEpochMilliseconds()

        val discovered = try {
            dataRepository.snapshotFullPrinters(
                window = FETCH_WINDOW,
                awaitIds = completionNotifier.trackedPrinterIds(),
            )
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            logger.e(ex) { "widget fetch failed" }
            null
        }
        val active = discovered?.activePrints()

        discovered?.let { printers ->
            completionNotifier.onPrintersDiscovered(
                observed = printers.map { (val id1 = id, val name, val status) ->
                    ObservedPrinter(
                        id1,
                        name,
                        status
                    )
                },
                nowEpochMs = capturedAt,
            )
        }

        if (discovered != null && active != null) {
            writeState(discovered.toWidgetData(capturedAt))
            wearSyncPublisher.publish(
                snapshot = active.firstOrNull()?.toPrintSnapshot(capturedAt),
                capturedAtEpochMs = capturedAt,
            )
        }

        val stillNeeded = rescheduleIfStillNeeded()
        return when {
            active != null -> Result.success()
            // A transient failure is worth retrying, but not once nothing is displaying the data.
            stillNeeded -> Result.retry()
            else -> Result.success()
        }
    }

    /**
     * Continues the chain only while something is actually displaying the data — a placed widget, or
     * a watch complication that has asked recently. Otherwise the chain would keep scanning forever
     * after the last widget was removed. Returns whether the chain was kept alive.
     */
    private suspend fun rescheduleIfStillNeeded(): Boolean {
        val hasWidgets = GlanceAppWidgetManager(applicationContext)
            .getGlanceIds(PrinterWidget::class.java)
            .isNotEmpty()
        val needed = hasWidgets || WearInterest(applicationContext).isWatchInterested()
        if (needed) {
            PrinterWidgetScheduler.schedule(applicationContext)
        } else {
            logger.d { "no widget and no recent watch request, stopping the refresh chain" }
        }
        return needed
    }

    private suspend fun writeState(data: WidgetData) {
        val manager = GlanceAppWidgetManager(applicationContext)
        manager.getGlanceIds(PrinterWidget::class.java).forEach { id ->
            WidgetState.write(applicationContext, id, data)
        }
        PrinterWidget().updateAll(applicationContext)
    }

    companion object {
        /** Window we stay subscribed to discovery: enough for the UDP reply and a first websocket frame. */
        val FETCH_WINDOW = 8.seconds
    }
}

/** Maps a discovered printer onto the compact snapshot the watch complication renders. */
private fun FullPrinterEntity.toPrintSnapshot(capturedAtEpochMs: Long) = PrintSnapshot(
    printerName = name,
    progress = progress.toFloat(),
    status = status,
    currentLayer = currentLayer,
    totalLayers = totalLayers,
    remainingSeconds = estimatedTime.inWholeSeconds,
    capturedAtEpochMs = capturedAtEpochMs,
)

/**
 * Enqueues the self-rescheduling background refresh chain. The widget's Refresh button doesn't go
 * through here: it listens to discovery live inside the Glance session instead (see [PrinterWidget]).
 */
object PrinterWidgetScheduler {
    private const val UNIQUE_WORK = "printer_widget_refresh"
    private val INTERVAL = 10.minutes

    private fun request(delaySeconds: Long) =
        OneTimeWorkRequestBuilder<WidgetUpdateWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

    private fun requestImmediate() =
        OneTimeWorkRequestBuilder<WidgetUpdateWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

    /**
     * Queues the next refresh [INTERVAL] out. Called from inside the running worker, so it appends to
     * the chain: REPLACE would cancel the very worker that is calling it (and swallow its retry).
     */
    fun schedule(context: Context) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(
                UNIQUE_WORK,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                request(INTERVAL.inWholeSeconds)
            )
    }

    /** Restarts the chain with a refresh as soon as constraints allow (first widget placed). */
    fun scheduleNow(context: Context) {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.REPLACE, requestImmediate())
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
    }
}
