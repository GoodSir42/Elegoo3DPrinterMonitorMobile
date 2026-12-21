package eu.kutscheid.elegoomonitor.data

import co.touchlab.kermit.Logger
import eu.kutscheid.elegoomonitor.data.model.StatusMessage
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.koin.core.annotation.Singleton
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

/** SDCP command asking the printer to push its current status. */
private const val CMD_REQUEST_STATUS = 0

/** How long a one-off connection waits for the printer to acknowledge a command. */
private val COMMAND_ACK_TIMEOUT = 5.seconds

@Singleton
class WebSocketDataSource {

    private val logger = Logger.withTag("NETWORK")

    // The status frame carries many fields the app does not model (fans, lights, ...); ignore them.
    private val json = Json { ignoreUnknownKeys = true }

    /** Sockets currently held open by [connect], keyed by mainboard id, so commands can reuse them. */
    private val openSessions = ConcurrentHashMap<String, WebSocketSession>()

    /**
     * Opens `ws://<printerIp>/websocket` and emits every incoming frame that carries a `Status`
     * object, parsed into a [StatusMessage]. Non-status frames and unparseable payloads are logged
     * and skipped. The flow completes when the socket closes; collect with a retry to reconnect.
     *
     * The printer does not push its status on connect — an idle one only does so every ~20-30s —
     * so a status request is sent right away to get the first frame immediately.
     */
    fun connect(printerIp: String, mainboardId: String): Flow<StatusMessage> = flow {
        val client = HttpClient(CIO) { install(WebSockets) }
        client.use { client ->
            client.webSocket(urlString = "ws://$printerIp:3030/websocket") {
                logger.d { "websocket connected to $printerIp" }
                openSessions[mainboardId] = this
                try {
                    send(Frame.Text(statusRequest(mainboardId)))
                    for (frame in incoming) {
                        val text = (frame as? Frame.Text)?.readText() ?: continue
                        logger.d { "Got websocket message $text" }
                        parseStatus(text)?.let { emit(it) }
                    }
                } finally {
                    openSessions.remove(mainboardId, this)
                }
            }
        }
    }

    /**
     * Sends SDCP command [cmd] with payload [data] to a printer and returns whether it was delivered.
     *
     * Reuses the socket [connect] holds open for the printer, followed by a status request so the
     * effect shows up in the live status right away. Without an open socket, a short-lived one is
     * opened and kept until the printer acknowledges the command or [COMMAND_ACK_TIMEOUT] passes.
     */
    suspend fun sendCommand(
        printerIp: String,
        mainboardId: String,
        cmd: Int,
        data: JsonObject,
    ): Boolean {
        val requestId = Uuid.random().toHexString()
        val command = request(mainboardId, cmd, data, requestId)
        logger.d { "sending command $command" }
        openSessions[mainboardId]?.let { session ->
            try {
                session.send(Frame.Text(command))
                session.send(Frame.Text(statusRequest(mainboardId)))
                return true
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                logger.d(ex) { "open websocket to $printerIp failed, sending over a new one" }
            }
        }
        return try {
            HttpClient(CIO) { install(WebSockets) }.use { client ->
                var acknowledged = false
                client.webSocket(urlString = "ws://$printerIp:3030/websocket") {
                    send(Frame.Text(command))
                    acknowledged = withTimeoutOrNull(COMMAND_ACK_TIMEOUT) {
                        incoming.receiveAsFlow()
                            .filterIsInstance<Frame.Text>()
                            .first { requestId in it.readText() }
                    } != null
                }
                acknowledged
            }
        } catch (ex: CancellationException) {
            throw ex
        } catch (ex: Throwable) {
            logger.w(ex) { "sending command $cmd to $printerIp failed" }
            false
        }
    }

    private fun statusRequest(mainboardId: String): String =
        request(mainboardId, CMD_REQUEST_STATUS, JsonObject(emptyMap()))

    private fun request(
        mainboardId: String,
        cmd: Int,
        data: JsonObject,
        requestId: String = Uuid.random().toHexString(),
    ): String = buildJsonObject {
        put("Id", "")
        putJsonObject("Data") {
            put("Cmd", cmd)
            put("Data", data)
            put("RequestID", requestId)
            put("MainboardID", mainboardId)
            put("TimeStamp", Clock.System.now().epochSeconds)
            put("From", 1)
        }
        put("Topic", "sdcp/request/$mainboardId")
    }.toString()

    private fun parseStatus(text: String): StatusMessage? = try {
        // Only frames with a top-level "Status" key are status updates; ignore the rest.
        if ("Status" in json.parseToJsonElement(text).jsonObject) {
            json.decodeFromString<StatusMessage>(text)
        } else {
            null
        }
    } catch (ex: Throwable) {
        logger.d(ex) { "can't parse websocket message \"$text\", ignoring" }
        null
    }
}
