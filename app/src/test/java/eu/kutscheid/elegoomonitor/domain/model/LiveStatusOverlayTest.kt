package eu.kutscheid.elegoomonitor.domain.model

import eu.kutscheid.elegoomonitor.data.model.PrinterItem
import eu.kutscheid.elegoomonitor.data.model.StatusMessage
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

/**
 * Verifies that a Centauri discovered over UDP (which reports no status there) ends up with its
 * live websocket status woven in, so it looks like any other printer whose status came from UDP.
 */
class LiveStatusOverlayTest {

    private val json = Json { ignoreUnknownKeys = true }

    // Same mainboard id in both payloads: the Centauri's discovery reply and its websocket frame.
    private val centauriDiscovery = """
        {
            "Id": "979d4C788A4a78bC777A870F1A02867A",
            "Data": {
                "Name": "Centauri Carbon",
                "MachineName": "Centauri Carbon",
                "BrandName": "ELEGOO",
                "MainboardIP": "192.168.6.175",
                "MainboardID": "504e1b140107103d00000c0000000000",
                "ProtocolVersion": "V3.0.0",
                "FirmwareVersion": "V1.4.49"
            }
        }
    """.trimIndent()

    private val statusFrame = """
        {"Status":{"CurrentStatus":[1],"TempOfHotbed":80.0,"TempOfNozzle":255.0,"PrintInfo":{"Status":13,"CurrentLayer":78,"TotalLayer":820,"CurrentTicks":3617.0119000170016,"TotalTicks":32265,"Filename":"model.gcode","TaskId":"fe12dfd1","PrintSpeedPct":100,"Progress":10}},"MainboardID":"504e1b140107103d00000c0000000000","TimeStamp":1785590358,"Topic":"sdcp/status/504e1b140107103d00000c0000000000"}
    """.trimIndent()

    @Test
    fun `websocket status overlays onto the discovered printer`() {
        val discovered = FullPrinterEntity(json.decodeFromString<PrinterItem>(centauriDiscovery))
        // Discovery alone gives no live print data.
        assertEquals(PrinterStatus.Unknown, discovered.status)
        assertEquals(0L, discovered.totalLayers)

        val message = json.decodeFromString<StatusMessage>(statusFrame)
        // The overlay is keyed by mainboard id, which lines up across the two payloads.
        assertEquals(discovered.mainboardID, message.mainboardID)

        (val name, val type, val status, val totalLayers, val currentLayer, val elapsedTime, val estimatedTime, val progress) = discovered.withLiveStatus(
            message
        )

        // Live print fields are now populated, identity/attributes preserved from discovery.
        assertEquals("Centauri Carbon", name)
        assertEquals(PrinterType.CENTAURI_CARBON, type)
        // The websocket feed uses its own status codes: 13 is printing (see fromLiveStatusCode).
        assertEquals(PrinterStatus.Printing, status)
        assertEquals(78L, currentLayer)
        assertEquals(820L, totalLayers)
        assertEquals(3617.0119000170016.seconds, elapsedTime)
        assertEquals((32265.0 - 3617.0119000170016).seconds, estimatedTime)
        // Progress comes from the printer's own percentage, not the layer ratio.
        assertEquals(0.10, progress, 1e-9)
    }

    @Test
    fun `websocket status carries nozzle and bed temperatures`() {
        val discovered = FullPrinterEntity(json.decodeFromString<PrinterItem>(centauriDiscovery))
        // Discovery doesn't report temperatures.
        assertEquals(null, discovered.nozzleTemperature)
        assertEquals(null, discovered.bedTemperature)

        val frame = statusFrame.replace(
            "\"TempOfNozzle\":255.0",
            "\"TempOfNozzle\":255.0,\"TempTargetNozzle\":255,\"TempTargetHotbed\":0",
        )
        (val nozzleTemperature, val bedTemperature) = discovered.withLiveStatus(
            json.decodeFromString<StatusMessage>(
                frame
            )
        )

        assertEquals(Temperature(current = 255.0, target = 255.0), nozzleTemperature)
        assertEquals(Temperature(current = 80.0, target = 0.0), bedTemperature)
        assertEquals(true, nozzleTemperature?.isHeating)
        assertEquals(false, bedTemperature?.isHeating)
    }

    @Test
    fun `websocket status carries the light state`() {
        val discovered = FullPrinterEntity(json.decodeFromString<PrinterItem>(centauriDiscovery))
        // Without a LightStatus the printer offers no light control.
        assertEquals(
            null,
            discovered.withLiveStatus(json.decodeFromString<StatusMessage>(statusFrame)).light
        )

        // The printer reports 0/1 ...
        val reportedOn = statusFrame.replace(
            "\"TempOfNozzle\":255.0",
            "\"TempOfNozzle\":255.0,\"LightStatus\":{\"SecondLight\":1,\"RgbLight\":[10,20,30]}",
        )
        assertEquals(
            LightState(isOn = true, rgb = listOf(10, 20, 30)),
            discovered.withLiveStatus(json.decodeFromString<StatusMessage>(reportedOn)).light,
        )

        // ... while its web UI writes true/false back, which can then show up in the status too.
        val writtenOff = statusFrame.replace(
            "\"TempOfNozzle\":255.0",
            "\"TempOfNozzle\":255.0,\"LightStatus\":{\"SecondLight\":false,\"RgbLight\":[0,0,0]}",
        )
        assertEquals(
            false,
            discovered.withLiveStatus(json.decodeFromString<StatusMessage>(writtenOff)).light?.isOn
        )
    }

    @Test
    fun `a completed print shows full progress even when the printer reports 0`() {
        val discovered = FullPrinterEntity(json.decodeFromString<PrinterItem>(centauriDiscovery))
        val finished = statusFrame
            .replace("\"CurrentStatus\":[1]", "\"CurrentStatus\":[0]")
            .replace("\"Status\":13,", "\"Status\":9,")
            .replace("\"Progress\":10", "\"Progress\":0")
        (val status, val progress) = discovered.withLiveStatus(
            json.decodeFromString<StatusMessage>(
                finished
            )
        )

        assertEquals(PrinterStatus.Complete, status)
        assertEquals(1.0, progress, 1e-9)
    }
}
