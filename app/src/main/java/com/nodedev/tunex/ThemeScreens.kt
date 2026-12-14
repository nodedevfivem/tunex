package com.nodedev.tunex

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.palette.graphics.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val swatches = listOf(
    0xFF19C3FF, 0xFF3D7BFF, 0xFFA47BFF, 0xFFFF4FC3, 0xFFFF3B5C, 0xFFFF7A1A,
    0xFFFFB020, 0xFFE6E21C, 0xFF7BE35C, 0xFF1EE3A0, 0xFF14D2D2, 0xFFFFFFFF,
).map { Color(it) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemesScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { copyImage(context, uri, "theme", 1400) }
            if (path != null) TxSettings.changeCustom(photo = path) else toast(context, "Couldn't use that picture")
        }
    }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Themes", "Saved on this phone — everyone picks their own")
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PreviewCard()

            val names = Themes.list.map { it.name } + Themes.AUTO + Themes.CUSTOM
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                names.forEach { name ->
                    val t = Themes.list.firstOrNull { it.name == name }
                    val selected = TxSettings.theme == name
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(t?.bg ?: Tx.Surface)
                            .border(2.dp, if (selected) Tx.Cyan else Tx.Border, RoundedCornerShape(16.dp))
                            .clickable { TxSettings.changeTheme(name) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val a = t?.accent ?: if (name == Themes.AUTO) Color(0xFFFF8A3D) else Color(TxSettings.customAccent)
                        val b = t?.accent2 ?: Color(0xFF19C3FF)
                        Box(Modifier.size(18.dp).background(a, CircleShape))
                        Box(Modifier.padding(start = 0.dp).size(18.dp).background(b, CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Text(name, color = t?.text ?: Tx.Text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Card {
                SettingLine("Glow effects", "Neon glow on buttons and cover art", TxSettings.glow) { TxSettings.changeGlow(it) }
            }

            Card {
                Text("Custom theme maker", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Pick any colour, a background and your own player photo.", color = Tx.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Text("Colour", color = Tx.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    swatches.forEach { c ->
                        val selected = TxSettings.theme == Themes.CUSTOM && TxSettings.customAccent == c.toArgb()
                        Box(
                            Modifier
                                .size(36.dp)
                                .background(c, CircleShape)
                                .border(3.dp, if (selected) Tx.Text else Color.Transparent, CircleShape)
                                .clickable { TxSettings.changeCustom(accent = c.toArgb()) }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Fine-tune the colour", color = Tx.Muted, fontSize = 13.sp)
                val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(TxSettings.customAccent, it) }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 0.85f, 1f) }))
                )
                Slider(
                    value = hsv[0],
                    onValueChange = { h -> TxSettings.changeCustom(accent = Color.hsv(h, 0.85f, 1f).toArgb()) },
                    valueRange = 0f..359f,
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent),
                )
                Text("Background", color = Tx.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Themes.customBackgrounds.forEach { (name, bg, _) ->
                        FilterChip(
                            selected = TxSettings.theme == Themes.CUSTOM && TxSettings.customBackground == name,
                            onClick = { TxSettings.changeCustom(background = name) },
                            label = { Text(name) },
                            leadingIcon = { Box(Modifier.size(14.dp).background(bg, CircleShape).border(1.dp, Tx.Border, CircleShape)) },
                            colors = txChipColors(),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Player background photo", color = Tx.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val p = TxSettings.customPhoto
                    if (p != null) {
                        val bmp = remember(p) { BitmapFactory.decodeFile(p)?.asImageBitmap() }
                        if (bmp != null) Image(bmp, null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                        Spacer(Modifier.width(10.dp))
                    }
                    SecondaryButton(if (p == null) "Choose photo" else "Change", TxIcons.Photo) {
                        photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    if (p != null) {
                        Spacer(Modifier.width(8.dp))
                        SecondaryButton("Remove") { TxSettings.changeCustom(photo = null) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCard() {
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(72.dp)
                    .glow(20.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(Tx.Cyan, Tx.CyanDark))),
                contentAlignment = Alignment.Center,
            ) { Icon(TxIcons.Note, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("PREVIEW", color = Tx.Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                Text(PlayerController.current?.title ?: "Your song", color = Tx.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(PlayerController.current?.artist ?: "Artist", color = Tx.Muted, fontSize = 13.sp, maxLines = 1)
            }
            Box(
                Modifier
                    .size(52.dp)
                    .glow(14.dp, CircleShape)
                    .background(Tx.Cyan, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(TxIcons.Pause, null, tint = Tx.OnCyan) }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(6.dp).background(Tx.Border, RoundedCornerShape(3.dp))) {
            Box(Modifier.fillMaxWidth(0.42f).height(6.dp).background(Tx.Cyan, RoundedCornerShape(3.dp)))
        }
    }
}

/** Album Art theme: pick a bright colour out of the playing song's cover. */
@Composable
fun AutoAccentEffect() {
    val context = LocalContext.current
    val song = PlayerController.current
    LaunchedEffect(song?.key, TxSettings.theme) {
        if (TxSettings.theme != Themes.AUTO || song == null) return@LaunchedEffect
        val color = withContext(Dispatchers.Default) {
            try {
                val bmp = loadArtBitmap(context, song, 160) ?: return@withContext null
                val p = Palette.from(bmp).generate()
                val rgb = p.vibrantSwatch?.rgb ?: p.lightVibrantSwatch?.rgb ?: p.dominantSwatch?.rgb ?: return@withContext null
                var c = Color(rgb)
                // Keep it bright enough to read on a dark background.
                if (c.luminanceSafe() < 0.25f) c = lerp(c, Color.White, 0.35f)
                c
            } catch (e: Exception) {
                null
            }
        }
        Themes.autoAccent = color
    }
}

private fun Color.luminanceSafe(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
