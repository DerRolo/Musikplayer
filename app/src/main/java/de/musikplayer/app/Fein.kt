package de.musikplayer.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Feinschliff (gleiche Datei am PC: desktop/…/Fein.kt): verschachtelte Radien, Farben in OKLCH, Verläufe ohne graue Mitte,
 * weich auslaufende Kachelreihen, animierter Icon-Wechsel. Neue Ansichten nehmen diese Bausteine (AI_RULES Abschnitt 0).
 */
object Fein {
    /** Ecken in Ecken: innerer Radius = äußerer minus Abstand dazwischen, nie unter 0. */
    fun inner(outer: Dp, gap: Dp): Dp = (outer - gap).coerceAtLeast(0.dp)

    // ---------- OKLCH ----------

    private fun toLin(c: Float): Double { val v = c.toDouble(); return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
    private fun fromLin(v: Double): Double = if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055

    /** OKLCH → sRGB, Farbsättigung wird bei Bedarf verringert, bis die Farbe darstellbar ist (Farbton und Helligkeit bleiben). */
    fun oklch(l: Double, c: Double, hDeg: Double, alpha: Float = 1f): Color {
        var ch = c
        while (true) {
            val h = Math.toRadians(hDeg)
            val a = ch * cos(h); val b = ch * sin(h)
            val l_ = l + 0.3963377774 * a + 0.2158037573 * b
            val m_ = l - 0.1055613458 * a - 0.0638541728 * b
            val s_ = l - 0.0894841775 * a - 1.2914855480 * b
            val lc = l_ * l_ * l_; val mc = m_ * m_ * m_; val sc = s_ * s_ * s_
            val r = 4.0767416621 * lc - 3.3077115913 * mc + 0.2309699292 * sc
            val g = -1.2684380046 * lc + 2.6097574011 * mc - 0.3413193965 * sc
            val bl = -0.0041960863 * lc - 0.7034186147 * mc + 1.7076147010 * sc
            val ok = listOf(r, g, bl).all { it >= -0.0005 && it <= 1.0005 }
            if (ok || ch <= 0.001) return Color(fromLin(r.coerceIn(0.0, 1.0)).toFloat().coerceIn(0f, 1f), fromLin(g.coerceIn(0.0, 1.0)).toFloat().coerceIn(0f, 1f),
                fromLin(bl.coerceIn(0.0, 1.0)).toFloat().coerceIn(0f, 1f), alpha)
            ch -= 0.005
        }
    }

    /** sRGB → (L, C, h in Grad). */
    fun toOklch(col: Color): Triple<Double, Double, Double> {
        val r = toLin(col.red); val g = toLin(col.green); val b = toLin(col.blue)
        val l = cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969106 * b)
        val s = cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        val L = 0.2104542553 * l + 0.7936285158 * m - 0.0040720468 * s
        val A = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
        val B = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
        return Triple(L, sqrt(A * A + B * B), (Math.toDegrees(atan2(B, A)) + 360) % 360)
    }

    /** Verlauf zwischen zwei Farben in OKLCH (Zwischenstufen vorab gerechnet – Compose überblendet sonst in sRGB, die Mitte wird grau). */
    fun gradient(from: Color, to: Color, steps: Int = 6): List<Color> {
        val (l1, c1, h1) = toOklch(from); val (l2, c2, h2) = toOklch(to)
        var dh = h2 - h1; if (dh > 180) dh -= 360; if (dh < -180) dh += 360
        return List(steps) { i -> val t = i / (steps - 1.0); oklch(l1 + (l2 - l1) * t, c1 + (c2 - c1) * t, h1 + dh * t) }
    }

    /** Mix-Bilder und Platzhalter: Farbe je Name, alle gleich hell (gleiches L) – weiße Schrift darauf überall gut lesbar. */
    fun mixBase(hue: Float): Color = oklch(0.50, 0.12, hue.toDouble())
    fun mixDeep(hue: Float): Color = oklch(0.32, 0.10, (hue + 40.0) % 360)
    fun placeholder(hue: Float): Color = oklch(0.45, 0.09, hue.toDouble())

    /** Kräftiger Verlauf für Radio-Karten (Orange → Dunkelbraun), in OKLCH. */
    val radioBrush: Brush get() = Brush.linearGradient(gradient(ORANGE, Color(0xFF7A2E00)))
}

/**
 * Waagerechte Kachelreihe weich auslaufen lassen statt hart abzuschneiden – nur an der Seite, an der noch etwas kommt
 * (am Anfang links nicht, am Ende rechts nicht).
 */
fun Modifier.fadeEdges(state: LazyListState, width: Dp = 28.dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        val w = width.toPx().coerceAtMost(size.width / 3f)
        if (state.canScrollBackward) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = w), blendMode = BlendMode.DstIn)
        if (state.canScrollForward) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), startX = size.width - w, endX = size.width), blendMode = BlendMode.DstIn)
    }

/** Waagerechte Kachelreihe (Smartphone, gewischt) mit weich auslaufenden Rändern – statt nacktem LazyRow. */
@Composable
fun FadeRow(
    modifier: Modifier = Modifier,
    state: LazyListState = androidx.compose.foundation.lazy.rememberLazyListState(),
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp),
    horizontalArrangement: androidx.compose.foundation.layout.Arrangement.Horizontal = androidx.compose.foundation.layout.Arrangement.Start,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit
) {
    androidx.compose.foundation.lazy.LazyRow(modifier.fadeEdges(state), state = state, contentPadding = contentPadding, horizontalArrangement = horizontalArrangement, content = content) // ohne-Balken: waagerecht, am Smartphone gewischt
}

/**
 * Dunkles Design: Tiefe über eine feine helle Kante oben (Weiß 6 %) statt Schatten, die man auf Dunkel kaum sieht –
 * für Leisten und Flächen, die über dem Inhalt liegen (Mini-Player, Player-Leiste). Im hellen Design nichts.
 */
@Composable
fun Modifier.topEdge(inset: Dp = 0.dp): Modifier {
    val dark = androidx.compose.material3.MaterialTheme.colorScheme.background.let { (it.red * 0.2126f + it.green * 0.7152f + it.blue * 0.0722f) < 0.5f }
    if (!dark) return this
    return this.drawWithContent {
        drawContent()
        val i = inset.toPx()
        drawLine(Color.White.copy(alpha = 0.06f), androidx.compose.ui.geometry.Offset(i, 0.5f), androidx.compose.ui.geometry.Offset(size.width - i, 0.5f), strokeWidth = 1f)
    }
}

/** Animationen am Gerät ausgeschaltet („Animationen entfernen“)? Dann nur kurz überblenden, ohne Bewegung. */
@Composable
private fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember { try { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } catch (e: Exception) { false } }
}

/**
 * Icon-Wechsel (Play ↔ Pause, Herz leer ↔ voll): das alte wird unscharf, kleiner und blendet aus, das neue kommt umgekehrt herein (~200 ms).
 */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable
fun SwapIcon(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val reduced = reducedMotion()
    AnimatedContent(
        targetState = icon,
        transitionSpec = {
            if (reduced) fadeIn(tween(120)) togetherWith fadeOut(tween(120))
            else (fadeIn(tween(200)) + scaleIn(tween(200), initialScale = 0.8f)) togetherWith (fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.8f))
        },
        label = "SwapIcon"
    ) { ic ->
        val blur = if (reduced) 0.dp else transition.animateDp(transitionSpec = { tween(200) }, label = "blur") { if (it == EnterExitState.Visible) 0.dp else 4.dp }.value
        Icon(ic, contentDescription, modifier.blur(blur), tint = tint)
    }
}
