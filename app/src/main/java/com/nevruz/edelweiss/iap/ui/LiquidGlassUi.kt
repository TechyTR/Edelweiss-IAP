package com.nevruz.edelweiss.iap.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.getDistance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.awaitPointerEvent
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.colorControls
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import com.nevruz.edelweiss.iap.ui.liquidglass.isGlassBlurSupported

private val LocalIapGlassBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * Shares a live backdrop with every screen surface so cards can refract and blur
 * the actual content behind them instead of merely changing their background tint.
 */
@Composable
fun LiquidGlassHost(content: @Composable () -> Unit) {
    val supported = remember { isGlassBlurSupported() }
    if (!supported) {
        CompositionLocalProvider(LocalIapGlassBackdrop provides null) {
            content()
        }
        return
    }

    val backdrop = rememberLayerBackdrop()
    CompositionLocalProvider(LocalIapGlassBackdrop provides backdrop) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .layerBackdrop(backdrop)
            ) {
                content()
            }
        }
    }
}

/**
 * Material You-tinted liquid glass. Android 16+ uses a real backdrop blur;
 * older Android versions retain a translucent Material surface fallback.
 */
@Composable
fun Modifier.liquidGlassSurface(
    shape: Shape,
    tint: Color = MaterialTheme.colorScheme.surface.copy(alpha = 0.34f),
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.58f),
    blurRadius: Dp = 24.dp
): Modifier {
    val backdrop = LocalIapGlassBackdrop.current
    val supported = remember(backdrop) { backdrop != null && isGlassBlurSupported() }
    return if (supported && backdrop != null) {
        drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                padding = maxOf(padding, blurRadius.toPx() * 1.75f)
                colorControls(
                    brightness = 0.015f,
                    contrast = 1.04f,
                    saturation = 1.18f
                )
                blur(blurRadius.toPx(), blurRadius.toPx())
            },
            onDrawSurface = { drawRect(tint) }
        ).border(1.dp, borderColor, shape)
    } else {
        background(tint.copy(alpha = 0.92f), shape)
            .border(1.dp, borderColor, shape)
    }
}

/**
 * Observes taps already consumed by child click targets. It never consumes the
 * gesture itself, so buttons, scrolling and navigation keep their native behavior.
 */
@Composable
fun Modifier.hapticTapFeedback(onTap: () -> Unit): Modifier {
    val touchSlop = LocalViewConfiguration.current.touchSlop
    return pointerInput(onTap, touchSlop) {
        awaitEachGesture {
            val down = awaitFirstDown(
                requireUnconsumed = false,
                pass = PointerEventPass.Initial
            )
            var moved = false
            var consumedTap = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if ((change.position - down.position).getDistance() > touchSlop) {
                    moved = true
                }
                if (change.changedToUpIgnoreConsumed()) {
                    consumedTap = change.isConsumed
                    break
                }
                if (!change.pressed) break
            }

            if (!moved && consumedTap) onTap()
        }
    }
}
