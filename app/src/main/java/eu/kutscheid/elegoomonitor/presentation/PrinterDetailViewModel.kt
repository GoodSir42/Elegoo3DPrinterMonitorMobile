package eu.kutscheid.elegoomonitor.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import co.touchlab.kermit.Logger
import eu.kutscheid.elegoomonitor.domain.DataRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel
import kotlin.time.Duration.Companion.seconds

/** How long a toggled switch waits for the printer's status to confirm the change. */
private val CONFIRM_TIMEOUT = 5.seconds

@KoinViewModel
class PrinterDetailViewModel(
    private val repository: DataRepository,
    @InjectedParam private val printerId: String,
) : ViewModel() {

    private val logger = Logger.withTag("CONTROL")

    /** A light state the user just requested, shown until the printer's status confirms it. */
    private val requestedLight = MutableStateFlow<Boolean?>(null)
    private var lightJob: Job? = null

    val printer =
        combine(repository.getPrinterDetail(printerId), requestedLight) { printer, requested ->
            val light = printer.light
            if (requested != null && light != null) printer.copy(light = light.copy(isOn = requested)) else printer
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initialValue = null)

    /**
     * The MJPEG stream URL to display, or null if the printer offers no reachable stream. The HEAD
     * probe runs only when the printer's IP changes, not on every status update.
     */
    val videoStreamUrl = repository.getPrinterDetail(printerId)
            .map { it.ipAddress }
            .distinctUntilChanged()
            .map { ip -> repository.getVideoStreamUrl(ip) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initialValue = null)

    fun setLight(on: Boolean) {
        val current = printer.value ?: return
        requestedLight.value = on
        // A newer toggle supersedes an older one still waiting for confirmation.
        lightJob?.cancel()
        lightJob = viewModelScope.launch {
            if (repository.setLight(current, on)) {
                withTimeoutOrNull(CONFIRM_TIMEOUT) {
                    repository.getPrinterDetail(printerId).first { it.light?.isOn == on }
                } ?: logger.w { "printer did not confirm light ${if (on) "on" else "off"}" }
            } else {
                logger.w { "could not send light command" }
            }
            // From here on the printer's reported state is shown again, reverting a failed toggle.
            requestedLight.value = null
        }
    }
}
