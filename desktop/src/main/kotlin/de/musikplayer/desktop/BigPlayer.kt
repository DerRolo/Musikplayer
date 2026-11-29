package de.musikplayer.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardTab
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private val HEART = Color(0xFFE5486B)

/**
 * Großer Player wie in der Handy-App: großes Cover (ohne Cover die drehende Schallplatte, mit Cover eine kleine Platte
 * in der Ecke), Titel, Interpret, Herz, Fortschritt, große Steuerung und auf Wunsch die Warteschlange daneben.
 */
@Composable
fun BigPlayer() {
    val s = PhoneLink.state
    if (!PhoneLink.connected || s == null) { NotConnectedHint(); return }
    val t = s.track
    var showQueue by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { delay(250); tick = System.currentTimeMillis() } }
    var dragging by remember { mutableStateOf<Float?>(null) }

    Row(Modifier.fillMaxSize().padding(24.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Cover bzw. Platte nimmt den Platz, der übrig bleibt
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val side = minOf(maxWidth, maxHeight)
                CoverOrVinyl(t?.id, s.playing, Modifier.size(side))
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(0.8f), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(t?.title ?: "Nichts läuft", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t?.artist ?: "", style = MaterialTheme.typography.titleMedium, color = ORANGE, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!t?.album.isNullOrBlank()) Text(t?.album ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    if (!t?.genre.isNullOrBlank()) Text(t?.genre ?: "", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (t != null) IconButton(onClick = { PhoneLink.toggleFavorite() }) {
                    Icon(if (s.fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, "Lieblingssong", Modifier.size(30.dp), tint = if (s.fav) HEART else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            EqBars(s.playing, Modifier.fillMaxWidth(0.8f).height(36.dp).padding(top = 8.dp))
            // Fortschritt
            val dur = t?.durationMs?.takeIf { it > 0 } ?: 1L
            @Suppress("UNUSED_VARIABLE") val now = tick
            val pos = PhoneLink.displayPos().coerceIn(0, dur)
            Column(Modifier.fillMaxWidth(0.8f)) {
                Slider(
                    value = dragging ?: (pos.toFloat() / dur), onValueChange = { dragging = it },
                    onValueChangeFinished = { dragging?.let { PhoneLink.seek((it * dur).toLong()) }; dragging = null },
                    enabled = t != null
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(fmt(dragging?.let { (it * dur).toLong() } ?: pos), style = MaterialTheme.typography.bodySmall)
                    Text(fmt(t?.durationMs ?: 0), style = MaterialTheme.typography.bodySmall)
                }
            }
            // Steuerung wie am Handy
            Row(Modifier.fillMaxWidth(0.8f).padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { PhoneLink.shuffle() }, Modifier.size(56.dp)) {
                    Icon(Icons.Filled.Shuffle, "Zufall", Modifier.size(30.dp), tint = if (s.shuffle) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { PhoneLink.prev() }, Modifier.size(64.dp)) { Icon(Icons.Filled.SkipPrevious, "Zurück", Modifier.size(44.dp)) }
                IconButton(onClick = { PhoneLink.togglePlay() }, Modifier.size(84.dp)) {
                    Icon(if (s.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, "Abspielen/Pause", Modifier.size(64.dp))
                }
                IconButton(onClick = { PhoneLink.next() }, Modifier.size(64.dp)) { Icon(Icons.Filled.SkipNext, "Weiter", Modifier.size(44.dp)) }
                IconButton(onClick = { PhoneLink.repeat() }, Modifier.size(56.dp)) {
                    val r = s.repeat
                    Icon(
                        when (r) { 1 -> Icons.Filled.RepeatOne; 3 -> Icons.Filled.KeyboardTab; else -> Icons.Filled.Repeat },
                        "Wiederholen", Modifier.size(30.dp), tint = if (r == 0) MaterialTheme.colorScheme.onSurfaceVariant else ORANGE
                    )
                }
                IconButton(onClick = { showQueue = !showQueue }, Modifier.size(56.dp)) {
                    Icon(Icons.Filled.QueueMusic, "Warteschlange", Modifier.size(30.dp), tint = if (showQueue) ORANGE else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.fillMaxWidth(0.8f), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (PhoneLink.outputIsPc) "Spielt auf diesem PC" else "Spielt auf: ${if (s.out == "phone") s.name else s.outName}",
                    Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                VolumeControl(Modifier.width(220.dp))
            }
        }
        if (showQueue) {
            Spacer(Modifier.width(24.dp))
            Column(Modifier.width(380.dp).fillMaxHeight()) {
                Text("Warteschlange", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, bottom = 8.dp))
                if (s.queue.size <= 1) Text("Danach kommt nichts mehr.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(s.queue) { i, q -> QueueRow(q, i == 0) { if (i > 0) PhoneLink.jump(i) } }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(t: RTrack, active: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(t.id, 40)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (active) ORANGE else MaterialTheme.colorScheme.onSurface)
            Text(t.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text(fmt(t.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NotConnectedHint() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Vinyl(false, Modifier.size(260.dp))
            Spacer(Modifier.height(16.dp))
            Text(PhoneLink.status, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Großes Cover; ohne Cover die Schallplatte, mit Cover eine kleine Platte unten rechts (wie am Handy). */
@Composable
fun CoverOrVinyl(id: Long?, spinning: Boolean, modifier: Modifier) {
    val img = rememberCover(id, 600)
    Box(modifier) {
        if (img == null) Vinyl(spinning, Modifier.fillMaxSize())
        else {
            Image(img, null, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
            Vinyl(spinning, Modifier.align(Alignment.BottomEnd).fillMaxWidth(0.3f).padding(4.dp))
        }
    }
}

/**
 * Drehende Schallplatte wie in der Handy-App: schwarzes Vinyl mit Rillen, ockerfarbenes Etikett, kleines Loch,
 * weiße Handschrift auf dem Ring. Dreht nur, solange Musik läuft.
 */
@Composable
fun Vinyl(spinning: Boolean, modifier: Modifier) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(spinning) {
        if (spinning) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                angle = (angle + (now - last) / 1_000_000_000f * 36f) % 360f
                last = now
            }
        }
    }
    val hole = MaterialTheme.colorScheme.background
    val typeface = remember {
        listOf("Segoe Print", "Ink Free", "Comic Sans MS").firstNotNullOfOrNull {
            org.jetbrains.skia.FontMgr.default.matchFamilyStyle(it, org.jetbrains.skia.FontStyle.NORMAL)
        } ?: org.jetbrains.skia.FontMgr.default.matchFamilyStyle(null, org.jetbrains.skia.FontStyle.NORMAL)
    }
    Box(modifier.aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = angle }) {
            val r = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(Color(0xFF0B0C10), r, c)
            for (k in 0..26) drawCircle(Color.White.copy(alpha = if (k % 3 == 0) 0.075f else 0.04f), r * (0.72f + 0.0105f * k), c, style = Stroke(0.8.dp.toPx()))
            for (k in 0..5) drawCircle(Color.White.copy(alpha = 0.05f), r * (0.385f + 0.012f * k), c, style = Stroke(0.8.dp.toPx()))
            drawCircle(
                Brush.sweepGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent, Color.Transparent, Color.White.copy(alpha = 0.06f), Color.Transparent), c
                ), r, c
            )
            drawCircle(Color(0xFF2A2B30), r - 1.5.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
            drawCircle(Color(0xFFB97A3E), r * 0.36f, c)
            drawCircle(Color(0xFF9A6230), r * 0.36f, c, style = Stroke(1.5.dp.toPx()))
            drawCircle(Color(0xFFC98A4B), r * 0.27f, c, style = Stroke(1.dp.toPx()))
            drawCircle(hole, r * 0.03f, c)
            // Handschrift auf dem schwarzen Ring, Buchstabe für Buchstabe entlang des Kreises
            if (r > 60f) drawIntoCanvas { cv ->
                val n = cv.nativeCanvas
                val fontSize = r * 0.15f
                val font = org.jetbrains.skia.Font(typeface, fontSize)
                val paint = org.jetbrains.skia.Paint().apply { color = 0xEBFFFFFF.toInt(); isAntiAlias = true }
                fun arcText(text: String, radius: Float, centerDeg: Float, outward: Boolean) {
                    val widths = text.map { font.measureTextWidth(it.toString()) }
                    val total = widths.sum()
                    // Winkel pro Pixel Bogenlänge
                    val degPerPx = (180f / Math.PI.toFloat()) / radius
                    var a = centerDeg - (if (outward) 1 else -1) * total * degPerPx / 2f
                    for ((i, ch) in text.withIndex()) {
                        val w = widths[i]
                        val mid = a + (if (outward) 1 else -1) * w * degPerPx / 2f
                        val rad = Math.toRadians(mid.toDouble())
                        val x = c.x + radius * Math.cos(rad).toFloat()
                        val y = c.y + radius * Math.sin(rad).toFloat()
                        n.save()
                        n.translate(x, y)
                        n.rotate(mid + if (outward) 90f else -90f)
                        n.drawString(ch.toString(), -w / 2f, if (outward) 0f else fontSize * 0.7f, font, paint)
                        n.restore()
                        a = a + (if (outward) 1 else -1) * w * degPerPx
                    }
                }
                arcText("If it's nice", r * 0.56f, 270f, true)
                arcText("PLAY it twice!", r * 0.56f, 90f, false)
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val tl = Offset(size.width / 2f - r, size.height / 2f - r)
            val sz = Size(r * 2f, r * 2f)
            drawArc(Color.White.copy(alpha = 0.07f), -50f, 30f, true, tl, sz)
            drawArc(Color.White.copy(alpha = 0.07f), 130f, 30f, true, tl, sz)
        }
    }
}

/** Equalizer-Balken als Zier (am PC ohne echtes Spektrum): bewegen sich, solange Musik läuft. */
@Composable
private fun EqBars(playing: Boolean, modifier: Modifier) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (playing) { var last = withFrameNanos { it }; while (true) { val now = withFrameNanos { it }; phase = phase + (now - last) / 1_000_000_000f; last = now } }
    }
    Canvas(modifier) {
        val n = 40
        val w = size.width / n
        for (i in 0 until n) {
            val v = if (!playing) 0.08f else (0.25f + 0.75f * ((Math.sin(phase * (2.1 + i % 7 * 0.37) + i * 0.9) + 1) / 2 *
                ((Math.sin(phase * 1.3 + i * 0.4) + 1.2) / 2.2)).toFloat()).coerceIn(0.05f, 1f)
            val h = size.height * v
            drawRect(ORANGE.copy(alpha = 0.75f), Offset(i * w + w * 0.15f, size.height - h), Size(w * 0.7f, h))
        }
    }
}
