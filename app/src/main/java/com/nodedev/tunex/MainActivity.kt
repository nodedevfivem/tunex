package com.nodedev.tunex

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        TxSettings.init(this)
        Store.init(this)
        val openedFromFile = intent?.action == Intent.ACTION_VIEW
        setContent {
            TunexTheme {
                val light = Themes.current.light
                androidx.compose.runtime.SideEffect {
                    val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                    c.isAppearanceLightStatusBars = light
                    c.isAppearanceLightNavigationBars = light
                }
                AutoAccentEffect()
                var showIntro by remember { mutableStateOf(savedInstanceState == null && !openedFromFile) }
                Crossfade(targetState = showIntro, animationSpec = tween(400), label = "intro") { intro ->
                    if (intro) IntroScreen(onDone = { showIntro = false }) else MainScreen()
                }
            }
        }
        if (savedInstanceState == null) handleOpenWith(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpenWith(intent)
    }

    /** "Open with TUNEX" from Files, Transferee, a browser download, etc. */
    private fun handleOpenWith(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        val song = songFromUri(this, uri)
        PlayerController.playList(this, listOf(song), 0, "Opened file")
        Nav.playerOpen = true
    }

    override fun onStart() {
        super.onStart()
        AppVisibility.visible = true
        PlayerController.connect(this)
    }

    override fun onStop() {
        AppVisibility.visible = false
        PlayerController.disconnect()
        super.onStop()
    }
}

// =====================================================================
// Navigation (simple back stack + bottom tabs)
// =====================================================================

sealed interface Route {
    data class Collection(val title: String, val kind: String, val id: String) : Route
    data class PlaylistRoute(val id: String) : Route
    data object Folders : Route
    data object Duplicates : Route
    data class EditTags(val key: String) : Route
    data class MemoryRoute(val key: String) : Route
    data class Cutter(val key: String) : Route
    data class Clip(val key: String) : Route
    data object Recap : Route
    data object Badges : Route
    data object Themes : Route
    data object Videoke : Route
    data object DrivingHub : Route
    data object Driving : Route
    data object Workout : Route
    data object Audiobooks : Route
    data object Alarms : Route
    data object SleepSounds : Route
    data object Backup : Route
    data object Jam : Route
}

object Nav {
    val stack = mutableStateListOf<Route>()
    var tab by mutableIntStateOf(0)
    var playerOpen by mutableStateOf(false)
    var actionsFor by mutableStateOf<Song?>(null)
    var actionsPlaylistId by mutableStateOf<String?>(null)
    var addToPlaylist by mutableStateOf<List<Song>?>(null)
    var refresh by mutableIntStateOf(0)

    fun push(route: Route) {
        playerOpen = false
        stack.add(route)
    }

    fun pop() {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
    }

    fun goTab(t: Int) {
        stack.clear()
        tab = t
        playerOpen = false
    }

    fun showActions(song: Song, playlistId: String? = null) {
        actionsPlaylistId = playlistId
        actionsFor = song
    }
}

fun toast(context: android.content.Context, text: String) =
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun MainScreen() {
    val context = LocalContext.current
    val permission = audioPermission()
    fun hasPermission() =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(hasPermission()) }
    var askedOnce by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        granted = it
        askedOnce = true
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        granted = hasPermission()
        if (granted) Nav.refresh++
    }
    LaunchedEffect(granted, Nav.refresh) {
        if (granted) Library.reload(context)
    }
    // Once a day, see if a newer TUNEX is on GitHub (only with internet).
    LaunchedEffect(Unit) {
        try {
            Updates.check(context)
        } catch (_: Exception) {
        }
    }
    // Car connected: jump into Driving mode.
    LaunchedEffect(CarState.openDriving) {
        if (CarState.openDriving) {
            CarState.openDriving = false
            if (Nav.stack.lastOrNull() != Route.Driving) Nav.push(Route.Driving)
        }
    }

    BackHandler(enabled = Nav.stack.isNotEmpty() && !Nav.playerOpen) { Nav.pop() }
    BackHandler(enabled = Nav.stack.isEmpty() && Nav.tab != 0 && !Nav.playerOpen) { Nav.goTab(0) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Tx.Bg)
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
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

                    Nav.stack.isNotEmpty() -> RouteScreen(Nav.stack.last())
                    else -> when (Nav.tab) {
                        0 -> LibraryTab()
                        1 -> FavoritesTab()
                        2 -> PlaylistsTab()
                        3 -> SoundTab()
                        else -> MoreTab()
                    }
                }
            }
            val fullScreen = Nav.stack.lastOrNull() == Route.Driving
            if (!fullScreen) {
                PlayerController.current?.let { MiniPlayer(it) { Nav.playerOpen = true } }
                BottomBar()
            }
        }

        AnimatedVisibility(
            visible = Nav.playerOpen && PlayerController.current != null,
            enter = slideInVertically(tween(300)) { it },
            exit = slideOutVertically(tween(250)) { it },
        ) {
            NowPlayingScreen(onClose = { Nav.playerOpen = false })
        }

        Nav.actionsFor?.let { SongActionsSheet(it, Nav.actionsPlaylistId) { Nav.actionsFor = null } }
        Nav.addToPlaylist?.let { AddToPlaylistSheet(it) { Nav.addToPlaylist = null } }
    }
}

@Composable
private fun RouteScreen(route: Route) {
    when (route) {
        is Route.Collection -> CollectionScreen(route)
        is Route.PlaylistRoute -> PlaylistScreen(route.id)
        Route.Folders -> FoldersScreen()
        Route.Duplicates -> DuplicatesScreen()
        is Route.EditTags -> EditTagsScreen(route.key)
        is Route.MemoryRoute -> MemoryScreen(route.key)
        is Route.Cutter -> CutterScreen(route.key)
        is Route.Clip -> StoryClipScreen(route.key)
        Route.Recap -> RecapScreen()
        Route.Badges -> BadgesScreen()
        Route.Themes -> ThemesScreen()
        Route.Videoke -> VideokeScreen()
        Route.DrivingHub -> DrivingHubScreen()
        Route.Driving -> DrivingScreen()
        Route.Workout -> WorkoutScreen()
        Route.Audiobooks -> AudiobooksScreen()
        Route.Alarms -> AlarmsScreen()
        Route.SleepSounds -> SleepSoundsScreen()
        Route.Backup -> BackupScreen()
        Route.Jam -> JamScreen()
    }
}

@Composable
private fun BottomBar() {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Tx.Bg)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround,
    ) {
        BottomItem(TxIcons.Note, "Library", Nav.tab == 0 && Nav.stack.isEmpty()) { Nav.goTab(0) }
        BottomItem(TxIcons.Heart, "Favorites", Nav.tab == 1 && Nav.stack.isEmpty()) { Nav.goTab(1) }
        BottomItem(TxIcons.Queue, "Playlists", Nav.tab == 2 && Nav.stack.isEmpty()) { Nav.goTab(2) }
        BottomItem(TxIcons.Sliders, "Sound", Nav.tab == 3 && Nav.stack.isEmpty()) { Nav.goTab(3) }
        BottomItem(TxIcons.More, "More", Nav.tab == 4 && Nav.stack.isEmpty()) { Nav.goTab(4) }
    }
}

@Composable
private fun BottomItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) Tx.Cyan else Tx.Muted
    Column(
        Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(24.dp))
        Text(label, color = color, fontSize = 11.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

// =====================================================================
// Intro: logo glow + waveform + chime
// =====================================================================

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
        }
        appear.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
        delay(900)
        onDone()
    }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val glow by pulse.animateFloat(
        initialValue = 0.35f, targetValue = 0.9f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "glow",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDone),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(320.dp)
                        .alpha(glow * appear.value)
                        .background(Brush.radialGradient(listOf(Tx.Cyan.copy(alpha = 0.45f), Color.Transparent)), CircleShape)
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
                        initialValue = 0.3f, targetValue = 1f,
                        animationSpec = infiniteRepeatable(tween(420), RepeatMode.Reverse, initialStartOffset = StartOffset(i * 70)),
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

// =====================================================================
// Shared pieces used by many screens
// =====================================================================

@Composable
fun BrandHeader(title: String? = null, actions: @Composable () -> Unit = {}) {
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
        if (title == null) {
            Text(
                buildAnnotatedString {
                    append("TUNE")
                    withStyle(SpanStyle(color = Tx.Cyan)) { append("X") }
                },
                color = Tx.Text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold,
                fontStyle = FontStyle.Italic, letterSpacing = 1.sp, modifier = Modifier.weight(1f),
            )
        } else {
            Text(title, color = Tx.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        }
        actions()
    }
}

@Composable
fun BackHeader(title: String, subtitle: String? = null, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { Nav.pop() }, modifier = Modifier.size(48.dp)) {
            Icon(TxIcons.Back, "Back", tint = Tx.Text)
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Tx.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = Tx.Muted, fontSize = 13.sp, maxLines = 1)
        }
        actions()
    }
}

@Composable
fun CircleIconButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .padding(start = 6.dp)
            .size(44.dp)
            .border(1.dp, Tx.Border, CircleShape)
            .background(Tx.Surface, CircleShape),
    ) {
        Icon(icon, contentDescription = label, tint = Tx.Text, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun PrimaryButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Tx.Cyan, contentColor = Tx.OnCyan),
        contentPadding = PaddingValues(horizontal = 18.dp),
        modifier = modifier.height(44.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SecondaryButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        border = BorderStroke(1.dp, Tx.Border),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier.height(44.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Tx.Cyan, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Tx.Text, fontWeight = FontWeight.SemiBold)
    }
}

/** Play + Shuffle buttons used above every song list. */
@Composable
fun PlayShuffleRow(songs: List<Song>, queueName: String, info: String) {
    val context = LocalContext.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PrimaryButton("Play", TxIcons.Play) { PlayerController.playList(context, songs, 0, queueName) }
        Spacer(Modifier.width(8.dp))
        SecondaryButton("Shuffle", TxIcons.Shuffle) { PlayerController.playList(context, songs.shuffled(), 0, queueName) }
        Spacer(Modifier.width(12.dp))
        Text(info, color = Tx.Muted, fontSize = 13.sp, maxLines = 2)
    }
}

private val letters = listOf('#') + ('A'..'Z').toList()

private fun letterOf(title: String): Char {
    val c = title.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return if (c in 'A'..'Z') c else '#'
}

/**
 * A song list. When [alphabet] is on, an A–Z bar runs down the right side:
 * tap or slide on it to jump to songs starting with that letter.
 */
@Composable
fun SongListView(
    songs: List<Song>,
    queueName: String,
    modifier: Modifier = Modifier,
    alphabet: Boolean = false,
    playlistId: String? = null,
    header: (LazyListScope.() -> Unit)? = null,
) {
    val context = LocalContext.current
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var activeLetter by remember { mutableStateOf<Char?>(null) }
    val headerCount = if (header != null) 1 else 0
    val firstIndex = remember(songs) {
        val m = HashMap<Char, Int>()
        songs.forEachIndexed { i, s -> m.putIfAbsent(letterOf(s.title), i) }
        m
    }
    val currentKey = PlayerController.current?.key
    val showBar = alphabet && songs.size >= 15

    Box(modifier) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 8.dp, end = if (showBar) 28.dp else 8.dp, top = 4.dp, bottom = 12.dp),
        ) {
            if (header != null) header()
            itemsIndexed(songs, key = { i, s -> s.key + "#" + i }) { index, song ->
                SongRow(
                    song,
                    isCurrent = song.key == currentKey,
                    onClick = { PlayerController.playList(context, songs, index, queueName) },
                    onMore = { Nav.showActions(song, playlistId) },
                )
            }
        }

        if (showBar) {
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(28.dp)
                    .padding(vertical = 8.dp)
                    .pointerInput(songs) {
                        awaitEachGesture {
                            fun jump(y: Float) {
                                val i = (y / size.height * letters.size).toInt().coerceIn(0, letters.lastIndex)
                                activeLetter = letters[i]
                                val target = (i until letters.size).firstNotNullOfOrNull { firstIndex[letters[it]] }
                                    ?: (i downTo 0).firstNotNullOfOrNull { firstIndex[letters[it]] }
                                if (target != null) scope.launch { state.scrollToItem(target + headerCount) }
                            }
                            val down = awaitFirstDown()
                            down.consume()
                            jump(down.position.y)
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull() ?: break
                                if (!change.pressed) break
                                change.consume()
                                jump(change.position.y)
                            }
                            activeLetter = null
                        }
                    },
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                letters.forEach { l ->
                    Text(
                        l.toString(),
                        color = when {
                            l == activeLetter -> Tx.Cyan
                            firstIndex.containsKey(l) -> Tx.Text
                            else -> Tx.Border
                        },
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            activeLetter?.let { l ->
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(84.dp)
                        .background(Tx.Cyan, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(l.toString(), color = Tx.OnCyan, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}

@Composable
fun SongRow(song: Song, isCurrent: Boolean, onClick: () -> Unit, onMore: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCurrent) Tx.Cyan.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(song, 48.dp, 10.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.title, color = if (isCurrent) Tx.Cyan else Tx.Text, fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (Store.isFavorite(song.key)) {
                    Spacer(Modifier.width(6.dp))
                    Icon(TxIcons.Heart, "Favorite", tint = Tx.Cyan, modifier = Modifier.size(14.dp))
                }
            }
            Text(
                "${song.artist} · ${formatTime(song.durationMs)}", color = Tx.Muted, fontSize = 13.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (onMore != null) {
            IconButton(onClick = onMore, modifier = Modifier.size(44.dp)) {
                Icon(TxIcons.More, "Song options", tint = Tx.Muted, modifier = Modifier.size(20.dp))
            }
        } else Spacer(Modifier.width(8.dp))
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
    val coverKey = Store.edits[song.key]?.cover
    val art by produceState(initialValue = ArtCache.cached(song, big), song.key, big, coverKey) {
        value = ArtCache.cached(song, big) ?: withContext(Dispatchers.IO) { ArtCache.load(context, song, big) }
    }
    val seed = (song.album.ifBlank { song.title }.hashCode() and 0x7fffffff) % artPalettes.size
    val colors = artPalettes[seed]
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
            Icon(TxIcons.Note, contentDescription = null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(size * 0.42f))
        }
    }
}

@Composable
private fun MiniPlayer(song: Song, onOpen: () -> Unit) {
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(song.key) {
        while (true) {
            val d = PlayerController.duration()
            progress = if (d > 0) (PlayerController.position().toFloat() / d).coerceIn(0f, 1f) else 0f
            delay(400)
        }
    }
    Box(
        Modifier
            .padding(horizontal = 10.dp, vertical = 6.dp)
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
                Text(song.title, color = Tx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun PermissionPrompt(showSettings: Boolean, onAllow: () -> Unit, onOpenSettings: () -> Unit) {
    CenterMessage(
        title = "Let TUNEX find your music",
        body = "TUNEX needs permission to read the songs on your phone. Nothing is uploaded — it works fully offline.",
    ) {
        Spacer(Modifier.height(20.dp))
        PrimaryButton("Allow access", onClick = onAllow)
        if (showSettings) {
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Open app settings", onClick = onOpenSettings)
        }
    }
}

@Composable
fun CenterMessage(title: String, body: String, extra: @Composable () -> Unit = {}) {
    Box(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(TxIcons.Note, contentDescription = null, tint = Tx.Cyan, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(12.dp))
            Text(title, color = Tx.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(body, color = Tx.Muted, fontSize = 14.sp, textAlign = TextAlign.Center)
            extra()
        }
    }
}

@Composable
fun LoadingBox() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = Tx.Cyan)
    }
}
