package com.nodedev.tunex

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val uri: Uri,
    val folder: String,
    val dateAdded: Long,
    val fromAddedFolder: Boolean = false,
) {
    val key: String get() = uri.toString()
}

/** All songs TUNEX knows about, with the user's edits applied and hidden folders removed. */
object Library {
    var raw by mutableStateOf<List<Song>?>(null)
        private set

    // Worked out once and reused until the songs, edits or hidden folders change.
    private val songsState = derivedStateOf {
        val r = raw ?: return@derivedStateOf null
        val hidden = Store.hiddenFolders
        val edits = Store.edits
        r.filter { it.folder !in hidden }.map { s ->
            val e = edits[s.key] ?: return@map s
            s.copy(
                title = e.title ?: s.title,
                artist = e.artist ?: s.artist,
                album = e.album ?: s.album,
            )
        }.sortedBy { it.title.lowercase() }
    }
    private val byKeyState = derivedStateOf { songsState.value?.associateBy { it.key } ?: emptyMap() }

    val songs: List<Song>? get() = songsState.value

    /** Every folder, hidden ones included (for the folder manager). */
    val allFolders: List<Pair<String, Int>>
        get() = (raw ?: emptyList()).groupingBy { it.folder }.eachCount().toList().sortedBy { it.first.lowercase() }

    fun byKey(key: String): Song? = byKeyState.value[key]

    suspend fun reload(context: Context) {
        val phone = loadSongs(context)
        val added = loadAddedFolders(context)
        // Skip folder songs that Android already lists (same name + length).
        val seen = phone.map { it.title.lowercase() + "|" + it.durationMs / 2000 }.toHashSet()
        raw = phone + added.filter { (it.title.lowercase() + "|" + it.durationMs / 2000) !in seen }
    }
}

/** Reads every music file on the phone from Android's media library. Works fully offline. */
suspend fun loadSongs(context: Context): List<Song> = withContext(Dispatchers.IO) {
    val songs = mutableListOf<Song>()
    val folderCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.ALBUM_ID,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.DATE_ADDED,
        folderCol,
    )
    // Skip ringtones, notification sounds and very short clips.
    val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000"
    try {
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null, null,
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val titleCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val fCol = c.getColumnIndexOrThrow(folderCol)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val artist = c.getString(artistCol)
                val rawFolder = c.getString(fCol) ?: ""
                val folder = if (Build.VERSION.SDK_INT >= 29) {
                    rawFolder.trimEnd('/')
                } else {
                    val parent = File(rawFolder).parent ?: ""
                    parent.substringAfter("/storage/emulated/0/", parent)
                }
                songs += Song(
                    id = id,
                    title = c.getString(titleCol) ?: "Unknown song",
                    artist = if (artist.isNullOrBlank() || artist == "<unknown>") "Unknown artist" else artist,
                    album = c.getString(albumCol) ?: "",
                    albumId = c.getLong(albumIdCol),
                    durationMs = c.getLong(durCol),
                    uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                    folder = folder.ifBlank { "Internal storage" },
                    dateAdded = c.getLong(addedCol) * 1000L,
                )
            }
        }
    } catch (e: Exception) {
        // A broken media library shouldn't crash the app; show what we have.
    }
    songs
}

/** Songs inside folders the user added with "Add folder" (even ones Android doesn't scan). */
suspend fun loadAddedFolders(context: Context): List<Song> = withContext(Dispatchers.IO) {
    val out = mutableListOf<Song>()
    for (treeString in Store.addedFolders) {
        try {
            val tree = Uri.parse(treeString)
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val rootName = rootId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Added folder" }
            scanTree(context, tree, rootId, rootName, out, 0)
        } catch (e: Exception) {
            // Folder removed or permission lost: skip it.
        }
    }
    out
}

private fun scanTree(context: Context, tree: Uri, docId: String, path: String, out: MutableList<Song>, depth: Int) {
    if (depth > 6 || out.size > 5000) return
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
    val cols = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )
    val found = mutableListOf<Array<Any>>()
    context.contentResolver.query(children, cols, null, null, null)?.use { c ->
        while (c.moveToNext()) {
            found += arrayOf(c.getString(0) ?: "", c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3))
        }
    }
    for (row in found) {
        val id = row[0] as String
        val name = row[1] as String
        val mime = row[2] as String
        val modified = row[3] as Long
        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
            scanTree(context, tree, id, "$path/$name", out, depth + 1)
        } else if (mime.startsWith("audio/")) {
            val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
            readTags(context, uri)?.let { t ->
                if (t.durationMs >= 30000) {
                    out += Song(
                        id = -(abs(uri.toString().hashCode().toLong()) + 1),
                        title = t.title ?: name.substringBeforeLast('.'),
                        artist = t.artist ?: "Unknown artist",
                        album = t.album ?: "",
                        albumId = 0L,
                        durationMs = t.durationMs,
                        uri = uri,
                        folder = path,
                        dateAdded = modified,
                        fromAddedFolder = true,
                    )
                }
            }
        }
    }
}

private class Tags(val title: String?, val artist: String?, val album: String?, val durationMs: Long)

private fun readTags(context: Context, uri: Uri): Tags? {
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(context, uri)
        Tags(
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L,
        )
    } catch (e: Exception) {
        null
    } finally {
        try {
            r.release()
        } catch (_: Exception) {
        }
    }
}

/** Reads title/artist from a file opened from another app ("Open with TUNEX"). */
fun songFromUri(context: Context, uri: Uri): Song {
    val t = readTags(context, uri)
    val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Song"
    return Song(
        id = -(abs(uri.toString().hashCode().toLong()) + 1),
        title = t?.title ?: name,
        artist = t?.artist ?: "Unknown artist",
        album = t?.album ?: "",
        albumId = 0L,
        durationMs = t?.durationMs ?: 0L,
        uri = uri,
        folder = "Opened file",
        dateAdded = System.currentTimeMillis(),
        fromAddedFolder = true,
    )
}

object ArtCache {
    private val small = LruCache<String, ImageBitmap>(150)
    private val large = LruCache<String, ImageBitmap>(6)
    private val missing = HashSet<String>()

    private fun cacheKey(song: Song): String = song.key + "|" + (Store.edits[song.key]?.cover ?: "")

    fun cached(song: Song, big: Boolean = false): ImageBitmap? = (if (big) large else small).get(cacheKey(song))

    fun load(context: Context, song: Song, big: Boolean = false): ImageBitmap? {
        val ck = cacheKey(song)
        val cache = if (big) large else small
        cache.get(ck)?.let { return it }
        synchronized(missing) { if (ck in missing) return null }
        val bmp = loadArtBitmap(context, song, if (big) 800 else 200)
        val img = bmp?.asImageBitmap()
        if (img != null) cache.put(ck, img) else synchronized(missing) { missing += ck }
        return img
    }
}

/** Cover art: the user's own cover first, then Android's thumbnail, then the picture inside the file. */
fun loadArtBitmap(context: Context, song: Song, px: Int): Bitmap? {
    Store.edits[song.key]?.cover?.let { path ->
        try {
            BitmapFactory.decodeFile(path)?.let { return it }
        } catch (_: Exception) {
        }
    }
    if (!song.fromAddedFolder) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                return context.contentResolver.loadThumbnail(song.uri, Size(px, px), null)
            } else {
                val artUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), song.albumId)
                val b = context.contentResolver.openInputStream(artUri)?.use { BitmapFactory.decodeStream(it) }
                if (b != null) return b
            }
        } catch (_: Exception) {
        }
    }
    val r = MediaMetadataRetriever()
    return try {
        r.setDataSource(context, song.uri)
        val bytes = r.embeddedPicture
        if (bytes == null) null else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= px) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    } catch (_: Exception) {
        null
    } finally {
        try {
            r.release()
        } catch (_: Exception) {
        }
    }
}

fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

fun formatDuration(ms: Long): String {
    val mins = ms / 60000
    return if (mins >= 60) "${mins / 60} hr ${mins % 60} min" else "$mins min"
}
