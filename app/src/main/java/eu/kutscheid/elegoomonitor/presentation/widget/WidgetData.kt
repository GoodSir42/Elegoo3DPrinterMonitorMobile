package eu.kutscheid.elegoomonitor.presentation.widget

import android.content.Context
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import eu.kutscheid.elegoomonitor.domain.model.FullPrinterEntity
import eu.kutscheid.elegoomonitor.domain.model.PrinterStatus
import eu.kutscheid.elegoomonitor.domain.model.isActivePrint
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Snapshot the widget renders. Persisted as JSON in the Glance state store, updated by the worker. */
@Serializable
data class WidgetData(
    val printers: List<WidgetPrinter> = emptyList(),
    val updatedAtEpochMs: Long = 0L,
    /** Distinguishes "not fetched yet" from "fetched, nothing printing". */
    val hasData: Boolean = false,
)

@Serializable
data class WidgetPrinter(
    /** Printer id for the detail deep link; empty in snapshots stored before ids were added. */
    val id: String = "",
    val name: String,
    /** Print progress in the range 0f..1f. */
    val progress: Float,
    val status: PrinterStatus,
)

/** Most-progressed prints first: the widget shows the leading prints and the watch the first. */
internal fun List<FullPrinterEntity>.activePrints(): List<FullPrinterEntity> =
    filter { it.status.isActivePrint }.sortedByDescending { it.progress }

internal fun List<FullPrinterEntity>.toWidgetData(capturedAtEpochMs: Long) = WidgetData(
    printers = activePrints().take(WidgetState.MAX_PRINTERS)
        .map { (val id, val name, val status, val progress) ->
        WidgetPrinter(
            id = id,
            name = name,
            progress = progress.toFloat(),
            status = status
        )
    },
    updatedAtEpochMs = capturedAtEpochMs,
    hasData = true,
)

internal object WidgetState {
    /** Preferences key holding the serialized [WidgetData]. */
    val DataKey = stringPreferencesKey("widget_data_json")

    const val MAX_PRINTERS = 2

    val json = Json { ignoreUnknownKeys = true }

    fun encode(data: WidgetData): String = json.encodeToString(data)

    fun decode(raw: String?): WidgetData =
        raw?.let { runCatching { json.decodeFromString<WidgetData>(it) }.getOrNull() }
            ?: WidgetData()

    /** Persists [data] for one widget instance. Callers still need to trigger a Glance update. */
    suspend fun write(context: Context, id: GlanceId, data: WidgetData) {
        val encoded = encode(data)
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { prefs ->
            prefs.toMutablePreferences().apply { this[DataKey] = encoded }
        }
    }
}
