package eu.kutscheid.elegoomonitor.presentation.widget

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import co.touchlab.kermit.Logger
import eu.kutscheid.elegoomonitor.R
import eu.kutscheid.elegoomonitor.domain.DataRepository
import eu.kutscheid.elegoomonitor.domain.model.FullPrinterEntity
import eu.kutscheid.elegoomonitor.domain.model.PrinterStatus
import eu.kutscheid.elegoomonitor.domain.model.labelResId
import eu.kutscheid.elegoomonitor.presentation.DeepLinks
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.Date
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlin.time.Clock

/** Height at which the widget has room to show a second active print. */
private val TwoPrinterMinHeight = 150.dp

/**
 * Renders the stored snapshot (written by [WidgetUpdateWorker]) and, while the Glance session is
 * alive, listens to discovery live so the widget updates within seconds. Glance closes the session
 * ~45 s after it starts (sooner when the device is idle), which also ends the live listening, so the
 * sockets are only held open for that window.
 */
class PrinterWidget : GlanceAppWidget(), KoinComponent {

    // Recomposes with the real cell size so we can show one or two printers.
    override val sizeMode = SizeMode.Exact

    override val stateDefinition = PreferencesGlanceStateDefinition

    private val repository: DataRepository by inject()
    private val logger = Logger.withTag("WIDGET")

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val stored = WidgetState.decode(currentState<Preferences>()[WidgetState.DataKey])
            var live by remember { mutableStateOf<WidgetData?>(null) }
            var refreshing by remember { mutableStateOf(true) }
            var refreshRequest by remember { mutableIntStateOf(0) }

            LaunchedEffect(refreshRequest) {
                refreshing = true
                listenLive(
                    context = context,
                    id = id,
                    onData = { live = it },
                    onSettled = { refreshing = false },
                )
            }

            // The worker may write a newer snapshot while we listen; show whichever is fresher.
            val data = live?.takeIf { it.updatedAtEpochMs >= stored.updatedAtEpochMs } ?: stored
            GlanceTheme {
                WidgetContent(
                    data = data,
                    refreshing = refreshing,
                    // A tap while already listening has nothing to add; it would only restart sockets.
                    onRefresh = { if (!refreshing) refreshRequest++ },
                )
            }
        }
    }

    /**
     * Collects live discovery until the session ends. Until the results settle (every discovered
     * printer reported a real status, or [WidgetUpdateWorker.FETCH_WINDOW] passed) an empty result
     * may just mean "not discovered yet", so it doesn't replace the stored snapshot then.
     */
    private suspend fun listenLive(
        context: Context,
        id: GlanceId,
        onData: (WidgetData) -> Unit,
        onSettled: () -> Unit,
    ) {
        var settled = false
        var latest: List<FullPrinterEntity>? = null
        var published: List<WidgetPrinter>? = null

        suspend fun publish(printers: List<FullPrinterEntity>, force: Boolean = false) {
            val data = printers.toWidgetData(Clock.System.now().toEpochMilliseconds())
            // Websocket frames arrive often; only persist and redraw when the visible content changes.
            if (!force && data.printers == published) return
            published = data.printers
            onData(data)
            WidgetState.write(context, id, data)
        }

        fun settle() {
            settled = true
            onSettled()
        }

        try {
            coroutineScope {
                val settleTimer = launch {
                    delay(WidgetUpdateWorker.FETCH_WINDOW)
                    if (!settled) {
                        latest?.let { publish(it, force = true) }
                        settle()
                    }
                }
                repository.liveFullPrinters().collect { printers ->
                    latest = printers
                    if (!settled && printers.isNotEmpty() &&
                        printers.none { it.status == PrinterStatus.Unknown }
                    ) {
                        settleTimer.cancel()
                        publish(printers, force = true)
                        settle()
                    } else if (settled || printers.activePrints().isNotEmpty()) {
                        publish(printers)
                    }
                }
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            logger.e(ex) { "live widget update failed" }
            if (!settled) settle()
        }
    }
}

@Composable
private fun WidgetContent(data: WidgetData, refreshing: Boolean, onRefresh: () -> Unit) {
    val height = LocalSize.current.height
    val maxPrinters = if (height >= TwoPrinterMinHeight) 2 else 1
    val active = data.printers.take(maxPrinters)

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(16.dp)
            .clickable(actionStartActivity(DeepLinks.dashboardIntent(LocalContext.current))),
    ) {
        Header(
            updatedAtEpochMs = data.updatedAtEpochMs,
            refreshing = refreshing,
            onRefresh = onRefresh
        )
        Spacer(GlanceModifier.height(8.dp))
        when {
            !data.hasData -> CenteredMessage(LocalContext.current.getString(R.string.widget_searching))
            active.isEmpty() -> CenteredMessage(LocalContext.current.getString(R.string.widget_no_active_prints))
            else -> active.forEachIndexed { index, printer ->
                PrinterRow(printer)
                if (index < active.lastIndex) Spacer(GlanceModifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun Header(updatedAtEpochMs: Long, refreshing: Boolean, onRefresh: () -> Unit) {
    val context = LocalContext.current
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = LocalContext.current.getString(R.string.app_name),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            ),
        )
        Spacer(GlanceModifier.defaultWeight())
        if (updatedAtEpochMs > 0L && !refreshing) {
            Text(
                text = DateFormat.getTimeFormat(context).format(Date(updatedAtEpochMs)),
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp,
                ),
            )
            Spacer(GlanceModifier.width(8.dp))
        }
        Text(
            text = context.getString(
                if (refreshing) R.string.widget_refreshing else R.string.widget_refresh
            ),
            style = TextStyle(
                color = if (refreshing) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
            modifier = GlanceModifier.clickable(onRefresh),
        )
    }
}

@Composable
private fun PrinterRow(printer: WidgetPrinter) {
    val context = LocalContext.current
    val percent = (printer.progress.coerceIn(0f, 1f) * 100).roundToInt()
    // Older snapshots have no id; those rows fall through to the widget-wide dashboard click.
    val rowModifier = GlanceModifier.fillMaxWidth().let { modifier ->
        if (printer.id.isEmpty()) modifier
        else modifier.clickable(
            actionStartActivity(DeepLinks.printerDetailIntent(context, printer.id))
        )
    }
    Column(modifier = rowModifier) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = printer.name,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = GlanceModifier.defaultWeight(),
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = "$percent%",
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
        }
        Spacer(GlanceModifier.height(2.dp))
        Text(
            text = context.getString(printer.status.labelResId()),
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 11.sp,
            ),
        )
        Spacer(GlanceModifier.height(6.dp))
        LinearProgressIndicator(
            progress = printer.progress.coerceIn(0f, 1f),
            modifier = GlanceModifier.fillMaxWidth(),
            color = GlanceTheme.colors.primary,
            backgroundColor = GlanceTheme.colors.secondaryContainer,
        )
    }
}

@Composable
private fun CenteredMessage(message: String) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = message,
            style = TextStyle(
                color = GlanceTheme.colors.onSurfaceVariant,
                fontSize = 14.sp,
            ),
        )
    }
}
