package com.nodedev.tunex

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private const val CLIP_SECONDS = 15
private const val FPS = 30
private const val VW = 540
private const val VH = 960

@Composable
fun StoryClipScreen(key: String) {
    val context = LocalContext.current
    val song = Library.byKey(key)
    val scope = rememberCoroutineScope()
    var start by remember { mutableFloatStateOf(((song?.durationMs ?: 0L) / 3).toFloat()) }
    var progress by remember { mutableFloatStateOf(-1f) }
    var result by remember { mutableStateOf<File?>(null) }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Story clip", song?.let { "${it.title} · ${it.artist}" })
        if (song == null) {
            CenterMessage("Song not found", "")
        } else Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AlbumArt(song, 72.dp, 14.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("A 15-second video for your story", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("Cover art, neon waveform and the song", color = Tx.Muted, fontSize = 13.sp)
                }
            }
            val maxStart = max(0f, song.durationMs - CLIP_SECONDS * 1000f)
            Text("Starts at ${formatTime(start.toLong())}", color = Tx.Text, fontSize = 14.sp)
            Slider(
                value = start.coerceIn(0f, maxStart),
                onValueChange = { start = it },
                valueRange = 0f..max(1f, maxStart),
                enabled = progress < 0f,
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Tx.Cyan, inactiveTrackColor = Tx.Border),
            )
            SecondaryButton("Listen from here", TxIcons.Play) {
                PlayerController.playList(context, listOf(song), 0, "Story clip")
                PlayerController.seekTo(start.toLong())
            }
            if (progress >= 0f) {
                Text("Making your clip… ${(progress * 100).toInt()}%", color = Tx.Text, fontSize = 14.sp)
                LinearProgressIndicator(
                    progress = { progress }, color = Tx.Cyan, trackColor = Tx.Border, modifier = Modifier.fillMaxWidth(),
                )
            } else {
                PrimaryButton("Make clip", TxIcons.Scissors, Modifier.fillMaxWidth()) {
                    progress = 0f
                    result = null
                    val accent = Tx.Cyan.toArgb()
                    val accent2 = Tx.CyanDark.toArgb()
                    val bg = Tx.Bg.toArgb()
                    scope.launch {
                        val f = withContext(Dispatchers.Default) {
                            try {
                                makeClip(context, song, start.toLong(), accent, accent2, bg) { p -> progress = p }
                            } catch (e: Throwable) {
                                null
                            }
                        }
                        progress = -1f
                        result = f
                        if (f == null) toast(context, "Couldn't make a clip from this song")
                        else Store.clipMade()
                    }
                }
            }
            result?.let { f ->
                Text("Your clip is ready!", color = Tx.Cyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PrimaryButton("Share", TxIcons.Save) { shareFile(context, f, "video/mp4", "Share clip") }
                    SecondaryButton("Save to gallery", TxIcons.Photo) {
                        if (saveVideoToGallery(context, f, song.title)) toast(context, "Saved to Movies/TUNEX")
                        else toast(context, "Couldn't save (needs Android 10+)")
                    }
                }
            }
            Text(
                "Facebook and TikTok may mute clips that use copyrighted songs — that's their rule, not TUNEX's.",
                color = Tx.Muted, fontSize = 12.sp,
            )
        }
    }
}

private fun saveVideoToGallery(context: Context, f: File, title: String): Boolean {
    if (Build.VERSION.SDK_INT < 29) return false
    return try {
        val r = context.contentResolver
        val uri = r.insert(
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "TUNEX ${title.take(40)} ${System.currentTimeMillis() / 1000}.mp4")
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/TUNEX")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            },
        ) ?: return false
        r.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }
        r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        true
    } catch (_: Exception) {
        false
    }
}

// ---------------------------------------------------------------------
// Making the video: decode the song part, re-encode to AAC, draw frames, encode H.264, mux to MP4
// ---------------------------------------------------------------------

private class Pcm(val samples: ShortArray, val rate: Int, val channels: Int)

private fun decodeSegment(context: Context, song: Song, startMs: Long, lengthMs: Long): Pcm? {
    val ex = MediaExtractor()
    var dec: MediaCodec? = null
    try {
        ex.setDataSource(context, song.uri, null)
        var track = -1
        for (i in 0 until ex.trackCount) {
            if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { track = i; break }
        }
        if (track < 0) return null
        val format = ex.getTrackFormat(track)
        ex.selectTrack(track)
        val startUs = startMs * 1000
        ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val d = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        dec = d
        d.configure(format, null, null, 0)
        d.start()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var ch = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var out = ShortArray(0)
        var filled = 0
        var needed = -1
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        while (true) {
            if (!inputDone) {
                val i = d.dequeueInputBuffer(5000)
                if (i >= 0) {
                    val size = ex.readSampleData(d.getInputBuffer(i)!!, 0)
                    if (size < 0) {
                        d.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        d.queueInputBuffer(i, 0, size, ex.sampleTime, 0)
                        ex.advance()
                    }
                }
            }
            val o = d.dequeueOutputBuffer(info, 5000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                rate = d.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                ch = d.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else if (o >= 0) {
                if (needed < 0) {
                    needed = (lengthMs * rate / 1000 * ch).toInt()
                    out = ShortArray(needed)
                }
                val buf = d.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder())
                buf.position(info.offset)
                buf.limit(info.offset + info.size)
                val sb = buf.asShortBuffer()
                // Skip audio that comes before the chosen start.
                var skip = 0
                if (info.presentationTimeUs < startUs) {
                    skip = (((startUs - info.presentationTimeUs) * rate / 1_000_000L) * ch).toInt()
                }
                var idx = 0
                while (sb.hasRemaining()) {
                    val v = sb.get()
                    if (idx++ >= skip && filled < needed) out[filled++] = v
                }
                d.releaseOutputBuffer(o, false)
                if (filled >= needed || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        if (filled == 0) return null
        val arr = out.copyOf(filled)
        // Gentle fade in/out.
        val fade = rate * ch / 2
        for (i in 0 until min(fade, arr.size)) {
            val g = i.toFloat() / fade
            arr[i] = (arr[i] * g).toInt().toShort()
            val j = arr.size - 1 - i
            arr[j] = (arr[j] * g).toInt().toShort()
        }
        return Pcm(arr, rate, ch)
    } finally {
        try { dec?.stop() } catch (_: Exception) {}
        try { dec?.release() } catch (_: Exception) {}
        ex.release()
    }
}

private class EncodedSample(val data: ByteArray, val ptsUs: Long, val flags: Int)

private fun encodeAac(pcm: Pcm): Pair<MediaFormat, List<EncodedSample>> {
    val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, pcm.rate, pcm.channels).apply {
        setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
    }
    val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    enc.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    enc.start()
    val out = ArrayList<EncodedSample>()
    var outFormat: MediaFormat? = null
    val info = MediaCodec.BufferInfo()
    var pos = 0
    var inputDone = false
    try {
        while (true) {
            if (!inputDone) {
                val i = enc.dequeueInputBuffer(5000)
                if (i >= 0) {
                    val buf = enc.getInputBuffer(i)!!.order(ByteOrder.nativeOrder())
                    buf.clear()
                    val count = min((buf.capacity() / 2), pcm.samples.size - pos) / pcm.channels * pcm.channels
                    val pts = pos.toLong() / pcm.channels * 1_000_000L / pcm.rate
                    if (count <= 0) {
                        enc.queueInputBuffer(i, 0, 0, pts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        buf.asShortBuffer().put(pcm.samples, pos, count)
                        enc.queueInputBuffer(i, 0, count * 2, pts, 0)
                        pos += count
                    }
                }
            }
            val o = enc.dequeueOutputBuffer(info, 5000)
            if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                outFormat = enc.outputFormat
            } else if (o >= 0) {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val b = enc.getOutputBuffer(o)!!
                    b.position(info.offset)
                    b.limit(info.offset + info.size)
                    val bytes = ByteArray(info.size)
                    b.get(bytes)
                    out += EncodedSample(bytes, info.presentationTimeUs, info.flags)
                }
                enc.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
    } finally {
        try { enc.stop() } catch (_: Exception) {}
        enc.release()
    }
    return (outFormat ?: throw IllegalStateException("no audio format")) to out
}

private fun makeClip(
    context: Context,
    song: Song,
    startMs: Long,
    accent: Int,
    accent2: Int,
    bg: Int,
    onProgress: (Float) -> Unit,
): File? {
    val lengthMs = min(CLIP_SECONDS * 1000L, max(3000L, song.durationMs - startMs))
    val pcm = decodeSegment(context, song, startMs, lengthMs) ?: return null
    onProgress(0.08f)
    val (audioFormat, audio) = encodeAac(pcm)
    onProgress(0.15f)

    // Loudness per video frame, for the waveform.
    val frames = (lengthMs * FPS / 1000).toInt()
    val perFrame = pcm.rate * pcm.channels / FPS
    val env = FloatArray(frames) { f ->
        var sum = 0.0
        val s0 = f * perFrame
        val s1 = min(pcm.samples.size, s0 + perFrame)
        for (i in s0 until s1) sum += pcm.samples[i].toDouble() * pcm.samples[i]
        if (s1 > s0) (sqrt(sum / (s1 - s0)) / 9000.0).toFloat().coerceIn(0f, 1f) else 0f
    }

    val cover = loadArtBitmap(context, song, 600)
    val logo = try {
        android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.ic_launcher_foreground)
    } catch (_: Exception) {
        null
    }

    val dir = File(context.cacheDir, "shared").apply { mkdirs() }
    val outFile = File(dir, "tunex_clip.mp4")
    outFile.delete()

    val vfmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VW, VH).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, 3_000_000)
        setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }
    val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    enc.configure(vfmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
    enc.start()
    val muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var videoTrack = -1
    var muxing = false
    val pendingVideo = ArrayList<EncodedSample>()
    val info = MediaCodec.BufferInfo()

    val bmp = Bitmap.createBitmap(VW, VH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val pixels = IntArray(VW * VH)

    fun startMuxer() {
        val at = muxer.addTrack(audioFormat)
        muxer.start()
        muxing = true
        val ai = MediaCodec.BufferInfo()
        for (s in audio) {
            ai.set(0, s.data.size, s.ptsUs, s.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
            muxer.writeSampleData(at, java.nio.ByteBuffer.wrap(s.data), ai)
        }
    }

    fun drain(end: Boolean) {
        while (true) {
            val o = enc.dequeueOutputBuffer(info, if (end) 10_000 else 0)
            if (o == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!end) return
            } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                videoTrack = muxer.addTrack(enc.outputFormat)
                startMuxer()
                for (s in pendingVideo) {
                    val vi = MediaCodec.BufferInfo().apply { set(0, s.data.size, s.ptsUs, s.flags) }
                    muxer.writeSampleData(videoTrack, java.nio.ByteBuffer.wrap(s.data), vi)
                }
                pendingVideo.clear()
            } else if (o >= 0) {
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val b = enc.getOutputBuffer(o)!!
                    b.position(info.offset)
                    b.limit(info.offset + info.size)
                    if (muxing) muxer.writeSampleData(videoTrack, b, info)
                    else {
                        val bytes = ByteArray(info.size)
                        b.get(bytes)
                        pendingVideo += EncodedSample(bytes, info.presentationTimeUs, info.flags)
                    }
                }
                enc.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        }
    }

    try {
        for (f in 0 until frames) {
            drawFrame(canvas, f, frames, env, song, cover, logo, accent, accent2, bg)
            bmp.getPixels(pixels, 0, VW, 0, 0, VW, VH)
            var idx: Int
            while (true) {
                idx = enc.dequeueInputBuffer(10_000)
                if (idx >= 0) break
                drain(false)
            }
            val image = enc.getInputImage(idx) ?: throw IllegalStateException("no input image")
            writeYuv(image, pixels)
            enc.queueInputBuffer(idx, 0, VW * VH * 3 / 2, f * 1_000_000L / FPS, 0)
            drain(false)
            if (f % 10 == 0) onProgress(0.15f + 0.83f * f / frames)
        }
        var idx: Int
        while (true) {
            idx = enc.dequeueInputBuffer(10_000)
            if (idx >= 0) break
            drain(false)
        }
        enc.queueInputBuffer(idx, 0, 0, frames * 1_000_000L / FPS, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        drain(true)
    } finally {
        try { enc.stop() } catch (_: Exception) {}
        enc.release()
        try { if (muxing) muxer.stop() } catch (_: Exception) {}
        muxer.release()
    }
    onProgress(1f)
    return if (muxing && outFile.length() > 0) outFile else null
}

private fun writeYuv(image: android.media.Image, argb: IntArray) {
    val yP = image.planes[0]
    val uP = image.planes[1]
    val vP = image.planes[2]
    val yb = yP.buffer
    val ub = uP.buffer
    val vb = vP.buffer
    val yRow = yP.rowStride
    val yPix = yP.pixelStride
    for (y in 0 until VH) {
        val rowBase = y * VW
        val yBase = y * yRow
        for (x in 0 until VW) {
            val c = argb[rowBase + x]
            val r = (c shr 16) and 0xff
            val g = (c shr 8) and 0xff
            val b = c and 0xff
            yb.put(yBase + x * yPix, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
        }
    }
    val uRow = uP.rowStride
    val uPix = uP.pixelStride
    val vRow = vP.rowStride
    val vPix = vP.pixelStride
    for (y in 0 until VH / 2) {
        for (x in 0 until VW / 2) {
            val c = argb[(y * 2) * VW + x * 2]
            val r = (c shr 16) and 0xff
            val g = (c shr 8) and 0xff
            val b = c and 0xff
            ub.put(y * uRow + x * uPix, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte())
            vb.put(y * vRow + x * vPix, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte())
        }
    }
}

private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

private fun drawFrame(
    c: Canvas, f: Int, frames: Int, env: FloatArray, song: Song, cover: Bitmap?, logo: Bitmap?,
    accent: Int, accent2: Int, bg: Int,
) {
    val w = VW.toFloat()
    val h = VH.toFloat()
    val p = paint
    p.shader = LinearGradient(0f, 0f, w, h, accent2, bg, Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w, h, p)
    p.shader = null

    // Cover art with a soft glow that pulses with the beat.
    val level = env[f]
    val size = 360f + 16f * level
    val left = (w - size) / 2
    val top = 150f - 8f * level
    p.color = accent
    p.alpha = (60 + 120 * level).toInt().coerceIn(0, 255)
    c.drawRoundRect(RectF(left - 14, top - 14, left + size + 14, top + size + 14), 46f, 46f, p)
    p.alpha = 255
    if (cover != null) {
        val shader = BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val scale = max(size / cover.width, size / cover.height)
        shader.setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(left - (cover.width * scale - size) / 2, top - (cover.height * scale - size) / 2)
        })
        p.shader = shader
        c.drawRoundRect(RectF(left, top, left + size, top + size), 36f, 36f, p)
        p.shader = null
    } else {
        p.shader = LinearGradient(left, top, left + size, top + size, accent, accent2, Shader.TileMode.CLAMP)
        c.drawRoundRect(RectF(left, top, left + size, top + size), 36f, 36f, p)
        p.shader = null
    }

    // Title + artist
    p.color = android.graphics.Color.WHITE
    p.textAlign = Paint.Align.CENTER
    p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    p.textSize = 38f
    c.drawText(song.title.take(26), w / 2, 610f, p)
    p.typeface = Typeface.DEFAULT
    p.textSize = 26f
    p.color = android.graphics.Color.argb(210, 210, 225, 240)
    c.drawText(song.artist.take(34), w / 2, 652f, p)

    // Neon waveform bars
    val bars = 28
    val gap = 6f
    val barW = (w - 80f - gap * (bars - 1)) / bars
    val mid = 760f
    for (i in 0 until bars) {
        val wobble = abs(sin(i * 0.7 + f * 0.23 + level * 3.0)).toFloat()
        val prev = env[max(0, f - (i % 4))]
        val hgt = 10f + 120f * (0.35f * wobble + 0.65f) * max(level, prev * 0.8f)
        val x = 40f + i * (barW + gap)
        p.color = accent
        p.alpha = (140 + 115 * level).toInt().coerceIn(0, 255)
        c.drawRoundRect(RectF(x, mid - hgt / 2, x + barW, mid + hgt / 2), barW / 2, barW / 2, p)
    }
    p.alpha = 255

    // Progress line
    val prog = f.toFloat() / max(1, frames - 1)
    p.color = android.graphics.Color.argb(80, 255, 255, 255)
    c.drawRoundRect(RectF(60f, 850f, w - 60f, 856f), 3f, 3f, p)
    p.color = accent
    c.drawRoundRect(RectF(60f, 850f, 60f + (w - 120f) * prog, 856f), 3f, 3f, p)

    // Brand
    if (logo != null) c.drawBitmap(logo, null, RectF(w / 2 - 92f, 885f, w / 2 - 56f, 921f), null)
    p.color = android.graphics.Color.WHITE
    p.textAlign = Paint.Align.LEFT
    p.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
    p.textSize = 26f
    c.drawText("TUNEX", w / 2 - 48f, 912f, p)
}
