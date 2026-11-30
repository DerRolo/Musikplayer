package de.musikplayer.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.exp

/**
 * Fortschrittsbalken, aus dem der Equalizer als fließende Welle direkt nach oben wächst (keine Striche mehr).
 * Gespielter Teil in der Akzentfarbe, Rest gedämpft. In der Pause sinkt die Welle in den Balken zurück.
 * [levels] liefert echte Pegel (tief, hoch): beim Spielen auf dem PC live, beim Handy vorab ausgewertet ([LevelMap]); null = Welle als Zier.
 * Klicken oder Ziehen spult; [onSeek] kommt erst beim Loslassen.
 */
@Composable
fun EqSeekBar(
    fraction: Float, playing: Boolean, enabled: Boolean, modifier: Modifier = Modifier,
    levels: (() -> Pair<Float, Float>?)? = null,
    onDrag: (Float?) -> Unit = {}, onSeek: (Float) -> Unit
) {
    val n = 48
    val wave = remember { FloatArray(n) }
    var frame by remember { mutableLongStateOf(0L) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val seek by rememberUpdatedState(onSeek)
    val dragCb by rememberUpdatedState(onDrag)
    val lv by rememberUpdatedState(levels)
    LaunchedEffect(playing) {
        val rnd = java.util.Random()
        val target = FloatArray(n)
        var last = withFrameNanos { it }
        var nextFake = 0L
        var agc = 0.3f
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - last) / 1e9f).coerceIn(0f, 0.1f); last = now
            if (playing && now >= nextFake) {
                val real = lv?.invoke()
                // Aussteuerung gegen Sättigung: auf den zuletzt gesehenen Spitzenwert beziehen (fällt langsam ab), max. 85 %
                if (real != null) agc = maxOf(real.first, real.second, agc * 0.97f, 0.05f)
                for (i in 0 until n) {
                    val x = i.toFloat() / (n - 1)
                    val amp = if (real != null) ((real.first * (1f - x) + real.second * x) / agc).coerceIn(0.05f, 1f) * 0.85f else 0.55f * (1f - 0.45f * x)
                    target[i] = amp * (0.35f + 0.65f * rnd.nextFloat())
                }
                nextFake = now + 90_000_000L
            }
            val up = 1f - exp(-dt / 0.06f); val down = 1f - exp(-dt / 0.25f)
            var any = false
            for (i in 0 until n) {
                val t = if (playing) target[i] else 0f
                wave[i] += (t - wave[i]) * (if (t > wave[i]) up else down)
                if (wave[i] > 0.01f) any = true
            }
            frame++
            if (!playing && !any) break
        }
    }
    val accent = ORANGE
    val rest = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(
        modifier.height(72.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { o -> seek((o.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f); dragCb(drag) },
                    onDragEnd = { drag?.let { seek(it) }; drag = null; dragCb(null) },
                    onDragCancel = { drag = null; dragCb(null) },
                    onHorizontalDrag = { ch, _ -> ch.consume(); drag = (ch.position.x / size.width).coerceIn(0f, 1f); dragCb(drag) }
                )
            }
    ) {
        @Suppress("UNUSED_VARIABLE") val f = frame
        val trackY = size.height - 10.dp.toPx()
        val waveH = trackY - 2.dp.toPx()
        val fx = (drag ?: fraction).coerceIn(0f, 1f) * size.width
        // Welle: weich durch die Punkte, Fuß genau auf dem Balken
        if (wave.any { it > 0.01f }) {
            val path = Path()
            val step = size.width / (n - 1)
            path.moveTo(0f, trackY)
            var px = 0f; var py = trackY - wave[0] * waveH
            path.lineTo(px, py)
            for (i in 1 until n) {
                val x = i * step; val y = trackY - wave[i] * waveH
                path.quadraticBezierTo(px, py, (px + x) / 2f, (py + y) / 2f)
                px = x; py = y
            }
            path.lineTo(size.width, py); path.lineTo(size.width, trackY); path.close()
            clipRect(right = fx) { drawPath(path, Brush.verticalGradient(listOf(accent.copy(alpha = 0.15f), accent.copy(alpha = 0.75f)), startY = trackY - waveH, endY = trackY)) }
            clipRect(left = fx) { drawPath(path, rest.copy(alpha = 0.18f)) }
        }
        val stroke = 4.dp.toPx()
        drawLine(rest.copy(alpha = 0.3f), Offset(0f, trackY), Offset(size.width, trackY), stroke, StrokeCap.Round)
        drawLine(accent, Offset(0f, trackY), Offset(fx, trackY), stroke, StrokeCap.Round)
        if (enabled) drawCircle(accent, if (drag != null) 9.dp.toPx() else 7.dp.toPx(), Offset(fx, trackY))
    }
}
