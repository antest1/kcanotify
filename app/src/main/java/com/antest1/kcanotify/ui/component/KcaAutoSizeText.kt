package com.antest1.kcanotify.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * Replacement for a `TextView` with `app:autoSizeTextType="uniform"`.
 *
 * Auto-size keeps a single line and shrinks the text, by [stepSize], from [maxTextSize] down to
 * [minTextSize] until it fits the available box (never wraps, never ellipsises). Compose 1.6 has no
 * built-in equivalent, so this measures the text with [rememberTextMeasurer] and picks the largest
 * size that fits both the available width and height.
 *
 * The caller supplies the box through [modifier] (padding included, like the XML view), and the
 * text is centred by default, matching `android:gravity="center"`.
 */
@Composable
fun KcaAutoSizeText(
    text: String,
    maxTextSize: TextUnit,
    minTextSize: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    textAlign: TextAlign? = null,
    stepSize: TextUnit = 1.sp,
    contentAlignment: Alignment = Alignment.Center,
) {
    val style = LocalTextStyle.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()

    var sizePx by remember { mutableStateOf(IntSize.Zero) }

    val fitted = remember(text, style, sizePx, maxTextSize, minTextSize, stepSize) {
        if (sizePx == IntSize.Zero) {
            maxTextSize
        } else {
            fitTextSize(
                measurer = measurer,
                text = text,
                style = style,
                widthPx = sizePx.width,
                heightPx = sizePx.height,
                maxTextSize = maxTextSize,
                minTextSize = minTextSize,
                stepSize = stepSize,
            )
        }
    }

    Box(
        modifier = modifier.onSizeChanged { sizePx = it },
        contentAlignment = contentAlignment,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = fitted,
            textAlign = textAlign,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
    }
}

/**
 * Largest size in `[minTextSize, maxTextSize]` (stepping down by [stepSize]) at which [text] fits
 * [widthPx] x [heightPx]; falls back to [minTextSize] like the XML auto-size.
 */
private fun fitTextSize(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    widthPx: Int,
    heightPx: Int,
    maxTextSize: TextUnit,
    minTextSize: TextUnit,
    stepSize: TextUnit,
): TextUnit {
    if (widthPx <= 0 || text.isEmpty()) return maxTextSize
    val boundedHeight = heightPx != Constraints.Infinity

    var size = maxTextSize
    while (size.value >= minTextSize.value) {
        val layout = measurer.measure(
            text = AnnotatedString(text),
            style = style.copy(fontSize = size),
            overflow = TextOverflow.Clip,
            softWrap = false,
            maxLines = 1,
            constraints = Constraints(maxWidth = widthPx),
        )
        val fitsWidth = layout.size.width <= widthPx
        val fitsHeight = !boundedHeight || layout.size.height <= heightPx
        if (fitsWidth && fitsHeight) return size
        size = TextUnit(size.value - stepSize.value, size.type)
    }
    return minTextSize
}