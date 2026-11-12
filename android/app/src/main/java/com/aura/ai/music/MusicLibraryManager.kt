package com.aura.ai.music

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.aura.ai.data.settings.SettingsRepository
import com.aura.ai.dj.domain.Track
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

data class MusicFile(
    val uri: Uri,
    val parentUri: Uri,
    val name: String,
    val title: String,
    val artist: String,
    val genre: String,
    val hash: String,
)

data class MusicScan(
    val files: List<MusicFile>,
    val duplicateGroups: List<List<MusicFile>>,
    val unreadableCount: Int = 0,
    val scanLimitReached: Boolean = false,
) {
    val duplicateCount: Int get() = duplicateGroups.sumOf { it.size - 1 }
}

data class DuplicateRemovalResult(val removedCount: Int, val skippedCount: Int)

private data class DiscoveredAudioFile(
    val uri: Uri,
    val parentUri: Uri,
    val name: String,
    val sizeBytes: Long?,
)

@Singleton
class MusicLibraryManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) {
    suspend fun saveFolder(uri: Uri) {
        context.contentResolver.takePersistableUriPermission(
            uri,
            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        settings.setMusicFolderUri(uri.toString())
    }

    suspend fun folderUri(): Uri? = settings.settings.first().musicFolderUri
        .takeIf(String::isNotBlank)?.let(Uri::parse)

    suspend fun scan(): MusicScan = withContext(Dispatchers.IO) {
        val tree = folderUri() ?: error("Choose a music folder first.")
        val discovered = enumerate(tree)
        val sizeCounts = discovered.mapNotNull { it.sizeBytes?.takeIf { size -> size >= 0 } }
            .groupingBy { it }
            .eachCount()
        val files = discovered.mapNotNull { file ->
            val sameSizeFileCount = file.sizeBytes?.let(sizeCounts::get) ?: 0
            val shouldHash = DuplicateHashPolicy.shouldHash(file.sizeBytes, sameSizeFileCount)
            runCatching { describe(file, shouldHash) }.getOrNull()
        }
        val groups = files.asSequence()
            .filter { it.hash.isNotBlank() }
            .groupBy { it.hash }
            .values
            .filter { it.size > 1 }
            .toList()
        MusicScan(
            files = files,
            duplicateGroups = groups,
            unreadableCount = discovered.size - files.size,
            scanLimitReached = discovered.size >= MAX_FILES,
        )
    }

    /** Read only the audio metadata needed for playback; unlike duplicate scanning this does not hash full files. */
    suspend fun tracksForDj(): List<Track> = withContext(Dispatchers.IO) {
        val tree = folderUri() ?: error("Choose a music folder first.")
        enumerate(tree).mapNotNull { file ->
            runCatching { describeForPlayback(file.uri, file.name) }.getOrNull()
        }
    }

    suspend fun organizeByGenre(): String = withContext(Dispatchers.IO) {
        val tree = folderUri() ?: error("Choose a music folder first.")
        val audioFiles = enumerate(tree)
        var moved = 0
        var alreadyOrganized = 0
        var failed = 0
        val folderCache = mutableMapOf<String, Uri>()
        for (file in audioFiles) {
            val embeddedGenre = runCatching { readGenre(file.uri) }.getOrNull()
            if (embeddedGenre == null) {
                failed++
                continue
            }
            val genre = embeddedGenre.ifBlank { "Unknown genre" }.cleanFolderName()
            val destination = folderCache[genre] ?: findOrCreateFolder(tree, genre)?.also { folderCache[genre] = it }
            if (destination == null) {
                failed++
                continue
            }
            val destinationId = runCatching { DocumentsContract.getDocumentId(destination) }.getOrNull()
            val currentParentId = runCatching { DocumentsContract.getDocumentId(file.parentUri) }.getOrNull()
            if (destinationId != null && currentParentId == destinationId) {
                alreadyOrganized++
                continue
            }
            if (runCatching { DocumentsContract.moveDocument(context.contentResolver, file.uri, file.parentUri, destination) }.getOrNull() != null) moved++
            else failed++
        }
        buildString {
            append("Moved $moved of ${audioFiles.size} discovered songs into genre folders")
            if (alreadyOrganized > 0) append("; $alreadyOrganized were already sorted")
            if (failed > 0) append("; $failed could not be sorted")
            if (audioFiles.size >= MAX_FILES) append("; the scan limit is $MAX_FILES files")
            append(". Run Scan for duplicates separately to compare full file contents.")
        }
    }

    suspend fun removeExtraDuplicates(scan: MusicScan): DuplicateRemovalResult = withContext(Dispatchers.IO) {
        var removed = 0
        var skipped = 0
        scan.duplicateGroups.forEach { group ->
            val keeper = group.firstOrNull() ?: return@forEach
            group.drop(1).forEach { duplicate ->
                // Recheck the keeper for each deletion. Another app may edit or
                // replace it while this group is being processed; never remove
                // an extra copy based on a keeper hash that has gone stale.
                val keeperCurrentHash = hashContent(keeper.uri)
                val duplicateCurrentHash = hashContent(duplicate.uri)
                val unchangedDuplicate = DuplicateRemovalPolicy.stillExactDuplicate(
                    keeperScannedHash = keeper.hash,
                    duplicateScannedHash = duplicate.hash,
                    keeperCurrentHash = keeperCurrentHash,
                    duplicateCurrentHash = duplicateCurrentHash,
                )
                if (!unchangedDuplicate) {
                    skipped++
                } else if (runCatching {
                        DocumentsContract.deleteDocument(context.contentResolver, duplicate.uri)
                    }.getOrDefault(false)
                ) {
                    removed++
                } else {
                    skipped++
                }
            }
        }
        DuplicateRemovalResult(removed, skipped)
    }

    private fun enumerate(tree: Uri): List<DiscoveredAudioFile> {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val results = mutableListOf<DiscoveredAudioFile>()
        fun walk(parentId: String, depth: Int) {
            if (depth > 12 || results.size >= MAX_FILES) return
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
            context.contentResolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                ),
                null, null, null,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext() && results.size < MAX_FILES) {
                    val id = cursor.getString(idCol) ?: continue
                    val name = cursor.getString(nameCol).orEmpty()
                    val mime = cursor.getString(mimeCol).orEmpty()
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) walk(id, depth + 1)
                    else if (mime.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS) {
                        val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) {
                            cursor.getLong(sizeCol).takeIf { it >= 0 }
                        } else {
                            null
                        }
                        results += DiscoveredAudioFile(
                            uri = DocumentsContract.buildDocumentUriUsingTree(tree, id),
                            parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, parentId),
                            name = name,
                            sizeBytes = size,
                        )
                    }
                }
            }
        }
        walk(rootId, 0)
        return results
    }

    private fun describe(file: DiscoveredAudioFile, shouldHash: Boolean): MusicFile {
        val retriever = MediaMetadataRetriever()
        val metadata = try {
            retriever.setDataSource(context, file.uri)
            Triple(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf(String::isNotBlank) ?: file.name.substringBeforeLast('.'),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty(),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty(),
            )
        } finally { runCatching { retriever.release() } }
        val hash = if (shouldHash) hashContent(file.uri) ?: error("Could not read ${file.name}") else ""
        return MusicFile(file.uri, file.parentUri, file.name, metadata.first, metadata.second, metadata.third, hash)
    }

    private fun readGenre(uri: Uri): String {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty()
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun hashContent(uri: Uri): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        } ?: return null
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()

    private fun describeForPlayback(uri: Uri, name: String): Track {
        val retriever = MediaMetadataRetriever()
        val metadata = try {
            retriever.setDataSource(context, uri)
            listOf(
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf(String::isNotBlank)
                    ?: name.substringBeforeLast('.'),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty(),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty(),
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION).orEmpty(),
            )
        } finally { runCatching { retriever.release() } }
        val genre = metadata[2].takeIf(String::isNotBlank)
        return Track(
            id = uri.toString(),
            title = metadata[0],
            artist = metadata[1],
            duration = metadata[3].toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            bpm = 0, // Android does not expose BPM through MediaMetadataRetriever.
            genre = genre,
            energy = energyForGenre(genre),
        )
    }

    private fun energyForGenre(genre: String?): Int {
        val value = genre.orEmpty().lowercase()
        return when {
            listOf("metal", "hardcore", "punk", "edm", "dance", "house", "techno", "drum", "bass", "rock").any { value.contains(it) } -> 8
            listOf("pop", "hip hop", "rap", "funk", "reggae").any { value.contains(it) } -> 6
            listOf("jazz", "soul", "country", "folk", "r&b").any { value.contains(it) } -> 4
            listOf("classical", "ambient", "acoustic", "chill", "lullaby").any { value.contains(it) } -> 2
            else -> 5
        }
    }

    private fun findOrCreateFolder(tree: Uri, name: String): Uri? {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId)
        context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (cursor.moveToNext()) {
                if (cursor.getString(nameCol).equals(name, true) && cursor.getString(mimeCol) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(idCol))
                }
            }
        }
        return runCatching {
            DocumentsContract.createDocument(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, rootId), DocumentsContract.Document.MIME_TYPE_DIR, name)
        }.getOrNull()
    }

    private fun String.cleanFolderName(): String = trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60).ifBlank { "Unknown genre" }

    private companion object {
        const val MAX_FILES = 3000
        val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac", "opus", "wma")
    }
}

internal object DuplicateRemovalPolicy {
    fun stillExactDuplicate(
        keeperScannedHash: String,
        duplicateScannedHash: String,
        keeperCurrentHash: String?,
        duplicateCurrentHash: String?,
    ): Boolean = keeperScannedHash.isNotBlank() &&
        keeperScannedHash == duplicateScannedHash &&
        keeperCurrentHash == keeperScannedHash &&
        duplicateCurrentHash == duplicateScannedHash
}

internal object DuplicateHashPolicy {
    /** Exact byte-for-byte copies must have the same size; unknown sizes are still hashed. */
    fun shouldHash(sizeBytes: Long?, sameSizeFileCount: Int): Boolean =
        sizeBytes == null || sizeBytes < 0 || sameSizeFileCount > 1
}
