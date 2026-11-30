package eu.kutscheid.elegoomonitor.presentation

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.navigation3.runtime.NavKey

/** Where a deep link asks the app to go. */
sealed interface DeepLink {
    /** `elegoomonitor://dashboard` */
    data object Dashboard : DeepLink

    /** `elegoomonitor://printer/<printerId>` */
    data class PrinterDetail(val printerId: String) : DeepLink
}

object DeepLinks {
    private const val SCHEME = "elegoomonitor"
    private const val HOST_DASHBOARD = "dashboard"
    private const val HOST_PRINTER = "printer"

    fun dashboardIntent(context: Context): Intent =
        viewIntent(context, Uri.Builder().scheme(SCHEME).authority(HOST_DASHBOARD).build())

    fun printerDetailIntent(context: Context, printerId: String): Intent =
        viewIntent(
            context,
            Uri.Builder().scheme(SCHEME).authority(HOST_PRINTER).appendPath(printerId).build(),
        )

    private fun viewIntent(context: Context, uri: Uri) =
        Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java)

    /**
     * The destination a launch intent asks for, or null (e.g. a plain launcher start). Ignores
     * relaunches from Recents: those re-deliver the original deep link, which would otherwise yank
     * the user back to where that link pointed.
     */
    fun from(intent: Intent?): DeepLink? {
        if (intent == null || intent.action != Intent.ACTION_VIEW) return null
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
        val uri = intent.data ?: return null
        if (uri.scheme != SCHEME) return null
        return when (uri.host) {
            HOST_DASHBOARD -> DeepLink.Dashboard
            HOST_PRINTER -> uri.pathSegments.singleOrNull()
                ?.takeIf { it.isNotBlank() }
                ?.let(DeepLink::PrinterDetail)

            else -> null
        }
    }
}

/** Applies [link] to the back stack without stacking duplicate screens. */
fun MutableList<NavKey>.navigateTo(link: DeepLink) {
    when (link) {
        DeepLink.Dashboard -> popToDashboard()
        is DeepLink.PrinterDetail -> showPrinterDetail(link.printerId)
    }
}

/**
 * Shows the detail of [printerId] without stacking duplicates: an existing entry for that printer is
 * reused (everything above it is popped), otherwise we pop back to the dashboard and push the detail.
 */
fun MutableList<NavKey>.showPrinterDetail(printerId: String) {
    val target = Destination.PrinterDetail(printerId)
    val existing = indexOf(target)
    if (existing >= 0) {
        popAbove(existing)
        return
    }
    popToDashboard()
    add(target)
}

/** Pops everything above the dashboard, or resets the stack to it if it isn't on the stack. */
fun MutableList<NavKey>.popToDashboard() {
    val dashboard = indexOf(Destination.PrinterList)
    if (dashboard >= 0) {
        popAbove(dashboard)
    } else {
        clear()
        add(Destination.PrinterList)
    }
}

private fun MutableList<NavKey>.popAbove(index: Int) {
    while (lastIndex > index) removeAt(lastIndex)
}
