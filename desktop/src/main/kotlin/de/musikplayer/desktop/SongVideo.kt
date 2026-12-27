package de.musikplayer.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.bytedeco.javacv.FFmpegFrameGrabber
import org.bytedeco.javacv.Java2DFrameConverter
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Video zum Lied am PC: aus „.musikplayer/video“ (Syncthing) oder vom Smartphone geholt. Gewählt und verschoben wird am Smartphone. */
private class SongVideo(val file: File, val x: Float, val y: Float, val zoom: Float, val startMs: Long)

private fun videoDir(): File = PcShared.dir()?.let { File(it, "video") } ?: File(System.getProperty("user.home"), ".rolofy/video")

@Synchronized
private fun loadVideo(t: RTrack): SongVideo? = try {
    val rel = t.rel.ifBlank { "id${t.id}" }
    val key = MessageDigest.getInstance("SHA-1").digest(rel.lowercase().toByteArray()).joinToString("") { "%02x".format(it) }
    val file = File(videoDir(), "$key.mp4")
    val meta = File(videoDir(), "$key.json")
    try { fetch(t.id, file, meta) } catch (e: Exception) { AppLog.e("Video", "Holen vom Smartphone", e) }
    if (!file.isFile) null else {
        val o = try { JSONObject(meta.readText()) } catch (e: Exception) { JSONObject() }
        SongVideo(file, o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(), o.optDouble("zoom", 1.0).toFloat(), o.optLong("start"))
    }
} catch (e: Exception) { AppLog.e("Video", "Laden", e); null }

/** Stand vom Smartphone übernehmen: Lage immer, das Video nur, wenn es fehlt oder sich geändert hat. */
@Synchronized
private fun fetch(id: Long, file: File, meta: File) {
    val metaUrl = PhoneLink.videoUrl("videometa", id) ?: return
    val c = URL(metaUrl).openConnection() as HttpURLConnection
    c.connectTimeout = 3000; c.readTimeout = 5000
    if (c.responseCode != 200) return
    val o = JSONObject(c.inputStream.use { String(it.readBytes(), Charsets.UTF_8) })
    if (o.optBoolean("none")) { file.delete(); meta.delete(); return }
    file.parentFile?.mkdirs()
    meta.writeText(o.toString())
    val size = o.optLong("size")
    if (file.isFile && file.length() == size) return
    val v = URL(PhoneLink.videoUrl("video", id) ?: return).openConnection() as HttpURLConnection
    v.connectTimeout = 3000; v.readTimeout = 30000
    if (v.responseCode != 200) return
    val part = File(file.path + ".part")
    v.inputStream.use { i -> part.outputStream().use { i.copyTo(it, 256 * 1024) } }
    if (part.length() != size) { part.delete(); return }
    file.delete(); part.renameTo(file)
}

/** Zeigt das Video stumm zur Musik, sonst [cover]. */
@Composable
fun VideoOrCover(t: RTrack?, modifier: Modifier, cover: @Composable () -> Unit) {
    var video by remember { mutableStateOf<SongVideo?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(t?.id) {
        video = null; image = null
        video = t?.let { withContext(Dispatchers.IO) { loadVideo(it) } }
    }
    val v = video
    LaunchedEffect(v) {
        if (v == null) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val grabber = FFmpegFrameGrabber(v.file)
            val converter = Java2DFrameConverter()
            try {
                grabber.start()
                if (grabber.imageWidth > 720) {
                    val h = grabber.imageHeight * 720 / grabber.imageWidth
                    grabber.imageWidth = 720; grabber.imageHeight = h
                }
                var shown = -10_000L
                while (isActive) {
                    val target = PhoneLink.displayPos() - v.startMs
                    if (target >= 0 && target < grabber.lengthInTime / 1000) {
                        // kleine Schwankungen der gemeldeten Position nicht als Spulen werten
                        val jumped = target < shown - 1500 || target > shown + 3000
                        if (jumped) grabber.setTimestamp(target * 1000)
                        if (jumped || shown < target) {
                            var frame = grabber.grabImage()
                            while (frame != null && grabber.timestamp / 1000 < target) frame = grabber.grabImage()
                            if (frame != null) {
                                image = converter.convert(frame)?.toComposeImageBitmap()
                                shown = grabber.timestamp / 1000
                            }
                        }
                    }
                    delay(8)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { AppLog.e("Video", "Abspielen", e) }
            finally { try { grabber.release() } catch (e: Exception) { } }
        }
    }
    val img = image
    if (v == null || img == null) cover()
    else Box(modifier.clipToBounds().background(Color.Black)) {
        Image(img, "Video", Modifier.fillMaxSize().graphicsLayer {
            scaleX = v.zoom; scaleY = v.zoom
            translationX = v.x * size.width / 2; translationY = v.y * size.height / 2
        }, contentScale = ContentScale.Fit)
    }
}
