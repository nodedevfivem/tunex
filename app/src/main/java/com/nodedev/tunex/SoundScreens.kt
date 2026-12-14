package com.nodedev.tunex

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Built-in presets in dB for a 5-band layout; stretched to whatever bands the phone has. */
private val presets = linkedMapOf(
    "Normal" to listOf(0f, 0f, 0f, 0f, 0f),
    "Bass" to listOf(6f, 4f, 0f, 1f, 2f),
    "Rock" to listOf(4f, 2f, -1f, 3f, 4f),
    "Pop" to listOf(-1f, 2f, 4f, 2f, -1f),
    "Vocal" to listOf(-2f, 0f, 4f, 3f, 1f),
    "Party" to listOf(5f, 3f, 0f, 3f, 5f),
)

private fun stretch(values: List<Float>, bands: Int): List<Float> {
    if (bands <= 0) return emptyList()
    if (bands == values.size) return values
    return (0 until bands).map { i ->
        val pos = if (bands == 1) 0f else i * (values.size - 1f) / (bands - 1f)
        val lo = pos.toInt().coerceIn(0, values.lastIndex)
        val hi = (lo + 1).coerceAtMost(values.lastIndex)
        val t = pos - lo
        values[lo] * (1 - t) + values[hi] * t
    }
}

private fun hzLabel(hz: Int) = if (hz >= 1000) "${"%.1f".format(hz / 1000f).removeSuffix(".0")}k" else "$hz"

@Composable
fun SoundTab() {
    Column(Modifier.fillMaxSize()) {
        BrandHeader("Sound")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            EqualizerCard()
            SleepTimerCard()
            Card {
                SettingLine(
                    "Volume leveler",
                    if (AudioFx.levelerSupported) "Plays loud and quiet songs at a similar volume" else "Needs Android 9 or newer",
                    TxSettings.leveler && AudioFx.levelerSupported,
                ) { if (AudioFx.levelerSupported) TxSettings.changeLeveler(it) }
            }
        }
    }
}

@Composable
fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Tx.Surface)
            .border(1.dp, Tx.Border, RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) { content() }
}

@Composable
fun SettingLine(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(body, color = Tx.Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onChange, colors = txSwitchColors())
    }
}

private val sliderColors
    @Composable get() = SliderDefaults.colors(
        thumbColor = Color.White,
        activeTrackColor = Tx.Cyan,
        inactiveTrackColor = Tx.Border,
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqualizerCard() {
    val freqs = AudioFx.bandFreqs
    val bands = if (freqs.isEmpty()) 5 else freqs.size
    val current = stretch(TxSettings.eqBands.ifEmpty { presets["Normal"]!! }, bands)
    val maxDb = (AudioFx.bandRange.second / 100f).coerceIn(3f, 15f)

    Card {
        SettingLine("Equalizer", "Shape the sound to your taste", TxSettings.eqOn) {
            TxSettings.changeEq(on = it, bands = current)
        }
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (presets.keys + "Custom").forEach { name ->
                FilterChip(
                    selected = TxSettings.eqPreset == name,
                    onClick = {
                        val values = presets[name]?.let { stretch(it, bands) } ?: current
                        TxSettings.changeEq(on = true, preset = name, bands = values)
                    },
                    label = { Text(name) },
                    colors = txChipColors(),
                )
            }
        }
        if (freqs.isEmpty()) {
            Text(
                "Play a song once to load your phone's equalizer bands.",
                color = Tx.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        for (i in 0 until bands) {
            val db = current.getOrElse(i) { 0f }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (freqs.isEmpty()) "Band ${i + 1}" else "${hzLabel(freqs[i])} Hz",
                    color = Tx.Muted, fontSize = 12.sp, modifier = Modifier.width(62.dp),
                )
                Slider(
                    value = db,
                    onValueChange = { v ->
                        val updated = current.toMutableList().also { it[i] = (v * 2).roundToInt() / 2f }
                        TxSettings.changeEq(on = true, preset = "Custom", bands = updated)
                    },
                    valueRange = -maxDb..maxDb,
                    colors = sliderColors,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    (if (db > 0) "+" else "") + "%.1f".format(db),
                    color = Tx.Cyan, fontSize = 12.sp, modifier = Modifier.width(40.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bass boost", color = Tx.Text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(90.dp))
            Slider(
                value = TxSettings.bass.toFloat(),
                onValueChange = {
                    if (!TxSettings.eqOn) TxSettings.changeEq(on = true)
                    TxSettings.changeBass(it.roundToInt())
                },
                valueRange = 0f..1000f,
                colors = sliderColors,
                modifier = Modifier.weight(1f),
            )
            Text("${TxSettings.bass / 10}%", color = Tx.Cyan, fontSize = 12.sp, modifier = Modifier.width(40.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerCard() {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(SleepTimer.endsAt) {
        while (SleepTimer.endsAt > 0) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    val hasMusic = PlayerController.current != null
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(TxIcons.Timer, null, tint = Tx.Cyan)
            Spacer(Modifier.width(10.dp))
            Text("Sleep timer", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(
                when {
                    SleepTimer.endOfSong -> "After this song"
                    SleepTimer.endsAt > 0 -> "Stops in " + formatTime(SleepTimer.endsAt - now)
                    else -> "Off"
                },
                color = Tx.Cyan, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            )
        }
        if (!hasMusic) {
            Text("Start some music first, then set the timer.", color = Tx.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !SleepTimer.active, onClick = { SleepTimer.cancel() }, label = { Text("Off") }, colors = txChipColors())
            listOf(15, 30, 45, 60, 90).forEach { m ->
                FilterChip(
                    selected = false,
                    enabled = hasMusic,
                    onClick = { SleepTimer.start(m) },
                    label = { Text("$m min") },
                    colors = txChipColors(),
                )
            }
            FilterChip(
                selected = SleepTimer.endOfSong,
                enabled = hasMusic,
                onClick = { SleepTimer.startEndOfSong() },
                label = { Text("End of song") },
                colors = txChipColors(),
            )
        }
        Text("Music fades out gently before it stops.", color = Tx.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}
