package com.nodedev.tunex

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * The few things TUNEX does online — only when the phone has internet, and only to fetch
 * lyrics, covers and update info. Everything it gets is saved for offline use.
 */
object Online {
    private const val UA = "TUNEX/1.0 (https://github.com/nodedevfivem/tunex)"

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun get(url: String): Pair<Int, ByteArray?> = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("User-Agent", UA)
        val code = c.responseCode
        code to (if (code == 200) c.inputStream.use { it.readBytes() } else null)
    } catch (e: Exception) {
        -1 to null
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // ---------------- lyrics (LRCLIB, free and open) ----------------

    /** Finds lyrics for [song] and saves them. Returns true if found. */
    suspend fun fetchLyrics(context: Context, song: Song): Boolean = withContext(Dispatchers.IO) {
        val artist = song.artist.takeIf { it != "Unknown artist" } ?: ""
        val tries = mutableListOf<String>()
        if (artist.isNotBlank()) {
            tries += "https://lrclib.net/api/get?track_name=${enc(song.title)}&artist_name=${enc(artist)}" +
                (if (song.album.isNotBlank()) "&album_name=${enc(song.album)}" else "") +
                "&duration=${song.durationMs / 1000}"
        }
        for (u in tries) {
            val (code, body) = get(u)
            if (code == 200 && body != null) {
                val j = JSONObject(body.toString(Charsets.UTF_8))
                val text = j.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
                    ?: j.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
                if (text != null && Lyrics.save(context, song, text)) return@withContext true
            }
        }
        // Search as a fallback; prefer results with timing and a close length.
        val (code, body) = get(
            "https://lrclib.net/api/search?track_name=${enc(song.title)}" + (if (artist.isNotBlank()) "&artist_name=${enc(artist)}" else ""),
        )
        if (code == 200 && body != null) {
            val arr = JSONArray(body.toString(Charsets.UTF_8))
            var best: JSONObject? = null
            var bestScore = Double.MAX_VALUE
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val d = kotlin.math.abs(o.optDouble("duration", 0.0) - song.durationMs / 1000.0)
                val score = d + (if (o.optString("syncedLyrics").isBlank() || o.isNull("syncedLyrics")) 30 else 0)
                if (score < bestScore) {
                    bestScore = score
                    best = o
                }
            }
            val b = best
            if (b != null && bestScore < 60) {
                val text = (if (!b.isNull("syncedLyrics")) b.optString("syncedLyrics") else null)?.takeIf { it.isNotBlank() }
                    ?: (if (!b.isNull("plainLyrics")) b.optString("plainLyrics") else null)?.takeIf { it.isNotBlank() }
                if (text != null && Lyrics.save(context, song, text)) return@withContext true
            }
        }
        false
    }

    // ---------------- covers (iTunes Search, free, no account) ----------------

    suspend fun fetchCover(context: Context, song: Song): Boolean = withContext(Dispatchers.IO) {
        val term = listOf(song.artist.takeIf { it != "Unknown artist" } ?: "", song.title).joinToString(" ").trim()
        val (code, body) = get("https://itunes.apple.com/search?term=${enc(term)}&entity=song&limit=5")
        if (code != 200 || body == null) return@withContext false
        val results = JSONObject(body.toString(Charsets.UTF_8)).optJSONArray("results") ?: return@withContext false
        var url: String? = null
        for (i in 0 until results.length()) {
            val o = results.getJSONObject(i)
            val sameTitle = o.optString("trackName").equals(song.title, true)
            val art = o.optString("artworkUrl100")
            if (art.isNotBlank() && (sameTitle || url == null)) {
                url = art
                if (sameTitle) break
            }
        }
        val big = url?.replace("100x100bb", "600x600bb") ?: return@withContext false
        val (c2, img) = get(big)
        if (c2 != 200 || img == null) return@withContext false
        val bmp = BitmapFactory.decodeByteArray(img, 0, img.size) ?: return@withContext false
        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        val f = File(dir, "online_${System.currentTimeMillis()}.jpg")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        withContext(Dispatchers.Main) {
            val e = Store.edits[song.key]
            Store.setEdit(song.key, TagEdit(e?.title, e?.artist, e?.album, f.absolutePath))
        }
        true
    }
}

/** "Find missing covers" for the whole library, in the background. */
object CoverFinder {
    var running by mutableStateOf(false)
        private set
    var done by mutableIntStateOf(0)
        private set
    var total by mutableIntStateOf(0)
        private set
    var found by mutableIntStateOf(0)
        private set

    fun start(context: Context) {
        if (running) return
        if (!Online.isOnline(context)) {
            toast(context, "Connect to the internet first")
            return
        }
        val app = context.applicationContext
        val all = Library.songs ?: return
        running = true
        done = 0
        found = 0
        total = 0
        appScope.launch {
            val missing = all.filter { Store.edits[it.key]?.cover == null && loadArtBitmap(app, it, 64) == null }
            withContext(Dispatchers.Main) { total = missing.size }
            for (s in missing) {
                if (!running) break
                val ok = try {
                    Online.fetchCover(app, s)
                } catch (_: Exception) {
                    false
                }
                withContext(Dispatchers.Main) {
                    done++
                    if (ok) found++
                }
                delay(3000) // be polite to the free service
            }
            withContext(Dispatchers.Main) {
                running = false
                toast(app, "Covers: found $found of $total")
            }
        }
    }

    fun stop() {
        running = false
    }
}

@Composable
fun CoverFinderBar() {
    if (!CoverFinder.running) return
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Finding covers… ${CoverFinder.done}/${CoverFinder.total} (${CoverFinder.found} found)",
                color = Tx.Text, fontSize = 13.sp, modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.TextButton(onClick = { CoverFinder.stop() }) { Text("Stop", color = Tx.Muted) }
        }
        LinearProgressIndicator(
            progress = { if (CoverFinder.total > 0) CoverFinder.done.toFloat() / CoverFinder.total else 0f },
            color = Tx.Cyan, trackColor = Tx.Border, modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------------- update checker (GitHub Releases) ----------------

object Updates {
    var latest by mutableStateOf<String?>(null)
        private set
    var url by mutableStateOf<String?>(null)
        private set
    var dismissed by mutableStateOf(false)

    fun currentVersion(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (_: Exception) {
        "0"
    }

    private fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }

    fun isNewer(remote: String, local: String): Boolean {
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Asks GitHub for the newest public release. [force] skips the once-a-day limit. */
    suspend fun check(context: Context, force: Boolean = false): Boolean {
        val prefs = context.getSharedPreferences("tunex_settings", Context.MODE_PRIVATE)
        val last = prefs.getLong("update_check", 0L)
        if (!force && System.currentTimeMillis() - last < 24 * 3600 * 1000L) return latest != null
        if (!Online.isOnline(context)) return false
        val result = withContext(Dispatchers.IO) {
            try {
                val c = URL("https://api.github.com/repos/nodedevfivem/tunex/releases/latest").openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("User-Agent", "TUNEX")
                if (c.responseCode != 200) null
                else JSONObject(c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) })
            } catch (_: Exception) {
                null
            }
        } ?: return false
        prefs.edit().putLong("update_check", System.currentTimeMillis()).apply()
        val tag = result.optString("tag_name").removePrefix("v")
        return if (tag.isNotBlank() && isNewer(tag, currentVersion(context))) {
            latest = tag
            url = result.optString("html_url")
            true
        } else {
            latest = null
            false
        }
    }
}

@Composable
fun UpdateBanner() {
    val context = LocalContext.current
    val v = Updates.latest ?: return
    if (Updates.dismissed) return
    Card {
        Text("TUNEX $v is out", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text("Download the new APK and open it to update. Your playlists and settings stay.", color = Tx.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Row {
            PrimaryButton("Download", TxIcons.Save) {
                Updates.url?.let { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it))) }
            }
            Spacer(Modifier.width(8.dp))
            SecondaryButton("Later") { Updates.dismissed = true }
        }
    }
}
