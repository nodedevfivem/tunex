package com.nodedev.tunex

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

// =====================================================================
// Collections: album, artist, folder, favorites and smart mixes
// =====================================================================

fun collectionSongs(kind: String, id: String): List<Song> {
    val all = Library.songs ?: return emptyList()
    val counts = Store.playCounts
    val last = Store.lastPlayed
    return when (kind) {
        "album" -> all.filter { it.album.ifBlank { "Unknown album" } == id }
        "artist" -> all.filter { it.artist == id }
        "folder" -> all.filter { it.folder == id }
        "favorites" -> all.filter { Store.isFavorite(it.key) }
        "most" -> all.filter { (counts[it.key] ?: 0) > 0 }.sortedByDescending { counts[it.key] ?: 0 }.take(50)
        "recent" -> all.filter { last.containsKey(it.key) }.sortedByDescending { last[it.key] ?: 0L }.take(50)
        "new" -> all.sortedByDescending { it.dateAdded }.take(50)
        "night" -> all.filter { (Store.nightPlays[it.key] ?: 0) > 0 }
            .sortedByDescending { Store.nightPlays[it.key] ?: 0 }.take(50)
        "rediscover" -> {
            val monthAgo = System.currentTimeMillis() - 30L * 24 * 3600 * 1000
            val forgotten = all.filter { (counts[it.key] ?: 0) >= 2 && (last[it.key] ?: 0L) < monthAgo }
            // Not enough history yet: songs never played, picked fresh each day.
            if (forgotten.size >= 10) forgotten.shuffled().take(40)
            else all.filter { (counts[it.key] ?: 0) == 0 }
                .shuffled(java.util.Random(Calendar.getInstance().get(Calendar.DAY_OF_YEAR).toLong())).take(40)
        }
        else -> emptyList()
    }
}

/** Kinds whose songs are listed A–Z (so the letter bar makes sense). */
private fun isAlphabetical(kind: String) = kind in setOf("album", "artist", "folder", "favorites")

@Composable
fun CollectionScreen(route: Route.Collection) {
    val songs = collectionSongs(route.kind, route.id)
    val total = songs.sumOf { it.durationMs }
    Column(Modifier.fillMaxSize()) {
        BackHeader(route.title, "${songs.size} songs · ${formatDuration(total)}")
        if (songs.isEmpty()) {
            CenterMessage(
                "Nothing here yet",
                when (route.kind) {
                    "most", "recent", "night" -> "Play some music and this mix fills itself."
                    else -> "No songs to show."
                },
            )
        } else {
            PlayShuffleRow(songs, route.title, "")
            SongListView(
                songs, route.title, Modifier.weight(1f),
                alphabet = isAlphabetical(route.kind),
            )
        }
    }
}

@Composable
fun FavoritesTab() {
    val songs = collectionSongs("favorites", "")
    Column(Modifier.fillMaxSize()) {
        BrandHeader("Favorites")
        if (Library.songs == null) {
            LoadingBox()
        } else if (songs.isEmpty()) {
            CenterMessage("No favorites yet", "Tap the heart on the player, or choose Favorite in a song's ⋮ menu.")
        } else {
            PlayShuffleRow(songs, "Favorites", "${songs.size} songs")
            SongListView(songs, "Favorites", Modifier.weight(1f), alphabet = true)
        }
    }
}

// =====================================================================
// Library tab: Songs / Albums / Artists / Folders
// =====================================================================

@Composable
fun LibraryTab() {
    val context = LocalContext.current
    var section by rememberSaveable { mutableIntStateOf(0) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
            Store.addFolder(uri.toString())
            Nav.refresh++
            toast(context, "Folder added — scanning for songs")
        }
    }

    Column(Modifier.fillMaxSize()) {
        BrandHeader {
            CircleIconButton(if (searching) TxIcons.Close else TxIcons.Search, if (searching) "Close search" else "Search") {
                searching = !searching
                if (!searching) query = ""
            }
            Box {
                CircleIconButton(TxIcons.More, "Library tools") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuRow("Add folder", TxIcons.Plus) { menu = false; folderPicker.launch(null) }
                    MenuRow("Folders & hidden", TxIcons.Folder) { menu = false; Nav.push(Route.Folders) }
                    MenuRow("Duplicate cleaner", TxIcons.Copy) { menu = false; Nav.push(Route.Duplicates) }
                    MenuRow("Find missing covers", TxIcons.Photo) { menu = false; CoverFinder.start(context) }
                    MenuRow("Refresh library", TxIcons.Refresh) { menu = false; Nav.refresh++ }
                }
            }
        }
        if (searching) {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search songs, artists, albums", color = Tx.Muted) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = txFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        CoverFinderBar()
        if (Updates.latest != null && !Updates.dismissed) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { UpdateBanner() }
        }
        val all = Library.songs
        when {
            all == null -> LoadingBox()
            all.isEmpty() -> CenterMessage(
                "No songs found yet",
                "Copy MP3, M4A, FLAC or WAV files to your phone (for example into Music or Download), or use ⋮ → Add folder.",
            )
            query.isNotBlank() -> {
                val found = all.filter {
                    it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
                }
                Text(
                    "${found.size} results",
                    color = Tx.Muted, fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                SongListView(found, "Search results", Modifier.weight(1f))
            }
            else -> {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val names = listOf("Songs", "Favorites", "Albums", "Artists", "Folders")
                    items(names.size) { i ->
                        FilterChip(
                            selected = section == i,
                            onClick = { section = i },
                            label = { Text(names[i], fontWeight = FontWeight.SemiBold) },
                            colors = txChipColors(),
                        )
                    }
                }
                when (section) {
                    0 -> {
                        PlayShuffleRow(all, "All songs", "${all.size} songs · offline")
                        SongListView(all, "All songs", Modifier.weight(1f), alphabet = true)
                    }
                    1 -> {
                        val favs = all.filter { Store.isFavorite(it.key) }
                        if (favs.isEmpty()) {
                            CenterMessage("No favorites yet", "Tap the heart on the player, or choose Favorite in a song's ⋮ menu.")
                        } else {
                            PlayShuffleRow(favs, "Favorites", "${favs.size} songs")
                            SongListView(favs, "Favorites", Modifier.weight(1f), alphabet = true)
                        }
                    }
                    2 -> AlbumsGrid(all, Modifier.weight(1f))
                    3 -> GroupList(
                        groups = all.groupBy { it.artist }.toList().sortedBy { it.first.lowercase() },
                        icon = TxIcons.Person,
                        kind = "artist",
                        modifier = Modifier.weight(1f),
                    )
                    else -> GroupList(
                        groups = all.groupBy { it.folder }.toList().sortedBy { it.first.lowercase() },
                        icon = TxIcons.Folder,
                        kind = "folder",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumsGrid(all: List<Song>, modifier: Modifier) {
    val albums = remember(all) {
        all.groupBy { it.album.ifBlank { "Unknown album" } }.toList().sortedBy { it.first.lowercase() }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = modifier,
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(albums, key = { it.first }) { (name, songs) ->
            val artist = songs.groupingBy { it.artist }.eachCount().maxByOrNull { it.value }?.key ?: ""
            Column(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { Nav.push(Route.Collection(name, "album", name)) }
                    .padding(4.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                ) {
                    // Size the art to the cell.
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                        AlbumArt(songs.first(), maxWidth, 14.dp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(name, color = Tx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$artist · ${songs.size}", color = Tx.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun GroupList(groups: List<Pair<String, List<Song>>>, icon: ImageVector, kind: String, modifier: Modifier) {
    LazyColumn(modifier = modifier, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
        items(groups, key = { it.first }) { (name, songs) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { Nav.push(Route.Collection(name.substringAfterLast('/'), kind, name)) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .background(Tx.Surface, if (kind == "artist") CircleShape else RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = Tx.Cyan, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name.substringAfterLast('/'), color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (kind == "folder" && name.contains('/')) "${songs.size} songs · $name" else "${songs.size} songs",
                        color = Tx.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun MenuRow(text: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, color = Tx.Text) },
        leadingIcon = { Icon(icon, null, tint = Tx.Cyan) },
        onClick = onClick,
    )
}

@Composable
fun txFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Tx.Surface,
    unfocusedContainerColor = Tx.Surface,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    cursorColor = Tx.Cyan,
    focusedTextColor = Tx.Text,
    unfocusedTextColor = Tx.Text,
)

@Composable
fun txChipColors() = FilterChipDefaults.filterChipColors(
    selectedContainerColor = Tx.Cyan,
    selectedLabelColor = Tx.OnCyan,
    containerColor = Tx.Surface,
    labelColor = Tx.Text,
)

// =====================================================================
// Song options (⋮)
// =====================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionsSheet(song: Song, playlistId: String?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Tx.Surface, contentColor = Tx.Text) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                AlbumArt(song, 52.dp, 10.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${song.artist} · ${song.album}", color = Tx.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            fun act(block: () -> Unit) {
                onDismiss()
                block()
            }
            ActionRow(TxIcons.PlayNext, "Play next") { act { PlayerController.playNext(context, listOf(song)); toast(context, "Plays next") } }
            ActionRow(TxIcons.Queue, "Add to queue") { act { PlayerController.addToQueue(context, listOf(song)); toast(context, "Added to queue") } }
            ActionRow(TxIcons.Plus, "Add to playlist") { act { Nav.addToPlaylist = listOf(song) } }
            val fav = Store.isFavorite(song.key)
            ActionRow(if (fav) TxIcons.Heart else TxIcons.HeartOutline, if (fav) "Remove from favorites" else "Favorite") {
                act { Store.toggleFavorite(song.key) }
            }
            if (playlistId != null) {
                ActionRow(TxIcons.Close, "Remove from this playlist") { act { Store.removeFromPlaylist(playlistId, song.key) } }
            }
            ActionRow(TxIcons.Album, "Go to album") {
                act { val a = song.album.ifBlank { "Unknown album" }; Nav.push(Route.Collection(a, "album", a)) }
            }
            ActionRow(TxIcons.Person, "Go to artist") { act { Nav.push(Route.Collection(song.artist, "artist", song.artist)) } }
            ActionRow(TxIcons.Bookmark, if (Store.memories.containsKey(song.key)) "View memory" else "Add a memory") {
                act { Nav.push(Route.MemoryRoute(song.key)) }
            }
            ActionRow(TxIcons.Edit, "Edit info & cover") { act { Nav.push(Route.EditTags(song.key)) } }
            ActionRow(TxIcons.Scissors, "Make ringtone") { act { Nav.push(Route.Cutter(song.key)) } }
            ActionRow(TxIcons.Photo, "Make story clip") { act { Nav.push(Route.Clip(song.key)) } }
            ActionRow(TxIcons.Hide, "Hide this folder") {
                act {
                    Store.setFolderHidden(song.folder, true)
                    toast(context, "Hidden: ${song.folder}. Undo in Library ⋮ → Folders & hidden")
                }
            }
        }
    }
}

@Composable
fun ActionRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Tx.Cyan, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, color = Tx.Text, fontSize = 15.sp)
    }
}
