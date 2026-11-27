package eu.kutscheid.elegoomonitor.presentation

import androidx.compose.animation.animateBounds
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import eu.kutscheid.elegoomonitor.domain.model.PrinterStatus
import eu.kutscheid.elegoomonitor.domain.model.labelResId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlin.time.Duration.Companion.seconds

/**
 * Fully rounded, filled status chip shared by the list and detail screens. A leading Material shape
 * morphs whenever the status changes and slowly spins while the printer is working.
 */
@Composable
internal fun StatusPill(status: PrinterStatus, modifier: Modifier = Modifier) {
    val transitionScope = LocalSharedTransitionScope.current
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val containerColor by animateColorAsState(colorForStatus(status), effects)
    val contentColor by animateColorAsState(foregroundColorForStatus(status), effects)
    Surface(
        modifier = modifier.then(
            if (transitionScope != null) Modifier.animateBounds(transitionScope) else Modifier.animateContentSize()
        ),
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MorphingStatusShape(
                status = status,
                color = contentColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = statusLabel(status),
                style = MaterialTheme.typography.labelLargeEmphasized,
            )
        }
    }
}

/** A distinct Material shape per status, so the state also reads without relying on color alone. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun shapeForStatus(status: PrinterStatus): RoundedPolygon = when (status) {
    PrinterStatus.Ready -> MaterialShapes.Circle
    PrinterStatus.Preparing -> MaterialShapes.SoftBurst
    PrinterStatus.Printing,
    PrinterStatus.Retracting,
    PrinterStatus.Exposing,
    PrinterStatus.Lifting -> MaterialShapes.Cookie9Sided

    PrinterStatus.Pausing,
    PrinterStatus.Paused -> MaterialShapes.Pill

    PrinterStatus.Cancelling,
    PrinterStatus.Cancelled -> MaterialShapes.Clover4Leaf

    PrinterStatus.Finalizing -> MaterialShapes.Flower
    PrinterStatus.Complete -> MaterialShapes.Sunny
    PrinterStatus.Unknown -> MaterialShapes.Ghostish
}

private val PrinterStatus.isWorking: Boolean
    get() = when (this) {
        PrinterStatus.Preparing,
        PrinterStatus.Printing,
        PrinterStatus.Retracting,
        PrinterStatus.Exposing,
        PrinterStatus.Lifting,
        PrinterStatus.Finalizing -> true

        else -> false
    }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MorphingStatusShape(
    status: PrinterStatus,
    color: Color,
    modifier: Modifier = Modifier
) {
    var from by remember { mutableStateOf(shapeForStatus(status)) }
    var to by remember { mutableStateOf(shapeForStatus(status)) }
    val progress = remember { Animatable(1f) }
    val morphSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
    LaunchedEffect(status) {
        val target = shapeForStatus(status)
        if (target === to) return@LaunchedEffect
        from = to
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, morphSpec)
    }
    val morph = remember(from, to) { Morph(from, to) }

    val rotation = if (status.isWorking) {
        val spin by rememberInfiniteTransition(label = "statusSpin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                tween(
                    durationMillis = 8_000,
                    easing = LinearEasing
                )
            ),
            label = "statusSpinRotation",
        )
        spin
    } else {
        0f
    }

    Box(
        modifier
            .graphicsLayer { rotationZ = rotation }
            .drawWithCache {
                // Material shapes are normalized to a unit square; scale them up to our size.
                val scale = Matrix().apply { scale(size.width, size.height) }
                val path = Path()
                onDrawBehind {
                    path.rewind()
                    morph.toPath(progress.value, path)
                    path.transform(scale)
                    drawPath(path, color)
                }
            }
    )
}

@Composable
internal fun statusLabel(status: PrinterStatus): String = stringResource(status.labelResId())

internal fun colorForStatus(status: PrinterStatus): Color {
    return when (status) {
        PrinterStatus.Ready, PrinterStatus.Paused -> Color(0xFF999999)
        PrinterStatus.Pausing, PrinterStatus.Cancelling -> Color(0xFFc2b85c)
        PrinterStatus.Cancelled -> Color(0xFFc25c5c)
        PrinterStatus.Complete -> Color(0xFF64c25c)
        // Default blue color
        else -> Color(0xFF0077cc)
    }
}

internal fun foregroundColorForStatus(status: PrinterStatus): Color {
    return when (status) {
        PrinterStatus.Pausing, PrinterStatus.Cancelling -> Color.Black
        else -> Color.White
    }
}

@Preview
@Composable
private fun PrinterStatusPreview() {
    val currentStatus by remember {
        flow {
            emit(PrinterStatus.Printing)
            delay(2.seconds)
            emit(PrinterStatus.Cancelling)
            delay(2.seconds)
            emit(PrinterStatus.Ready)
        }
    }.collectAsStateWithLifecycle(
        PrinterStatus.Printing
    )
    Box(
        modifier = Modifier.size(120.dp),
        contentAlignment = Alignment.Center,
    ) {
        StatusPill(
            status = currentStatus
        )
    }
}