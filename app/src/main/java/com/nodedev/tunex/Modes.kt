package com.nodedev.tunex

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Background jobs that should keep going while you move around the app. */
val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

// =====================================================================
// Driving mode (+ car auto-mode settings)
// =====================================================================

@Composable
fun DrivingScreen() {
    val song = PlayerController.current
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var dragTotal by remember { mutableFloatStateOf(0f) }
    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onDragEnd = {
                        if (dragTotal < -120) PlayerController.next()
                        else if (dragTotal > 120) PlayerController.previous()
                    },
                    onHorizontalDrag = { _, amount -> dragTotal += amount },
                )
            }
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("DRIVING ", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
            Text("MODE", color = Tx.Cyan, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            SecondaryButton("Exit") { Nav.pop() }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            song?.title ?: "Nothing playing", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
        Text(
            song?.artist ?: "", color = Color(0xFF8FA3B8), fontSize = 20.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(), maxLines = 1,
        )
        val pos = rememberPosition()
        val dur = PlayerController.duration()
        Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0xFF1B2A3D), RoundedCornerShape(4.dp))) {
            Box(
                Modifier
                    .fillMaxWidth(if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f)
                    .height(8.dp)
                    .background(Tx.Cyan, RoundedCornerShape(4.dp))
            )
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .glow(30.dp, RoundedCornerShape(36.dp))
                .clip(RoundedCornerShape(36.dp))
                .background(Tx.Cyan)
                .clickable { PlayerController.togglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (PlayerController.isPlaying) TxIcons.Pause else TxIcons.Play,
                if (PlayerController.isPlaying) "Pause" else "Play",
                tint = Tx.OnCyan, modifier = Modifier.size(120.dp),
            )
        }
        Row(Modifier.height(140.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            BigButton(TxIcons.Previous, "Previous", Modifier.weight(1f)) { PlayerController.previous() }
            BigButton(TxIcons.Next, "Next", Modifier.weight(1f)) { PlayerController.next() }
        }
        Text(
            "Swipe left or right anywhere to skip · Screen stays on",
            color = Color(0xFF8FA3B8), fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BigButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(30.dp))
            .background(Color(0xFF0D1420))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, label, tint = Color.White, modifier = Modifier.size(64.dp)) }
}

/** Bluetooth speakers/cars connected right now. */
fun connectedBluetoothNames(context: Context): List<String> {
    if (Build.VERSION.SDK_INT < 23) return emptyList()
    val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        .filter { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        .mapNotNull { it.productName?.toString()?.takeIf { n -> n.isNotBlank() } }
        .distinct()
}

@Composable
fun CarCard() {
    val context = LocalContext.current
    var connected by remember { mutableStateOf(connectedBluetoothNames(context)) }
    Card {
        SettingLine(
            "Car auto-mode",
            "When your car's Bluetooth connects, music continues and TUNEX opens in Driving mode",
            TxSettings.carAuto,
        ) { TxSettings.changeCarAuto(it) }
        Spacer(Modifier.height(10.dp))
        if (Store.cars.isNotEmpty()) {
            Text("Your cars", color = Tx.Muted, fontSize = 13.sp)
            Store.cars.forEach { name ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, color = Tx.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { Store.removeCar(name) }) { Text("Remove", color = Tx.Muted) }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Text("Connected now", color = Tx.Muted, fontSize = 13.sp)
        val notMarked = connected.filter { it !in Store.cars }
        if (notMarked.isEmpty()) {
            Text(
                "Connect to your car's Bluetooth, then tap Refresh.",
                color = Tx.Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        notMarked.forEach { name ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = Tx.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { Store.addCar(name) }) { Text("This is my car", color = Tx.Cyan) }
            }
        }
        TextButton(onClick = { connected = connectedBluetoothNames(context) }) { Text("Refresh", color = Tx.Cyan) }
    }
}

@Composable
fun DrivingHubScreen() {
    Column(Modifier.fillMaxSize()) {
        BackHeader("Driving")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PrimaryButton("Start Driving mode", TxIcons.Play, Modifier.fillMaxWidth()) { Nav.push(Route.Driving) }
            CarCard()
        }
    }
}

// =====================================================================
// Workout mode: songs matched to your pace by tempo (BPM)
// =====================================================================

object BpmAnalyzer {
    var running by mutableStateOf(false)
        private set
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set

    fun start(context: Context) {
        if (running) return
        val all = Library.songs ?: return
        val todo = all.filter { !Store.bpm.containsKey(it.key) }
        if (todo.isEmpty()) return
        running = true
        done = 0
        total = todo.size
        val app = context.applicationContext
        appScope.launch {
            val batch = HashMap<String, Int>()
            for (s in todo) {
                if (!running) break
                batch[s.key] = try {
                    measure(app, s)
                } catch (_: Throwable) {
                    0
                }
                done++
                if (batch.size >= 15) {
                    val copy = HashMap(batch)
                    batch.clear()
                    withContext(Dispatchers.Main) { Store.addBpm(copy) }
                }
            }
            withContext(Dispatchers.Main) {
                if (batch.isNotEmpty()) Store.addBpm(batch)
                running = false
            }
        }
    }

    fun stop() {
        running = false
    }

    /** Decodes ~25 seconds from the middle of the song and finds its beat. */
    private fun measure(context: Context, song: Song): Int {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, song.uri, null)
            var track = -1
            for (i in 0 until ex.trackCount) {
                if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                    track = i
                    break
                }
            }
            if (track < 0) return 0
            val format = ex.getTrackFormat(track)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return 0
            ex.selectTrack(track)
            val dur = song.durationMs * 1000
            ex.seekTo(max(0L, dur / 2 - 12_000_000L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val hop = 512
            val energies = ArrayList<Float>()
            var acc = 0.0
            var accN = 0
            var samplesOut = 0L
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            val limitSamples = 25L * 48000
            loop@ while (true) {
                if (!inputDone) {
                    val inIdx = c.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val buf = c.getInputBuffer(inIdx)!!
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0) {
                            c.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(inIdx, 0, size, ex.sampleTime, 0)
                            ex.advance()
                        }
                    }
                }
                val outIdx = c.dequeueOutputBuffer(info, 5000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = c.outputFormat
                        sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    outIdx >= 0 -> {
                        val out = c.getOutputBuffer(outIdx)!!.order(java.nio.ByteOrder.nativeOrder())
                        out.position(info.offset)
                        out.limit(info.offset + info.size)
                        val sb = out.asShortBuffer()
                        while (sb.remaining() >= channels) {
                            var v = 0f
                            repeat(channels) { v += sb.get() }
                            v /= channels
                            acc += (v * v).toDouble()
                            accN++
                            if (accN == hop) {
                                energies += ln(1.0 + acc / hop).toFloat()
                                acc = 0.0
                                accN = 0
                            }
                            samplesOut++
                        }
                        c.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break@loop
                        if (samplesOut > limitSamples * sampleRate / 48000) break@loop
                    }
                    inputDone && outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        // keep draining
                    }
                }
            }
            if (energies.size < 200) return 0
            // Onset strength: how much louder each moment is than the last.
            val onset = FloatArray(energies.size) { i -> if (i == 0) 0f else max(0f, energies[i] - energies[i - 1]) }
            val mean = onset.average().toFloat()
            for (i in onset.indices) onset[i] -= mean
            val frameRate = sampleRate.toFloat() / hop
            var best = 0f
            var bestBpm = 0
            for (bpm in 60..190) {
                val lag = frameRate * 60f / bpm
                val l0 = lag.toInt()
                val frac = lag - l0
                var sum = 0f
                for (i in 0 until onset.size - l0 - 1) {
                    val other = onset[i + l0] * (1 - frac) + onset[i + l0 + 1] * frac
                    sum += onset[i] * other
                }
                // Gently prefer common tempos.
                val weight = exp(-((ln(bpm / 120.0)).let { it * it }) / 0.5).toFloat()
                val score = sum * (0.6f + 0.4f * weight)
                if (score > best) {
                    best = score
                    bestBpm = bpm
                }
            }
            return bestBpm
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            ex.release()
        }
    }
}

private data class Pace(val name: String, val lo: Int, val hi: Int, val note: String)

private val paces = listOf(
    Pace("Walk", 95, 120, "Easy walk · 95–120 BPM"),
    Pace("Jog", 125, 150, "Jogging · 125–150 BPM"),
    Pace("Run", 150, 180, "Running · 150–180 BPM"),
)

private fun matchesPace(bpm: Int, p: Pace): Boolean =
    bpm in p.lo..p.hi || bpm * 2 in p.lo..p.hi || (bpm / 2) in p.lo..p.hi

@Composable
fun WorkoutScreen() {
    val context = LocalContext.current
    var pace by remember { mutableIntStateOf(1) }
    val all = Library.songs ?: emptyList()
    val p = paces[pace]
    val matched = all.filter { (Store.bpm[it.key] ?: 0).let { b -> b > 0 && matchesPace(b, p) } }
    val measured = all.count { Store.bpm.containsKey(it.key) }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Workout", "Songs that match your pace")
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            paces.forEachIndexed { i, pc ->
                FilterChip(selected = pace == i, onClick = { pace = i }, label = { Text(pc.name) }, colors = txChipColors())
            }
        }
        Text(p.note, color = Tx.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        if (BpmAnalyzer.running) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("Measuring tempos… ${BpmAnalyzer.done} of ${BpmAnalyzer.total}", color = Tx.Text, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { if (BpmAnalyzer.total > 0) BpmAnalyzer.done.toFloat() / BpmAnalyzer.total else 0f },
                    color = Tx.Cyan, trackColor = Tx.Border, modifier = Modifier.fillMaxWidth(),
                )
            }
        } else if (measured < all.size) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${all.size - measured} songs not measured yet", color = Tx.Muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                SecondaryButton("Measure") { BpmAnalyzer.start(context) }
            }
        }
        if (matched.isEmpty()) {
            CenterMessage(
                "No matching songs yet",
                if (measured == 0) "Tap Measure: TUNEX listens to each song once to find its tempo. It keeps working while you use the app."
                else "Try another pace, or measure more songs.",
            )
        } else {
            PlayShuffleRow(matched, "Workout · ${p.name}", "${matched.size} songs")
            SongListView(matched, "Workout · ${p.name}", Modifier.weight(1f))
        }
    }
}

// =====================================================================
// Audiobooks & long files
// =====================================================================

@Composable
fun AudiobooksScreen() {
    val context = LocalContext.current
    val long = (Library.songs ?: emptyList()).filter { it.durationMs >= 20 * 60_000L }
        .sortedByDescending { Store.lastPlayed[it.key] ?: 0L }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Audiobooks & long files", "Files over 20 minutes continue where you stopped")
        if (long.isEmpty()) {
            CenterMessage("No long files", "Audiobooks, podcasts and DJ mixes over 20 minutes show up here.")
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) {
                items(long, key = { it.key }) { s ->
                    val pos = Store.resumePos[s.key] ?: 0L
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { PlayerController.playList(context, listOf(s), 0, "Audiobooks") }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AlbumArt(s, 52.dp, 10.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (pos > 0) "${formatTime(pos)} of ${formatTime(s.durationMs)} · tap to continue" else formatDuration(s.durationMs),
                                color = Tx.Muted, fontSize = 12.sp,
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.fillMaxWidth().height(4.dp).background(Tx.Border, RoundedCornerShape(2.dp))) {
                                Box(
                                    Modifier
                                        .fillMaxWidth((pos.toFloat() / s.durationMs.coerceAtLeast(1)).coerceIn(0f, 1f))
                                        .height(4.dp)
                                        .background(Tx.Cyan, RoundedCornerShape(2.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// Music alarm
// =====================================================================

private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@Composable
fun AlarmsScreen() {
    val context = LocalContext.current
    var editing by remember { mutableStateOf<Alarm?>(null) }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Music alarm", "Wake up to a song that fades in") {
            CircleIconButton(TxIcons.Plus, "New alarm") {
                editing = Alarm(UUID.randomUUID().toString(), 7, 0, emptySet(), PlayerController.current?.key, true)
            }
        }
        if (Build.VERSION.SDK_INT in 31..32 && !AlarmScheduler.canSchedule(context)) {
            Card {
                Text("Allow exact alarms so TUNEX rings on time.", color = Tx.Text, fontSize = 14.sp)
                TextButton(onClick = {
                    context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + context.packageName)))
                }) { Text("Allow", color = Tx.Cyan) }
            }
        }
        if (Store.alarms.isEmpty()) {
            CenterMessage("No alarms", "Tap + to wake up to your music.")
        } else {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(Store.alarms, key = { it.id }) { a ->
                    val song = a.songKey?.let { Library.byKey(it) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Tx.Surface)
                            .clickable { editing = a }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "%d:%02d %s".format(if (a.hour % 12 == 0) 12 else a.hour % 12, a.minute, if (a.hour < 12) "AM" else "PM"),
                                color = if (a.enabled) Tx.Text else Tx.Muted, fontSize = 30.sp, fontWeight = FontWeight.Bold,
                            )
                            Text(
                                (if (a.days.isEmpty()) "Once" else if (a.days.size == 7) "Every day" else a.days.sorted().joinToString(" ") { dayNames[it - 1] }) +
                                    " · " + (song?.title ?: "My last queue"),
                                color = Tx.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = a.enabled,
                            onCheckedChange = {
                                val updated = a.copy(enabled = it)
                                Store.saveAlarm(updated)
                                if (it) AlarmScheduler.schedule(context, updated) else AlarmScheduler.cancel(context, a.id)
                            },
                            colors = txSwitchColors(),
                        )
                    }
                }
            }
        }
    }
    editing?.let { a ->
        AlarmEditor(a, onDismiss = { editing = null }, onDelete = {
            AlarmScheduler.cancel(context, a.id)
            Store.deleteAlarm(a.id)
            editing = null
        }) { saved ->
            Store.saveAlarm(saved)
            AlarmScheduler.schedule(context, saved)
            editing = null
            AlarmScheduler.nextTime(saved)?.let { t ->
                val mins = (t - System.currentTimeMillis()) / 60000
                toast(context, "Alarm in ${mins / 60} h ${mins % 60} min")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun AlarmEditor(alarm: Alarm, onDismiss: () -> Unit, onDelete: () -> Unit, onSave: (Alarm) -> Unit) {
    val time = rememberTimePickerState(alarm.hour, alarm.minute, false)
    var days by remember { mutableStateOf(alarm.days) }
    var songKey by remember { mutableStateOf(alarm.songKey) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Tx.Surface,
        title = { Text("Alarm", color = Tx.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TimePicker(
                    state = time,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = Tx.Bg, selectorColor = Tx.Cyan, timeSelectorSelectedContainerColor = Tx.Cyan,
                        timeSelectorSelectedContentColor = Tx.OnCyan, timeSelectorUnselectedContainerColor = Tx.Bg,
                        timeSelectorUnselectedContentColor = Tx.Text, periodSelectorSelectedContainerColor = Tx.Cyan,
                        periodSelectorSelectedContentColor = Tx.OnCyan, periodSelectorUnselectedContentColor = Tx.Text,
                        clockDialSelectedContentColor = Tx.OnCyan, clockDialUnselectedContentColor = Tx.Text,
                    ),
                )
                Text("Repeat", color = Tx.Muted, fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    dayNames.forEachIndexed { i, d ->
                        val n = i + 1
                        FilterChip(
                            selected = n in days,
                            onClick = { days = if (n in days) days - n else days + n },
                            label = { Text(d) },
                            colors = txChipColors(),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Song", color = Tx.Muted, fontSize = 13.sp)
                val s = songKey?.let { Library.byKey(it) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s?.title ?: "My last queue", color = Tx.Text, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { picking = true }) { Text("Change", color = Tx.Cyan) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(alarm.copy(hour = time.hour, minute = time.minute, days = days, songKey = songKey, enabled = true)) }) {
                Text("Save", color = Tx.Cyan)
            }
        },
        dismissButton = {
            Row {
                if (Store.alarms.any { it.id == alarm.id }) TextButton(onClick = onDelete) { Text("Delete", color = Color(0xFFFF6B83)) }
                TextButton(onClick = onDismiss) { Text("Cancel", color = Tx.Text) }
            }
        },
    )
    if (picking) SongPickerDialog(onDismiss = { picking = false }) {
        songKey = it?.key
        picking = false
    }
}

@Composable
fun SongPickerDialog(onDismiss: () -> Unit, onPick: (Song?) -> Unit) {
    var q by remember { mutableStateOf("") }
    val all = Library.songs ?: emptyList()
    val list = if (q.isBlank()) all.take(200) else all.filter { it.title.contains(q, true) || it.artist.contains(q, true) }.take(200)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Tx.Surface,
        title = { Text("Choose a song", color = Tx.Text) },
        text = {
            Column {
                androidx.compose.material3.TextField(
                    value = q, onValueChange = { q = it }, singleLine = true,
                    placeholder = { Text("Search", color = Tx.Muted) }, colors = txFieldColors(),
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.height(320.dp)) {
                    item {
                        Text(
                            "My last queue", color = Tx.Cyan, fontSize = 15.sp,
                            modifier = Modifier.fillMaxWidth().clickable { onPick(null) }.padding(vertical = 10.dp),
                        )
                    }
                    items(list, key = { it.key }) { s ->
                        Column(Modifier.fillMaxWidth().clickable { onPick(s) }.padding(vertical = 8.dp)) {
                            Text(s.title, color = Tx.Text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(s.artist, color = Tx.Muted, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", color = Tx.Text) } },
    )
}

// =====================================================================
// Sleep sounds: rain, fan, ocean… made by TUNEX itself (no download)
// =====================================================================

private val soundNames = listOf("Rain", "Fan", "Ocean", "Brown noise", "White noise")

object SleepSounds {
    private const val RATE = 22050
    private const val SECONDS = 40
    private const val FADE = 2

    /** Builds a seamless loop from the chosen [levels] (0..1 per sound) and returns the file. */
    fun build(context: Context, levels: Map<String, Float>): File {
        val n = RATE * (SECONDS + FADE)
        val mix = FloatArray(n)
        val rnd = Random(42)
        fun white() = rnd.nextFloat() * 2f - 1f

        levels["White noise"]?.takeIf { it > 0f }?.let { lv ->
            for (i in 0 until n) mix[i] += white() * 0.25f * lv
        }
        levels["Brown noise"]?.takeIf { it > 0f }?.let { lv ->
            var b = 0f
            for (i in 0 until n) {
                b = (b + white() * 0.02f) * 0.998f
                mix[i] += b * 3.0f * lv
            }
        }
        levels["Fan"]?.takeIf { it > 0f }?.let { lv ->
            var b = 0f
            var lp = 0f
            for (i in 0 until n) {
                b = (b + white() * 0.03f) * 0.995f
                lp += 0.15f * (white() - lp)
                val hum = 0.04f * sin(2 * PI * 100.0 * i / RATE).toFloat()
                mix[i] += (b * 1.6f + lp * 0.25f + hum) * lv
            }
        }
        levels["Ocean"]?.takeIf { it > 0f }?.let { lv ->
            var b = 0f
            var lp = 0f
            for (i in 0 until n) {
                b = (b + white() * 0.02f) * 0.997f
                lp += 0.08f * (white() - lp)
                // 5 waves in 40 seconds (loops cleanly).
                val wave = sin(PI * (i.toDouble() / RATE) * 5 / SECONDS).toFloat()
                val env = 0.25f + 0.75f * wave * wave
                mix[i] += (b * 2f + lp * 0.6f) * env * lv
            }
        }
        levels["Rain"]?.takeIf { it > 0f }?.let { lv ->
            var hp = 0f
            var prev = 0f
            var drop = 0f
            for (i in 0 until n) {
                val w = white()
                hp = 0.95f * (hp + w - prev)
                prev = w
                if (rnd.nextFloat() < 0.0012f) drop = 0.6f + rnd.nextFloat() * 0.4f
                drop *= 0.992f
                mix[i] += (hp * 0.18f + white() * drop * 0.25f) * lv
            }
        }

        // Make the end blend into the start so the loop has no click.
        val loopLen = RATE * SECONDS
        val fadeLen = RATE * FADE
        val out = FloatArray(loopLen)
        for (i in 0 until loopLen) out[i] = mix[i]
        for (i in 0 until fadeLen) {
            val t = i.toFloat() / fadeLen
            out[i] = mix[loopLen + i] * (1 - t) + mix[i] * t
        }
        var peak = 0.0001f
        for (v in out) peak = max(peak, abs(v))
        val gain = 0.8f / peak

        val file = File(context.cacheDir, "sleep_${levels.entries.sortedBy { it.key }.joinToString("_") { "${it.key.take(2)}${(it.value * 10).toInt()}" }}.wav")
        if (file.exists()) return file
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            val dataLen = loopLen * 2
            fun le32(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte())
            fun le16(v: Int) = byteArrayOf(v.toByte(), (v shr 8).toByte())
            f.write("RIFF".toByteArray()); f.write(le32(36 + dataLen)); f.write("WAVE".toByteArray())
            f.write("fmt ".toByteArray()); f.write(le32(16)); f.write(le16(1)); f.write(le16(1))
            f.write(le32(RATE)); f.write(le32(RATE * 2)); f.write(le16(2)); f.write(le16(16))
            f.write("data".toByteArray()); f.write(le32(dataLen))
            val bytes = ByteArray(dataLen)
            for (i in 0 until loopLen) {
                val s = (out[i] * gain * 32767).toInt().coerceIn(-32768, 32767)
                bytes[i * 2] = s.toByte()
                bytes[i * 2 + 1] = (s shr 8).toByte()
            }
            f.write(bytes)
        }
        return file
    }
}

@Composable
fun SleepSoundsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val levels = remember { mutableStateMapOf("Rain" to 0.8f) }
    var busy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Sleep sounds", "Mix your own · made on the phone, no download")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card {
                soundNames.forEach { name ->
                    val v = levels[name] ?: 0f
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(name, color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(110.dp))
                        Slider(
                            value = v,
                            onValueChange = { levels[name] = (it * 10).toInt() / 10f },
                            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Tx.Cyan, inactiveTrackColor = Tx.Border),
                            modifier = Modifier.weight(1f),
                        )
                        Text("${(v * 100).toInt()}%", color = Tx.Cyan, fontSize = 12.sp, modifier = Modifier.width(40.dp))
                    }
                }
            }
            PrimaryButton(if (busy) "Mixing…" else "Play sleep sounds", TxIcons.Play, Modifier.fillMaxWidth()) {
                if (busy) return@PrimaryButton
                val chosen = levels.filterValues { it > 0f }
                if (chosen.isEmpty()) {
                    toast(context, "Turn up at least one sound")
                    return@PrimaryButton
                }
                busy = true
                scope.launch {
                    val file = withContext(Dispatchers.Default) { SleepSounds.build(context, chosen) }
                    busy = false
                    val name = chosen.keys.joinToString(" + ")
                    PlayerController.playSleepSounds(context, file, name)
                }
            }
            SleepTimerCard()
        }
    }
}
