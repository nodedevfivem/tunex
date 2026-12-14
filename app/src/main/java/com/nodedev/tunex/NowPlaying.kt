package com.nodedev.tunex

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class Sheet { None, Queue, Speed, Settings, Sleep }

@Composable
fun NowPlayingScreen(onClose: () -> Unit) {
    val song = PlayerController.current
    val context = androidx.compose.ui.platform.LocalContext.current
    var sheet by remember { mutableStateOf(Sheet.None) }
    var locked by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }

    BackHandler(enabled = !locked) { onClose() }
    BackHandler(enabled = locked) { /* pocket lock: ignore back */ }

    Box(
        Modifier
            .fillMaxSize()
            .background(Tx.Bg)
            // Swallow touches so the library underneath can't be tapped.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        // Custom theme: the user's own photo behind the player.
        val photo = if (TxSettings.theme == Themes.CUSTOM) TxSettings.customPhoto else null
        if (photo != null) {
            val bmp = remember(photo) { android.graphics.BitmapFactory.decodeFile(photo)?.asImageBitmap() }
            if (bmp != null) {
                androidx.compose.foundation.Image(
                    bmp, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(), alpha = 0.35f,
                )
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            // Top bar
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundIcon(TxIcons.Down, "Close player", onClose)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PLAYING FROM", color = Tx.Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                    Text(
                        PlayerController.queueName, color = Tx.Text, fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                RoundIcon(TxIcons.More, "Player settings") { sheet = Sheet.Settings }
            }

            // Cover art, as big as fits
            BoxWithConstraints(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                if (song != null && showLyrics) {
                    LyricsView(song, Modifier.fillMaxSize())
                } else if (song != null) {
                    Box(
                        Modifier.glow(40.dp, RoundedCornerShape(28.dp))
                    ) {
                        AlbumArt(song, side, 28.dp, big = true)
                    }
                }
            }

            if (TxSettings.visualizer) {
                Visualizer(
                    Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                )
                Spacer(Modifier.height(12.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        song?.title ?: "Nothing playing", color = Tx.Text, fontSize = 24.sp,
                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(song?.artist, song?.album?.takeIf { it.isNotBlank() }).joinToString(" · "),
                        color = Tx.Muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (song != null) {
                    val fav = Store.isFavorite(song.key)
                    IconButton(onClick = { Store.toggleFavorite(song.key) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            if (fav) TxIcons.Heart else TxIcons.HeartOutline,
                            if (fav) "Remove from favorites" else "Add to favorites",
                            tint = if (fav) Tx.Cyan else Tx.Text, modifier = Modifier.size(28.dp),
                        )
                    }
                }
            }
            if (song != null) {
                val memory = Store.memories[song.key]
                val opened = song.folder == "Opened file"
                if (memory != null || opened) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (memory != null) {
                            SmallChip(TxIcons.Bookmark, memory.note.take(28).ifBlank { "Memory" }) {
                                Nav.playerOpen = false
                                Nav.push(Route.MemoryRoute(song.key))
                            }
                        }
                        if (opened) {
                            SmallChip(TxIcons.Save, "Save to my music") {
                                if (saveToMusic(context, song)) {
                                    toast(context, "Saved to Music/TUNEX")
                                    Nav.refresh++
                                } else toast(context, "Couldn't save this file")
                            }
                        }
                    }
                }
            }

            SeekBar()

            // Main controls
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val longFile = (song?.durationMs ?: 0L) >= 20 * 60_000L
                if (longFile) {
                    SkipText("−15") { PlayerController.seekBy(-15_000) }
                } else IconButton(onClick = { PlayerController.toggleShuffle() }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        TxIcons.Shuffle, if (PlayerController.shuffle) "Shuffle on" else "Shuffle off",
                        tint = if (PlayerController.shuffle) Tx.Cyan else Tx.Muted,
                    )
                }
                IconButton(onClick = { PlayerController.previous() }, modifier = Modifier.size(56.dp)) {
                    Icon(TxIcons.Previous, "Previous", tint = Tx.Text, modifier = Modifier.size(34.dp))
                }
                IconButton(
                    onClick = { PlayerController.togglePlay() },
                    modifier = Modifier
                        .size(80.dp)
                        .glow(24.dp, CircleShape)
                        .background(Tx.Cyan, CircleShape),
                ) {
                    Icon(
                        if (PlayerController.isPlaying) TxIcons.Pause else TxIcons.Play,
                        if (PlayerController.isPlaying) "Pause" else "Play",
                        tint = Tx.OnCyan, modifier = Modifier.size(36.dp),
                    )
                }
                IconButton(onClick = { PlayerController.next() }, modifier = Modifier.size(56.dp)) {
                    Icon(TxIcons.Next, "Next", tint = Tx.Text, modifier = Modifier.size(34.dp))
                }
                val repeat = PlayerController.repeatMode
                if (longFile) {
                    SkipText("+15") { PlayerController.seekBy(15_000) }
                } else IconButton(onClick = { PlayerController.cycleRepeat() }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (repeat == Player.REPEAT_MODE_ONE) TxIcons.RepeatOne else TxIcons.Repeat,
                        when (repeat) {
                            Player.REPEAT_MODE_ONE -> "Repeat this song"
                            Player.REPEAT_MODE_ALL -> "Repeat all"
                            else -> "Repeat off"
                        },
                        tint = if (repeat == Player.REPEAT_MODE_OFF) Tx.Muted else Tx.Cyan,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Tools row
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Tx.Surface)
                    .border(1.dp, Tx.Border, RoundedCornerShape(20.dp))
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                ToolButton(TxIcons.Edit, "Lyrics", highlighted = showLyrics) { showLyrics = !showLyrics }
                ToolButton(TxIcons.Queue, "Queue") { sheet = Sheet.Queue }
                ToolButton(
                    TxIcons.Speed,
                    if (PlayerController.speed == 1f && PlayerController.pitch == 1f) "Speed"
                    else "%.2fx".format(PlayerController.speed),
                    highlighted = PlayerController.speed != 1f || PlayerController.pitch != 1f,
                ) { sheet = Sheet.Speed }
                ToolButton(
                    TxIcons.Timer,
                    if (SleepTimer.active) "On" else "Sleep",
                    highlighted = SleepTimer.active,
                ) { sheet = Sheet.Sleep }
                ToolButton(TxIcons.Lock, "Lock") { locked = true }
            }
        }

        if (locked) PocketLock(onUnlock = { locked = false })
    }

    when (sheet) {
        Sheet.Queue -> QueueSheet { sheet = Sheet.None }
        Sheet.Speed -> SpeedSheet { sheet = Sheet.None }
        Sheet.Settings -> SettingsSheet { sheet = Sheet.None }
        Sheet.Sleep -> TxSheet({ sheet = Sheet.None }) { SleepTimerCard() }
        Sheet.None -> {}
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(44.dp)
            .border(1.dp, Tx.Border, CircleShape)
            .background(Tx.Surface, CircleShape),
    ) { Icon(icon, label, tint = Tx.Text, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, highlighted: Boolean = false, onClick: () -> Unit) {
    val color = if (highlighted) Tx.Cyan else Tx.Text
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = color, fontSize = 11.sp)
    }
}

@Composable
private fun SeekBar() {
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            pos = PlayerController.position()
            dur = PlayerController.duration()
            delay(250)
        }
    }
    val fraction = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
        Slider(
            value = if (dragging) dragValue else fraction,
            onValueChange = {
                dragging = true
                dragValue = it
            },
            onValueChangeFinished = {
                PlayerController.seekTo((dragValue * dur).toLong())
                pos = (dragValue * dur).toLong()
                dragging = false
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Tx.Cyan,
                inactiveTrackColor = Tx.Border,
            ),
        )
        Row(Modifier.fillMaxWidth()) {
            Text(
                formatTime(if (dragging) (dragValue * dur).toLong() else pos),
                color = Tx.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f),
            )
            Text(formatTime(dur), color = Tx.Muted, fontSize = 12.sp)
        }
    }
}

/** Neon bars that move with the music. */
@Composable
fun Visualizer(modifier: Modifier) {
    val shown = remember { FloatArray(VisualizerData.BARS) }
    var frame by remember { mutableLongStateOf(0L) }
    DisposableEffect(Unit) {
        VisualizerData.enabled = true
        onDispose { VisualizerData.enabled = false }
    }
    LaunchedEffect(Unit) {
        while (true) withFrameNanos { frame = it }
    }
    Canvas(modifier) {
        frame // redraw every frame
        val playing = PlayerController.isPlaying
        val n = VisualizerData.BARS
        val gap = 4.dp.toPx()
        val barW = (size.width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val target = if (playing) VisualizerData.levels[i] else 0f
            shown[i] = if (target > shown[i]) shown[i] + (target - shown[i]) * 0.6f else shown[i] * 0.88f
            val h = (size.height * shown[i]).coerceAtLeast(3.dp.toPx())
            val x = i * (barW + gap)
            val y = (size.height - h) / 2f
            drawRoundRect(
                color = Tx.Cyan.copy(alpha = 0.35f + 0.65f * shown[i]),
                topLeft = Offset(x, y),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

// ---------------- Sheets ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TxSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Tx.Surface,
        contentColor = Tx.Text,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 32.dp)
        ) { content() }
    }
}

@Composable
private fun SheetTitle(text: String) {
    Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Tx.Text)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun QueueSheet(onDismiss: () -> Unit) {
    TxSheet(onDismiss) {
        val queue = PlayerController.queue
        SheetTitle("Queue · ${queue.size} songs")
        val state = rememberLazyListState(
            initialFirstVisibleItemIndex = PlayerController.currentIndex.coerceAtLeast(0)
        )
        LazyColumn(
            state = state,
            modifier = Modifier.heightIn(max = 520.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            itemsIndexed(queue, key = { _, s -> s.id }) { index, song ->
                val isCurrent = index == PlayerController.currentIndex
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (isCurrent) Tx.Cyan.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { PlayerController.jumpTo(index) }
                        .padding(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AlbumArt(song, 40.dp, 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            song.title, color = if (isCurrent) Tx.Cyan else Tx.Text, fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(song.artist, color = Tx.Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (!isCurrent) {
                        IconButton(onClick = { PlayerController.removeAt(index) }, modifier = Modifier.size(44.dp)) {
                            Icon(TxIcons.Close, "Remove from queue", tint = Tx.Muted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedSheet(onDismiss: () -> Unit) {
    TxSheet(onDismiss) {
        SheetTitle("Speed & pitch")
        var speed by remember { mutableFloatStateOf(PlayerController.speed) }
        var semis by remember { mutableFloatStateOf(pitchToSemitones(PlayerController.pitch)) }
        fun applyNow() = PlayerController.setSpeedPitch(speed, semitonesToPitch(semis))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val presets = listOf(
                Triple("Normal", 1f, 0f),
                Triple("Slowed", 0.85f, pitchToSemitones(0.85f)),
                Triple("Sped up", 1.25f, pitchToSemitones(1.25f)),
            )
            presets.forEach { (name, sp, st) ->
                val selected = abs(speed - sp) < 0.01f && abs(semis - st) < 0.1f
                FilterChip(
                    selected = selected,
                    onClick = {
                        speed = sp
                        semis = st
                        applyNow()
                    },
                    label = { Text(name) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Tx.Cyan,
                        selectedLabelColor = Tx.OnCyan,
                        labelColor = Tx.Text,
                    ),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Speed  ${"%.2f".format(speed)}x", color = Tx.Text, fontWeight = FontWeight.SemiBold)
        Slider(
            value = speed,
            onValueChange = { speed = (it * 20).roundToInt() / 20f },
            onValueChangeFinished = { applyNow() },
            valueRange = 0.5f..2f,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Tx.Cyan, inactiveTrackColor = Tx.Border),
        )
        val semiLabel = semis.roundToInt().let { if (it > 0) "+$it" else "$it" }
        Text("Pitch  $semiLabel semitones", color = Tx.Text, fontWeight = FontWeight.SemiBold)
        Slider(
            value = semis,
            onValueChange = { semis = it.roundToInt().toFloat() },
            onValueChangeFinished = { applyNow() },
            valueRange = -6f..6f,
            steps = 11,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Tx.Cyan, inactiveTrackColor = Tx.Border),
        )
        TextButton(onClick = {
            speed = 1f
            semis = 0f
            applyNow()
        }) { Text("Reset", color = Tx.Cyan) }
    }
}

@Composable
private fun SettingsSheet(onDismiss: () -> Unit) {
    TxSheet(onDismiss) {
        SheetTitle("More for this song")
        val song = PlayerController.current
        if (song != null) {
            ActionRow(TxIcons.Queue, "Jam Mode (play on friends' phones)") { onDismiss(); Nav.push(Route.Jam) }
            ActionRow(TxIcons.Person, "Videoke mode") { onDismiss(); Nav.push(Route.Videoke) }
            ActionRow(TxIcons.Speed, "Driving mode") { onDismiss(); Nav.push(Route.Driving) }
            ActionRow(TxIcons.Sliders, "Equalizer") { onDismiss(); Nav.goTab(3) }
            if (Library.byKey(song.key) != null) {
                ActionRow(TxIcons.Photo, "Make story clip") { onDismiss(); Nav.push(Route.Clip(song.key)) }
                ActionRow(TxIcons.Plus, "Add to playlist") { onDismiss(); Nav.addToPlaylist = listOf(song) }
            }
        }
        Spacer(Modifier.height(8.dp))
        SheetTitle("Player settings")
        SettingRow(
            "Visualizer",
            "Neon bars that move with the music",
            TxSettings.visualizer,
        ) { TxSettings.changeVisualizer(it) }
        if (AudioFx.levelerSupported) {
            SettingRow(
                "Volume leveler",
                "Plays loud and quiet songs at a similar volume",
                TxSettings.leveler,
            ) { TxSettings.changeLeveler(it) }
        }
        SettingRow(
            "Resume with headphones",
            "Music pauses when headphones disconnect and continues when they're back",
            TxSettings.autoResume,
        ) { TxSettings.changeAutoResume(it) }
    }
}

@Composable
private fun SettingRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(body, color = Tx.Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Tx.Cyan,
                checkedThumbColor = Tx.OnCyan,
                uncheckedTrackColor = Tx.Border,
                uncheckedThumbColor = Tx.Muted,
            ),
        )
    }
}

// ---------------- Pocket lock ----------------

@Composable
private fun PocketLock(onUnlock: () -> Unit) {
    var hold by remember { mutableFloatStateOf(0f) }
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.92f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(PlayerController.current?.title ?: "", color = Tx.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text("Screen locked", color = Tx.Muted, fontSize = 14.sp)
            Spacer(Modifier.height(40.dp))
            Box(
                Modifier
                    .size(112.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            val job = scope.launch {
                                val start = System.currentTimeMillis()
                                while (hold < 1f) {
                                    hold = ((System.currentTimeMillis() - start) / 900f).coerceAtMost(1f)
                                    delay(16)
                                }
                                onUnlock()
                            }
                            tryAwaitRelease()
                            job.cancel()
                            hold = 0f
                        })
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 6.dp.toPx()
                    drawCircle(Tx.Border, style = Stroke(stroke))
                    drawArc(
                        Tx.Cyan, -90f, 360f * hold, false,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke, cap = StrokeCap.Round),
                    )
                }
                Icon(TxIcons.Lock, "Hold to unlock", tint = Tx.Cyan, modifier = Modifier.size(40.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text("Press and hold to unlock", color = Tx.Muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SmallChip(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Tx.Surface)
            .border(1.dp, Tx.Border, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = Tx.Cyan, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, color = Tx.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SkipText(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}
