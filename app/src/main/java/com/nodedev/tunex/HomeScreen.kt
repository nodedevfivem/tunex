package com.nodedev.tunex

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    in 18..21 -> "Good evening"
    else -> "Good night"
}

@Composable
fun HomeTab() {
    val context = LocalContext.current
    val all = Library.songs
    var askName by remember { mutableStateOf(TxSettings.userName == null) }

    if (all == null) {
        LoadingBox()
        return
    }
    val recent = collectionSongs("recent", "").take(10)
    val added = collectionSongs("new", "").take(10)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Greeting
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        SimpleDateFormat("EEEE", Locale.getDefault()).format(Date()) + " · ${all.size} songs ready offline",
                        color = Tx.Muted, fontSize = 13.sp,
                    )
                    val name = TxSettings.userName?.takeIf { it.isNotBlank() }
                    Text(
                        buildAnnotatedString {
                            append(greeting())
                            if (name != null) {
                                append(", ")
                                withStyle(SpanStyle(color = Tx.Cyan)) { append(name) }
                            }
                        },
                        color = Tx.Text, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold,
                    )
                }
                Image(
                    painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
                    contentDescription = "Change your name",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { askName = true },
                )
            }
        }
        if (Updates.latest != null && !Updates.dismissed) item { UpdateBanner() }

        // Continue listening
        item { ContinueCard() }

        // Quick actions
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                QuickAction("Shuffle all", TxIcons.Shuffle, Color(0xFF19C3FF)) {
                    PlayerController.playList(context, all.shuffled(), 0, "Shuffle")
                }
                QuickAction("Jam", TxIcons.Queue, Color(0xFF1EE3A0)) { Nav.push(Route.Jam) }
                QuickAction("Videoke", TxIcons.Person, Color(0xFFFF4FC3)) {
                    if (PlayerController.current == null && all.isNotEmpty()) {
                        PlayerController.playList(context, all.shuffled(), 0, "Shuffle")
                    }
                    Nav.push(Route.Videoke)
                }
                QuickAction("Driving", TxIcons.Speed, Color(0xFF3D7BFF)) { Nav.push(Route.Driving) }
                QuickAction("Sleep", TxIcons.Timer, Color(0xFFA47BFF)) { Nav.push(Route.SleepSounds) }
            }
        }

        // Smart mixes
        item {
          Column {
            SectionTitle("Smart mixes")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(smartMixes) { m ->
                    Column(
                        Modifier
                            .size(124.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Brush.linearGradient(listOf(m.a, m.b)))
                            .clickable { Nav.push(Route.Collection(m.title, m.kind, "")) }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Icon(m.icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
                        Text(m.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
          }
        }

        if (recent.isNotEmpty()) item {
            Column {
                SectionTitle("Recently played", "See all") { Nav.push(Route.Collection("Recently played", "recent", "")) }
                CoverRow(recent, "Recently played")
            }
        }

        // This month
        item { MonthCard() }

        // Memory of the day
        val memories = Store.memories.filterKeys { Library.byKey(it) != null }
        if (memories.isNotEmpty()) item {
            val keys = memories.keys.sorted()
            val key = keys[Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % keys.size]
            MemoryCard(key, memories.getValue(key))
        }

        if (added.isNotEmpty()) item {
            Column {
                SectionTitle("Recently added", "See all") { Nav.push(Route.Collection("Recently added", "new", "")) }
                CoverRow(added, "Recently added")
            }
        }

        // Your playlists (Favorites first)
        item {
          Column {
            SectionTitle("Your playlists", "All") { Nav.goTab(2) }
            val lists = Store.playlists.filter { !it.isPrivate || Store.privateUnlocked }.take(5)
            val tiles = listOf<Pair<String, () -> Unit>>(
                "Favorites" to { Nav.push(Route.Collection("Favorites", "favorites", "")) }
            ) + lists.map { p -> p.name to { Nav.push(Route.PlaylistRoute(p.id)) } }
            val counts = listOf(Store.favorites.size) + lists.map { it.songKeys.size }
            val firsts = listOf(Store.favorites.firstNotNullOfOrNull { Library.byKey(it) }) +
                lists.map { p -> p.songKeys.firstNotNullOfOrNull { Library.byKey(it) } }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                tiles.indices.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { i ->
                            PlaylistTile(tiles[i].first, counts[i], firsts[i], i == 0, Modifier.weight(1f), tiles[i].second)
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
          }
        }
    }

    if (askName) {
        NameDialog(
            initial = TxSettings.userName ?: "",
            onSkip = {
                if (TxSettings.userName == null) TxSettings.changeUserName("")
                askName = false
            },
        ) {
            TxSettings.changeUserName(it.trim().take(24))
            askName = false
        }
    }
}

@Composable
private fun SectionTitle(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Tx.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action, color = Tx.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(6.dp),
            )
        }
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(color.copy(alpha = 0.14f))
                .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = color, modifier = Modifier.size(26.dp)) }
        Spacer(Modifier.height(6.dp))
        Text(label, color = Tx.Text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CoverRow(songs: List<Song>, queueName: String) {
    val context = LocalContext.current
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(songs, key = { i, s -> s.key + i }) { i, s ->
            Column(
                Modifier
                    .width(96.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { PlayerController.playList(context, songs, i, queueName) }
            ) {
                AlbumArt(s, 96.dp, 14.dp)
                Spacer(Modifier.height(6.dp))
                Text(s.title, color = Tx.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(s.artist, color = Tx.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The song you were listening to, from where you stopped. */
@Composable
private fun ContinueCard() {
    val context = LocalContext.current
    val playing = PlayerController.current
    val last = if (playing == null) Store.lastQueue.getOrNull(Store.lastIndex)?.let { Library.byKey(it) } else null
    val song = playing ?: last
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playing?.key) {
        while (true) {
            pos = if (playing != null) PlayerController.position() else Store.lastPosition
            delay(500)
        }
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .glow(24.dp, shape)
            .clip(shape)
            .background(Brush.linearGradient(listOf(Tx.CyanDark, Tx.Surface)))
            .border(1.dp, Tx.Cyan, shape)
            .clickable {
                when {
                    playing != null -> Nav.playerOpen = true
                    last != null -> PlayerController.resumeLast(context)
                    else -> Library.songs?.takeIf { it.isNotEmpty() }?.let {
                        PlayerController.playList(context, it.shuffled(), 0, "Shuffle")
                    }
                }
            }
            .padding(16.dp)
    ) {
        Text(
            if (song == null) "START LISTENING" else "CONTINUE LISTENING",
            color = Tx.Cyan, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (song != null) AlbumArt(song, 76.dp, 16.dp) else Box(
                Modifier
                    .size(76.dp)
                    .background(Tx.Cyan.copy(alpha = 0.2f), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(TxIcons.Shuffle, null, tint = Tx.Cyan, modifier = Modifier.size(32.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    song?.title ?: "Shuffle all your music", color = Tx.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    song?.let { "${it.artist} · ${if (playing != null) PlayerController.queueName else "where you left off"}" } ?: "Tap to start",
                    color = Tx.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (song != null && song.durationMs > 0) {
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.fillMaxWidth().height(4.dp).background(Tx.Border, RoundedCornerShape(2.dp))) {
                        Box(
                            Modifier
                                .fillMaxWidth((pos.toFloat() / song.durationMs).coerceIn(0f, 1f))
                                .height(4.dp)
                                .background(Tx.Cyan, RoundedCornerShape(2.dp))
                        )
                    }
                    Text("${formatTime(pos)} of ${formatTime(song.durationMs)}", color = Tx.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(52.dp)
                    .glow(16.dp, CircleShape)
                    .background(Tx.Cyan, CircleShape)
                    .clip(CircleShape)
                    .clickable {
                        when {
                            playing != null -> PlayerController.togglePlay()
                            last != null -> PlayerController.resumeLast(context)
                            else -> Library.songs?.takeIf { it.isNotEmpty() }?.let {
                                PlayerController.playList(context, it.shuffled(), 0, "Shuffle")
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (playing != null && PlayerController.isPlaying) TxIcons.Pause else TxIcons.Play,
                    "Play", tint = Tx.OnCyan, modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun MonthCard() {
    val r = buildRecap(Store.monthKey())
    val b = badges()
    val unlocked = b.count { it.progress >= 1f }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Tx.Surface)
            .border(1.dp, Tx.Border, RoundedCornerShape(22.dp))
            .clickable { Nav.push(Route.Recap) }
            .padding(16.dp)
    ) {
        Row {
            Text("THIS MONTH", color = Tx.Muted, fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("Open Recap", color = Tx.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Column {
                Text("%,d".format(r.minutes), color = Tx.Cyan, fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
                Text("minutes listened", color = Tx.Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Top song", color = Tx.Muted, fontSize = 11.sp)
                Text(
                    r.topSongs.firstOrNull()?.first?.title ?: "—", color = Tx.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text("Badges · $unlocked of ${b.size}", color = Tx.Muted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(4.dp).background(Tx.Border, RoundedCornerShape(2.dp))) {
                    Box(
                        Modifier
                            .fillMaxWidth(unlocked.toFloat() / b.size)
                            .height(4.dp)
                            .background(Color(0xFFFFB020), RoundedCornerShape(2.dp))
                    )
                }
            }
        }
    }
}

@Composable
private fun MemoryCard(key: String, memory: Memory) {
    val context = LocalContext.current
    val song = Library.byKey(key) ?: return
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tx.Surface)
            .border(1.dp, Tx.Border, shape)
            .clickable { Nav.push(Route.MemoryRoute(key)) }
    ) {
        val photo = memory.photo
        val bmp = remember(photo) { photo?.let { BitmapFactory.decodeFile(it)?.asImageBitmap() } }
        if (bmp != null) {
            Image(
                bmp, "Memory photo", contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("MEMORY OF THE DAY", color = Color(0xFFFF4FC3), fontSize = 11.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                if (memory.note.isNotBlank()) {
                    Text("“${memory.note}”", color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
                Text("${song.title} · ${song.artist}", color = Tx.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFF4FC3))
                    .clickable { PlayerController.playList(context, listOf(song), 0, "Memory") },
                contentAlignment = Alignment.Center,
            ) { Icon(TxIcons.Play, "Play this song", tint = Color(0xFF1A0515)) }
        }
    }
}

@Composable
private fun PlaylistTile(name: String, count: Int, first: Song?, favorite: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Tx.Surface)
            .border(1.dp, Tx.Border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (favorite || first == null) {
            Box(
                Modifier
                    .size(44.dp)
                    .background(
                        Brush.linearGradient(
                            if (favorite) listOf(Color(0xFFFF3B5C), Color(0xFF5C0A1C)) else listOf(Tx.Cyan, Tx.CyanDark)
                        ),
                        RoundedCornerShape(10.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) { Icon(if (favorite) TxIcons.Heart else TxIcons.Queue, null, tint = Color.White, modifier = Modifier.size(22.dp)) }
        } else AlbumArt(first, 44.dp, 10.dp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(name, color = Tx.Text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("$count songs", color = Tx.Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun NameDialog(initial: String, onSkip: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onSkip,
        containerColor = Tx.Surface,
        title = { Text("What should TUNEX call you?", color = Tx.Text) },
        text = {
            Column {
                Text("It's used for your greeting on Home. It stays on this phone.", color = Tx.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.TextField(
                    value = text, onValueChange = { text = it.take(24) }, singleLine = true,
                    placeholder = { Text("Your name", color = Tx.Muted) }, colors = txFieldColors(),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = { onSave(text) }) { Text("Save", color = Tx.Cyan) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onSkip) { Text("Skip", color = Tx.Text) }
        },
    )
}
