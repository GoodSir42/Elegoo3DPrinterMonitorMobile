package eu.kutscheid.elegoomonitor.domain.model

import eu.kutscheid.elegoomonitor.data.model.PrinterItem
import eu.kutscheid.elegoomonitor.data.model.StatusMessage
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
data class FullPrinterEntity(
    val lastSeen: Instant,
    val id: String,
    val mainboardID: String,
    val ipAddress: String,
    val name: String,
    val type: PrinterType,
    val status: PrinterStatus,
    val resolution: String?,
    val firmwareVersion: String,
    val totalLayers: Long,
    val currentLayer: Long,
    val elapsedTime: Duration,
    val estimatedTime: Duration,
    val progress: Double,
    val nozzleTemperature: Temperature? = null,
    val bedTemperature: Temperature? = null,
    val light: LightState? = null,
) {
    constructor(dataModel: PrinterItem) : this(
        lastSeen = Clock.System.now(),
        id = dataModel.id,
        mainboardID = dataModel.data.attributes.mainboardID,
        ipAddress = dataModel.data.attributes.mainboardIP,
        name = dataModel.data.attributes.name,
        type = when (dataModel.data.attributes.machineName) {
            "ELEGOO Mars 4 Ultra" -> PrinterType.MARS_4
            "ELEGOO Saturn 3 Ultra" -> PrinterType.SATURN_3
            "Centauri Carbon" -> PrinterType.CENTAURI_CARBON
            else -> PrinterType.UNKNOWN
        },
        status = PrinterStatus.fromStatusCode(dataModel.data.status?.printInfo?.status),
        resolution = dataModel.data.attributes.resolution,
        firmwareVersion = dataModel.data.attributes.firmwareVersion,
        currentLayer = dataModel.data.status?.printInfo?.currentLayer ?: 0L,
        totalLayers = dataModel.data.status?.printInfo?.totalLayer ?: 0L,
        elapsedTime = (dataModel.data.status?.printInfo?.currentTicks ?: 0L).milliseconds,
        estimatedTime = ((dataModel.data.status?.printInfo?.totalTicks
            ?: 0L) - (dataModel.data.status?.printInfo?.currentTicks ?: 0L)).milliseconds,
        progress = progressFor(
            PrinterStatus.fromStatusCode(dataModel.data.status?.printInfo?.status),
            dataModel.data.status?.let { status ->
                (status.printInfo.currentTicks).toDouble() / (status.printInfo.totalTicks).toDouble()
            } ?: 0.0,
        ),
    )

    /**
     * Overlays a live websocket [StatusMessage] onto the discovery data so a socket-reporting
     * printer ends up with the same fields populated as one that returned its status over UDP.
     */
    fun withLiveStatus(message: StatusMessage): FullPrinterEntity {
        (val status1 = status, val currentLayer1 = currentLayer, val totalLayer, val currentTicks, val totalTicks, val progress1 = progress) = message.status.printInfo
        val status =
            PrinterStatus.fromLiveStatusCode(status1, message.status.currentStatus)
        return copy(
            lastSeen = Clock.System.now(),
            status = status,
            currentLayer = currentLayer1,
            totalLayers = totalLayer,
            // Websocket ticks are fractional seconds (unlike the millisecond ticks in the UDP payload).
            elapsedTime = currentTicks.seconds,
            estimatedTime = (totalTicks - currentTicks).seconds,
            progress = progressFor(status, progress1.toDouble() / 100),
            nozzleTemperature = Temperature(
                message.status.tempOfNozzle,
                message.status.tempTargetNozzle
            ),
            bedTemperature = Temperature(
                message.status.tempOfHotbed,
                message.status.tempTargetHotbed
            ),
            light = message.status.lightStatus?.let { LightState(it.isSecondLightOn, it.rgbLight) },
        )
    }
}

/**
 * A finished printer can report its progress reset to 0 (or no ticks at all, which divides to NaN).
 * Like the printer's own web UI, a completed print always shows as 100%.
 */
private fun progressFor(status: PrinterStatus, reported: Double): Double =
    if (status == PrinterStatus.Complete) 1.0 else reported

/** A heater reading in °C. A [target] of 0 means the heater is off. */
data class Temperature(val current: Double, val target: Double) {
    val isHeating: Boolean get() = target > 0.0
}

/** The printer's light: [isOn] switches the chamber LED, [rgb] is the (separately set) RGB strip. */
data class LightState(val isOn: Boolean, val rgb: List<Int>)
