package local.shadefold

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Timings fitted to the middle and last rows in the ColorOS 17 Settings recording.
private val pressIn = tween<Float>(330, easing = CubicBezierEasing(.25f, .16f, .23f, 1f))
private val pressOut = tween<Float>(200, easing = CubicBezierEasing(.12f, .02f, .27f, 1f))

@Composable
internal fun pressBackground(source: InteractionSource): Modifier {
    val tint = if (isSystemInDarkTheme()) Color.White.copy(alpha = .20f) else Color.Black.copy(alpha = .067f)
    val amount = remember(source) { Animatable(0f) }
    LaunchedEffect(source) {
        var active: PressInteraction.Press? = null
        var animation: Job? = null
        source.interactions.collect { event ->
            when (event) {
                is PressInteraction.Press -> active = event
                is PressInteraction.Release -> if (active === event.press) active = null else return@collect
                is PressInteraction.Cancel -> if (active === event.press) active = null else return@collect
                else -> return@collect
            }
            animation?.cancel()
            animation = launch {
                if (event is PressInteraction.Press) {
                    amount.animateTo(1f, pressIn)
                } else {
                    // A scrollable row can emit press and release in the same frame.
                    // Show a brief tint on taps, never on a cancelled scroll.
                    if (event is PressInteraction.Release && amount.value < .3f) {
                        amount.animateTo(.3f, tween(55))
                    }
                    amount.animateTo(0f, pressOut)
                }
            }
        }
    }
    return Modifier.drawBehind {
        val opacity = amount.value
        if (opacity > 0f) drawRect(tint, alpha = opacity)
    }
}
