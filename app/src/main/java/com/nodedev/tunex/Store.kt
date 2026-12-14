package com.nodedev.tunex

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

data class Playlist(
    val id: String,
    val name: String,
    val isPrivate: Boolean,
    val songKeys: List<String>,
    val created: Long,
)

data class Memory(val note: String, val photo: String?, val date: Long)

data class TagEdit(val title: String?, val artist: String?, val album: String?, val cover: String?)

/** days: 1=Mon..7=Sun; empty = once. */
data class Alarm(
    val id: String,
    val hour: Int,
    val minute: Int,
    val days: Set<Int>,
    val songKey: String?,
    val enabled: Boolean,
)

/**
 * Everything TUNEX remembers, saved as one file on the phone (no account, no internet).
 * Shared by the app screens and the music service (same process).
 */
object Store {
    private var file: File? = null
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val saveTask = Runnable { writeNow() }

    var playlists by mutableStateOf(listOf<Playlist>())
        private set
    var favorites by mutableStateOf(setOf<String>())
        private set
    var playCounts by mutableStateOf(mapOf<String, Int>())
        private set
    var nightPlays by mutableStateOf(mapOf<String, Int>())
        private set
    var lastPlayed by mutableStateOf(mapOf<String, Long>())
        private set
    var memories by mutableStateOf(mapOf<String, Memory>())
        private set
    var edits by mutableStateOf(mapOf<String, TagEdit>())
        private set
    var hiddenFolders by mutableStateOf(setOf<String>())
        private set
    var addedFolders by mutableStateOf(listOf<String>())
        private set
    var pinHash by mutableStateOf<String?>(null)
        private set

    /** "2026-12" -> milliseconds listened that month. */
    var monthListen by mutableStateOf(mapOf<String, Long>())
        private set

    /** "2026-12" -> (song key -> ms). */
    var monthSongListen by mutableStateOf(mapOf<String, Map<String, Long>>())
        private set

    /** Where each long file (audiobook, podcast, mix) was left off. */
    var resumePos by mutableStateOf(mapOf<String, Long>())
        private set
    /** Measured tempo per song (for Workout mode). 0 = couldn't measure. */
    var bpm by mutableStateOf(mapOf<String, Int>())
        private set
    var alarms by mutableStateOf(listOf<Alarm>())
        private set
    /** Bluetooth names the user marked as "my car". */
    var cars by mutableStateOf(setOf<String>())
        private set
    var videokeBest by mutableStateOf(0)
        private set
    var lastQueue by mutableStateOf(listOf<String>())
        private set
    var lastIndex by mutableStateOf(0)
        private set
    var lastPosition by mutableStateOf(0L)
        private set
    var alarmUsed by mutableStateOf(false)
        private set
    var clipsMade by mutableStateOf(0)
        private set

    /** Private playlists are shown only after PIN/fingerprint, until the app closes. */
    var privateUnlocked by mutableStateOf(false)

    fun init(context: Context) {
        if (file != null) return
        val f = File(context.applicationContext.filesDir, "tunex_data.json")
        file = f
        if (!f.exists()) return
        try {
            val o = JSONObject(f.readText())
            playlists = o.optJSONArray("playlists").objects().map {
                Playlist(
                    id = it.getString("id"),
                    name = it.getString("name"),
                    isPrivate = it.optBoolean("private"),
                    songKeys = it.optJSONArray("songs").strings(),
                    created = it.optLong("created"),
                )
            }
            favorites = o.optJSONArray("favorites").strings().toSet()
            playCounts = o.optJSONObject("playCounts").intMap()
            nightPlays = o.optJSONObject("nightPlays").intMap()
            lastPlayed = o.optJSONObject("lastPlayed").longMap()
            memories = o.optJSONObject("memories")?.let { m ->
                m.keys().asSequence().associateWith { k ->
                    val x = m.getJSONObject(k)
                    Memory(x.optString("note"), x.optString("photo").ifBlank { null }, x.optLong("date"))
                }
            } ?: emptyMap()
            edits = o.optJSONObject("edits")?.let { m ->
                m.keys().asSequence().associateWith { k ->
                    val x = m.getJSONObject(k)
                    TagEdit(
                        x.optString("title").ifBlank { null },
                        x.optString("artist").ifBlank { null },
                        x.optString("album").ifBlank { null },
                        x.optString("cover").ifBlank { null },
                    )
                }
            } ?: emptyMap()
            hiddenFolders = o.optJSONArray("hiddenFolders").strings().toSet()
            addedFolders = o.optJSONArray("addedFolders").strings()
            pinHash = o.optString("pin").ifBlank { null }
            monthListen = o.optJSONObject("monthListen").longMap()
            monthSongListen = o.optJSONObject("monthSongListen")?.let { m ->
                m.keys().asSequence().associateWith { k -> m.getJSONObject(k).longMap() }
            } ?: emptyMap()
            resumePos = o.optJSONObject("resumePos").longMap()
            bpm = o.optJSONObject("bpm").intMap()
            alarms = o.optJSONArray("alarms").objects().map {
                Alarm(
                    id = it.getString("id"),
                    hour = it.optInt("hour"),
                    minute = it.optInt("minute"),
                    days = it.optJSONArray("days").strings().mapNotNull { d -> d.toIntOrNull() }.toSet(),
                    songKey = it.optString("song").ifBlank { null },
                    enabled = it.optBoolean("enabled", true),
                )
            }
            cars = o.optJSONArray("cars").strings().toSet()
            videokeBest = o.optInt("videokeBest")
            lastQueue = o.optJSONArray("lastQueue").strings()
            lastIndex = o.optInt("lastIndex")
            lastPosition = o.optLong("lastPosition")
            alarmUsed = o.optBoolean("alarmUsed")
            clipsMade = o.optInt("clipsMade")
        } catch (e: Exception) {
            // Damaged file: keep a copy and start fresh rather than crash.
            try {
                f.copyTo(File(f.parentFile, "tunex_data.broken.json"), overwrite = true)
            } catch (_: Exception) {
            }
        }
    }

    // ---------------- saving ----------------

    private fun save() {
        main.removeCallbacks(saveTask)
        main.postDelayed(saveTask, 800)
    }

    private fun writeNow() {
        val f = file ?: return
        val o = JSONObject()
        o.put("version", 1)
        o.put("playlists", JSONArray().apply {
            playlists.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("private", p.isPrivate)
                    put("songs", JSONArray(p.songKeys))
                    put("created", p.created)
                })
            }
        })
        o.put("favorites", JSONArray(favorites.toList()))
        o.put("playCounts", JSONObject(playCounts as Map<*, *>))
        o.put("nightPlays", JSONObject(nightPlays as Map<*, *>))
        o.put("lastPlayed", JSONObject(lastPlayed as Map<*, *>))
        o.put("memories", JSONObject().apply {
            memories.forEach { (k, m) ->
                put(k, JSONObject().apply {
                    put("note", m.note)
                    put("photo", m.photo ?: "")
                    put("date", m.date)
                })
            }
        })
        o.put("edits", JSONObject().apply {
            edits.forEach { (k, e) ->
                put(k, JSONObject().apply {
                    put("title", e.title ?: "")
                    put("artist", e.artist ?: "")
                    put("album", e.album ?: "")
                    put("cover", e.cover ?: "")
                })
            }
        })
        o.put("hiddenFolders", JSONArray(hiddenFolders.toList()))
        o.put("addedFolders", JSONArray(addedFolders))
        o.put("pin", pinHash ?: "")
        o.put("monthListen", JSONObject(monthListen as Map<*, *>))
        o.put("monthSongListen", JSONObject().apply {
            monthSongListen.forEach { (m, songs) -> put(m, JSONObject(songs as Map<*, *>)) }
        })
        o.put("resumePos", JSONObject(resumePos as Map<*, *>))
        o.put("bpm", JSONObject(bpm as Map<*, *>))
        o.put("alarms", JSONArray().apply {
            alarms.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("hour", a.hour)
                    put("minute", a.minute)
                    put("days", JSONArray(a.days.map { it.toString() }))
                    put("song", a.songKey ?: "")
                    put("enabled", a.enabled)
                })
            }
        })
        o.put("cars", JSONArray(cars.toList()))
        o.put("videokeBest", videokeBest)
        o.put("lastQueue", JSONArray(lastQueue))
        o.put("lastIndex", lastIndex)
        o.put("lastPosition", lastPosition)
        o.put("alarmUsed", alarmUsed)
        o.put("clipsMade", clipsMade)
        val text = o.toString()
        io.execute {
            try {
                val tmp = File(f.parentFile, f.name + ".tmp")
                tmp.writeText(text)
                tmp.renameTo(f)
            } catch (_: Exception) {
            }
        }
    }

    /** Write a full copy of everything (used by backup). */
    fun exportJson(): String {
        writeNow()
        return file?.takeIf { it.exists() }?.readText() ?: "{}"
    }

    // ---------------- listening stats ----------------

    fun monthKey(time: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(Date(time))

    /** Jam streams and sleep sounds aren't songs from your library. */
    private fun countable(key: String) = !key.startsWith("http") && !key.startsWith("file:")

    fun recordPlay(key: String) {
        if (!countable(key)) return
        playCounts = playCounts + (key to (playCounts[key] ?: 0) + 1)
        lastPlayed = lastPlayed + (key to System.currentTimeMillis())
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (hour >= 20 || hour < 4) nightPlays = nightPlays + (key to (nightPlays[key] ?: 0) + 1)
        save()
    }

    fun addListen(key: String, ms: Long) {
        if (!countable(key)) return
        val m = monthKey()
        monthListen = monthListen + (m to (monthListen[m] ?: 0L) + ms)
        val songs = monthSongListen[m] ?: emptyMap()
        monthSongListen = monthSongListen + (m to (songs + (key to (songs[key] ?: 0L) + ms)))
        save()
    }

    // ---------------- favorites ----------------

    fun isFavorite(key: String) = key in favorites

    fun toggleFavorite(key: String) {
        favorites = if (key in favorites) favorites - key else favorites + key
        save()
    }

    // ---------------- playlists ----------------

    fun createPlaylist(name: String, songKeys: List<String> = emptyList(), isPrivate: Boolean = false): Playlist {
        val p = Playlist(UUID.randomUUID().toString(), name.trim().ifBlank { "New playlist" }, isPrivate, songKeys.distinct(), System.currentTimeMillis())
        playlists = playlists + p
        save()
        return p
    }

    fun playlist(id: String) = playlists.firstOrNull { it.id == id }

    private fun updatePlaylist(id: String, change: (Playlist) -> Playlist) {
        playlists = playlists.map { if (it.id == id) change(it) else it }
        save()
    }

    fun renamePlaylist(id: String, name: String) = updatePlaylist(id) { it.copy(name = name.trim().ifBlank { it.name }) }
    fun setPrivate(id: String, private: Boolean) = updatePlaylist(id) { it.copy(isPrivate = private) }
    fun addToPlaylist(id: String, keys: List<String>) = updatePlaylist(id) { it.copy(songKeys = (it.songKeys + keys).distinct()) }
    fun removeFromPlaylist(id: String, key: String) = updatePlaylist(id) { it.copy(songKeys = it.songKeys - key) }

    fun deletePlaylist(id: String) {
        playlists = playlists.filterNot { it.id == id }
        save()
    }

    // ---------------- PIN for private playlists ----------------

    private fun hash(pin: String): String =
        MessageDigest.getInstance("SHA-256").digest(("tunex:$pin").toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun setPin(pin: String) {
        pinHash = hash(pin)
        save()
    }

    fun checkPin(pin: String): Boolean = pinHash != null && hash(pin) == pinHash

    // ---------------- memories & tag edits ----------------

    fun setMemory(key: String, memory: Memory?) {
        memories = if (memory == null) memories - key else memories + (key to memory)
        save()
    }

    fun setEdit(key: String, edit: TagEdit?) {
        edits = if (edit == null || (edit.title == null && edit.artist == null && edit.album == null && edit.cover == null))
            edits - key else edits + (key to edit)
        save()
    }

    // ---------------- playback memory ----------------

    fun saveQueue(keys: List<String>, index: Int, position: Long) {
        lastQueue = keys.take(2000)
        lastIndex = index
        lastPosition = position
        save()
    }

    fun setResume(key: String, position: Long?) {
        if (!countable(key)) return
        resumePos = if (position == null || position < 5000) resumePos - key else resumePos + (key to position)
        save()
    }

    fun addBpm(values: Map<String, Int>) {
        bpm = bpm + values
        save()
    }

    fun setVideokeScore(score: Int) {
        if (score > videokeBest) {
            videokeBest = score
            save()
        }
    }

    fun addCar(name: String) {
        cars = cars + name
        save()
    }

    fun removeCar(name: String) {
        cars = cars - name
        save()
    }

    fun clipMade() {
        clipsMade += 1
        save()
    }

    // ---------------- alarms ----------------

    fun saveAlarm(alarm: Alarm) {
        alarms = if (alarms.any { it.id == alarm.id }) alarms.map { if (it.id == alarm.id) alarm else it } else alarms + alarm
        save()
    }

    fun deleteAlarm(id: String) {
        alarms = alarms.filterNot { it.id == id }
        save()
    }

    fun markAlarmUsed() {
        alarmUsed = true
        save()
    }

    // ---------------- folders ----------------

    fun setFolderHidden(folder: String, hidden: Boolean) {
        hiddenFolders = if (hidden) hiddenFolders + folder else hiddenFolders - folder
        save()
    }

    fun addFolder(uri: String) {
        if (uri !in addedFolders) addedFolders = addedFolders + uri
        save()
    }

    fun removeFolder(uri: String) {
        addedFolders = addedFolders - uri
        save()
    }

    /** Replace everything with a backup (used by restore). */
    fun importJson(context: Context, json: String): Boolean {
        return try {
            JSONObject(json) // validate
            val f = file ?: File(context.applicationContext.filesDir, "tunex_data.json")
            f.writeText(json)
            file = null
            init(context)
            true
        } catch (e: Exception) {
            false
        }
    }
}

// ---------------- small JSON helpers ----------------

private fun JSONArray?.strings(): List<String> =
    if (this == null) emptyList() else (0 until length()).map { getString(it) }

private fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

private fun JSONObject?.intMap(): Map<String, Int> =
    if (this == null) emptyMap() else keys().asSequence().associateWith { optInt(it) }

private fun JSONObject?.longMap(): Map<String, Long> =
    if (this == null) emptyMap() else keys().asSequence().associateWith { optLong(it) }
