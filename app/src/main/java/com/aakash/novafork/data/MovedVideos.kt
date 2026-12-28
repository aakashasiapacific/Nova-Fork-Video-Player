package com.aakash.novafork.data

import com.aakash.novafork.core.smb.SmbUris
import com.aakash.novafork.data.db.SourceType
import com.aakash.novafork.data.db.VideoEntity
import java.util.Locale

/**
 * Recognises videos the library knows under another URI. A video's row (progress, watched mark,
 * match, stars, playlists) hangs on its URI, which changes with a server's address, when a file is
 * moved, and with Android's own ids on a new phone.
 */
internal object MovedVideos {
    /**
     * Where the videos of a source at [oldLocation] are once it is at [newLocation]: a function
     * from a stored URI to the new one (null: not below the old location). Null when no URI changes.
     */
    fun relocation(type: SourceType, oldLocation: String, newLocation: String): ((String) -> String?)? {
        val (from, to) = when {
            type == SourceType.SMB -> {
                val old = SmbUris.parse(oldLocation) ?: return null
                val new = SmbUris.parse(newLocation) ?: return null
                // The same share scanned from a folder higher or lower: the files are where they were.
                if (old.share.equals(new.share, ignoreCase = true) && nested(old.path, new.path)) {
                    SmbUris.build(old.copy(path = "")) to SmbUris.build(new.copy(path = ""))
                } else {
                    SmbUris.build(old) to SmbUris.build(new)
                }
            }
            type == SourceType.UPNP -> return upnpRelocation(oldLocation, newLocation)
            type.isNetworkShare || type.isMediaServer -> {
                val old = NetworkLocation.parse(oldLocation) ?: return null
                val new = NetworkLocation.parse(newLocation) ?: return null
                // A media server's path is where its API starts, never a folder of files.
                if (type.isNetworkShare && nested(old.path, new.path)) {
                    old.copy(path = "").toUri() to new.copy(path = "").toUri()
                } else {
                    // OkHttp, which writes a media server's URLs, lower-cases the host.
                    val host = if (type.isMediaServer) new.host.lowercase(Locale.ROOT) else new.host
                    old.toUri() to new.copy(host = host).toUri()
                }
            }
            else -> return null
        }
        if (from == to) return null
        return { uri ->
            val below = uri.startsWith(from, ignoreCase = true) && (uri.length == from.length || uri[from.length] == '/')
            if (below) to + uri.substring(from.length) else null
        }
    }

    /** A UPnP location is the server's description, its videos stand beside it: only the host and port change. */
    private fun upnpRelocation(oldLocation: String, newLocation: String): ((String) -> String?)? {
        val old = NetworkLocation.parse(oldLocation) ?: return null
        val new = NetworkLocation.parse(newLocation) ?: return null
        if (old.host.equals(new.host, ignoreCase = true) && old.effectivePort == new.effectivePort) return null
        return { uri ->
            NetworkLocation.parse(uri)?.takeIf { it.host.equals(old.host, ignoreCase = true) }?.let { video ->
                val port = if (video.effectivePort == old.effectivePort) new.port else video.port
                NetworkLocation(video.scheme, new.host, port).toUri() + pathOf(uri)
            }
        }
    }

    private fun nested(a: String, b: String): Boolean =
        a.isEmpty() || b.isEmpty() || "$a/".startsWith("$b/", ignoreCase = true) || "$b/".startsWith("$a/", ignoreCase = true)

    /** What follows the server in a URI, query included ("" for none). */
    private fun pathOf(uri: String): String {
        val start = uri.indexOf('/', uri.indexOf("://") + 3)
        return if (start < 0) "" else uri.substring(start)
    }

    private fun serverOf(uri: String): String = uri.substring(0, uri.length - pathOf(uri).length)

    /**
     * Which of [lost] (videos of the source the scan didn't see) are files of [fresh] (ones it saw
     * for the first time): by the server's own id, for UPnP by the path on the server, then by the
     * same file name and size, then, renamed where it was, by the same size and date. Anything that
     * fits twice, on either side, is left alone.
     * Returns the row for each fresh URI that has one.
     */
    fun match(type: SourceType, fresh: List<ScannedVideo>, lost: List<VideoEntity>): Map<String, VideoEntity> {
        if (fresh.isEmpty() || lost.isEmpty()) return emptyMap()
        val found = HashMap<String, VideoEntity>()
        val taken = HashSet<Long>()
        fun pass(fileKey: (ScannedVideo) -> String?, rowKey: (VideoEntity) -> String?, same: (ScannedVideo, VideoEntity) -> Boolean = { _, _ -> true }) {
            val files = fresh.filter { it.uri !in found }.groupBy(fileKey)
            val rows = lost.filter { it.id !in taken }.groupBy(rowKey)
            for ((key, candidates) in files) {
                if (key == null) continue
                val file = candidates.singleOrNull() ?: continue
                val row = rows[key]?.singleOrNull() ?: continue
                if (!same(file, row)) continue
                found[file.uri] = row
                taken += row.id
            }
        }
        pass({ it.remoteId }, { it.remoteId }) { file, row ->
            // Another server hands out the same small numbers: there the file has to agree as well.
            serverOf(file.uri).equals(serverOf(row.uri), ignoreCase = true) || file.fileName == row.fileName || sameSize(file, row)
        }
        if (type == SourceType.UPNP) pass({ "${pathOf(it.uri)}|${it.fileName}" }, { "${pathOf(it.uri)}|${it.fileName}" })
        pass({ nameAndSize(it.fileName, it.sizeBytes) }, { nameAndSize(it.fileName, it.sizeBytes) })
        // A media server's date is not the file's, and its ids have been compared.
        pass(
            { if (it.remoteId == null) sizeAndDate(it.sizeBytes, it.dateModified) else null },
            { if (it.remoteId == null) sizeAndDate(it.sizeBytes, it.dateModified) else null },
        )
        return found
    }

    /**
     * Which of [hidden] (videos an earlier scan missed already) are files of [fresh]: the same name
     * and size only, as a server may have given their ids to other files since. Like [match].
     */
    fun returned(fresh: List<ScannedVideo>, hidden: List<VideoEntity>): Map<String, VideoEntity> {
        if (fresh.isEmpty() || hidden.isEmpty()) return emptyMap()
        val rows = hidden.groupBy { nameAndSize(it.fileName, it.sizeBytes) }
        return fresh.groupBy { nameAndSize(it.fileName, it.sizeBytes) }.mapNotNull { (key, files) ->
            val row = key?.let { rows[it] }?.singleOrNull() ?: return@mapNotNull null
            files.singleOrNull()?.let { it.uri to row }
        }.toMap()
    }

    private fun sizeAndDate(sizeBytes: Long?, dateModified: Long?): String? =
        if (known(sizeBytes) && known(dateModified)) "$sizeBytes|$dateModified" else null

    private fun sameSize(file: ScannedVideo, row: VideoEntity): Boolean = known(file.sizeBytes) && file.sizeBytes == row.sizeBytes

    /** Name and size both changed (and both sizes are known): another file under a reused MediaStore id. */
    fun isAnotherFile(row: VideoEntity, file: ScannedVideo): Boolean =
        row.fileName != file.fileName && known(row.sizeBytes) && known(file.sizeBytes) && row.sizeBytes != file.sizeBytes

    /** What tells one file from another wherever it is; null when its size isn't known. */
    fun nameAndSize(fileName: String, sizeBytes: Long?): String? =
        if (known(sizeBytes)) "${fileName.lowercase(Locale.ROOT)}|$sizeBytes" else null

    private fun known(sizeBytes: Long?): Boolean = sizeBytes != null && sizeBytes > 0
}
