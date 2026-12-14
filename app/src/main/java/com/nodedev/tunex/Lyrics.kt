package com.nodedev.tunex

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.math.sqrt

data class LyricLine(val timeMs: Long, val text: String)

/** synced = the lines have times (.lrc); otherwise plain text. */
data class LyricsData(val lines: List<LyricLine>, val synced: Boolean)

object Lyrics {
    private val timeTag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""\[offset:\s*([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private var folderIndex: Map<String, Uri>? = null
    private var folderIndexFor: String? = null

    /** Bumped when lyrics are added, so open screens reload. */
    var version by mutableIntStateOf(0)

    fun parse(text: String): LyricsData? {
        val offset = offsetTag.find(text)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val timed = mutableListOf<LyricLine>()
        val plain = mutableListOf<String>()
        for (raw in text.lines()) {
            val tags = timeTag.findAll(raw).toList()
            val words = raw.replace(timeTag, "").trim()
            if (tags.isEmpty()) {
                if (words.isNotEmpty() && !(words.startsWith("[") && words.endsWith("]"))) plain += words
                continue
            }
            for (t in tags) {
                val m = t.groupValues[1].toLong()
                val sec = t.groupValues[2].toLong()
                val fracStr = t.groupValues[3]
                val frac = when (fracStr.length) {
                    0 -> 0L
                    1 -> fracStr.toLong() * 100
                    2 -> fracStr.toLong() * 10
                    else -> fracStr.take(3).toLong()
                }
                timed += LyricLine((m * 60_000 + sec * 1000 + frac - offset).coerceAtLeast(0), words)
            }
        }
        return when {
            timed.isNotEmpty() -> LyricsData(timed.sortedBy { it.timeMs }, true)
            plain.isNotEmpty() -> LyricsData(plain.map { LyricLine(-1, it) }, false)
            else -> null
        }
    }

    private fun savedFile(context: Context, song: Song): File {
        val h = MessageDigest.getInstance("SHA-1").digest(song.key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(File(context.filesDir, "lyrics").apply { mkdirs() }, "$h.lrc")
    }

    fun save(context: Context, song: Song, text: String): Boolean {
        if (parse(text) == null) return false
        savedFile(context, song).writeText(text)
        version++
        return true
    }

    fun delete(context: Context, song: Song) {
        savedFile(context, song).delete()
        version++
    }

    fun hasSaved(context: Context, song: Song) = savedFile(context, song).exists()

    /** Looks for lyrics: saved in TUNEX, next to the file, or in the user's lyrics folder. */
    fun load(context: Context, song: Song): LyricsData? {
        try {
            val f = savedFile(context, song)
            if (f.exists()) parse(f.readText())?.let { return it }
        } catch (_: Exception) {
        }
        val baseName = fileBaseName(context, song)
        // Same folder, old Android (direct file access).
        if (Build.VERSION.SDK_INT < 30 && !song.fromAddedFolder) {
            try {
                context.contentResolver.query(song.uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val path = c.getString(0)
                        val lrc = File(path.substringBeforeLast('.') + ".lrc")
                        if (lrc.exists()) parse(lrc.readText())?.let { return it }
                    }
                }
            } catch (_: Exception) {
            }
        }
        // The user's lyrics folder, or an added music folder.
        val folders = listOfNotNull(TxSettings.lyricsFolder) + Store.addedFolders
        for (tree in folders) {
            val idx = index(context, tree)
            val hit = baseName?.let { idx[it.lowercase()] } ?: idx[song.title.lowercase()]
                ?: idx["${song.artist} - ${song.title}".lowercase()]
            if (hit != null) {
                try {
                    val text = context.contentResolver.openInputStream(hit)?.use { it.readBytes().toString(Charsets.UTF_8) }
                    if (text != null) parse(text)?.let { return it }
                } catch (_: Exception) {
                }
            }
        }
        return null
    }

    private fun fileBaseName(context: Context, song: Song): String? = try {
        context.contentResolver.query(song.uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0)?.substringBeforeLast('.') else null
        }
    } catch (_: Exception) {
        null
    }

    /** name (without .lrc, lower case) -> file, for every .lrc in a folder tree. */
    @Synchronized
    private fun index(context: Context, treeString: String): Map<String, Uri> {
        if (folderIndexFor == treeString + Lyrics.version) folderIndex?.let { return it }
        val out = HashMap<String, Uri>()
        try {
            val tree = Uri.parse(treeString)
            fun walk(docId: String, depth: Int) {
                if (depth > 5 || out.size > 20000) return
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
                val rows = mutableListOf<Triple<String, String, String>>()
                context.contentResolver.query(
                    children,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                    ), null, null, null,
                )?.use { c -> while (c.moveToNext()) rows += Triple(c.getString(0) ?: "", c.getString(1) ?: "", c.getString(2) ?: "") }
                for ((id, name, mime) in rows) {
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) walk(id, depth + 1)
                    else if (name.endsWith(".lrc", true) || name.endsWith(".txt", true)) {
                        out[name.substringBeforeLast('.').lowercase()] = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    }
                }
            }
            walk(DocumentsContract.getTreeDocumentId(tree), 0)
        } catch (_: Exception) {
        }
        folderIndex = out
        folderIndexFor = treeString + Lyrics.version
        return out
    }

    fun currentIndex(data: LyricsData, posMs: Long): Int {
        if (!data.synced) return -1
        var lo = 0
        var hi = data.lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (data.lines[mid].timeMs <= posMs) {
                ans = mid
                lo = mid + 1
            } else hi = mid - 1
        }
        return ans
    }
}

@Composable
fun rememberLyrics(song: Song?): LyricsData? {
    val context = LocalContext.current
    val data by produceState<LyricsData?>(null, song?.key, Lyrics.version, TxSettings.lyricsFolder) {
        value = if (song == null) null else withContext(Dispatchers.IO) { Lyrics.load(context, song) }
    }
    return data
}

@Composable
fun rememberPosition(): Long {
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (isActive) {
            pos = PlayerController.position()
            delay(200)
        }
    }
    return pos
}

/** Synced lyrics that scroll with the song; tap a line to jump there. */
@Composable
fun LyricsView(song: Song, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val data = rememberLyrics(song)
    var pasting by remember { mutableStateOf(false) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = try {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (_: Exception) {
                null
            }
            if (text != null && Lyrics.save(context, song, text)) toast(context, "Lyrics added")
            else toast(context, "That file doesn't look like lyrics")
        }
    }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            TxSettings.changeLyricsFolder(uri.toString())
            toast(context, "Lyrics folder set — TUNEX will look there for .lrc files")
        }
    }

    var searching by remember(song.key) { mutableStateOf(false) }
    var triedOnline by remember(song.key) { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun findOnline(manual: Boolean) {
        if (searching) return
        if (!Online.isOnline(context)) {
            if (manual) toast(context, "Connect to the internet to search for lyrics")
            return
        }
        searching = true
        triedOnline = true
        scope.launch {
            val ok = Online.fetchLyrics(context, song)
            searching = false
            if (!ok && manual) toast(context, "No lyrics found online for this song")
        }
    }
    // Missing lyrics + internet: look them up once automatically.
    LaunchedEffect(song.key, data == null) {
        delay(1200)
        if (data == null && TxSettings.autoLyrics && !triedOnline) findOnline(false)
    }
    Box(modifier) {
        if (data == null && searching) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                androidx.compose.material3.CircularProgressIndicator(color = Tx.Cyan)
                Spacer(Modifier.height(10.dp))
                Text("Looking for lyrics online…", color = Tx.Muted, fontSize = 14.sp)
            }
        } else if (data == null) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text("No lyrics for this song yet", color = Tx.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Add a .lrc file (synced lyrics) or paste the words.",
                    color = Tx.Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
                PrimaryButton("Find lyrics online", TxIcons.Search) { findOnline(true) }
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Choose .lrc file", TxIcons.Folder) { filePicker.launch(arrayOf("*/*")) }
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Paste lyrics", TxIcons.Edit) { pasting = true }
                Spacer(Modifier.height(8.dp))
                SecondaryButton("Set lyrics folder", TxIcons.Folder) { folderPicker.launch(null) }
            }
        } else {
            LyricsList(data, Modifier.fillMaxSize(), big = false)
        }
    }
    if (pasting) {
        PasteLyricsDialog(onDismiss = { pasting = false }) { text ->
            if (Lyrics.save(context, song, text)) {
                toast(context, "Lyrics added")
                pasting = false
            } else toast(context, "Paste some lyrics first")
        }
    }
}

@Composable
fun LyricsList(data: LyricsData, modifier: Modifier, big: Boolean) {
    val pos = rememberPosition()
    val current = Lyrics.currentIndex(data, pos + 150)
    val state = rememberLazyListState()
    LaunchedEffect(current) {
        if (current >= 0) state.animateScrollToItem((current - 2).coerceAtLeast(0))
    }
    LazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = PaddingValues(vertical = 24.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(if (big) 18.dp else 14.dp),
    ) {
        itemsIndexed(data.lines) { i, line ->
            val active = i == current
            val alpha by animateFloatAsState(
                when {
                    !data.synced -> 1f
                    active -> 1f
                    i < current -> 0.45f
                    else -> 0.75f
                }, label = "a",
            )
            Text(
                line.text.ifBlank { "♪" },
                color = (if (active) Tx.Cyan else Tx.Text).copy(alpha = alpha),
                fontSize = if (big) (if (active) 30.sp else 22.sp) else (if (active) 24.sp else 19.sp),
                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                lineHeight = if (big) 36.sp else 28.sp,
                textAlign = if (big) TextAlign.Center else TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = data.synced) { PlayerController.seekTo(line.timeMs) },
            )
        }
    }
}

@Composable
private fun PasteLyricsDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Tx.Surface,
        title = { Text("Paste lyrics", color = Tx.Text) },
        text = {
            Column {
                Text("Plain words or .lrc text with [01:23.45] times.", color = Tx.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                androidx.compose.material3.TextField(
                    value = text, onValueChange = { text = it }, minLines = 6, maxLines = 12,
                    colors = txFieldColors(), modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onSave(text) }) { Text("Save", color = Tx.Cyan) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel", color = Tx.Text) } },
    )
}

// =====================================================================
// Videoke mode
// =====================================================================

@Composable
fun VideokeScreen() {
    val context = LocalContext.current
    val song = PlayerController.current
    val lyrics = rememberLyrics(song)
    var key by remember { mutableIntStateOf(0) }
    var micOn by remember { mutableStateOf(false) }
    var score by remember { mutableIntStateOf(0) }
    var hasMic by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasMic = it
        micOn = it
    }

    // Leaving Videoke puts the music back to normal.
    DisposableEffect(Unit) {
        val startSpeed = PlayerController.speed
        onDispose {
            TxSettings.changeVocalReduce(0f)
            PlayerController.setSpeedPitch(startSpeed, 1f)
        }
    }
    LaunchedEffect(key) {
        PlayerController.setSpeedPitch(PlayerController.speed, semitonesToPitch(key.toFloat()))
    }

    // Score: how much of the time you're singing while the song plays.
    LaunchedEffect(micOn, hasMic) {
        if (!micOn || !hasMic) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            runMicScoring(lyrics) { s -> score = s }
        }
    }
    DisposableEffect(song?.key) {
        onDispose { if (score > 0) Store.setVideokeScore(score) }
    }

    BackHandler { Nav.pop() }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Videoke", song?.let { "${it.title} · ${it.artist}" }) {
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 8.dp)) {
                Text("SCORE", color = Tx.Muted, fontSize = 11.sp, letterSpacing = 1.sp)
                Text(if (micOn) "$score" else "—", color = Color(0xFFFFB020), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        if (song == null) {
            CenterMessage("Pick a song first", "Play a song, then open Videoke.")
        } else VideokeBody(song, lyrics, key, { key = it }, micOn, { micOn = it }, hasMic) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

@Composable
private fun VideokeBody(
    song: Song,
    lyrics: LyricsData?,
    key: Int,
    setKey: (Int) -> Unit,
    micOn: Boolean,
    setMic: (Boolean) -> Unit,
    hasMic: Boolean,
    askMic: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Tx.Surface)
        ) {
            if (lyrics == null) {
                LyricsView(song, Modifier.fillMaxSize())
            } else {
                LyricsList(lyrics, Modifier.fillMaxSize(), big = true)
            }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Vocal reducer", color = Tx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${(TxSettings.vocalReduce * 100).toInt()}%", color = Tx.Cyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
            Slider(
                value = TxSettings.vocalReduce,
                onValueChange = { TxSettings.changeVocalReduce(it) },
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Tx.Cyan, inactiveTrackColor = Tx.Border),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Key", color = Tx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                RoundBtn("−", "Lower key") { setKey((key - 1).coerceAtLeast(-6)) }
                Text(
                    if (key > 0) "+$key" else "$key", color = Tx.Cyan, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center, modifier = Modifier.width(48.dp),
                )
                RoundBtn("+", "Raise key") { setKey((key + 1).coerceAtMost(6)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(if (micOn) "Scoring on" else "Score my singing", TxIcons.Person) {
                    if (micOn) setMic(false)
                    else if (hasMic) setMic(true)
                    else askMic()
                }
                Spacer(Modifier.weight(1f))
                IconButton(
                    onClick = { PlayerController.togglePlay() },
                    modifier = Modifier
                        .size(60.dp)
                        .glow(18.dp, CircleShape)
                        .background(Tx.Cyan, CircleShape),
                ) {
                    Icon(if (PlayerController.isPlaying) TxIcons.Pause else TxIcons.Play, "Play or pause", tint = Tx.OnCyan, modifier = Modifier.size(30.dp))
                }
            }
            Text(
                "The vocal reducer removes sound from the middle of the mix. It works best on studio songs; some voice may remain.",
                color = Tx.Muted, fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun RoundBtn(text: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(Tx.Bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Tx.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold) }
}

@SuppressLint("MissingPermission")
private suspend fun runMicScoring(lyrics: LyricsData?, onScore: (Int) -> Unit) {
    val rate = 16000
    val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    if (minBuf <= 0) return
    val rec = try {
        AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
    } catch (_: Exception) {
        return
    }
    if (rec.state != AudioRecord.STATE_INITIALIZED) {
        rec.release()
        return
    }
    val buf = ShortArray(rate / 10)
    var noiseFloor = 300.0
    var active = 0
    var singing = 0
    try {
        rec.startRecording()
        while (kotlin.coroutines.coroutineContext.isActive) {
            val n = rec.read(buf, 0, buf.size)
            if (n <= 0) continue
            var sum = 0.0
            for (i in 0 until n) sum += buf[i].toDouble() * buf[i]
            val rms = sqrt(sum / n)
            if (!PlayerController.isPlaying) continue
            val pos = PlayerController.position()
            val lineActive = lyrics == null || !lyrics.synced || Lyrics.currentIndex(lyrics, pos).let { it >= 0 && lyrics.lines[it].text.isNotBlank() }
            // Track the room's background level so music from the speaker isn't counted as singing.
            noiseFloor = if (rms < noiseFloor) noiseFloor * 0.9 + rms * 0.1 else noiseFloor * 0.995 + rms * 0.005
            if (lineActive) {
                active++
                if (rms > noiseFloor * 1.8 + 200) singing++
                val ratio = singing.toDouble() / active
                onScore((55 + 45 * ratio.coerceIn(0.0, 1.0)).toInt())
            }
        }
    } catch (_: Exception) {
    } finally {
        try {
            rec.stop()
        } catch (_: Exception) {
        }
        rec.release()
    }
}
