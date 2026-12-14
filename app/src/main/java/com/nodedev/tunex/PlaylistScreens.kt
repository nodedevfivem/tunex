package com.nodedev.tunex

import android.graphics.Bitmap
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

private data class Mix(val title: String, val kind: String, val icon: ImageVector, val a: Color, val b: Color)

private val mixes = listOf(
    Mix("Most played", "most", TxIcons.Heart, Color(0xFF19C3FF), Color(0xFF0A3D8F)),
    Mix("Recently played", "recent", TxIcons.Timer, Color(0xFF7B5CFF), Color(0xFF1A1040)),
    Mix("Recently added", "new", TxIcons.Plus, Color(0xFF14D2B8), Color(0xFF06382F)),
    Mix("Rediscover", "rediscover", TxIcons.Refresh, Color(0xFFFFB020), Color(0xFF3D2400)),
    Mix("Night mix", "night", TxIcons.Bookmark, Color(0xFFFF4FA3), Color(0xFF3D0B24)),
)

private const val QR_PREFIX = "TUNEX:PL:1"

@Composable
fun PlaylistsTab() {
    val context = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    var pinPrompt by remember { mutableStateOf(false) }
    val scanner = androidx.activity.compose.rememberLauncherForActivityResult(ScanContract()) { result ->
        val text = result.contents ?: return@rememberLauncherForActivityResult
        importQr(context, text)
    }
    val visible = Store.playlists.filter { !it.isPrivate || Store.privateUnlocked }
    val privateCount = Store.playlists.count { it.isPrivate }

    Column(Modifier.fillMaxSize()) {
        BrandHeader("Playlists") {
            CircleIconButton(TxIcons.Qr, "Scan a playlist QR") {
                scanner.launch(
                    ScanOptions()
                        .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                        .setPrompt("Scan a TUNEX playlist QR")
                        .setBeepEnabled(false)
                )
            }
            CircleIconButton(TxIcons.Plus, "New playlist") { creating = true }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                Text(
                    "Smart mixes", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(mixes) { m ->
                        Column(
                            Modifier
                                .width(130.dp)
                                .height(130.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Brush.linearGradient(listOf(m.a, m.b)))
                                .clickable { Nav.push(Route.Collection(m.title, m.kind, "")) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Icon(m.icon, null, tint = Color.White, modifier = Modifier.size(26.dp))
                            Text(m.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Your playlists", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp),
                )
            }
            if (visible.isEmpty()) {
                item {
                    Text(
                        "No playlists yet. Tap + to make one, or scan a friend's TUNEX playlist QR.",
                        color = Tx.Muted, fontSize = 14.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            items(visible, key = { it.id }) { p -> PlaylistRow(p) }
            if (privateCount > 0 && !Store.privateUnlocked) {
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { unlockPrivate(context) { pinPrompt = true } }
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(48.dp)
                                .background(Tx.Surface, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Icon(TxIcons.Lock, null, tint = Tx.Cyan) }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Private playlists", color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text("$privateCount hidden · tap to unlock", color = Tx.Muted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    if (creating) {
        TextDialog("New playlist", "Playlist name", "", "Create", onDismiss = { creating = false }) { name ->
            creating = false
            val p = Store.createPlaylist(name)
            Nav.push(Route.PlaylistRoute(p.id))
        }
    }
    if (pinPrompt) {
        PinDialog(
            title = "Enter your PIN",
            onDismiss = { pinPrompt = false },
        ) { pin ->
            if (Store.checkPin(pin)) {
                Store.privateUnlocked = true
                pinPrompt = false
            } else toast(context, "Wrong PIN")
        }
    }
}

@Composable
private fun PlaylistRow(p: Playlist) {
    val first = p.songKeys.firstNotNullOfOrNull { Library.byKey(it) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable { Nav.push(Route.PlaylistRoute(p.id)) }
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (first != null) AlbumArt(first, 48.dp, 12.dp) else Box(
            Modifier
                .size(48.dp)
                .background(Tx.Surface, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) { Icon(TxIcons.Queue, null, tint = Tx.Cyan) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${p.songKeys.size} songs", color = Tx.Muted, fontSize = 13.sp)
        }
        if (p.isPrivate) Icon(TxIcons.Lock, "Private", tint = Tx.Muted, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun PlaylistScreen(id: String) {
    val context = LocalContext.current
    val p = Store.playlist(id)
    if (p == null) {
        Column(Modifier.fillMaxSize()) {
            BackHeader("Playlist")
            CenterMessage("Playlist not found", "It may have been deleted.")
        }
        return
    }
    if (p.isPrivate && !Store.privateUnlocked) {
        Column(Modifier.fillMaxSize()) {
            BackHeader("Private playlist")
            CenterMessage("Locked", "Unlock private playlists from the Playlists tab.")
        }
        return
    }
    val songs = p.songKeys.mapNotNull { Library.byKey(it) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var settingPin by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        BackHeader(p.name, "${songs.size} songs · ${formatDuration(songs.sumOf { it.durationMs })}") {
            Box {
                CircleIconButton(TxIcons.More, "Playlist options") { menu = true }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MenuRow("Rename", TxIcons.Edit) { menu = false; renaming = true }
                    MenuRow("Share as QR", TxIcons.Qr) { menu = false; sharing = true }
                    MenuRow("Add to queue", TxIcons.Queue) {
                        menu = false
                        PlayerController.addToQueue(context, songs)
                        toast(context, "Added ${songs.size} songs to queue")
                    }
                    MenuRow(if (p.isPrivate) "Make public" else "Make private", TxIcons.Lock) {
                        menu = false
                        if (p.isPrivate) Store.setPrivate(p.id, false)
                        else if (Store.pinHash == null) settingPin = true
                        else {
                            Store.setPrivate(p.id, true)
                            Store.privateUnlocked = true
                        }
                    }
                    MenuRow("Delete playlist", TxIcons.Trash) { menu = false; confirmDelete = true }
                }
            }
        }
        if (songs.isEmpty()) {
            CenterMessage("Empty playlist", "Open a song's ⋮ menu and choose \"Add to playlist\".")
        } else {
            PlayShuffleRow(songs, p.name, "")
            SongListView(songs, p.name, Modifier.weight(1f), playlistId = p.id)
        }
    }

    if (renaming) {
        TextDialog("Rename playlist", "Name", p.name, "Save", onDismiss = { renaming = false }) {
            Store.renamePlaylist(p.id, it)
            renaming = false
        }
    }
    if (sharing) QrShareDialog(p, songs) { sharing = false }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = Tx.Surface,
            title = { Text("Delete \"${p.name}\"?", color = Tx.Text) },
            text = { Text("The playlist is removed. Your songs stay on the phone.", color = Tx.Muted) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    Store.deletePlaylist(p.id)
                    Nav.pop()
                }) { Text("Delete", color = Color(0xFFFF6B83)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel", color = Tx.Text) } },
        )
    }
    if (settingPin) {
        NewPinDialog(onDismiss = { settingPin = false }) { pin ->
            Store.setPin(pin)
            Store.setPrivate(p.id, true)
            Store.privateUnlocked = true
            settingPin = false
            toast(context, "PIN set. This playlist is now private.")
        }
    }
}

// =====================================================================
// Add to playlist
// =====================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(songs: List<Song>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var creating by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Tx.Surface, contentColor = Tx.Text) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                "Add to playlist", color = Tx.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            ActionRow(TxIcons.Plus, "New playlist") { creating = true }
            ActionRow(TxIcons.Heart, "Favorites") {
                songs.forEach { if (!Store.isFavorite(it.key)) Store.toggleFavorite(it.key) }
                toast(context, "Added to Favorites")
                onDismiss()
            }
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(Store.playlists.filter { !it.isPrivate || Store.privateUnlocked }, key = { it.id }) { p ->
                    ActionRow(if (p.isPrivate) TxIcons.Lock else TxIcons.Queue, "${p.name}  (${p.songKeys.size})") {
                        Store.addToPlaylist(p.id, songs.map { it.key })
                        toast(context, "Added to ${p.name}")
                        onDismiss()
                    }
                }
            }
        }
    }
    if (creating) {
        TextDialog("New playlist", "Playlist name", "", "Create", onDismiss = { creating = false }) { name ->
            val p = Store.createPlaylist(name, songs.map { it.key })
            toast(context, "Added to ${p.name}")
            creating = false
            onDismiss()
        }
    }
}

// =====================================================================
// QR share / import
// =====================================================================

private fun playlistQrText(p: Playlist, songs: List<Song>): String {
    val sb = StringBuilder(QR_PREFIX).append('\n').append(p.name.replace('\n', ' ')).append('\n')
    for (s in songs) {
        val line = s.title.replace('\t', ' ').replace('\n', ' ') + "\t" + s.artist.replace('\t', ' ').replace('\n', ' ') + "\n"
        if (sb.length + line.length > 2200) break // a QR code can only hold so much
        sb.append(line)
    }
    return sb.toString().trimEnd()
}

private fun importQr(context: android.content.Context, text: String) {
    val lines = text.split('\n')
    if (lines.firstOrNull() != QR_PREFIX || lines.size < 2) {
        toast(context, "That QR isn't a TUNEX playlist")
        return
    }
    val name = lines[1].ifBlank { "Shared playlist" }
    val wanted = lines.drop(2).mapNotNull {
        val parts = it.split('\t')
        if (parts.isEmpty() || parts[0].isBlank()) null else parts[0].trim() to parts.getOrElse(1) { "" }.trim()
    }
    val all = Library.songs ?: emptyList()
    val matched = wanted.mapNotNull { (title, artist) ->
        all.firstOrNull { it.title.equals(title, true) && it.artist.equals(artist, true) }
            ?: all.firstOrNull { it.title.equals(title, true) }
    }
    val p = Store.createPlaylist(name, matched.map { it.key })
    toast(context, "\"${p.name}\": found ${matched.size} of ${wanted.size} songs on this phone")
    Nav.goTab(2)
    Nav.push(Route.PlaylistRoute(p.id))
}

@Composable
private fun QrShareDialog(p: Playlist, songs: List<Song>, onDismiss: () -> Unit) {
    val bitmap: Bitmap? = remember(p.id, songs.size) {
        try {
            BarcodeEncoder().encodeBitmap(playlistQrText(p, songs), BarcodeFormat.QR_CODE, 720, 720)
        } catch (e: Exception) {
            null
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Tx.Surface,
        title = { Text("Share \"${p.name}\"", color = Tx.Text) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (bitmap != null) {
                    Image(
                        bitmap.asImageBitmap(), "Playlist QR code",
                        modifier = Modifier
                            .size(260.dp)
                            .background(Color.White, RoundedCornerShape(12.dp))
                            .padding(8.dp),
                    )
                } else Text("Couldn't make the QR code.", color = Tx.Muted)
                Spacer(Modifier.height(12.dp))
                Text(
                    "On the other phone: TUNEX → Playlists → scan button. Songs they also have get added.",
                    color = Tx.Muted, fontSize = 13.sp, textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done", color = Tx.Cyan) } },
    )
}

// =====================================================================
// Private playlists: fingerprint / face, or PIN
// =====================================================================

fun unlockPrivate(context: android.content.Context, usePin: () -> Unit) {
    val activity = context as? FragmentActivity
    if (Store.pinHash == null) {
        Store.privateUnlocked = true
        return
    }
    val canBio = activity != null && BiometricManager.from(context)
        .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
    if (!canBio) {
        usePin()
        return
    }
    val prompt = BiometricPrompt(
        activity!!,
        ContextCompat.getMainExecutor(context),
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                Store.privateUnlocked = true
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                usePin()
            }
        },
    )
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock private playlists")
            .setNegativeButtonText("Use PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
    )
}

@Composable
fun TextDialog(title: String, label: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Tx.Surface,
        title = { Text(title, color = Tx.Text) },
        text = {
            TextField(
                value = text, onValueChange = { text = it }, singleLine = true,
                placeholder = { Text(label, color = Tx.Muted) },
                colors = txFieldColors(),
                modifier = Modifier.border(1.dp, Tx.Border, RoundedCornerShape(4.dp)),
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onConfirm(text) }) { Text(confirm, color = Tx.Cyan) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Tx.Text) } },
    )
}

@Composable
fun PinDialog(title: String, onDismiss: () -> Unit, onPin: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Tx.Surface,
        title = { Text(title, color = Tx.Text) },
        text = {
            TextField(
                value = pin,
                onValueChange = { v -> pin = v.filter { it.isDigit() }.take(8) },
                singleLine = true,
                placeholder = { Text("PIN", color = Tx.Muted) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                colors = txFieldColors(),
            )
        },
        confirmButton = { TextButton(onClick = { if (pin.length >= 4) onPin(pin) }) { Text("OK", color = Tx.Cyan) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = Tx.Text) } },
    )
}

@Composable
fun NewPinDialog(onDismiss: () -> Unit, onSet: (String) -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    key(first) {
        PinDialog(
            title = if (first == null) "Choose a PIN (4–8 digits)" else "Enter the PIN again",
            onDismiss = onDismiss,
        ) { pin ->
            val f = first
            if (f == null) first = pin
            else if (f == pin) onSet(pin)
            else {
                first = null
                toast(context, "PINs didn't match — try again")
            }
        }
    }
}
