package eu.kutscheid.elegoomonitor.presentation

import android.text.TextUtils
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.plus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import eu.kutscheid.elegoomonitor.R
import eu.kutscheid.elegoomonitor.domain.model.FullPrinterEntity
import eu.kutscheid.elegoomonitor.domain.model.PrinterStatus
import eu.kutscheid.elegoomonitor.domain.model.PrinterType
import eu.kutscheid.elegoomonitor.ui.theme.ElegooMonitorTheme
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.datetime.format.char
import kotlinx.datetime.offsetAt
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

private val timeFormatter = DateTimeComponents.Format {
    hour()
    char(':')
    minute()
}

/** Keeps content readable instead of stretching edge-to-edge on tablets and unfolded foldables. */
private val MaxContentWidth = 900.dp

@Composable
fun PrinterDetailScreen(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    printer: FullPrinterEntity,
    videoStreamUrl: String? = null,
) {
    LazyVerticalStaggeredGrid(
        contentPadding = contentPadding + PaddingValues(16.dp),
        verticalItemSpacing = 16.dp,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        columns = StaggeredGridCells.Adaptive(300.dp),
        modifier = modifier
            .widthIn(max = MaxContentWidth)
            .fillMaxWidth()
    ) {
        item {
            HeaderCard(printer)
        }
        item {
            InfoList(printer)
        }

        videoStreamUrl?.let {
            item(span = StaggeredGridItemSpan.FullLine) {
                StreamCard(url = it)
            }
        }

        item {
            ProgressCard(printer)
        }
        item {
            StatsCard(printer)
        }
    }
}

@Composable
private fun HeaderCard(printer: FullPrinterEntity, modifier: Modifier = Modifier) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        modifier = modifier
            .fillMaxWidth()
            .sharedBounds(printerDetails(printer.id))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            PrinterImage(
                type = printer.type,
                size = 128.dp,
                status = printer.status,
                modifier = Modifier.printerSharedElement(printerImageKey(printer.id)),
            )
            StatusPill(
                printer.status,
                modifier = Modifier.sharedBounds(printerStatusKey(printer.id)),
            )
        }
    }
}

@Composable
private fun InfoList(printer: FullPrinterEntity, modifier: Modifier = Modifier) {
    DetailList(
        entries = buildList {
            if (printer.resolution != null) {
                add(
                    DetailEntry(
                        label = stringResource(R.string.detail_label_resolution),
                        value = printer.resolution,
                        modifier = Modifier.printerSharedElement(printerResolutionKey(printer.id)),
                    )
                )
            }
            add(
                DetailEntry(
                    stringResource(R.string.detail_label_firmware),
                    printer.firmwareVersion
                )
            )
        },
        modifier = modifier,
    )
}

@Composable
private fun ProgressCard(printer: FullPrinterEntity, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val progress by animateFloatAsState(
                targetValue = printer.progress.toFloat(),
                label = "printProgress",
            )
            if (!progress.isNaN()) {
                Box(contentAlignment = Alignment.Center) {
                    CircularWavyProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.size(144.dp),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(
                                R.string.printer_progress_percent_short,
                                progress * 100
                            ),
                            style = MaterialTheme.typography.displaySmallEmphasized,
                        )
                        Text(
                            text = stringResource(R.string.detail_label_complete),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            Text(
                text = stringResource(
                    R.string.current_layer,
                    printer.currentLayer,
                    printer.totalLayers
                ),
                style = MaterialTheme.typography.titleMediumEmphasized,
            )
        }
    }
}

@Composable
private fun StatsCard(printer: FullPrinterEntity, modifier: Modifier = Modifier) {
    val eta = remember(printer.estimatedTime) {
        Clock.System.now().plus(printer.estimatedTime).format(
            timeFormatter,
            offset = TimeZone.currentSystemDefault().offsetAt(Clock.System.now()),
        )
    }
    DetailList(
        entries = listOf(
            DetailEntry(
                stringResource(R.string.elapsed_time_label),
                formatDuration(printer.elapsedTime)
            ),
            DetailEntry(
                stringResource(R.string.estimated_leftover_time_label),
                formatDuration(printer.estimatedTime)
            ),
            DetailEntry(stringResource(R.string.eta_label), eta, emphasize = true),
        ),
        modifier = modifier,
    )
}

private class DetailEntry(
    val label: String,
    val value: String,
    val emphasize: Boolean = false,
    val modifier: Modifier = Modifier,
)

/** A Material 3 Expressive segmented list: one rounded group whose rows are split by small gaps. */
@Composable
private fun DetailList(entries: List<DetailEntry>, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        entries.forEachIndexed { index, entry ->
            val colors = if (entry.emphasize) {
                ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    trailingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            } else {
                ListItemDefaults.segmentedColors()
            }
            SegmentedListItem(
                shapes = ListItemDefaults.segmentedShapes(index = index, count = entries.size),
                colors = colors,
                modifier = entry.modifier,
                trailingContent = {
                    Text(
                        text = entry.value,
                        style = if (entry.emphasize) {
                            MaterialTheme.typography.titleLargeEmphasized
                        } else {
                            MaterialTheme.typography.titleMedium
                        },
                    )
                },
            ) {
                Text(entry.label)
            }
        }
    }
}

private fun formatDuration(duration: Duration): String =
    duration.toComponents { hours, minutes, seconds, _ -> "${hours}h ${minutes}m ${seconds}s" }

/**
 * Renders a Motion-JPEG stream. Media3/ExoPlayer can't decode MJPEG, so the frames are shown via a
 * WebView `<img>` which the browser engine refreshes in place. Reloaded only when [url] changes so
 * frequent status recompositions don't restart the stream.
 */
@Composable
private fun StreamCard(url: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
    ) {
        key(url) {
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        // AndroidView defaults to WRAP_CONTENT, which puts WebView into its
                        // content-sized mode where CSS percentage heights resolve to 0. The real
                        // size comes from the Compose modifier, so just fill it.
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(android.graphics.Color.BLACK)
                        // Loading the stream URL directly makes Chromium show it as a bare image
                        // document at its intrinsic size (640x360), which it never scales up, so on
                        // wide screens it sat in a corner. Wrapping it lets CSS fit it to the view.
                        loadDataWithBaseURL(url, streamPageHtml(url), "text/html", "utf-8", null)
                    }
                },
                onRelease = { it.destroy() },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f),
            )
        }
    }
}

/**
 * A page whose only content is the stream, letterboxed to fill the viewport at any size. The URL
 * comes from discovery (printer IP + fixed path) but is escaped anyway since it lands in markup.
 */
private fun streamPageHtml(url: String): String {
    val src = TextUtils.htmlEncode(url)
    return """
        <!doctype html>
        <html><head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <style>
          html, body { margin: 0; width: 100%; height: 100%; background: #000; overflow: hidden; }
          img { display: block; width: 100%; height: 100%; object-fit: contain; }
        </style>
        </head><body><img src="$src" alt=""></body></html>
    """.trimIndent()
}

@Preview(showBackground = true)
@Composable
private fun PrinterDetailScreenPreview() {
    ElegooMonitorTheme {
        PrinterDetailScreen(
            printer = FullPrinterEntity(
                name = "Mars 4 Ultra",
                type = PrinterType.MARS_4,
                status = PrinterStatus.Printing,
                mainboardID = "MB1",
                ipAddress = "192.168.1.42",
                lastSeen = Clock.System.now(),
                id = "",
                resolution = "4098 x 2560",
                firmwareVersion = "1.2.3",
                totalLayers = 10000,
                currentLayer = 6234,
                elapsedTime = 12345.seconds,
                estimatedTime = 1.5.hours,
                progress = 0.62,
            )
        )
    }
}

@Preview(showBackground = true, widthDp = 840, heightDp = 720)
@Composable
private fun PrinterDetailScreenWidePreview() {
    ElegooMonitorTheme {
        PrinterDetailScreen(
            printer = FullPrinterEntity(
                name = "Saturn 3 Ultra",
                type = PrinterType.SATURN_3,
                status = PrinterStatus.Printing,
                mainboardID = "MB1",
                ipAddress = "192.168.1.42",
                lastSeen = Clock.System.now(),
                id = "",
                resolution = "11520 x 5120",
                firmwareVersion = "2.0.1",
                totalLayers = 8000,
                currentLayer = 2100,
                elapsedTime = 8000.seconds,
                estimatedTime = 3.2.hours,
                progress = 0.26,
            )
        )
    }
}
