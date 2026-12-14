package com.nodedev.tunex

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Calendar
import java.util.concurrent.Executors
import kotlin.math.abs

// =====================================================================
// Is the TUNEX screen showing? (the bubble only appears when it isn't)
// =====================================================================

object AppVisibility {
    var visible = false
        set(value) {
            field = value
            listener?.invoke(value)
        }
    var listener: ((Boolean) -> Unit)? = null
}

/** Set by the music service when a Bluetooth device the user marked as their car connects. */
object CarState {
    var connected by mutableStateOf(false)
    var openDriving by mutableStateOf(false)
}

// =====================================================================
// Videoke vocal reducer: removes what sits in the middle of the stereo mix (usually the voice)
// =====================================================================

class VocalReducer : BaseAudioProcessor() {
    companion object {
        @Volatile
        var strength = 0f
    }

    private var lowL = 0f

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT && inputAudioFormat.channelCount == 2) {
            inputAudioFormat
        } else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining)
        val inp = inputBuffer.order(ByteOrder.nativeOrder())
        val s = strength
        if (s <= 0.01f) {
            out.put(inp)
        } else {
            while (inp.remaining() >= 4) {
                val l = inp.short.toFloat()
                val r = inp.short.toFloat()
                val center = (l + r) * 0.5f
                // Keep the bass (it's also in the middle): low-pass the centre and add it back.
                lowL += 0.03f * (center - lowL)
                val remove = s * (center - lowL)
                out.putShort((l - remove).coerceIn(-32768f, 32767f).toInt().toShort())
                out.putShort((r - remove).coerceIn(-32768f, 32767f).toInt().toShort())
            }
            inputBuffer.position(inputBuffer.limit())
        }
        out.flip()
    }

    override fun onFlush() {
        lowL = 0f
    }
}

// =====================================================================
// Home-screen widget
// =====================================================================

class TunexWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetState.render(context)
    }
}

object WidgetState {
    private var title = "TUNEX"
    private var artist = "Tap to open"
    private var playing = false
    private var art: Bitmap? = null
    private var artKey: String? = null
    private val io = Executors.newSingleThreadExecutor()

    fun update(context: Context, player: Player) {
        val item = player.currentMediaItem
        val newTitle = item?.mediaMetadata?.title?.toString() ?: "TUNEX"
        val newArtist = item?.mediaMetadata?.artist?.toString() ?: "Tap to open"
        val newPlaying = player.isPlaying
        val key = item?.mediaId
        if (newTitle == title && newArtist == artist && newPlaying == playing && key == artKey) return
        title = newTitle
        artist = newArtist
        playing = newPlaying
        if (key != artKey) {
            artKey = key
            art = null
            if (key != null) {
                val app = context.applicationContext
                io.execute {
                    val song = Library.raw?.firstOrNull { it.key == key }
                    val bmp = if (song != null) loadArtBitmap(app, song, 200) else null
                    if (artKey == key) {
                        art = bmp
                        render(app)
                    }
                }
            }
        }
        render(context)
    }

    private fun mediaButton(context: Context, code: Int, keyCode: Int): PendingIntent {
        // With a song ready, the buttons go straight to the music service; otherwise open the app.
        if (Store.lastQueue.isEmpty()) return openApp(context, code)
        val intent = Intent(context, PlaybackService::class.java)
            .setAction(Intent.ACTION_MEDIA_BUTTON)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        return if (Build.VERSION.SDK_INT >= 26) {
            PendingIntent.getForegroundService(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        } else {
            PendingIntent.getService(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }

    private fun openApp(context: Context, code: Int): PendingIntent =
        PendingIntent.getActivity(
            context, code, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun render(context: Context) {
        try {
            Store.init(context)
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, TunexWidget::class.java))
            if (ids.isEmpty()) return
            val v = RemoteViews(context.packageName, R.layout.widget_player)
            v.setTextViewText(R.id.widget_title, title)
            v.setTextViewText(R.id.widget_artist, artist)
            v.setImageViewResource(R.id.widget_play, if (playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
            val a = art
            if (a != null) v.setImageViewBitmap(R.id.widget_art, a) else v.setImageViewResource(R.id.widget_art, R.drawable.ic_launcher_foreground)
            v.setOnClickPendingIntent(R.id.widget_root, openApp(context, 10))
            v.setOnClickPendingIntent(R.id.widget_art, openApp(context, 11))
            v.setOnClickPendingIntent(R.id.widget_prev, mediaButton(context, 12, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
            v.setOnClickPendingIntent(R.id.widget_play, mediaButton(context, 13, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            v.setOnClickPendingIntent(R.id.widget_next, mediaButton(context, 14, KeyEvent.KEYCODE_MEDIA_NEXT))
            mgr.updateAppWidget(ids, v)
        } catch (_: Exception) {
        }
    }
}

// =====================================================================
// Floating bubble (drawn by the music service over other apps)
// =====================================================================

class Bubble(private val context: Context, private val player: Player) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var art: ImageView? = null
    private var playBtn: ImageButton? = null
    private var panel: LinearLayout? = null
    private var dismissedUntilAppOpens = false
    private var artKey: String? = null
    private val io = Executors.newSingleThreadExecutor()
    private val density = context.resources.displayMetrics.density

    fun canShow(): Boolean = Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(context)

    fun refresh() {
        if (AppVisibility.visible) dismissedUntilAppOpens = false
        val want = TxSettings.bubble && !AppVisibility.visible && !dismissedUntilAppOpens &&
            player.mediaItemCount > 0 && canShow()
        if (want) show() else hide()
        if (root != null) updateContent()
    }

    private fun dp(v: Int) = (v * density).toInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun show() {
        if (root != null) return
        val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(200)
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val circle = FrameLayout(context).apply {
            setBackgroundResource(R.drawable.bubble_ring)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        val img = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setImageResource(R.drawable.ic_launcher_foreground)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setOval(0, 0, view.width, view.height)
            }
            clipToOutline = true
        }
        circle.addView(img, FrameLayout.LayoutParams(dp(56), dp(56)))
        row.addView(circle, LinearLayout.LayoutParams(dp(64), dp(64)))

        val pnl = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bubble_panel)
            setPadding(dp(6), dp(4), dp(6), dp(4))
            visibility = View.GONE
        }
        fun btn(icon: Int, desc: String, bg: Int? = null, action: () -> Unit) = ImageButton(context).apply {
            setImageResource(icon)
            contentDescription = desc
            if (bg != null) setBackgroundResource(bg) else setBackgroundColor(0)
            setOnClickListener { action() }
        }
        pnl.addView(btn(R.drawable.ic_w_prev, "Previous") { player.seekToPrevious() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        val play = btn(R.drawable.ic_w_play, "Play or pause", R.drawable.widget_play_bg) {
            if (player.isPlaying) player.pause() else player.play()
        }
        pnl.addView(play, LinearLayout.LayoutParams(dp(44), dp(44)))
        pnl.addView(btn(R.drawable.ic_w_next, "Next") { player.seekToNextMediaItem() }, LinearLayout.LayoutParams(dp(44), dp(44)))
        pnl.addView(btn(R.drawable.ic_w_open, "Open TUNEX") {
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        row.addView(pnl, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(56)).apply { leftMargin = dp(6) })

        // Drag to move; tap to show/hide buttons; drop at the bottom to close.
        var startX = 0
        var startY = 0
        var downX = 0f
        var downY = 0f
        var moved = false
        circle.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x; startY = lp.y; downX = e.rawX; downY = e.rawY; moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) moved = true
                    if (moved) {
                        lp.x = startX + dx.toInt()
                        lp.y = startY + dy.toInt()
                        try { wm.updateViewLayout(row, lp) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val screenH = context.resources.displayMetrics.heightPixels
                    if (moved && e.rawY > screenH * 0.88f) {
                        dismissedUntilAppOpens = true
                        hide()
                        Toast.makeText(context, "Bubble hidden until you open TUNEX again", Toast.LENGTH_SHORT).show()
                    } else if (!moved) {
                        pnl.visibility = if (pnl.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    }
                }
            }
            true
        }

        try {
            wm.addView(row, lp)
            root = row
            params = lp
            art = img
            playBtn = play
            panel = pnl
            artKey = null
        } catch (_: Exception) {
        }
    }

    private fun updateContent() {
        playBtn?.setImageResource(if (player.isPlaying) R.drawable.ic_w_pause else R.drawable.ic_w_play)
        val key = player.currentMediaItem?.mediaId
        if (key != artKey) {
            artKey = key
            val img = art ?: return
            io.execute {
                val song = Library.raw?.firstOrNull { it.key == key }
                val bmp = if (song != null) loadArtBitmap(context, song, 160) else null
                img.post {
                    if (artKey == key) {
                        if (bmp != null) img.setImageBitmap(bmp) else img.setImageResource(R.drawable.ic_launcher_foreground)
                    }
                }
            }
        }
    }

    fun hide() {
        root?.let {
            try { wm.removeView(it) } catch (_: Exception) {}
        }
        root = null
        art = null
        playBtn = null
        panel = null
    }
}

// =====================================================================
// Music alarm
// =====================================================================

object AlarmScheduler {
    const val ACTION_FIRE = "com.nodedev.tunex.ALARM_FIRE"
    const val ACTION_PLAY_ALARM = "com.nodedev.tunex.PLAY_ALARM"

    /** Next time this alarm should ring, or null if it's off. */
    fun nextTime(a: Alarm, now: Long = System.currentTimeMillis()): Long? {
        if (!a.enabled) return null
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, a.hour)
            set(Calendar.MINUTE, a.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        for (i in 0..7) {
            if (cal.timeInMillis > now) {
                // Calendar: Sunday=1..Saturday=7 → our 1=Mon..7=Sun
                val dow = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 + 1
                if (a.days.isEmpty() || dow in a.days) return cal.timeInMillis
            }
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return null
    }

    fun rescheduleAll(context: Context) {
        Store.init(context)
        Store.alarms.forEach { schedule(context, it) }
    }

    fun canSchedule(context: Context): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    private fun pending(context: Context, id: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, id.hashCode(),
            Intent(context, AlarmReceiver::class.java).setAction(ACTION_FIRE).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun schedule(context: Context, a: Alarm) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pending(context, a.id)
        am.cancel(pi)
        val at = nextTime(a) ?: return
        try {
            if (canSchedule(context)) {
                val show = PendingIntent.getActivity(
                    context, 99, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                )
                am.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(context: Context, id: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pending(context, id))
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.init(context)
        val id = intent.getStringExtra("id") ?: return
        val alarm = Store.alarms.firstOrNull { it.id == id } ?: return
        Store.markAlarmUsed()
        val play = Intent(context, PlaybackService::class.java)
            .setAction(AlarmScheduler.ACTION_PLAY_ALARM)
            .putExtra("song", alarm.songKey ?: "")
        try {
            ContextCompat.startForegroundService(context, play)
        } catch (_: Exception) {
        }
        // One-time alarms switch off; repeating ones book the next day.
        if (alarm.days.isEmpty()) Store.saveAlarm(alarm.copy(enabled = false))
        else AlarmScheduler.schedule(context, alarm)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmScheduler.rescheduleAll(context)
    }
}
