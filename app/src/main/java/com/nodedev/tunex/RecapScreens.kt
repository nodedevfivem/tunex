package com.nodedev.tunex

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.launch
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// =====================================================================
// More tab
// =====================================================================

private data class Tile(val title: String, val icon: ImageVector, val color: Color, val route: Route)

@Composable
fun MoreTab() {
    val context = LocalContext.current
    val tiles = listOf(
        Tile("Jam Mode", TxIcons.Queue, Color(0xFF1EE3A0), Route.Jam),
        Tile("TUNEX Recap", TxIcons.Bars, Color(0xFF19C3FF), Route.Recap),
        Tile("Badges", TxIcons.Heart, Color(0xFFFFB020), Route.Badges),
        Tile("Themes", TxIcons.Photo, Color(0xFFA47BFF), Route.Themes),
        Tile("Videoke", TxIcons.Person, Color(0xFFFF4FC3), Route.Videoke),
        Tile("Driving", TxIcons.Speed, Color(0xFF3D7BFF), Route.DrivingHub),
        Tile("Workout", TxIcons.Timer, Color(0xFF1EE3A0), Route.Workout),
        Tile("Audiobooks", TxIcons.Bookmark, Color(0xFFFF7A1A), Route.Audiobooks),
        Tile("Music alarm", TxIcons.Timer, Color(0xFFE6E21C), Route.Alarms),
        Tile("Sleep sounds", TxIcons.Sliders, Color(0xFF14D2D2), Route.SleepSounds),
        Tile("Backup", TxIcons.Save, Color(0xFF7BE35C), Route.Backup),
    )
    Column(Modifier.fillMaxSize()) {
        BrandHeader("More")
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(tiles, key = { it.title }) { t ->
                Column(
                    Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(Tx.Surface)
                        .border(1.dp, Tx.Border, RoundedCornerShape(20.dp))
                        .clickable { Nav.push(t.route) }
                        .padding(16.dp),
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .background(t.color.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(t.icon, null, tint = t.color) }
                    Spacer(Modifier.height(12.dp))
                    Text(t.title, color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
            item(span = { GridItemSpan(2) }) {
                Card {
                    SettingLine(
                        "Floating bubble",
                        "A small player that floats over other apps while music plays",
                        TxSettings.bubble,
                    ) { on ->
                        if (on && Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(context)) {
                            toast(context, "Allow \"Display over other apps\" for TUNEX, then turn this on")
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                            )
                        } else TxSettings.changeBubble(on)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Home-screen widget: long-press your home screen → Widgets → TUNEX.",
                        color = Tx.Muted, fontSize = 12.sp,
                    )
                }
            }
            item(span = { GridItemSpan(2) }) {
                Card {
                    SettingLine(
                        "Auto lyrics",
                        "When a song has no lyrics and you're online, look them up (free LRCLIB) and keep them offline",
                        TxSettings.autoLyrics,
                    ) { TxSettings.changeAutoLyrics(it) }
                }
            }
            item(span = { GridItemSpan(2) }) {
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                Card {
                    Text("TUNEX ${Updates.currentVersion(context)}", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text("by NODE Development", color = Tx.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    if (Updates.latest != null) UpdateBanner()
                    else SecondaryButton("Check for updates", TxIcons.Refresh) {
                        if (!Online.isOnline(context)) toast(context, "Connect to the internet first")
                        else scope.launch {
                            Updates.dismissed = false
                            if (!Updates.check(context, force = true)) toast(context, "You have the latest version")
                        }
                    }
                }
            }
        }
    }
}

// =====================================================================
// TUNEX Recap
// =====================================================================

private fun monthLabel(key: String): String = try {
    val d = SimpleDateFormat("yyyy-MM", Locale.US).parse(key)!!
    SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(d)
} catch (_: Exception) {
    key
}

data class RecapData(
    val month: String,
    val minutes: Long,
    val topSongs: List<Pair<Song, Long>>,
    val topArtists: List<Pair<String, Long>>,
    val vibe: String,
    val distinctSongs: Int,
)

fun buildRecap(month: String): RecapData {
    val byKey = (Library.songs ?: emptyList()).associateBy { it.key }
    val songMs = (Store.monthSongListen[month] ?: emptyMap()).filterKeys { !it.startsWith("file:") }
    val songs = songMs.mapNotNull { (k, ms) -> byKey[k]?.let { it to ms } }.sortedByDescending { it.second }
    val artists = songs.groupBy { it.first.artist }.mapValues { e -> e.value.sumOf { it.second } }
        .toList().sortedByDescending { it.second }
    val totalPlays = Store.playCounts.values.sum().coerceAtLeast(1)
    val nightShare = Store.nightPlays.values.sum().toFloat() / totalPlays
    val vibe = when {
        nightShare > 0.4f -> "Night listener"
        songs.size > 120 -> "Explorer"
        songs.firstOrNull()?.let { it.second > (Store.monthListen[month] ?: 1L) / 4 } == true -> "Loyal fan"
        else -> "Day listener"
    }
    return RecapData(month, (Store.monthListen[month] ?: 0L) / 60000, songs.take(5), artists.take(5), vibe, songs.size)
}

@Composable
fun RecapScreen() {
    val context = LocalContext.current
    val now = Store.monthKey()
    val last = Store.monthKey(Calendar.getInstance().apply { add(Calendar.MONTH, -1) }.timeInMillis)
    var month by remember { mutableStateOf(now) }
    val r = buildRecap(month)
    Column(Modifier.fillMaxSize()) {
        BackHeader("TUNEX Recap", monthLabel(month))
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = month == now, onClick = { month = now }, label = { Text("This month") }, colors = txChipColors())
                FilterChip(selected = month == last, onClick = { month = last }, label = { Text("Last month") }, colors = txChipColors())
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .glow(24.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp))
                    .background(Tx.Surface)
                    .border(1.dp, Tx.Cyan, RoundedCornerShape(24.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("YOU LISTENED FOR", color = Tx.Muted, fontSize = 13.sp, letterSpacing = 2.sp)
                Text("%,d".format(r.minutes), color = Tx.Cyan, fontSize = 60.sp, fontWeight = FontWeight.ExtraBold)
                Text("minutes", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            val top = r.topSongs.firstOrNull()
            if (top != null) {
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AlbumArt(top.first, 72.dp, 14.dp)
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("TOP SONG", color = Tx.Muted, fontSize = 12.sp, letterSpacing = 1.sp)
                            Text(top.first.title, color = Tx.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${top.first.artist} · ${top.second / 60000} min", color = Tx.Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
            if (r.topArtists.isNotEmpty()) {
                Card {
                    Text("TOP ARTISTS", color = Tx.Muted, fontSize = 12.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.height(8.dp))
                    r.topArtists.forEachIndexed { i, (name, ms) ->
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", color = Tx.Cyan, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.width(28.dp))
                            Text(name, color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${ms / 60000} min", color = Tx.Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatBox("Your vibe", r.vibe, Color(0xFFA47BFF), Modifier.weight(1f))
                StatBox("Different songs", "${r.distinctSongs}", Color(0xFFFFB020), Modifier.weight(1f))
            }
            if (r.minutes == 0L) {
                Text("Listen this month and your Recap fills in.", color = Tx.Muted, fontSize = 13.sp)
            } else {
                PrimaryButton("Share my Recap", TxIcons.Save, Modifier.fillMaxWidth()) { shareRecap(context, r) }
            }
        }
    }
}

@Composable
private fun StatBox(label: String, value: String, color: Color, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Tx.Surface)
            .border(1.dp, Tx.Border, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Text(label, color = Tx.Muted, fontSize = 12.sp)
        Text(value, color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

/** Draws the Recap as a phone-sized picture and opens the share menu. */
private fun shareRecap(context: Context, r: RecapData) {
    val w = 1080
    val h = 1920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val accent = Tx.Cyan.toArgb()
    val bg = Tx.Bg.toArgb()
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    c.drawColor(bg)
    p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Tx.CyanDark.toArgb(), bg, Shader.TileMode.CLAMP)
    c.drawRect(0f, 0f, w.toFloat(), h * 0.55f, p)
    p.shader = null
    fun text(s: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false, center: Boolean = false) {
        p.color = color
        p.textSize = size
        p.typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        p.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
        c.drawText(s.take(30), x, y, p)
    }
    val white = android.graphics.Color.WHITE
    val muted = android.graphics.Color.argb(200, 200, 215, 230)
    try {
        val logo = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.tunex_logo)
        c.drawBitmap(Bitmap.createScaledBitmap(logo, 260, 260, true), (w - 260) / 2f, 90f, null)
    } catch (_: Exception) {
    }
    text("TUNEX RECAP", w / 2f, 450f, 64f, white, bold = true, center = true)
    text(monthLabel(r.month), w / 2f, 520f, 40f, muted, center = true)
    text("%,d".format(r.minutes), w / 2f, 760f, 220f, accent, bold = true, center = true)
    text("minutes listened", w / 2f, 840f, 48f, white, center = true)
    var y = 1000f
    r.topSongs.firstOrNull()?.let { (s, _) ->
        text("TOP SONG", 90f, y, 36f, muted, bold = true); y += 70f
        text(s.title, 90f, y, 60f, white, bold = true); y += 60f
        text(s.artist, 90f, y, 40f, muted); y += 110f
    }
    if (r.topArtists.isNotEmpty()) {
        text("TOP ARTISTS", 90f, y, 36f, muted, bold = true); y += 70f
        r.topArtists.take(3).forEachIndexed { i, (name, _) ->
            text("${i + 1}", 90f, y, 52f, accent, bold = true)
            text(name, 160f, y, 52f, white); y += 76f
        }
    }
    p.color = accent
    c.drawRoundRect(RectF(90f, h - 260f, w - 90f, h - 140f), 60f, 60f, p)
    text("My vibe: ${r.vibe}", w / 2f, h - 182f, 46f, Tx.OnCyan.toArgb(), bold = true, center = true)
    text("by NODE Development", w / 2f, h - 60f, 32f, muted, center = true)

    shareBitmap(context, bmp, "tunex_recap.png", "My TUNEX Recap")
}

fun shareBitmap(context: Context, bmp: Bitmap, name: String, title: String) {
    try {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val f = File(dir, name)
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        shareFile(context, f, "image/png", title)
    } catch (e: Exception) {
        toast(context, "Couldn't share: ${e.message}")
    }
}

fun shareFile(context: Context, f: File, mime: String, title: String) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", f)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, title))
}

// =====================================================================
// Badges
// =====================================================================

data class Badge(val name: String, val how: String, val icon: ImageVector, val color: Color, val progress: Float)

fun badges(): List<Badge> {
    val plays = Store.playCounts.values.sum()
    val distinct = Store.playCounts.count { it.value > 0 }
    val totalMs = Store.monthListen.values.sum()
    fun pr(v: Number, goal: Number) = (v.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
    return listOf(
        Badge("First Song", "Play any song", TxIcons.Note, Color(0xFF19C3FF), pr(plays, 1)),
        Badge("100 Songs Club", "Play 100 songs", TxIcons.Queue, Color(0xFF3D7BFF), pr(plays, 100)),
        Badge("Night Owl", "30 songs after 8 PM", TxIcons.Bookmark, Color(0xFFA47BFF), pr(Store.nightPlays.values.sum(), 30)),
        Badge("Explorer", "Play 50 different songs", TxIcons.Search, Color(0xFF1EE3A0), pr(distinct, 50)),
        Badge("Marathon", "Listen for 10 hours", TxIcons.Timer, Color(0xFFFF7A1A), pr(totalMs, 10 * 3_600_000L)),
        Badge("Big Heart", "25 favorites", TxIcons.Heart, Color(0xFFFF3B5C), pr(Store.favorites.size, 25)),
        Badge("Playlist Maker", "Make 3 playlists", TxIcons.Plus, Color(0xFF14D2D2), pr(Store.playlists.size, 3)),
        Badge("Memory Keeper", "Save 3 song memories", TxIcons.Photo, Color(0xFFFF4FC3), pr(Store.memories.size, 3)),
        Badge("Videoke Star", "Score 85+ in Videoke", TxIcons.Person, Color(0xFFFFB020), pr(Store.videokeBest, 85)),
        Badge("Early Bird", "Wake up to a TUNEX alarm", TxIcons.Timer, Color(0xFFE6E21C), if (Store.alarmUsed) 1f else 0f),
        Badge("Clip Creator", "Make a story clip", TxIcons.Scissors, Color(0xFF7BE35C), pr(Store.clipsMade, 1)),
        Badge("Workout Ready", "Measure 50 song tempos", TxIcons.Speed, Color(0xFF19C3FF), pr(Store.bpm.size, 50)),
    )
}

@Composable
fun BadgesScreen() {
    val list = badges()
    Column(Modifier.fillMaxSize()) {
        BackHeader("Badges", "${list.count { it.progress >= 1f }} of ${list.size} unlocked")
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(list, key = { it.name }) { b ->
                val unlocked = b.progress >= 1f
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .then(if (unlocked) Modifier.glow(16.dp, CircleShape) else Modifier)
                            .clip(CircleShape)
                            .background(
                                if (unlocked) Brush.linearGradient(listOf(b.color, b.color.copy(alpha = 0.4f)))
                                else Brush.linearGradient(listOf(Tx.Surface, Tx.Surface))
                            )
                            .border(2.dp, if (unlocked) b.color else Tx.Border, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(b.icon, null, tint = if (unlocked) Color.White else Tx.Muted, modifier = Modifier.size(34.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(b.name, color = if (unlocked) Tx.Text else Tx.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
                    Text(
                        if (unlocked) "Unlocked" else "${b.how} · ${(b.progress * 100).toInt()}%",
                        color = Tx.Muted, fontSize = 11.sp, textAlign = TextAlign.Center, maxLines = 2,
                    )
                }
            }
        }
    }
}

// =====================================================================
// Backup & restore (one file, no account)
// =====================================================================

@Composable
fun BackupScreen() {
    val context = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            try {
                val json = org.json.JSONObject(Store.exportJson())
                // Remember each song by name + artist + length, so a new phone can match its own copies.
                json.put("songIndex", org.json.JSONObject().apply {
                    (Library.raw ?: emptyList()).forEach { put(it.key, songSignature(it)) }
                })
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toString().toByteArray()) }
                toast(context, "Backup saved")
            } catch (e: Exception) {
                toast(context, "Couldn't save the backup")
            }
        }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = try {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            } catch (_: Exception) {
                null
            }
            if (text != null && Store.importJson(context, remapBackup(text))) {
                toast(context, "Backup restored")
                Nav.refresh++
            } else toast(context, "That file isn't a TUNEX backup")
        }
    }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Backup & restore")
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Card {
                Text("Save a backup", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "Playlists, favorites, play counts, memories' notes, edits, alarms and your Recap history — in one small file. " +
                        "Keep it in Drive, send it with Transferee, or copy it to your PC.",
                    color = Tx.Muted, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())
                PrimaryButton("Save backup file", TxIcons.Save) { export.launch("TUNEX-backup-$date.json") }
            }
            Card {
                Text("Restore", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(
                    "On your new phone: install TUNEX, copy your music over, then pick the backup file. " +
                        "TUNEX matches songs by title, artist and length, so they don't need to be in the same folders.",
                    color = Tx.Muted, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                SecondaryButton("Restore from file", TxIcons.Refresh) { import.launch(arrayOf("application/json", "*/*")) }
            }
            Text("Photos (covers, memory pictures) aren't inside the backup file.", color = Tx.Muted, fontSize = 12.sp)
        }
    }
}

private fun songSignature(s: Song): String =
    s.title.lowercase().trim() + "|" + s.artist.lowercase().trim() + "|" + (s.durationMs / 2000)

/** Swaps the old phone's song addresses for this phone's matching songs. */
private fun remapBackup(text: String): String {
    return try {
        val o = org.json.JSONObject(text)
        val idx = o.optJSONObject("songIndex") ?: return text
        val local = (Library.raw ?: emptyList()).associate { songSignature(it) to it.key }
        var t = text
        for (old in idx.keys()) {
            val new = local[idx.optString(old)] ?: continue
            if (new != old) t = t.replace(org.json.JSONObject.quote(old), org.json.JSONObject.quote(new))
        }
        t
    } catch (_: Exception) {
        text
    }
}
