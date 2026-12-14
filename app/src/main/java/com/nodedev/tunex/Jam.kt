package com.nodedev.tunex

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.concurrent.thread
import kotlin.math.abs

/** The music service's own player, so Jam keeps working with the app in the background. */
object ServicePlayer {
    @Volatile
    var player: Player? = null
}

data class JamMember(val lastSeen: Long, val drift: Long)
data class FoundJam(val code: String, val base: String, val name: String)

object Jam {
    enum class Role { None, Host, Guest }

    private const val HTTP_PORT = 47800
    private const val BEACON_PORT = 47801

    var role by mutableStateOf(Role.None)
        private set
    var code by mutableStateOf("")
        private set
    var hostUrl by mutableStateOf<String?>(null)
        private set
    val members = mutableStateMapOf<String, JamMember>()

    var guestStatus by mutableStateOf("")
        private set
    var guestDrift by mutableLongStateOf(0L)
        private set
    var guestHostName by mutableStateOf("")
        private set

    // ---------------- host ----------------

    private class Snapshot(
        val key: String, val uri: Uri?, val title: String, val artist: String,
        val durationMs: Long, val positionMs: Long, val hostTime: Long, val playing: Boolean,
    )

    @Volatile
    private var snap = Snapshot("", null, "", "", 0, 0, 0, false)
    private var server: ServerSocket? = null
    private var beacon: DatagramSocket? = null
    private val main = Handler(Looper.getMainLooper())
    private var appContext: Context? = null

    private val snapTask = object : Runnable {
        override fun run() {
            if (role != Role.Host) return
            val p = ServicePlayer.player
            val key = p?.currentMediaItem?.mediaId ?: ""
            val song = Library.raw?.firstOrNull { it.key == key }
            val md = p?.currentMediaItem?.mediaMetadata
            snap = Snapshot(
                key = key,
                uri = song?.uri ?: if (key.startsWith("content:")) Uri.parse(key) else null,
                title = song?.title ?: md?.title?.toString() ?: "",
                artist = song?.artist ?: md?.artist?.toString() ?: "",
                durationMs = song?.durationMs ?: (p?.duration ?: 0L).coerceAtLeast(0L),
                positionMs = p?.currentPosition ?: 0L,
                hostTime = System.currentTimeMillis(),
                playing = p?.isPlaying == true,
            )
            // Forget guests that left.
            val now = System.currentTimeMillis()
            members.keys.filter { now - (members[it]?.lastSeen ?: 0L) > 8000 }.forEach { members.remove(it) }
            main.postDelayed(this, 200)
        }
    }

    fun startHost(context: Context) {
        if (role != Role.None) return
        appContext = context.applicationContext
        code = (1000..9999).random().toString()
        var srv: ServerSocket? = null
        var port = HTTP_PORT
        for (p in HTTP_PORT until HTTP_PORT + 10) {
            try {
                srv = ServerSocket(p)
                port = p
                break
            } catch (_: Exception) {
            }
        }
        if (srv == null) {
            toast(context, "Couldn't start the jam (network busy)")
            return
        }
        server = srv
        val ip = localIp()
        hostUrl = if (ip != null) "http://$ip:$port" else null
        role = Role.Host
        members.clear()
        main.post(snapTask)
        thread(name = "jam-server", isDaemon = true) {
            while (role == Role.Host) {
                val s = try {
                    srv.accept()
                } catch (_: Exception) {
                    break
                }
                thread(isDaemon = true) { handle(s) }
            }
        }
        thread(name = "jam-beacon", isDaemon = true) {
            try {
                val sock = DatagramSocket().apply { broadcast = true }
                beacon = sock
                val msg = "TUNEXJAM|$code|$port|${Build.MODEL}".toByteArray()
                while (role == Role.Host) {
                    for (addr in broadcastAddresses()) {
                        try {
                            sock.send(DatagramPacket(msg, msg.size, addr, BEACON_PORT))
                        } catch (_: Exception) {
                        }
                    }
                    Thread.sleep(1000)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun stopHost() {
        role = Role.None
        try { server?.close() } catch (_: Exception) {}
        try { beacon?.close() } catch (_: Exception) {}
        server = null
        beacon = null
        members.clear()
        hostUrl = null
    }

    val qrText: String? get() = hostUrl?.let { "TUNEXJAM|$it|$code" }

    private fun handle(s: Socket) {
        try {
            s.soTimeout = 15000
            val input = BufferedReader(InputStreamReader(s.getInputStream()))
            val requestLine = input.readLine() ?: return
            val headers = HashMap<String, String>()
            while (true) {
                val line = input.readLine() ?: break
                if (line.isEmpty()) break
                val i = line.indexOf(':')
                if (i > 0) headers[line.substring(0, i).trim().lowercase()] = line.substring(i + 1).trim()
            }
            val target = requestLine.split(" ").getOrNull(1) ?: "/"
            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
                URLDecoder.decode(it.substringBefore('='), "UTF-8") to URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }
            val out = s.getOutputStream()
            if (query["code"] != code) {
                respond(out, 403, "text/plain", "wrong code".toByteArray())
                return
            }
            when (path) {
                "/jam/state" -> {
                    val name = query["name"]
                    if (!name.isNullOrBlank()) {
                        val drift = query["drift"]?.toLongOrNull() ?: 0L
                        main.post { members[name] = JamMember(System.currentTimeMillis(), drift) }
                    }
                    val sn = snap
                    val j = JSONObject().apply {
                        put("key", sn.key)
                        put("title", sn.title)
                        put("artist", sn.artist)
                        put("duration", sn.durationMs)
                        put("position", sn.positionMs)
                        put("hostTime", sn.hostTime)
                        put("now", System.currentTimeMillis())
                        put("playing", sn.playing)
                        put("host", Build.MODEL)
                    }
                    respond(out, 200, "application/json", j.toString().toByteArray())
                }
                "/jam/audio" -> serveAudio(out, query["k"], headers["range"])
                "/jam/art" -> {
                    val ctx = appContext
                    val sn = snap
                    val song = Library.raw?.firstOrNull { it.key == query["k"] }
                    val bmp = if (ctx != null && song != null && song.key == sn.key) loadArtBitmap(ctx, song, 512) else null
                    if (bmp == null) respond(out, 404, "text/plain", ByteArray(0))
                    else {
                        val bo = ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 85, bo)
                        respond(out, 200, "image/jpeg", bo.toByteArray())
                    }
                }
                else -> respond(out, 404, "text/plain", "not found".toByteArray())
            }
        } catch (_: Exception) {
        } finally {
            try { s.close() } catch (_: Exception) {}
        }
    }

    private fun respond(out: OutputStream, status: Int, type: String, body: ByteArray) {
        val reason = when (status) { 200 -> "OK"; 206 -> "Partial Content"; 403 -> "Forbidden"; else -> "Not Found" }
        out.write("HTTP/1.1 $status $reason\r\nContent-Type: $type\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(body)
        out.flush()
    }

    /** Sends the playing song to a guest (with seeking support). Only the current song is shared. */
    private fun serveAudio(out: OutputStream, key: String?, range: String?) {
        val ctx = appContext ?: return respond(out, 404, "text/plain", ByteArray(0))
        val sn = snap
        val uri = sn.uri
        if (key == null || key != sn.key || uri == null) return respond(out, 404, "text/plain", ByteArray(0))
        val resolver = ctx.contentResolver
        val size = try {
            resolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
        } catch (_: Exception) {
            -1L
        }
        if (size <= 0) return respond(out, 404, "text/plain", ByteArray(0))
        val type = resolver.getType(uri) ?: "audio/mpeg"
        var start = 0L
        var end = size - 1
        val m = range?.let { Regex("""bytes=(\d*)-(\d*)""").find(it) }
        if (m != null) {
            m.groupValues[1].toLongOrNull()?.let { start = it }
            m.groupValues[2].toLongOrNull()?.let { end = minOf(it, size - 1) }
        }
        val length = end - start + 1
        val head = if (m != null) {
            "HTTP/1.1 206 Partial Content\r\nContent-Range: bytes $start-$end/$size\r\n"
        } else "HTTP/1.1 200 OK\r\n"
        out.write((head + "Content-Type: $type\r\nAccept-Ranges: bytes\r\nContent-Length: $length\r\nConnection: close\r\n\r\n").toByteArray())
        resolver.openInputStream(uri)?.use { inp ->
            var skipped = 0L
            while (skipped < start) {
                val n = inp.skip(start - skipped)
                if (n <= 0) break
                skipped += n
            }
            val buf = ByteArray(64 * 1024)
            var left = length
            while (left > 0) {
                val n = inp.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n <= 0) break
                out.write(buf, 0, n)
                left -= n
            }
        }
        out.flush()
    }

    // ---------------- guest ----------------

    private var guestJob: Job? = null
    private var base = ""
    private var guestCode = ""
    private var currentKey = ""
    private val offsets = ArrayDeque<Pair<Long, Long>>() // rtt, offset

    fun join(context: Context, baseUrl: String, joinCode: String) {
        leave()
        base = baseUrl.trimEnd('/')
        guestCode = joinCode
        currentKey = ""
        offsets.clear()
        role = Role.Guest
        guestStatus = "Connecting…"
        val app = context.applicationContext
        guestJob = appScope.launch(Dispatchers.IO) {
            var failures = 0
            while (isActive && role == Role.Guest) {
                val t0 = System.currentTimeMillis()
                val text = httpGet(
                    "$base/jam/state?code=$guestCode&name=" + URLEncoder.encode(Build.MODEL, "UTF-8") + "&drift=$guestDrift",
                )
                val t1 = System.currentTimeMillis()
                if (text == null) {
                    failures++
                    withContext(Dispatchers.Main) {
                        guestStatus = if (failures > 5) "Lost the host — are you on the same Wi-Fi/hotspot?" else "Reconnecting…"
                    }
                    delay(1000)
                    continue
                }
                failures = 0
                try {
                    val j = JSONObject(text)
                    // Clock sync: keep the reading with the fastest round trip.
                    val rtt = t1 - t0
                    offsets.addLast(rtt to (j.getLong("now") - (t0 + t1) / 2))
                    if (offsets.size > 15) offsets.removeFirst()
                    val offset = offsets.minByOrNull { it.first }!!.second
                    withContext(Dispatchers.Main) { apply(app, j, offset) }
                } catch (_: Exception) {
                }
                delay(700)
            }
        }
    }

    fun leave() {
        if (role == Role.Guest) {
            ServicePlayer.player?.let {
                it.pause()
                setRate(it, 1f)
            }
        }
        driftHistory.clear()
        guestJob?.cancel()
        guestJob = null
        if (role == Role.Guest) role = Role.None
        guestStatus = ""
    }

    private fun apply(context: Context, j: JSONObject, offset: Long) {
        if (role != Role.Guest) return
        guestHostName = j.optString("host")
        val key = j.optString("key")
        val playing = j.optBoolean("playing")
        if (key.isBlank()) {
            guestStatus = "Waiting for the host to play a song"
            ServicePlayer.player?.pause()
            return
        }
        if (key != currentKey) {
            currentKey = key
            driftHistory.clear()
            lastSeekAt = 0L
            val enc = URLEncoder.encode(key, "UTF-8")
            val song = Song(
                id = -2L,
                title = j.optString("title").ifBlank { "Jam" },
                artist = j.optString("artist"),
                album = "Jam with ${j.optString("host")}",
                albumId = 0L,
                durationMs = j.optLong("duration"),
                uri = Uri.parse("$base/jam/audio?code=$guestCode&k=$enc"),
                folder = "Jam",
                dateAdded = 0L,
                fromAddedFolder = true,
            )
            PlayerController.playList(context, listOf(song), 0, "Jam")
            guestStatus = "Loading the song…"
            return
        }
        val p = ServicePlayer.player ?: return
        if (p.playbackState != Player.STATE_READY) {
            guestStatus = "Loading the song…"
            if (playing) p.play()
            return
        }
        val hostNow = System.currentTimeMillis() + offset
        val expected = if (playing) j.getLong("position") + (hostNow - j.getLong("hostTime")) else j.getLong("position")
        val now = SystemClock.elapsedRealtime()

        if (!playing) {
            if (p.isPlaying) p.pause()
            setRate(p, 1f)
            if (abs(p.currentPosition - expected) > 800 && now - lastSeekAt > 1500) {
                p.seekTo(expected.coerceAtLeast(0))
                lastSeekAt = now
                driftHistory.clear()
            }
            guestStatus = "Paused by ${j.optString("host")}"
            return
        }
        if (!p.isPlaying) p.play()
        // Right after a jump the position isn't reliable yet: let it settle.
        if (now - lastSeekAt < 2500) {
            guestStatus = "Syncing…"
            return
        }

        // Smooth out Wi-Fi hiccups: use the middle of the last few readings.
        driftHistory.addLast(p.currentPosition - expected)
        while (driftHistory.size > 5) driftHistory.removeFirst()
        val drift = driftHistory.sorted()[driftHistory.size / 2]
        guestDrift = drift
        val ad = abs(drift)

        when {
            // Way off (new song, long hiccup): jump once, a bit ahead to cover loading time.
            ad > 1000 -> {
                setRate(p, 1f)
                p.seekTo((expected + 300).coerceAtLeast(0))
                lastSeekAt = now
                driftHistory.clear()
            }
            // Small gap: play a touch faster/slower until it closes — no cut in the sound.
            ad > 40 || (rate != 1f && ad > 15) -> {
                val step = if (ad > 300) 0.05f else 0.02f
                setRate(p, if (drift > 0) 1f - step else 1f + step)
            }
            else -> setRate(p, 1f)
        }
        guestStatus = if (ad <= 60) "In sync with ${j.optString("host")}" else "Syncing…"
    }

    private val driftHistory = ArrayDeque<Long>()
    private var lastSeekAt = 0L
    private var rate = 1f

    private fun setRate(p: Player, r: Float) {
        if (r == rate) return
        rate = r
        // Pitch stays at 1, so speeding up/slowing down slightly isn't heard.
        p.playbackParameters = androidx.media3.common.PlaybackParameters(r, 1f)
    }

    // ---------------- discovery ----------------

    /** Listens for jams nearby for [ms] milliseconds. */
    fun discover(context: Context, ms: Long): List<FoundJam> {
        val found = LinkedHashMap<String, FoundJam>()
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("tunex-jam").apply { setReferenceCounted(false) }
        var sock: DatagramSocket? = null
        try {
            lock.acquire()
            sock = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                soTimeout = 500
                bind(java.net.InetSocketAddress(BEACON_PORT))
            }
            val until = System.currentTimeMillis() + ms
            val buf = ByteArray(512)
            while (System.currentTimeMillis() < until) {
                val pkt = DatagramPacket(buf, buf.size)
                try {
                    sock.receive(pkt)
                } catch (_: Exception) {
                    continue
                }
                val parts = String(pkt.data, 0, pkt.length).split('|')
                if (parts.size >= 4 && parts[0] == "TUNEXJAM") {
                    val ip = pkt.address.hostAddress ?: continue
                    found[parts[1]] = FoundJam(parts[1], "http://$ip:${parts[2]}", parts[3])
                }
            }
        } catch (_: Exception) {
        } finally {
            sock?.close()
            try { lock.release() } catch (_: Exception) {}
        }
        return found.values.toList()
    }

    // ---------------- network helpers ----------------

    fun localIp(): String? = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .sortedBy { if (it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("swlan")) 0 else 1 }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    } catch (_: Exception) {
        null
    }

    private fun broadcastAddresses(): List<InetAddress> {
        val list = mutableListOf<InetAddress>()
        try {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.forEach { ni ->
                ni.interfaceAddresses.mapNotNullTo(list) { it.broadcast }
            }
        } catch (_: Exception) {
        }
        try {
            list += InetAddress.getByName("255.255.255.255")
        } catch (_: Exception) {
        }
        return list.distinct()
    }

    private fun httpGet(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 2500
        c.readTimeout = 2500
        if (c.responseCode == 200) c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) } else null
    } catch (_: Exception) {
        null
    }
}

// =====================================================================
// Jam screen
// =====================================================================

@Composable
fun JamScreen() {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(if (Jam.role == Jam.Role.Guest) 1 else 0) }
    Column(Modifier.fillMaxSize()) {
        BackHeader("Jam Mode", "Phones nearby play together · no internet needed")
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Host a jam") }, colors = txChipColors(), enabled = Jam.role != Jam.Role.Guest)
            FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Join a jam") }, colors = txChipColors(), enabled = Jam.role != Jam.Role.Host)
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (tab == 0) HostPanel(context) else JoinPanel(context)
        }
    }
}

@Composable
private fun Radar(code: String) {
    val t = rememberInfiniteTransition(label = "radar")
    val s by t.animateFloat(0.5f, 1.4f, infiniteRepeatable(tween(2200), RepeatMode.Restart), label = "s")
    Box(Modifier.fillMaxWidth().height(210.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(170.dp)
                .scale(s)
                .border(2.dp, Tx.Cyan.copy(alpha = (1.4f - s).coerceIn(0f, 1f)), CircleShape)
        )
        Column(
            Modifier
                .size(112.dp)
                .glow(24.dp, CircleShape)
                .background(Tx.Surface, CircleShape)
                .border(2.dp, Tx.Cyan, CircleShape),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("JAM CODE", color = Tx.Muted, fontSize = 11.sp, letterSpacing = 1.sp)
            Text(code, color = Tx.Cyan, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
        }
    }
}

@Composable
private fun HostPanel(context: Context) {
    var showQr by remember { mutableStateOf(false) }
    if (Jam.role != Jam.Role.Host) {
        Card {
            Text("Start a jam", color = Tx.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(
                "1. Turn on your phone's hotspot (or be on the same Wi-Fi as your friends).\n" +
                    "2. Start the jam and play any song.\n" +
                    "3. Friends open TUNEX → Jam Mode → Join and scan your QR or type the code.\n\n" +
                    "Your friends don't need the song — TUNEX sends it to them over your hotspot.",
                color = Tx.Muted, fontSize = 14.sp,
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton("Start jam", TxIcons.Play) { Jam.startHost(context) }
        }
        return
    }
    Radar(Jam.code)
    val song = PlayerController.current
    Card {
        Text(song?.title ?: "Play a song to start the jam", color = Tx.Text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        val inSync = Jam.members.values.count { abs(it.drift) <= 150 }
        Text(
            "Playing on ${Jam.members.size + 1} phones · $inSync in sync",
            color = Color(0xFF1EE3A0), fontSize = 13.sp,
        )
    }
    Card {
        Text("Phones in this jam", color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("You (host)", color = Tx.Text, fontSize = 14.sp)
        if (Jam.members.isEmpty()) Text("Waiting for friends to join…", color = Tx.Muted, fontSize = 13.sp)
        Jam.members.forEach { (name, m) ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
                Text(name, color = Tx.Text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(if (abs(m.drift) <= 150) "In sync" else "Syncing…", color = Tx.Muted, fontSize = 12.sp)
            }
        }
        if (Jam.hostUrl == null) {
            Text("No Wi-Fi/hotspot found — friends can't reach you yet.", color = Color(0xFFFF6B83), fontSize = 12.sp)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PrimaryButton("Show QR", TxIcons.Qr) { showQr = true }
        SecondaryButton("End jam") { Jam.stopHost() }
    }
    if (showQr) {
        val qr = Jam.qrText
        val bmp = remember(qr) {
            try {
                qr?.let { BarcodeEncoder().encodeBitmap(it, BarcodeFormat.QR_CODE, 640, 640) }
            } catch (_: Exception) {
                null
            }
        }
        AlertDialog(
            onDismissRequest = { showQr = false },
            containerColor = Tx.Surface,
            title = { Text("Scan to join · code ${Jam.code}", color = Tx.Text) },
            text = {
                if (bmp != null) Image(
                    bmp.asImageBitmap(), "Jam QR",
                    modifier = Modifier.size(260.dp).background(Color.White, RoundedCornerShape(12.dp)).padding(8.dp),
                ) else Text("Turn on your hotspot or Wi-Fi first.", color = Tx.Muted)
            },
            confirmButton = { TextButton(onClick = { showQr = false }) { Text("Done", color = Tx.Cyan) } },
        )
    }
}

@Composable
private fun JoinPanel(context: Context) {
    val found = remember { mutableStateListOf<FoundJam>() }
    var scanning by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    val scanner = androidx.activity.compose.rememberLauncherForActivityResult(ScanContract()) { r ->
        val parts = r.contents?.split('|') ?: return@rememberLauncherForActivityResult
        if (parts.size >= 3 && parts[0] == "TUNEXJAM") Jam.join(context, parts[1], parts[2])
        else toast(context, "That QR isn't a TUNEX jam")
    }
    LaunchedEffect(Jam.role) {
        while (Jam.role == Jam.Role.None) {
            scanning = true
            val list = withContext(Dispatchers.IO) { Jam.discover(context, 3000) }
            found.clear()
            found.addAll(list)
            scanning = false
            delay(1500)
        }
    }
    if (Jam.role == Jam.Role.Guest) {
        Radar("♪")
        Card {
            Text(PlayerController.current?.title ?: "Jam", color = Tx.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(Jam.guestStatus, color = Color(0xFF1EE3A0), fontSize = 13.sp)
            Text("The host controls the music.", color = Tx.Muted, fontSize = 12.sp)
        }
        SecondaryButton("Leave jam") { Jam.leave() }
        return
    }
    Card {
        Text("Join a friend's jam", color = Tx.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("Connect to the host's hotspot (or the same Wi-Fi) first.", color = Tx.Muted, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        PrimaryButton("Scan host's QR", TxIcons.Qr) {
            scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Scan the jam QR").setBeepEnabled(false))
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = codeInput,
                onValueChange = { v -> codeInput = v.filter { it.isDigit() }.take(4) },
                placeholder = { Text("4-digit code", color = Tx.Muted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = txFieldColors(),
                modifier = Modifier.width(150.dp),
            )
            Spacer(Modifier.width(10.dp))
            SecondaryButton("Join") {
                val match = found.firstOrNull { it.code == codeInput }
                if (match != null) Jam.join(context, match.base, match.code)
                else toast(context, "No jam with code $codeInput found nearby yet — try the QR")
            }
        }
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Jams nearby", color = Tx.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (scanning) Text("Looking…", color = Tx.Muted, fontSize = 12.sp)
        }
        if (found.isEmpty()) Text("None found yet.", color = Tx.Muted, fontSize = 13.sp)
        found.forEach { j ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { Jam.join(context, j.base, j.code) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(j.name, color = Tx.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text("code ${j.code}", color = Tx.Cyan, fontSize = 13.sp, textAlign = TextAlign.End)
            }
        }
    }
}
