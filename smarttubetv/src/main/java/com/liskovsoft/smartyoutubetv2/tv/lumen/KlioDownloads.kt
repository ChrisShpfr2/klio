package com.liskovsoft.smartyoutubetv2.tv.lumen

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.compose.runtime.mutableStateListOf
import com.liskovsoft.mediaserviceinterfaces.data.MediaItemFormatInfo
import com.liskovsoft.smartyoutubetv2.common.app.models.data.Video
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Videos saved for offline (the phone / tablet build). The best MP4 picture up to 1080p and the best AAC sound are
 * fetched in pieces (YouTube throttles whole-file requests) and put together into one MP4 with Android's MediaMuxer;
 * videos that only come as one stream (360p) are saved as they are. Everything stays in the app's own folder (no
 * storage permission); the list is kept in index.json beside the files.
 *
 * Downloads run while Klio is open (not in the background after it's closed).
 */
object KlioDownloads {
    enum class State { QUEUED, DOWNLOADING, MERGING, DONE, FAILED }

    data class Item(
        val id: String, val title: String, val author: String, val seconds: Int,
        val state: State = State.QUEUED, val progress: Float = 0f, val quality: String = "", val error: String? = null,
        val bytes: Long = 0,
    )

    val items = mutableStateListOf<Item>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = HashMap<String, Job>()
    private var loaded = false
    private const val CHUNK = 9_500_000L
    /** The user agent and HTTP client SmartTube's player streams with (YouTube refuses the streams to others: 403). */
    private val UA get() = com.liskovsoft.googlecommon.common.helpers.DefaultHeaders.APP_USER_AGENT
    private val http get() = com.liskovsoft.sharedutils.okhttp.OkHttpManager.instance().client.newBuilder()
        .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()

    private class Refused : Exception("YouTube refused the download")

    fun dir(c: Context): File = File(c.getExternalFilesDir(null) ?: c.filesDir, "downloads").apply { mkdirs() }
    fun file(c: Context, id: String) = File(dir(c), "$id.mp4")
    fun thumb(c: Context, id: String) = File(dir(c), "$id.jpg")

    fun load(c: Context) {
        if (loaded) return; loaded = true
        runCatching {
            val a = JSONArray(File(dir(c), "index.json").readText())
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val id = o.getString("id")
                val done = file(c, id).exists() && o.optString("state") == State.DONE.name
                items += Item(id, o.optString("title"), o.optString("author"), o.optInt("seconds"),
                    if (done) State.DONE else State.FAILED, if (done) 1f else 0f, o.optString("quality"),
                    if (done) null else "Interrupted — tap to try again", file(c, id).length())
            }
        }
    }

    private fun save(c: Context) = runCatching {
        val a = JSONArray()
        items.forEach { a.put(JSONObject().put("id", it.id).put("title", it.title).put("author", it.author).put("seconds", it.seconds).put("state", it.state.name).put("quality", it.quality)) }
        File(dir(c), "index.json").writeText(a.toString())
    }

    private fun update(id: String, f: (Item) -> Item) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            val i = items.indexOfFirst { it.id == id }
            if (i >= 0) items[i] = f(items[i])
        }
    }

    fun state(id: String?): Item? = items.firstOrNull { it.id == id }

    /** Starts (or retries) saving [v]. */
    fun start(c: Context, v: Video) {
        val id = v.videoId ?: return
        load(c)
        if (jobs[id]?.isActive == true) return
        val app = c.applicationContext
        val item = Item(id, v.getTitleFull() ?: v.title ?: id, v.author ?: "", (v.getDurationMs().coerceAtLeast(0) / 1000).toInt())
        val i = items.indexOfFirst { it.id == id }
        if (i >= 0) items[i] = item else items.add(0, item)
        save(app)
        // The thumbnail, for the list offline.
        val thumbUrl = v.cardImageUrl
        jobs[id] = scope.launch {
            runCatching { if (thumbUrl != null && !thumb(app, id).exists()) fetchAll(thumbUrl, thumb(app, id)) }
            try {
                // As the player does: when YouTube refuses one client's streams (403), the next client is asked.
                val yt = com.liskovsoft.youtubeapi.service.YouTubeServiceManager.instance()
                var attempt = 0
                while (true) {
                    val info = yt.mediaItemService.getFormatInfo(id) ?: error("YouTube didn't send this video")
                    if (info.isUnplayable) error(info.playabilityReason ?: "This video can't be played here")
                    try { download(app, id, info); break } catch (r: Refused) {
                        File(dir(app), "$id.v.part").delete(); File(dir(app), "$id.a.part").delete(); file(app, id).delete()
                        if (++attempt >= 5) error("YouTube refused the download")
                        yt.switchNextClientNow()
                    }
                }
                update(id) { it.copy(state = State.DONE, progress = 1f, bytes = file(app, id).length()) }
            } catch (e: Throwable) {
                if (!isActive) return@launch
                android.util.Log.w("KlioDownloads", "download $id failed", e)
                update(id) { it.copy(state = State.FAILED, error = e.message ?: "Download failed") }
            } finally {
                android.os.Handler(android.os.Looper.getMainLooper()).post { save(app) }
            }
        }
    }

    fun delete(c: Context, id: String) {
        jobs.remove(id)?.cancel()
        file(c, id).delete(); thumb(c, id).delete()
        File(dir(c), "$id.v.part").delete(); File(dir(c), "$id.a.part").delete()
        items.removeAll { it.id == id }
        save(c)
    }

    private fun download(c: Context, id: String, info: MediaItemFormatInfo) {
        // A client without stream addresses (SABR-only) can't be saved this way: ask the next one.
        if (info.adaptiveFormats.orEmpty().none { !it.url.isNullOrBlank() } && info.urlFormats.orEmpty().none { !it.url.isNullOrBlank() }) throw Refused()
        val formats = info.adaptiveFormats.orEmpty().filter { !it.url.isNullOrBlank() }
        val video = formats.filter { (it.mimeType ?: "").startsWith("video/mp4") && (it.mimeType ?: "").contains("avc1") && it.height in 1..1080 }
            .maxWithOrNull(compareBy({ it.height }, { it.bitrate?.toLongOrNull() ?: 0 }))
        val audio = formats.filter { (it.mimeType ?: "").startsWith("audio/mp4") }
            .let { a -> a.filter { f -> f.audioTrackId?.contains("original", true) == true }.ifEmpty { a } }
            .maxByOrNull { it.bitrate?.toLongOrNull() ?: 0 }
        val out = file(c, id)
        if (video != null && audio != null) {
            update(id) { it.copy(state = State.DOWNLOADING, quality = "${video.height}p") }
            val vLen = video.clen?.toLongOrNull() ?: 0
            val aLen = audio.clen?.toLongOrNull() ?: 0
            val total = (vLen + aLen).coerceAtLeast(1)
            val vPart = File(dir(c), "$id.v.part"); val aPart = File(dir(c), "$id.a.part")
            fetchChunked(video.url, vLen, vPart) { done -> update(id) { it.copy(progress = done.toFloat() / total * 0.97f) } }
            fetchChunked(audio.url, aLen, aPart) { done -> update(id) { it.copy(progress = (vLen + done).toFloat() / total * 0.97f) } }
            update(id) { it.copy(state = State.MERGING) }
            mux(vPart, aPart, out)
            vPart.delete(); aPart.delete()
            return
        }
        // One stream with picture and sound (usually 360p).
        val single = info.urlFormats.orEmpty().filter { !it.url.isNullOrBlank() && (it.mimeType ?: "").startsWith("video/mp4") }.maxByOrNull { it.height }
            ?: throw Refused()
        update(id) { it.copy(state = State.DOWNLOADING, quality = "${single.height}p") }
        val len = single.clen?.toLongOrNull() ?: 0
        fetchChunked(single.url, len, out) { done -> update(id) { it.copy(progress = if (len > 0) done.toFloat() / len else 0f) } }
    }

    private fun get(url: String): okhttp3.Response =
        http.newCall(okhttp3.Request.Builder().url(url).header("User-Agent", UA).build()).execute()

    private fun fetchAll(url: String, to: File) {
        get(url).use { r -> r.body()?.byteStream()?.use { i -> to.outputStream().use { o -> i.copyTo(o) } } }
    }

    /** In pieces of ~9.5 MB (`&range=`), resuming a part already there. */
    private fun fetchChunked(url: String, length: Long, to: File, progress: (Long) -> Unit) {
        RandomAccessFile(to, "rw").use { raf ->
            var pos = raf.length()
            raf.seek(pos)
            val buf = ByteArray(64 * 1024)
            while (length <= 0 || pos < length) {
                val end = if (length > 0) minOf(pos + CHUNK, length) - 1 else pos + CHUNK - 1
                val sep = if (url.contains('?')) "&" else "?"
                var got = 0L
                get("$url${sep}range=$pos-$end").use { r ->
                    if (r.code() == 403) throw Refused()
                    if (!r.isSuccessful) error("YouTube refused the download (${r.code()})")
                    r.body()?.byteStream()?.use { i ->
                        while (true) {
                            val n = i.read(buf); if (n < 0) break
                            raf.write(buf, 0, n); got += n; pos += n
                            progress(pos)
                        }
                    }
                }
                if (got == 0L) { if (length <= 0) break else error("The download stopped") }
                if (length <= 0 && got < CHUNK) break
            }
        }
    }

    /** One MP4 from the picture-only and sound-only files (no re-encoding). */
    private fun mux(videoFile: File, audioFile: File, out: File) {
        val tmp = File(out.parentFile, out.name + ".tmp")
        val muxer = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val ex = listOf(MediaExtractor().apply { setDataSource(videoFile.absolutePath) }, MediaExtractor().apply { setDataSource(audioFile.absolutePath) })
        try {
            val tracks = ex.map { e ->
                val t = (0 until e.trackCount).first { i ->
                    val m = e.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                    m.startsWith("video/") || m.startsWith("audio/")
                }
                e.selectTrack(t)
                muxer.addTrack(e.getTrackFormat(t))
            }
            muxer.start()
            val buf = ByteBuffer.allocate(4 * 1024 * 1024)
            val bi = MediaCodec.BufferInfo()
            ex.forEachIndexed { k, e ->
                while (true) {
                    buf.clear()
                    val n = e.readSampleData(buf, 0)
                    if (n < 0) break
                    bi.set(0, n, e.sampleTime, if (e.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(tracks[k], buf, bi)
                    e.advance()
                }
            }
            muxer.stop()
        } finally {
            runCatching { muxer.release() }
            ex.forEach { runCatching { it.release() } }
        }
        out.delete(); tmp.renameTo(out)
    }
}
