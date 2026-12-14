package com.nodedev.tunex

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        TxSettings.init(this)
        setContent {
            TunexTheme {
                var showIntro by remember { mutableStateOf(savedInstanceState == null) }
                Crossfade(targetState = showIntro, animationSpec = tween(400), label = "intro") { intro ->
                    if (intro) IntroScreen(onDone = { showIntro = false }) else MainScreen()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        PlayerController.connect(this)
    }

    override fun onStop() {
        PlayerController.disconnect()
        super.onStop()
    }
}

@Composable
fun MainScreen() {
    var playerOpen by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        LibraryScreen(onOpenPlayer = { playerOpen = true })
        AnimatedVisibility(
            visible = playerOpen && PlayerController.current != null,
            enter = slideInVertically(tween(300)) { it },
            exit = slideOutVertically(tween(250)) { it },
        ) {
            NowPlayingScreen(onClose = { playerOpen = false })
        }
    }
}

// ---------- Intro: logo glow + waveform + chime ----------

@Composable
fun IntroScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        try {
            MediaPlayer.create(context, R.raw.tunex_chime)?.apply {
                setOnCompletionListener { it.release() }
                start()
            }
        } catch (e: Exception) {
            // No sound is fine; the intro still plays.
        }
        appear.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
        delay(900)
        onDone()
    }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "glow",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDone,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(320.dp)
                        .alpha(glow * appear.value)
                        .background(
                            Brush.radialGradient(listOf(Tx.Cyan.copy(alpha = 0.45f), Color.Transparent)),
                            CircleShape,
                        )
                )
                Image(
                    painter = painterResource(R.drawable.tunex_logo),
                    contentDescription = "TUNEX by NODE Development",
                    modifier = Modifier
                        .size(260.dp)
                        .graphicsLayer {
                            val s = 0.85f + 0.15f * appear.value
                            scaleX = s
                            scaleY = s
                            alpha = appear.value
                        }
                        .clip(RoundedCornerShape(48.dp)),
                )
            }
            Spacer(Modifier.height(28.dp))
            Row(
                modifier = Modifier.height(36.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(9) { i ->
                    val h by pulse.animateFloat(
                        initialValue = 0.3f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            tween(420),
                            RepeatMode.Reverse,
                            initialStartOffset = StartOffset(i * 70),
                        ),
                        label = "bar$i",
                    )
                    Box(
                        Modifier
                            .width(5.dp)
                            .fillMaxHeight(h)
                            .alpha(appear.value)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Tx.Cyan)
                    )
                }
            }
        }
    }
}

// ---------- Library ----------

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun LibraryScreen(onOpenPlayer: () -> Unit) {
    val context = LocalContext.current
    val permission = audioPermission()
    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(hasPermission()) }
    var askedOnce by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var songs by remember { mutableStateOf<List<Song>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        askedOnce = true
    }

    // Coming back to the app: re-check permission and pick up new songs.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = hasPermission()
        if (granted) refresh++
    }
    LaunchedEffect(granted, refresh) {
        if (granted) songs = loadSongs(context)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Tx.Bg)
            .systemBarsPadding()
    ) {
        Header(searching = searching, onSearchClick = {
            searching = !searching
            if (!searching) query = ""
        })
        if (searching) {
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search songs, artists, albums", color = Tx.Muted) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Tx.Surface,
                    unfocusedContainerColor = Tx.Surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = Tx.Cyan,
                    focusedTextColor = Tx.Text,
                    unfocusedTextColor = Tx.Text,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        val list = songs
        when {
            !granted -> PermissionPrompt(
                showSettings = askedOnce,
                onAllow = { launcher.launch(permission) },
                onOpenSettings = {
                    context.startActivity(
                        Intent(
                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null),
                        )
                    )
                },
            )

            list == null -> CenterBox {
                CircularProgressIndicator(color = Tx.Cyan)
            }

            list.isEmpty() -> CenterBox {
                Message(
                    title = "No songs found yet",
                    body = "Copy MP3, M4A, FLAC or WAV files to your phone (for example into Music or Download) and they'll show up here.",
                )
            }

            else -> {
                val filtered = remember(list, query) {
                    if (query.isBlank()) list
                    else list.filter {
                        it.title.contains(query, true) || it.artist.contains(query, true) ||
                            it.album.contains(query, true)
                    }
                }
                SongList(filtered, total = list.size, searching = query.isNotBlank())
            }
        }

        PlayerController.current?.let { MiniPlayer(it, onOpenPlayer) }
    }
}

@Composable
private fun Header(searching: Boolean, onSearchClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .graphicsLayer { scaleX = 1.45f; scaleY = 1.45f },
        )
        Spacer(Modifier.width(10.dp))
        Text(
            buildAnnotatedString {
                append("TUNE")
                withStyle(SpanStyle(color = Tx.Cyan)) { append("X") }
            },
            color = Tx.Text,
            fontSize = 24.sp,
            fontWeight = FontWeight.ExtraBold,
            fontStyle = FontStyle.Italic,
            letterSpacing = 1.sp,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onSearchClick,
            modifier = Modifier
                .size(44.dp)
                .border(1.dp, Tx.Border, CircleShape)
                .background(Tx.Surface, CircleShape),
        ) {
            Icon(
                if (searching) TxIcons.Close else TxIcons.Search,
                contentDescription = if (searching) "Close search" else "Search",
                tint = Tx.Text,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ColumnScope.SongList(songs: List<Song>, total: Int, searching: Boolean) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { PlayerController.playList(context, songs.shuffled(), 0, "Shuffle") },
            enabled = songs.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = Tx.Cyan, contentColor = Tx.OnCyan),
            contentPadding = PaddingValues(horizontal = 18.dp),
            modifier = Modifier.height(44.dp),
        ) {
            Icon(TxIcons.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Shuffle all", fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (songs.size == total) "$total songs · offline" else "${songs.size} of $total songs",
            color = Tx.Muted,
            fontSize = 13.sp,
        )
    }

    val currentId = PlayerController.current?.id
    LazyColumn(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
    ) {
        itemsIndexed(songs, key = { _, s -> s.id }) { index, song ->
            SongRow(song, isCurrent = song.id == currentId) {
                PlayerController.playList(context, songs, index, if (searching) "Search results" else "All songs")
            }
        }
    }
}

@Composable
private fun SongRow(song: Song, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCurrent) Tx.Cyan.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(song, 48.dp, 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                color = if (isCurrent) Tx.Cyan else Tx.Text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${song.artist} · ${formatTime(song.durationMs)}",
                color = Tx.Muted,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val artPalettes = listOf(
    Tx.Cyan to Tx.CyanDark,
    Color(0xFF7B5CFF) to Color(0xFF1A1040),
    Color(0xFF14D2B8) to Color(0xFF06382F),
    Color(0xFFFF4FA3) to Color(0xFF3D0B24),
    Color(0xFFFFB020) to Color(0xFF3D2400),
    Color(0xFF3D7BFF) to Color(0xFF0B1A40),
)

@Composable
fun AlbumArt(song: Song, size: Dp, corner: Dp, big: Boolean = false) {
    val context = LocalContext.current
    val art by produceState(initialValue = ArtCache.cached(song.id, big), song.id, big) {
        if (value == null) value = withContext(Dispatchers.IO) { ArtCache.load(context, song, big) }
    }
    val colors = artPalettes[(song.albumId % artPalettes.size).toInt().let { if (it < 0) -it else it }]
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(colors.first, colors.second))),
        contentAlignment = Alignment.Center,
    ) {
        val img = art
        if (img != null) {
            Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                TxIcons.Note,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(size * 0.42f),
            )
        }
    }
}

@Composable
private fun MiniPlayer(song: Song, onOpen: () -> Unit) {
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(song.id) {
        while (true) {
            val d = PlayerController.duration()
            progress = if (d > 0) (PlayerController.position().toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(400)
        }
    }
    Box(
        Modifier
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Tx.Surface)
            .border(BorderStroke(1.dp, Tx.Cyan), RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
    ) {
        Row(
            Modifier.padding(start = 10.dp, end = 6.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArt(song, 44.dp, 10.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(song.title, color = Tx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song.artist, color = Tx.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { PlayerController.previous() }, modifier = Modifier.size(44.dp)) {
                Icon(TxIcons.Previous, contentDescription = "Previous", tint = Tx.Text)
            }
            IconButton(
                onClick = { PlayerController.togglePlay() },
                modifier = Modifier
                    .size(44.dp)
                    .background(Tx.Cyan, CircleShape),
            ) {
                Icon(
                    if (PlayerController.isPlaying) TxIcons.Pause else TxIcons.Play,
                    contentDescription = if (PlayerController.isPlaying) "Pause" else "Play",
                    tint = Tx.OnCyan,
                )
            }
            IconButton(onClick = { PlayerController.next() }, modifier = Modifier.size(44.dp)) {
                Icon(TxIcons.Next, contentDescription = "Next", tint = Tx.Text)
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(progress)
                .height(3.dp)
                .background(Tx.Cyan)
        )
    }
}

@Composable
private fun ColumnScope.PermissionPrompt(showSettings: Boolean, onAllow: () -> Unit, onOpenSettings: () -> Unit) {
    CenterBox {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Message(
                title = "Let TUNEX find your music",
                body = "TUNEX needs permission to read the songs on your phone. Nothing is uploaded — it works fully offline.",
            )
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAllow,
                colors = ButtonDefaults.buttonColors(containerColor = Tx.Cyan, contentColor = Tx.OnCyan),
                modifier = Modifier.height(48.dp),
            ) { Text("Allow access", fontWeight = FontWeight.Bold) }
            if (showSettings) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = onOpenSettings, modifier = Modifier.height(48.dp)) {
                    Text("Open app settings", color = Tx.Cyan)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.CenterBox(content: @Composable () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Message(title: String, body: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(TxIcons.Note, contentDescription = null, tint = Tx.Cyan, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, color = Tx.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, color = Tx.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}
