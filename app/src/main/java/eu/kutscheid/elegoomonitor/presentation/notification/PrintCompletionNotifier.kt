package eu.kutscheid.elegoomonitor.presentation.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import co.touchlab.kermit.Logger
import eu.kutscheid.elegoomonitor.R
import eu.kutscheid.elegoomonitor.presentation.MainActivity
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Factory

/**
 * Remembers which prints the background refresh has seen running and posts a notification once a
 * later refresh discovers one of them completed.
 */
@Factory
class PrintCompletionNotifier(private val context: Context) {

    private val logger = Logger.withTag("PRINT_DONE")
    private val prefs = context.getSharedPreferences("print_completion", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun onPrintersDiscovered(observed: List<ObservedPrinter>, nowEpochMs: Long) {
        (val stillTracked, val finished) = PrintCompletionTracker.evaluate(
            loadTracked(),
            observed,
            nowEpochMs
        )
        saveTracked(stillTracked)
        finished.forEach(::notifyFinished)
    }

    /** Printers whose running print is being watched; the next fetch should wait for their status. */
    fun trackedPrinterIds(): Set<String> = loadTracked().mapTo(mutableSetOf()) { it.printerId }

    private fun loadTracked(): List<TrackedPrint> =
        prefs.getString(KEY_TRACKED, null)
            ?.let { runCatching { json.decodeFromString<List<TrackedPrint>>(it) }.getOrNull() }
            ?: emptyList()

    private fun saveTracked(tracked: List<TrackedPrint>) {
        prefs.edit { putString(KEY_TRACKED, json.encodeToString(tracked)) }
    }

    private fun notifyFinished(print: TrackedPrint) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            logger.i { "${print.printerName} finished, but notifications are not permitted" }
            return
        }
        ensureChannel()

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_print_done)
            .setContentTitle(context.getString(R.string.notification_print_done_title))
            .setContentText(
                context.getString(R.string.notification_print_done_text, print.printerName)
            )
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .build()

        // One notification per printer; a newer completion on the same printer replaces the old one.
        NotificationManagerCompat.from(context).notify(print.printerId.hashCode(), notification)
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_print_done),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = context.getString(R.string.notification_channel_print_done_description)
        }
        NotificationManagerCompat.from(context).createNotificationChannel(channel)
    }

    private companion object {
        const val KEY_TRACKED = "tracked_prints_json"
        const val CHANNEL_ID = "print_done"
    }
}
