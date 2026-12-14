package com.nodedev.tunex

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

data class TxTheme(
    val name: String,
    val bg: Color,
    val surface: Color,
    val border: Color,
    val accent: Color,
    val accent2: Color,
    val text: Color = Color(0xFFEAF6FF),
    val muted: Color = Color(0xFF8FA3B8),
    val light: Boolean = false,
) {
    val onAccent: Color get() = if (accent.luminance() > 0.45f) Color(0xFF03111A) else Color.White
}

object Themes {
    val list = listOf(
        TxTheme("Neon Blue", Color(0xFF05070B), Color(0xFF0D1420), Color(0xFF1B2A3D), Color(0xFF19C3FF), Color(0xFF0A3D8F)),
        TxTheme("Crimson Pulse", Color(0xFF0A0507), Color(0xFF1A0D12), Color(0xFF3A1B24), Color(0xFFFF3B5C), Color(0xFF5C0A1C), muted = Color(0xFFB39AA2)),
        TxTheme("Emerald Wave", Color(0xFF040A08), Color(0xFF0B1A15), Color(0xFF183A2E), Color(0xFF1EE3A0), Color(0xFF064A35), muted = Color(0xFF93B3A7)),
        TxTheme("Violet Night", Color(0xFF07050C), Color(0xFF130D22), Color(0xFF2A1F45), Color(0xFFA47BFF), Color(0xFF2A1060), muted = Color(0xFFA99BC4)),
        TxTheme("Sunset Gold", Color(0xFF0A0704), Color(0xFF1C140B), Color(0xFF3D2C16), Color(0xFFFFB020), Color(0xFF7A2E00), muted = Color(0xFFB8A58C)),
        TxTheme("Pink Neon", Color(0xFF0B050A), Color(0xFF1E0D1B), Color(0xFF40193A), Color(0xFFFF4FC3), Color(0xFF3D0B5C), muted = Color(0xFFB79AB2)),
        TxTheme(
            "Arctic Light", Color(0xFFF2F6FA), Color(0xFFFFFFFF), Color(0xFFD6E0EA), Color(0xFF0A7FC2), Color(0xFF9FDCFF),
            text = Color(0xFF0B1726), muted = Color(0xFF51637A), light = true,
        ),
    )
    const val AUTO = "Album Art (auto)"
    const val CUSTOM = "Custom"

    /** Backgrounds offered in the custom theme maker. */
    val customBackgrounds = listOf(
        Triple("Black", Color(0xFF05070B), Color(0xFF0D1420)),
        Triple("Midnight", Color(0xFF060A16), Color(0xFF101A30)),
        Triple("Deep purple", Color(0xFF0A0614), Color(0xFF1A1030)),
        Triple("Forest", Color(0xFF050B08), Color(0xFF0F1D17)),
        Triple("Wine", Color(0xFF0E0507), Color(0xFF221016)),
    )

    /** Colour picked from the playing song's cover (Album Art theme). */
    var autoAccent by mutableStateOf<Color?>(null)

    val current: TxTheme
        get() {
            val name = TxSettings.theme
            list.firstOrNull { it.name == name }?.let { return it }
            val base = list[0]
            return when (name) {
                AUTO -> {
                    val a = autoAccent ?: base.accent
                    base.copy(name = AUTO, accent = a, accent2 = lerp(a, Color.Black, 0.65f), border = lerp(a, base.bg, 0.8f))
                }
                CUSTOM -> {
                    val a = Color(TxSettings.customAccent)
                    val bg = customBackgrounds.firstOrNull { it.first == TxSettings.customBackground } ?: customBackgrounds[0]
                    base.copy(name = CUSTOM, bg = bg.second, surface = bg.third, accent = a, accent2 = lerp(a, Color.Black, 0.65f), border = lerp(a, bg.second, 0.8f))
                }
                else -> base
            }
        }
}

/** The app's colours. They follow the theme the user picked. */
object Tx {
    val Bg: Color get() = Themes.current.bg
    val Surface: Color get() = Themes.current.surface
    val Border: Color get() = Themes.current.border
    val Cyan: Color get() = Themes.current.accent
    val CyanDark: Color get() = Themes.current.accent2
    val OnCyan: Color get() = Themes.current.onAccent
    val Text: Color get() = Themes.current.text
    val Muted: Color get() = Themes.current.muted
}

/** Neon glow that follows the "Glow effects" setting. */
fun Modifier.glow(elevation: Dp, shape: Shape): Modifier =
    if (TxSettings.glow) this.shadow(elevation, shape, ambientColor = Tx.Cyan, spotColor = Tx.Cyan) else this

@Composable
fun TunexTheme(content: @Composable () -> Unit) {
    val t = Themes.current
    MaterialTheme(
        colorScheme = if (t.light) lightColorScheme(
            primary = t.accent, onPrimary = t.onAccent, background = t.bg, onBackground = t.text,
            surface = t.surface, onSurface = t.text, surfaceContainerLow = t.surface, surfaceContainer = t.surface,
        ) else darkColorScheme(
            primary = t.accent, onPrimary = t.onAccent, background = t.bg, onBackground = t.text,
            surface = t.surface, onSurface = t.text, surfaceContainerLow = t.surface, surfaceContainer = t.surface,
        ),
        content = content,
    )
}

/** Small icon set drawn from path data, so the app doesn't need the big icon library. */
object TxIcons {
    private fun icon(name: String, path: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(pathData = addPathNodes(path), fill = SolidColor(Color.Black))
            .build()

    val Play = icon("play", "M8 5v14l11-7z")
    val Pause = icon("pause", "M6 19h4V5H6v14zm8-14v14h4V5h-4z")
    val Next = icon("next", "M6 18l8.5-6L6 6v12zM16 6v12h2V6h-2z")
    val Previous = icon("previous", "M6 6h2v12H6zm3.5 6l8.5 6V6z")
    val Shuffle = icon(
        "shuffle",
        "M10.59 9.17L5.41 4 4 5.41l5.17 5.17 1.42-1.41zM14.5 4l2.04 2.04L4 18.59 5.41 20 17.96 7.46 20 9.5V4h-5.5zm.33 9.41l-1.41 1.41 3.13 3.13L14.5 20H20v-5.5l-2.04 2.04-3.13-3.13z"
    )
    val Note = icon(
        "note",
        "M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"
    )
    val Search = icon(
        "search",
        "M15.5 14h-.79l-.28-.27C15.41 12.59 16 11.11 16 9.5 16 5.91 13.09 3 9.5 3S3 5.91 3 9.5 5.91 16 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z"
    )
    val Repeat = icon("repeat", "M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z")
    val RepeatOne = icon(
        "repeat_one",
        "M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4zm-4-2V9h-1l-2 1v1h1.5v4H13z"
    )
    val Queue = icon(
        "queue",
        "M15 6H3v2h12V6zm0 4H3v2h12v-2zM3 16h8v-2H3v2zM17 6v8.18c-.31-.11-.65-.18-1-.18-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3V8h3V6h-5z"
    )
    val Speed = icon(
        "speed",
        "M20.38 8.57l-1.23 1.85a8 8 0 0 1-.22 7.58H5.07A8 8 0 0 1 15.58 6.85l1.85-1.23A10 10 0 0 0 3.35 19a2 2 0 0 0 1.72 1h13.85a2 2 0 0 0 1.74-1 10 10 0 0 0-.27-10.44zm-9.79 6.84a2 2 0 0 0 2.83 0l5.66-8.49-8.49 5.66a2 2 0 0 0 0 2.83z"
    )
    val Lock = icon(
        "lock",
        "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z"
    )
    val More = icon(
        "more",
        "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z"
    )
    val Down = icon("down", "M16.59 8.59L12 13.17 7.41 8.59 6 10l6 6 6-6z")
    val Bars = icon("bars", "M7 18h2V6H7v12zm4 4h2V2h-2v20zm-8-8h2v-4H3v4zm12 4h2V6h-2v12zm4-8v4h2v-4h-2z")
    val Heart = icon(
        "heart",
        "M12 21.35l-1.45-1.32C5.4 15.36 2 12.28 2 8.5 2 5.42 4.42 3 7.5 3c1.74 0 3.41.81 4.5 2.09C13.09 3.81 14.76 3 16.5 3 19.58 3 22 5.42 22 8.5c0 3.78-3.4 6.86-8.55 11.54L12 21.35z"
    )
    val HeartOutline = icon(
        "heart_outline",
        "M16.5 3c-1.74 0-3.41.81-4.5 2.09C10.91 3.81 9.24 3 7.5 3 4.42 3 2 5.42 2 8.5c0 3.78 3.4 6.86 8.55 11.54L12 21.35l1.45-1.32C18.6 15.36 22 12.28 22 8.5 22 5.42 19.58 3 16.5 3zm-4.4 15.55l-.1.1-.1-.1C7.14 14.24 4 11.39 4 8.5 4 6.5 5.5 5 7.5 5c1.54 0 3.04.99 3.57 2.36h1.87C13.46 5.99 14.96 5 16.5 5c2 0 3.5 1.5 3.5 3.5 0 2.89-3.14 5.74-7.9 10.05z"
    )
    val Sliders = icon(
        "sliders",
        "M3 17v2h6v-2H3zM3 5v2h10V5H3zm10 16v-2h8v-2h-8v-2h-2v6h2zM7 9v2H3v2h4v2h2V9H7zm14 4v-2H11v2h10zm-6-4h2V7h4V5h-4V3h-2v6z"
    )
    val Back = icon("back", "M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z")
    val Folder = icon(
        "folder",
        "M10 4H4c-1.1 0-1.99.9-1.99 2L2 18c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V8c0-1.1-.9-2-2-2h-8l-2-2z"
    )
    val Plus = icon("plus", "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val Edit = icon(
        "edit",
        "M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04c.39-.39.39-1.02 0-1.41l-2.34-2.34c-.39-.39-1.02-.39-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z"
    )
    val Timer = icon(
        "timer",
        "M15 1H9v2h6V1zm-4 13h2V8h-2v6zm8.03-6.61l1.42-1.42c-.43-.51-.9-.99-1.41-1.41l-1.42 1.42C16.07 4.74 14.12 4 12 4c-4.97 0-9 4.03-9 9s4.02 9 9 9 9-4.03 9-9c0-2.12-.74-4.07-1.97-5.61zM12 20c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z"
    )
    val Qr = icon(
        "qr",
        "M3 11h8V3H3v8zm2-6h4v4H5V5zM3 21h8v-8H3v8zm2-6h4v4H5v-4zM13 3v8h8V3h-8zm6 6h-4V5h4v4zM13 13h2v2h-2zM15 15h2v2h-2zM13 17h2v2h-2zM17 17h2v2h-2zM19 19h2v2h-2zM15 19h2v2h-2zM17 13h2v2h-2zM19 15h2v2h-2z"
    )
    val Trash = icon("trash", "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z")
    val Scissors = icon(
        "scissors",
        "M9.64 7.64c.23-.5.36-1.05.36-1.64 0-2.21-1.79-4-4-4S2 3.79 2 6s1.79 4 4 4c.59 0 1.14-.13 1.64-.36L10 12l-2.36 2.36C7.14 14.13 6.59 14 6 14c-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4c0-.59-.13-1.14-.36-1.64L12 14l7 7h3v-1L9.64 7.64zM6 8c-1.1 0-2-.89-2-2s.9-2 2-2 2 .89 2 2-.9 2-2 2zm0 12c-1.1 0-2-.89-2-2s.9-2 2-2 2 .89 2 2-.9 2-2 2zm6-7.5c-.28 0-.5-.22-.5-.5s.22-.5.5-.5.5.22.5.5-.22.5-.5.5zM19 3l-6 6 2 2 7-7V3z"
    )
    val Bookmark = icon("bookmark", "M17 3H7c-1.1 0-1.99.9-1.99 2L5 21l7-3 7 3V5c0-1.1-.9-2-2-2z")
    val Person = icon(
        "person",
        "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z"
    )
    val Album = icon(
        "album",
        "M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm0 14.5c-2.49 0-4.5-2.01-4.5-4.5S9.51 7.5 12 7.5s4.5 2.01 4.5 4.5-2.01 4.5-4.5 4.5zm0-5.5c-.55 0-1 .45-1 1s.45 1 1 1 1-.45 1-1-.45-1-1-1z"
    )
    val Copy = icon(
        "copy",
        "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z"
    )
    val Refresh = icon(
        "refresh",
        "M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z"
    )
    val PlayNext = icon("play_next", "M19 9H2v2h17V9zm0-4H2v2h17V5zM2 15h13v-2H2v2zm15-2v6l5-3-5-3z")
    val Hide = icon(
        "hide",
        "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z"
    )
    val Photo = icon(
        "photo",
        "M21 19V5c0-1.1-.9-2-2-2H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2zM8.5 13.5l2.5 3.01L14.5 12l4.5 6H5l3.5-4.5z"
    )
    val Save = icon("save", "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z")
    val Home = icon("home", "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z")
    val Close = icon(
        "close",
        "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41 17.59 19 19 17.59 13.41 12z"
    )
}
