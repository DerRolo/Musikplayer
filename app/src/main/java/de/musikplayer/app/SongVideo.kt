package de.musikplayer.app

import android.content.Context
import android.net.Uri
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Lage des Videos: Größe 1–3, Verschiebung -1…1, Start = Stelle im Lied, an der das Video beginnt (negativ: Videoanfang überspringen). */
data class VideoMeta(val x: Float = 0f, val y: Float = 0f, val zoom: Float = 1f, val startMs: Long = 0L)

/**
 * Eigenes Video zu einem Lied. Liegt als Kopie unter „.musikplayer/video“ im Sync-Ordner (Name aus dem Pfad des Liedes),
 * die Musikdatei selbst bleibt unberührt. Syncthing überträgt den Ordner mit; ohne Syncthing holt ihn der PC beim Ansehen.
 */
object SongVideos {
    var tick by mutableIntStateOf(0)
        private set

    private fun dir() = File(PlaylistFiles.root(), ".musikplayer/video")

    private fun key(t: Track): String {
        val root = PlaylistFiles.root().path + "/"
        val rel = if (t.path.startsWith(root)) t.path.removePrefix(root) else t.path
        return MessageDigest.getInstance("SHA-1").digest(rel.lowercase().toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun file(t: Track): File? = File(dir(), key(t) + ".mp4").takeIf { it.isFile }

    fun meta(t: Track): VideoMeta = try {
        val o = JSONObject(File(dir(), key(t) + ".json").readText())
        VideoMeta(o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(), o.optDouble("zoom", 1.0).toFloat(), o.optLong("start"))
    } catch (e: Exception) { VideoMeta() }

    fun save(t: Track, m: VideoMeta) {
        try {
            dir().mkdirs()
            File(dir(), key(t) + ".json").writeText(JSONObject().put("x", m.x.toDouble()).put("y", m.y.toDouble()).put("zoom", m.zoom.toDouble()).put("start", m.startMs).toString())
            tick++
        } catch (e: Exception) { AppLog.w("Video", "Lage nicht gespeichert", e) }
    }

    /** Kopiert das gewählte Video; erst vollständig, dann an seinen Platz. */
    fun import(ctx: Context, t: Track, uri: Uri): Boolean = try {
        dir().mkdirs()
        val part = File(dir(), key(t) + ".part")
        ctx.contentResolver.openInputStream(uri)!!.use { i -> part.outputStream().use { i.copyTo(it, 256 * 1024) } }
        val target = File(dir(), key(t) + ".mp4")
        target.delete()
        part.renameTo(target).also { tick++ }
    } catch (e: Exception) { AppLog.w("Video", "Kopieren fehlgeschlagen", e); false }

    fun remove(t: Track) {
        File(dir(), key(t) + ".mp4").delete(); File(dir(), key(t) + ".json").delete(); tick++
    }
}

/** Das Video stumm zur Musik; folgt Position und Pause des Liedes. */
@Composable
fun SongVideoBox(file: File, meta: VideoMeta, position: () -> Long, playing: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current.applicationContext
    var aspect by remember(file) { mutableFloatStateOf(16f / 9f) }
    val player = remember(file, file.lastModified()) {
        ExoPlayer.Builder(ctx).build().apply { volume = 0f; setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); prepare() }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) aspect = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l); player.release() }
    }
    val pos by rememberUpdatedState(position)
    LaunchedEffect(player, playing, meta.startMs) {
        while (true) {
            val target = pos() - meta.startMs
            val length = player.duration
            val inside = target >= 0 && (length <= 0 || target < length)
            val want = if (inside) target else 0L
            // Springen ruckelt: nur bei Pause/Spulen oder großem Abstand, sonst unmerklich schneller bzw. langsamer
            val drift = want - player.currentPosition
            val run = playing && inside
            if (kotlin.math.abs(drift) > if (run) 1500 else 200) player.seekTo(want)
            val speed = if (!run || kotlin.math.abs(drift) < 100) 1f else if (drift > 0) 1.05f else 0.95f
            if (player.playbackParameters.speed != speed) player.setPlaybackSpeed(speed)
            player.playWhenReady = run
            delay(500)
        }
    }
    BoxWithConstraints(modifier.clipToBounds().background(Color.Black), contentAlignment = Alignment.Center) {
        val wide = maxWidth / maxHeight < aspect
        val w = if (wide) maxWidth else maxHeight * aspect
        val h = if (wide) maxWidth / aspect else maxHeight
        Box(Modifier.fillMaxSize().graphicsLayer {
            scaleX = meta.zoom; scaleY = meta.zoom
            translationX = meta.x * size.width / 2; translationY = meta.y * size.height / 2
        }, contentAlignment = Alignment.Center) {
            key(player) { AndroidView({ TextureView(it).also { v -> player.setVideoTextureView(v) } }, Modifier.size(w, h)) }
        }
    }
}

/** Video wählen, verschieben, vergrößern, Start festlegen oder entfernen. */
@Composable
fun SongVideoDialog(vm: MusicViewModel, t: Track, onDismiss: () -> Unit) {
    val ctx = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val file = remember(t.path, SongVideos.tick) { SongVideos.file(t) }
    var meta by remember(t.path) { mutableStateOf(SongVideos.meta(t)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            busy = true; failed = false
            scope.launch(Dispatchers.IO) { failed = !SongVideos.import(ctx, t, uri); busy = false }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Video · ${t.title}", maxLines = 1) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (busy) Text("Video wird kopiert …")
                if (failed) Text("Das Video konnte nicht kopiert werden.", color = MaterialTheme.colorScheme.error)
                if (file != null) {
                    SongVideoBox(file, meta, { vm.livePositionMs() }, vm.isPlaying, Modifier.fillMaxWidth().height(200.dp))
                    Text("Größe")
                    Slider(meta.zoom, { meta = meta.copy(zoom = it) }, valueRange = 1f..3f)
                    Text("Links – rechts")
                    Slider(meta.x, { meta = meta.copy(x = it) }, valueRange = -1f..1f)
                    Text("Oben – unten")
                    Slider(meta.y, { meta = meta.copy(y = it) }, valueRange = -1f..1f)
                    val s = meta.startMs / 1000
                    Text(if (s >= 0) "Video beginnt bei Sekunde $s im Lied" else "Die ersten ${-s} s des Videos überspringen")
                    Slider((meta.startMs / 1000f), { meta = meta.copy(startMs = it.toLong() * 1000) }, valueRange = -60f..(t.durationMs / 1000f).coerceAtLeast(1f))
                    Row {
                        TextButton(onClick = { pick.launch("video/*") }) { Text("Anderes Video") }
                        TextButton(onClick = { SongVideos.remove(t) }) { Text("Entfernen") }
                    }
                } else if (!busy) TextButton(onClick = { pick.launch("video/*") }) { Text("Video auswählen", color = ORANGE) }
            }
        },
        confirmButton = { TextButton(onClick = { if (file != null) SongVideos.save(t, meta); onDismiss() }) { Text("Fertig") } }
    )
}
