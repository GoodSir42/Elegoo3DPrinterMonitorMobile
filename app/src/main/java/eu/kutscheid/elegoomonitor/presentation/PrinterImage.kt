package eu.kutscheid.elegoomonitor.presentation

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import eu.kutscheid.elegoomonitor.R
import eu.kutscheid.elegoomonitor.domain.model.PrinterStatus
import eu.kutscheid.elegoomonitor.domain.model.PrinterType

/**
 * The printer's picture on an expressive Material shape. Both screens use it under the same
 * shared-element key, so the shaped background travels with the image between list and detail.
 *
 * Without a [status] the background is a static "cookie". With one, it is the status pill's shape,
 * tinted with the status color, morphing on status changes and spinning while printing (only the
 * background turns, not the image).
 */
/** How far the image background moves from the neutral container color towards the status color. */
private const val StatusTintFraction = 0.45f

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrinterImage(
    type: PrinterType,
    size: Dp,
    modifier: Modifier = Modifier,
    status: PrinterStatus? = null,
) {
    val baseColor = MaterialTheme.colorScheme.secondaryContainer
    val backgroundModifier = if (status != null) {
        // A soft wash of the status color: clearly tinted, but muted enough to keep the printer
        // picture readable in light and dark themes.
        val tint by animateColorAsState(
            targetValue = lerp(baseColor, colorForStatus(status), StatusTintFraction),
            animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
            label = "printerImageTint",
        )
        Modifier.drawStatusShape(
            rememberStatusShape(status, pausedShape = MaterialShapes.Square),
            tint,
        )
    } else {
        Modifier
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(baseColor)
    }
    Box(
        modifier = modifier
            .size(size)
            .then(backgroundModifier),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(
                when (type) {
                    PrinterType.MARS_4 -> R.drawable.printer_mars4ultra
                    PrinterType.SATURN_3 -> R.drawable.printer_saturn3ultra
                    PrinterType.CENTAURI_CARBON -> R.drawable.printer_default
                    PrinterType.UNKNOWN -> R.drawable.printer_default
                }
            ),
            contentDescription = stringResource(
                R.string.content_description_printer_image,
                type.displayName
            ),
            // Keeps the printer clear of the shape's scalloped or pointed edges.
            modifier = Modifier.padding(size / 7),
        )
    }
}
