package eu.kutscheid.elegoomonitor.presentation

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import eu.kutscheid.elegoomonitor.R
import eu.kutscheid.elegoomonitor.domain.model.PrinterType

/**
 * The printer's picture inside an expressive Material "cookie" shape. Both screens use it under the
 * same shared-element key, so the shaped container travels with the image between list and detail.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun PrinterImage(type: PrinterType, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(MaterialShapes.Cookie9Sided.toShape())
            .background(MaterialTheme.colorScheme.secondaryContainer),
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
            // Keeps the printer clear of the cookie's scalloped edge.
            modifier = Modifier.padding(size / 7),
        )
    }
}
