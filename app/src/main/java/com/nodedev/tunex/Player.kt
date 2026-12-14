package com.nodedev.tunex

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.audiofx.DynamicsProcessing
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Size
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// =====================================================================
// Settings saved on the phone
// =====================================================================

object TxSettings {
    private var prefs: SharedPreferences? = null

    var leveler by mutableStateOf(false)
        private set
    var autoResume by mutableStateOf(true)
        private set
    var visualizer by mutableStateOf(true)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("tunex_settings", Context.MODE_PRIVATE)
        prefs = p
        leveler = p.getBoolean("leveler", false)
        autoResume = p.getBoolean("auto_resume", true)
        visualizer = p.getBoolean("visualizer", true)
    }

    fun changeLeveler(on: Boolean) {
        leveler = on
        prefs?.edit()?.putBoolean("leveler", on)?.apply()
        AudioFx.apply()
    }

    fun changeAutoResume(on: Boolean) {
        autoResume = on
        prefs?.edit()?.putBoolean("auto_resume", on)?.apply()
    }

    fun changeVisualizer(on: Boolean) {
        visualizer = on
        prefs?.edit()?.putBoolean("visualizer", on)?.apply()
    }
}

// =====================================================================
// Song -> MediaItem (title, artist and art for the notification + lock screen)
// =====================================================================

fun Song.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(uri.toString())
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setArtworkUri(Uri.parse("tunexart://song/$id"))
                .build()
        )
        .build()

// =====================================================================
// The background music service (keeps playing with the app closed)
// =====================================================================

class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var resumeOnReconnect = false
    private var deviceCallback: AudioDeviceCallback? = null

    override fun onCreate() {
        super.onCreate()
        TxSettings.init(this)

        val player = ExoPlayer.Builder(this, TunexRenderersFactory(this))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                resumeOnReconnect =
                    !playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFx.attach(audioSessionId)
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // A file that can't be played: skip it instead of stopping.
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }
        })
        AudioFx.attach(player.audioSessionId)

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setBitmapLoader(SongArtLoader(this))
            .setCallback(object : MediaSession.Callback {
                // Items arrive from the app without their file address; restore it from the id.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(
                        mediaItems.map { it.buildUpon().setUri(it.mediaId).build() }.toMutableList()
                    )
            })
            .build()

        // Smart headphones: resume when they're plugged / connected back in.
        if (Build.VERSION.SDK_INT >= 23) {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                    if (!resumeOnReconnect || !TxSettings.autoResume) return
                    if (addedDevices.any { it.isSink && isHeadphones(it.type) }) {
                        resumeOnReconnect = false
                        session?.player?.play()
                    }
                }
            }
            am.registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
            deviceCallback = cb
        }
    }

    private fun isHeadphones(type: Int): Boolean {
        val types = mutableListOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        )
        if (Build.VERSION.SDK_INT >= 26) types += AudioDeviceInfo.TYPE_USB_HEADSET
        if (Build.VERSION.SDK_INT >= 31) types += AudioDeviceInfo.TYPE_BLE_HEADSET
        return type in types
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App swiped away: keep going only if music is playing.
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 23) {
            deviceCallback?.let { (getSystemService(Context.AUDIO_SERVICE) as AudioManager).unregisterAudioDeviceCallback(it) }
        }
        session?.run {
            player.release()
            release()
        }
        session = null
        AudioFx.release()
        super.onDestroy()
    }
}

/** Gives the notification and lock screen each song's cover art. */
class SongArtLoader(private val context: Context) : BitmapLoader {
    private val fallback = DataSourceBitmapLoader(context)
    private val executor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    override fun supportsMimeType(mimeType: String): Boolean = fallback.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = fallback.decodeBitmap(data)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        if (uri.scheme != "tunexart") return fallback.loadBitmap(uri)
        val id = uri.lastPathSegment?.toLongOrNull()
            ?: return Futures.immediateFailedFuture(IllegalArgumentException("bad art uri"))
        return executor.submit(java.util.concurrent.Callable<Bitmap> {
            val songUri = android.content.ContentUris.withAppendedId(
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id
            )
            if (Build.VERSION.SDK_INT >= 29) {
                context.contentResolver.loadThumbnail(songUri, Size(512, 512), null)
            } else {
                throw IllegalStateException("no art")
            }
        })
    }
}

/** Adds the visualizer "listener" into the audio path (no microphone permission needed). */
class TunexRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink =
        DefaultAudioSink.Builder(context)
            .setAudioProcessors(arrayOf(TeeAudioProcessor(VisualizerData)))
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .build()
}

// =====================================================================
// Volume leveler (Android 9+): evens out loud and quiet songs
// =====================================================================

object AudioFx {
    private var sessionId = 0
    private var dynamics: Any? = null // DynamicsProcessing on API 28+

    val levelerSupported: Boolean get() = Build.VERSION.SDK_INT >= 28

    fun attach(id: Int) {
        if (id == sessionId) return
        release()
        sessionId = id
        apply()
    }

    fun apply() {
        if (!levelerSupported || sessionId == 0 || sessionId == C.AUDIO_SESSION_ID_UNSET) return
        try {
            if (TxSettings.leveler) {
                if (dynamics == null) dynamics = createLeveler(sessionId)
                (dynamics as? DynamicsProcessing)?.enabled = true
            } else {
                (dynamics as? DynamicsProcessing)?.enabled = false
            }
        } catch (e: Exception) {
            dynamics = null
        }
    }

    fun release() {
        if (levelerSupported) {
            try {
                (dynamics as? DynamicsProcessing)?.release()
            } catch (e: Exception) {
            }
        }
        dynamics = null
    }

    @RequiresApi(28)
    private fun createLeveler(session: Int): DynamicsProcessing {
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            2, // channels
            false, 0, // pre-EQ
            true, 1, // one compressor band
            false, 0, // post-EQ
            true, // limiter
        ).build()
        // Compress loud parts, lift quiet ones.
        config.setMbcBandAllChannelsTo(
            0,
            DynamicsProcessing.MbcBand(
                true, 20000f, // enabled, covers all frequencies
                5f, 120f, // attack, release (ms)
                3f, -26f, 6f, // ratio, threshold (dB), knee
                -90f, 1f, // noise gate off
                0f, 7f, // pre-gain, post-gain (dB)
            )
        )
        // Stop anything from clipping.
        config.setLimiterAllChannelsTo(
            DynamicsProcessing.Limiter(true, true, 0, 1f, 60f, 10f, -2f, 0f)
        )
        return DynamicsProcessing(0, session, config)
    }
}

// =====================================================================
// Visualizer: reads the music's own sound and turns it into 32 bars
// =====================================================================

object VisualizerData : TeeAudioProcessor.AudioBufferSink {
    const val BARS = 32
    private const val N = 1024

    /** 0..1 per bar. Written by the audio thread, read by the screen. */
    val levels = FloatArray(BARS)

    @Volatile
    var enabled = false

    private var channels = 2
    private var encoding = C.ENCODING_PCM_16BIT
    private var sampleRate = 44100
    private val input = FloatArray(N)
    private var fill = 0
    private val re = FloatArray(N)
    private val im = FloatArray(N)
    private val window = FloatArray(N) { (0.5 - 0.5 * cos(2 * Math.PI * it / (N - 1))).toFloat() }

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        sampleRate = if (sampleRateHz > 0) sampleRateHz else 44100
        channels = max(1, channelCount)
        this.encoding = encoding
        fill = 0
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!enabled) return
        val b = buffer.duplicate().order(ByteOrder.nativeOrder())
        when (encoding) {
            C.ENCODING_PCM_16BIT -> while (b.remaining() >= 2 * channels) {
                var s = 0f
                repeat(channels) { s += b.short / 32768f }
                push(s / channels)
            }

            C.ENCODING_PCM_FLOAT -> while (b.remaining() >= 4 * channels) {
                var s = 0f
                repeat(channels) { s += b.float }
                push(s / channels)
            }

            else -> return
        }
    }

    private fun push(v: Float) {
        input[fill++] = v
        if (fill == N) {
            fill = 0
            analyze()
        }
    }

    private fun analyze() {
        for (i in 0 until N) {
            re[i] = input[i] * window[i]
            im[i] = 0f
        }
        fft(re, im)
        val binHz = sampleRate.toFloat() / N
        val lo = 40f
        val hi = minOf(16000f, sampleRate / 2f - binHz)
        for (bar in 0 until BARS) {
            val f0 = lo * (hi / lo).pow(bar.toFloat() / BARS)
            val f1 = lo * (hi / lo).pow((bar + 1).toFloat() / BARS)
            val b0 = (f0 / binHz).toInt().coerceIn(1, N / 2 - 1)
            val b1 = max(b0 + 1, (f1 / binHz).toInt().coerceIn(1, N / 2))
            var peak = 0f
            for (k in b0 until b1) {
                val m = sqrt(re[k] * re[k] + im[k] * im[k])
                if (m > peak) peak = m
            }
            val db = 20f * log10(peak / (N / 4f) + 1e-6f)
            levels[bar] = ((db + 60f) / 60f).coerceIn(0f, 1f)
        }
    }

    /** Standard in-place radix-2 FFT. */
    private fun fft(x: FloatArray, y: FloatArray) {
        val n = x.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                var t = x[i]; x[i] = x[j]; x[j] = t
                t = y[i]; y[i] = y[j]; y[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * Math.PI / len
            val wr = cos(ang).toFloat()
            val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until len / 2) {
                    val ur = x[i + k]
                    val ui = y[i + k]
                    val vr = x[i + k + len / 2] * cr - y[i + k + len / 2] * ci
                    val vi = x[i + k + len / 2] * ci + y[i + k + len / 2] * cr
                    x[i + k] = ur + vr
                    y[i + k] = ui + vi
                    x[i + k + len / 2] = ur - vr
                    y[i + k + len / 2] = ui - vi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}

// =====================================================================
// PlayerController: what the screens use to control the music service
// =====================================================================

object PlayerController {
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()

    var queue by mutableStateOf<List<Song>>(emptyList())
        private set
    var queueName by mutableStateOf("All songs")
        private set
    var currentIndex by mutableIntStateOf(-1)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var pitch by mutableFloatStateOf(1f)
        private set

    private var indexByUri: Map<String, Int> = emptyMap()

    val current: Song? get() = queue.getOrNull(currentIndex)

    fun connect(context: Context) {
        if (controller != null || future != null) return
        val app = context.applicationContext
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            val c = try {
                f.get()
            } catch (e: Exception) {
                future = null
                return@addListener
            }
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync(player)
            })
            sync(c)
            pending.forEach { it(c) }
            pending.clear()
        }, ContextCompat.getMainExecutor(app))
    }

    fun disconnect() {
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    private fun exec(action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else pending += action
    }

    private fun sync(p: Player) {
        if (p.mediaItemCount == 0 && queue.isNotEmpty()) {
            queue = emptyList()
            indexByUri = emptyMap()
        }
        isPlaying = p.isPlaying
        currentIndex = p.currentMediaItem?.mediaId?.let { indexByUri[it] } ?: -1
        shuffle = p.shuffleModeEnabled
        repeatMode = p.repeatMode
        speed = p.playbackParameters.speed
        pitch = p.playbackParameters.pitch
    }

    private fun replaceQueue(songs: List<Song>) {
        queue = songs
        indexByUri = songs.withIndex().associate { (i, s) -> s.uri.toString() to i }
    }

    fun playList(context: Context, songs: List<Song>, startIndex: Int, name: String = "All songs") {
        if (songs.isEmpty()) return
        connect(context)
        val start = startIndex.coerceIn(0, songs.size - 1)
        replaceQueue(songs)
        queueName = name
        currentIndex = start
        exec { c ->
            c.setMediaItems(songs.map { it.toMediaItem() }, start, 0L)
            c.prepare()
            c.play()
        }
    }

    fun togglePlay() = exec { c ->
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0, 0L)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun next() = exec { c -> if (c.hasNextMediaItem()) c.seekToNextMediaItem() }
    fun previous() = exec { c -> c.seekToPrevious() }
    fun seekTo(ms: Long) = exec { c -> c.seekTo(ms) }

    fun jumpTo(index: Int) = exec { c ->
        val target = queue.getOrNull(index)?.uri?.toString() ?: return@exec
        for (i in 0 until c.mediaItemCount) {
            if (c.getMediaItemAt(i).mediaId == target) {
                c.seekToDefaultPosition(i)
                c.play()
                return@exec
            }
        }
    }

    fun removeAt(index: Int) {
        val song = queue.getOrNull(index) ?: return
        val target = song.uri.toString()
        replaceQueue(queue.filterIndexed { i, _ -> i != index })
        exec { c ->
            for (i in 0 until c.mediaItemCount) {
                if (c.getMediaItemAt(i).mediaId == target) {
                    c.removeMediaItem(i)
                    break
                }
            }
        }
    }

    fun toggleShuffle() = exec { c -> c.shuffleModeEnabled = !c.shuffleModeEnabled }

    fun cycleRepeat() = exec { c ->
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** speed 0.5–2.0; pitch in semitones −6..+6, or follow speed for "slowed / sped up" sound. */
    fun setSpeedPitch(newSpeed: Float, newPitch: Float) = exec { c ->
        c.playbackParameters = PlaybackParameters(newSpeed.coerceIn(0.5f, 2f), newPitch.coerceIn(0.5f, 2f))
    }

    fun position(): Long = controller?.currentPosition ?: 0L

    fun duration(): Long {
        val d = controller?.duration ?: C.TIME_UNSET
        return if (d != C.TIME_UNSET && d > 0) d else (current?.durationMs ?: 0L)
    }
}

fun semitonesToPitch(st: Float): Float = 2f.pow(st / 12f)
fun pitchToSemitones(p: Float): Float = (12.0 * ln(p.toDouble()) / ln(2.0)).toFloat()
