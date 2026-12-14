package com.nodedev.tunex

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.text.DateFormat
import java.util.Date

// =====================================================================
// Folders & hidden
// =====================================================================

@Composable
fun FoldersScreen() {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            Store.addFolder(uri.toString())
            Nav.refresh++
        }
    }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Folders & hidden", "Turn off a folder to hide its songs (voice notes, ringtones…)")
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Added folders", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    SecondaryButton("Add folder", TxIcons.Plus) { picker.launch(null) }
                }
                if (Store.addedFolders.isEmpty()) {
                    Text(
                        "Use this for folders Android doesn't scan by itself.",
                        color = Tx.Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            items(Store.addedFolders, key = { "a:$it" }) { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(TxIcons.Folder, null, tint = Tx.Cyan)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        Uri.decode(f).substringAfterLast(':'), color = Tx.Text, fontSize = 14.sp,
                        modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = {
                        Store.removeFolder(f)
                        try {
                            context.contentResolver.releasePersistableUriPermission(Uri.parse(f), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        } catch (_: Exception) {
                        }
                        Nav.refresh++
                    }) { Icon(TxIcons.Close, "Remove folder", tint = Tx.Muted) }
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                Text("All music folders", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
            }
            items(Library.allFolders, key = { "f:" + it.first }) { (folder, count) ->
                val shown = folder !in Store.hiddenFolders
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(folder.substringAfterLast('/'), color = if (shown) Tx.Text else Tx.Muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("$count songs · $folder", color = Tx.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Switch(
                        checked = shown,
                        onCheckedChange = { Store.setFolderHidden(folder, !it) },
                        colors = txSwitchColors(),
                    )
                }
            }
        }
    }
}

@Composable
fun txSwitchColors() = SwitchDefaults.colors(
    checkedTrackColor = Tx.Cyan,
    checkedThumbColor = Tx.OnCyan,
    uncheckedTrackColor = Tx.Border,
    uncheckedThumbColor = Tx.Muted,
)

// =====================================================================
// Duplicate cleaner
// =====================================================================

@Composable
fun DuplicatesScreen() {
    val context = LocalContext.current
    val all = Library.songs ?: emptyList()
    val groups = remember(all) {
        all.groupBy { it.title.lowercase().trim() + "|" + it.artist.lowercase().trim() + "|" + (it.durationMs / 3000) }
            .values.filter { it.size > 1 }
    }
    val extras = groups.flatMap { g -> g.drop(1) }.filter { !it.fromAddedFolder }
    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) {
            toast(context, "Duplicates deleted")
            Nav.refresh++
        }
    }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Duplicate cleaner", "${groups.size} songs saved more than once")
        if (groups.isEmpty()) {
            CenterMessage("No duplicates", "Every song is saved only once. Nice and tidy.")
        } else {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (Build.VERSION.SDK_INT >= 30 && extras.isNotEmpty()) {
                    PrimaryButton("Delete ${extras.size} extra copies", TxIcons.Trash) {
                        try {
                            val req = MediaStore.createDeleteRequest(context.contentResolver, extras.map { it.uri })
                            deleter.launch(IntentSenderRequest.Builder(req.intentSender).build())
                        } catch (e: Exception) {
                            toast(context, "Couldn't delete: ${e.message}")
                        }
                    }
                } else {
                    Text("Deleting needs Android 11 or newer. You can delete these in your Files app.", color = Tx.Muted, fontSize = 13.sp)
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                items(groups, key = { it.first().key }) { g ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Tx.Surface)
                            .padding(12.dp)
                    ) {
                        Text(g.first().title, color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(g.first().artist, color = Tx.Muted, fontSize = 13.sp)
                        g.forEachIndexed { i, s ->
                            Text(
                                (if (i == 0) "Keep  · " else "Extra · ") + s.folder,
                                color = if (i == 0) Tx.Cyan else Tx.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// Edit info & cover (saved in TUNEX; the music file itself isn't changed)
// =====================================================================

/** Copies a picked picture into TUNEX's storage, shrunk to [maxPx]. */
fun copyImage(context: Context, uri: Uri, folder: String, maxPx: Int = 900): String? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxPx) sample *= 2
    val bmp = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
    if (bmp == null) null else {
        val dir = File(context.filesDir, folder).apply { mkdirs() }
        val f = File(dir, "${System.currentTimeMillis()}.jpg")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        f.absolutePath
    }
} catch (e: Exception) {
    null
}

@Composable
fun EditTagsScreen(key: String) {
    val context = LocalContext.current
    val original = Library.raw?.firstOrNull { it.key == key }
    if (original == null) {
        Column(Modifier.fillMaxSize()) { BackHeader("Edit info"); CenterMessage("Song not found", "") }
        return
    }
    val edit = Store.edits[key]
    var title by remember { mutableStateOf(edit?.title ?: original.title) }
    var artist by remember { mutableStateOf(edit?.artist ?: original.artist) }
    var album by remember { mutableStateOf(edit?.album ?: original.album) }
    var cover by remember { mutableStateOf(edit?.cover) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { copyImage(context, uri, "covers") }
            if (path != null) cover = path else toast(context, "Couldn't use that picture")
        }
    }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Edit info & cover", "Changes show in TUNEX only — your file isn't touched")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val shownCover = cover
                if (shownCover != null) {
                    val bmp = remember(shownCover) { BitmapFactory.decodeFile(shownCover)?.asImageBitmap() }
                    if (bmp != null) Image(
                        bmp, "Cover", contentScale = ContentScale.Crop,
                        modifier = Modifier.size(96.dp).clip(RoundedCornerShape(14.dp)),
                    )
                } else AlbumArt(original, 96.dp, 14.dp)
                Spacer(Modifier.width(16.dp))
                Column {
                    SecondaryButton("Choose cover", TxIcons.Photo) {
                        pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    Spacer(Modifier.height(8.dp))
                    SecondaryButton("Find cover online", TxIcons.Search) {
                        if (!Online.isOnline(context)) toast(context, "Connect to the internet first")
                        else scope.launch {
                            val probe = original.copy(title = title, artist = artist)
                            if (Online.fetchCover(context, probe)) {
                                cover = Store.edits[key]?.cover
                                toast(context, "Cover found")
                            } else toast(context, "No cover found online")
                        }
                    }
                    if (cover != null) {
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton("Use original cover") { cover = null }
                    }
                }
            }
            LabeledField("Title", title) { title = it }
            LabeledField("Artist", artist) { artist = it }
            LabeledField("Album", album) { album = it }
            Row {
                PrimaryButton("Save") {
                    Store.setEdit(
                        key,
                        TagEdit(
                            title.trim().takeIf { it.isNotEmpty() && it != original.title },
                            artist.trim().takeIf { it.isNotEmpty() && it != original.artist },
                            album.trim().takeIf { it != original.album },
                            cover,
                        ),
                    )
                    toast(context, "Saved")
                    Nav.pop()
                }
                Spacer(Modifier.width(8.dp))
                SecondaryButton("Reset all") {
                    Store.setEdit(key, null)
                    toast(context, "Back to the original info")
                    Nav.pop()
                }
            }
        }
    }
}

@Composable
fun LabeledField(label: String, value: String, singleLine: Boolean = true, onChange: (String) -> Unit) {
    Column {
        Text(label, color = Tx.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(4.dp))
        TextField(
            value = value, onValueChange = onChange, singleLine = singleLine,
            colors = txFieldColors(), shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            minLines = if (singleLine) 1 else 4,
        )
    }
}

// =====================================================================
// Song memories: a note and a photo attached to a song
// =====================================================================

@Composable
fun MemoryScreen(key: String) {
    val context = LocalContext.current
    val song = Library.byKey(key)
    val existing = Store.memories[key]
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var photo by remember { mutableStateOf(existing?.photo) }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { copyImage(context, uri, "memories", 1400) }
            if (path != null) photo = path else toast(context, "Couldn't use that picture")
        }
    }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Song memory", song?.let { "${it.title} · ${it.artist}" })
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val p = photo
            if (p != null) {
                val bmp = remember(p) { BitmapFactory.decodeFile(p)?.asImageBitmap() }
                if (bmp != null) Image(
                    bmp, "Memory photo", contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(18.dp)),
                )
            }
            Row {
                SecondaryButton(if (p == null) "Add photo" else "Change photo", TxIcons.Photo) {
                    pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                if (p != null) {
                    Spacer(Modifier.width(8.dp))
                    SecondaryButton("Remove photo") { photo = null }
                }
            }
            LabeledField("What does this song remind you of?", note, singleLine = false) { note = it }
            if (existing != null) {
                Text(
                    "Saved " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(existing.date)),
                    color = Tx.Muted, fontSize = 12.sp,
                )
            }
            Row {
                PrimaryButton("Save memory") {
                    if (note.isBlank() && photo == null) Store.setMemory(key, null)
                    else Store.setMemory(key, Memory(note.trim(), photo, existing?.date ?: System.currentTimeMillis()))
                    toast(context, "Memory saved")
                    Nav.pop()
                }
                if (existing != null) {
                    Spacer(Modifier.width(8.dp))
                    SecondaryButton("Delete", TxIcons.Trash) {
                        Store.setMemory(key, null)
                        Nav.pop()
                    }
                }
            }
        }
    }
}

// =====================================================================
// Ringtone cutter
// =====================================================================

private enum class ToneType(val label: String, val rmType: Int, val dir: String) {
    Ringtone("Ringtone", RingtoneManager.TYPE_RINGTONE, Environment.DIRECTORY_RINGTONES),
    Notification("Notification", RingtoneManager.TYPE_NOTIFICATION, Environment.DIRECTORY_NOTIFICATIONS),
    Alarm("Alarm", RingtoneManager.TYPE_ALARM, Environment.DIRECTORY_ALARMS),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CutterScreen(key: String) {
    val context = LocalContext.current
    val song = Library.byKey(key)
    if (song == null || Build.VERSION.SDK_INT < 29) {
        Column(Modifier.fillMaxSize()) {
            BackHeader("Make ringtone")
            CenterMessage(
                if (song == null) "Song not found" else "Needs Android 10 or newer",
                if (song == null) "" else "Ringtone cutting isn't available on this Android version.",
            )
        }
        return
    }
    val dur = song.durationMs.coerceAtLeast(1000L).toFloat()
    var range by remember { mutableStateOf(0f..minOf(30_000f, dur)) }
    var type by remember { mutableStateOf(ToneType.Ringtone) }
    var previewing by remember { mutableStateOf(false) }
    var previewPos by remember { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    val scope = rememberCoroutineScope()

    // Preview player
    val mp = remember { MediaPlayer() }
    DisposableEffect(Unit) { onDispose { try { mp.release() } catch (_: Exception) {} } }
    LaunchedEffect(previewing) {
        if (!previewing) {
            try { if (mp.isPlaying) mp.pause() } catch (_: Exception) {}
            return@LaunchedEffect
        }
        try {
            mp.reset()
            mp.setDataSource(context, song.uri)
            mp.prepare()
            mp.seekTo(range.start.toInt())
            mp.start()
            while (previewing) {
                previewPos = mp.currentPosition.toLong()
                if (previewPos >= range.endInclusive) break
                delay(100)
            }
            mp.pause()
        } catch (_: Exception) {
        }
        previewing = false
    }

    // Coming back from "Modify system settings": finish setting it.
    val settingsReturn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val u = pendingUri
        if (u != null && Settings.System.canWrite(context)) {
            RingtoneManager.setActualDefaultRingtoneUri(context, type.rmType, u)
            toast(context, "${type.label} set")
            Nav.pop()
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackHeader("Make ringtone", "${song.title} · ${song.artist}")
        Column(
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
                    Text("Pick the part you want", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("Up to 60 seconds", color = Tx.Muted, fontSize = 13.sp)
                }
            }
            RangeSlider(
                value = range,
                onValueChange = { r ->
                    var s = r.start
                    var e = r.endInclusive
                    if (e - s > 60_000f) {
                        if (s != range.start) e = s + 60_000f else s = e - 60_000f
                    }
                    if (e - s < 3_000f) e = minOf(dur, s + 3_000f)
                    range = s..e
                },
                valueRange = 0f..dur,
                colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Tx.Cyan, inactiveTrackColor = Tx.Border),
            )
            Row {
                Text("Start ${formatTime(range.start.toLong())}", color = Tx.Text, modifier = Modifier.weight(1f))
                Text("Length ${formatTime((range.endInclusive - range.start).toLong())}", color = Tx.Cyan)
                Spacer(Modifier.width(12.dp))
                Text("End ${formatTime(range.endInclusive.toLong())}", color = Tx.Text)
            }
            SecondaryButton(if (previewing) "Stop preview  ${formatTime(previewPos)}" else "Preview", if (previewing) TxIcons.Pause else TxIcons.Play) {
                previewing = !previewing
            }
            Text("Use as", color = Tx.Muted, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ToneType.entries.forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label) }, colors = txChipColors())
                }
            }
            PrimaryButton(if (busy) "Saving…" else "Save & set as ${type.label.lowercase()}", TxIcons.Scissors) {
                if (busy) return@PrimaryButton
                busy = true
                previewing = false
                scope.launch {
                    val uri = withContext(Dispatchers.IO) {
                        cutAudio(context, song, range.start.toLong(), range.endInclusive.toLong(), type)
                    }
                    busy = false
                    if (uri == null) {
                        toast(context, "This file type can't be cut (MP3 and M4A work)")
                        return@launch
                    }
                    if (Settings.System.canWrite(context)) {
                        RingtoneManager.setActualDefaultRingtoneUri(context, type.rmType, uri)
                        toast(context, "${type.label} set")
                        Nav.pop()
                    } else {
                        pendingUri = uri
                        toast(context, "Saved. Allow TUNEX to change system settings to set it.")
                        settingsReturn.launch(
                            Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName))
                        )
                    }
                }
            }
            Text(
                "The clip is saved in your ${type.dir}/TUNEX folder, so it stays even if you remove TUNEX.",
                color = Tx.Muted, fontSize = 12.sp,
            )
        }
    }
}

/** Cuts [startMs]..[endMs] out of the song without re-encoding (MP3 and AAC/M4A). */
private fun cutAudio(context: Context, song: Song, startMs: Long, endMs: Long, type: ToneType): Uri? {
    if (Build.VERSION.SDK_INT < 29) return null
    val ex = MediaExtractor()
    val tmp = File(context.cacheDir, "cut_${System.currentTimeMillis()}")
    var ext = "mp3"
    var mime = "audio/mpeg"
    try {
        ex.setDataSource(context, song.uri, null)
        var track = -1
        var format: MediaFormat? = null
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                track = i
                format = f
                break
            }
        }
        if (track < 0 || format == null) return null
        val trackMime = format.getString(MediaFormat.KEY_MIME) ?: return null
        ex.selectTrack(track)
        val startUs = startMs * 1000
        val endUs = endMs * 1000
        ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val buf = ByteBuffer.allocate(1 shl 20)
        when (trackMime) {
            "audio/mpeg" -> {
                // MP3 frames can simply be copied one after another.
                FileOutputStream(tmp).use { out ->
                    val bytes = ByteArray(1 shl 20)
                    while (true) {
                        buf.clear()
                        val size = ex.readSampleData(buf, 0)
                        if (size < 0 || ex.sampleTime > endUs) break
                        buf.get(bytes, 0, size)
                        out.write(bytes, 0, size)
                        ex.advance()
                    }
                }
            }
            "audio/mp4a-latm" -> {
                ext = "m4a"
                mime = "audio/mp4"
                val muxer = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val out = muxer.addTrack(format)
                muxer.start()
                val info = android.media.MediaCodec.BufferInfo()
                var first = -1L
                while (true) {
                    buf.clear()
                    val size = ex.readSampleData(buf, 0)
                    if (size < 0 || ex.sampleTime > endUs) break
                    if (first < 0) first = ex.sampleTime
                    info.set(0, size, ex.sampleTime - first, if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                    muxer.writeSampleData(out, buf, info)
                    ex.advance()
                }
                muxer.stop()
                muxer.release()
            }
            else -> return null
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${song.title.take(40)} (TUNEX).$ext")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${type.dir}/TUNEX")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.Audio.Media.IS_MUSIC, 0)
            put(MediaStore.Audio.Media.IS_RINGTONE, if (type == ToneType.Ringtone) 1 else 0)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, if (type == ToneType.Notification) 1 else 0)
            put(MediaStore.Audio.Media.IS_ALARM, if (type == ToneType.Alarm) 1 else 0)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return null
        resolver.openOutputStream(uri)?.use { o -> tmp.inputStream().use { it.copyTo(o) } }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    } catch (e: Exception) {
        return null
    } finally {
        try {
            ex.release()
        } catch (_: Exception) {
        }
        tmp.delete()
    }
}

// =====================================================================
// Save a file opened from another app into Music/TUNEX
// =====================================================================

fun saveToMusic(context: Context, song: Song): Boolean {
    if (Build.VERSION.SDK_INT < 29) return false
    return try {
        val resolver = context.contentResolver
        val mime = resolver.getType(song.uri) ?: "audio/mpeg"
        val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "mp3"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${song.title.take(60)}.$ext")
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/TUNEX")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return false
        resolver.openOutputStream(uri)?.use { o -> resolver.openInputStream(song.uri)?.use { it.copyTo(o) } }
        resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        true
    } catch (e: Exception) {
        false
    }
}
