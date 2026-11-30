package games.androidports.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import games.androidports.core.FileCheck
import games.androidports.core.FileProbe
import games.androidports.core.FileHashes
import games.androidports.core.GameFilesRecipe
import games.androidports.core.LocalFile
import games.androidports.core.checkRecipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * The player's "game files" folder: picked once with Android's folder picker, then indexed so every port's game
 * files wizard can find the right file by itself. Only reads the player's own files; nothing is uploaded and no
 * game files are ever downloaded.
 *
 * - The index (names, sizes, folders) is kept on disk and refreshed when the player asks or when it's over 6 hours old.
 * - Fingerprints (MD5, SHA-1 and SHA-256 in one read) are computed only when a recipe has some to compare with, then
 *   cached by file, size and date so they're never computed twice. Files over 1 GB (disc images, minutes on a phone)
 *   wait until the player taps "Check fingerprint"; until then the quick header check (disc ID, ROM game code) stands.
 * - Copies into a port's shared folder run in the background and keep going if the player leaves the page.
 */
object GameFiles {
    private const val PREFS = "game_files"
    private const val KEY_TREE = "tree"
    /** Every folder picked, one per line (the first is also kept under [KEY_TREE] for older versions). */
    private const val KEY_TREES = "trees"
    private const val KEY_SCANNED = "scanned_at"
    private const val MAX_ENTRIES = 30_000
    private const val MAX_DEPTH = 6

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Files and folders in the player's folder (relative paths). */
    var index by mutableStateOf<List<LocalFile>>(emptyList())
        private set
    var scanning by mutableStateOf(false)
        private set
    var folderName by mutableStateOf<String?>(null)
        private set

    /** Copy progress per target key ("<gameId>/<fileId>"), 0..1; 1 when done; -1 on failure. */
    val copies = mutableStateMapOf<String, Float>()

    private class Doc(val uri: Uri, val mtime: Long)
    private val docs = HashMap<String, Doc>()
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun indexFile(c: Context) = File(c.filesDir, "game-files-index.json")

    /** The first game files folder, or null when none was picked. */
    fun treeUri(c: Context): Uri? = trees(c).firstOrNull()

    /** Every game files folder the player picked (they can keep games in more than one place). */
    fun trees(c: Context): List<Uri> {
        val p = prefs(c)
        val list = p.getString(KEY_TREES, null)?.lines()?.filter { it.isNotBlank() }
            ?: listOfNotNull(p.getString(KEY_TREE, null))
        return list.map(Uri::parse)
    }

    private fun saveTrees(c: Context, list: List<Uri>) {
        prefs(c).edit()
            .putString(KEY_TREES, list.joinToString("\n"))
            .apply { if (list.isEmpty()) remove(KEY_TREE) else putString(KEY_TREE, list.first().toString()) }
            .putLong(KEY_SCANNED, 0L).apply()
        folderName = namesOf(list)
    }

    private fun namesOf(list: List<Uri>): String? = list.takeIf { it.isNotEmpty() }?.joinToString(", ") { displayName(it) }

    /** How many folders are picked (for "2 folders" labels). */
    var folderCount by mutableStateOf(0)
        private set

    private val loadLock = kotlinx.coroutines.sync.Mutex()

    /**
     * Loads the saved index once per app start. The file (up to tens of thousands of entries) is read and parsed on a
     * background thread; the results are put in place back on the caller's thread.
     */
    suspend fun load(c: Context) {
        if (loaded) return
        loadLock.lock()
        try {
            if (loaded) return
            val trees = trees(c)
            folderCount = trees.size
            if (trees.isEmpty()) { loaded = true; return }
            val app = c.applicationContext
            val parsed = withContext(Dispatchers.IO) {
                runCatching {
                    val arr = JSONArray(indexFile(app).readText())
                    val out = ArrayList<LocalFile>(arr.length())
                    val d = HashMap<String, Doc>(arr.length())
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val kids = o.optJSONArray("k")
                        val set = if (kids == null) emptySet() else (0 until kids.length()).map { kids.getString(it) }.toSet()
                        val f = LocalFile(o.getString("p"), o.getString("n"), o.optBoolean("d"), o.optLong("s"), set)
                        out += f
                        d[f.path] = Doc(Uri.parse(o.getString("u")), o.optLong("m"))
                    }
                    out to d
                }.getOrNull()
            }
            folderName = namesOf(trees)
            prefixes = prefixesFor(trees).filter { it.isNotEmpty() }.toSet()
            if (parsed != null) { docs.putAll(parsed.second); index = parsed.first }
            loaded = true
        } finally {
            loadLock.unlock()
        }
    }

    /** Called with the folder the player picked: it becomes the only game files folder ("Change"). */
    fun setFolder(c: Context, tree: Uri) {
        runCatching {
            c.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        trees(c).filter { it != tree }.forEach { old ->
            runCatching { c.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        saveTrees(c, listOf(tree))
        folderCount = 1
        loaded = true
        rescan(c)
    }

    /** Another folder with games in it, searched as well as the ones already picked. */
    fun addFolder(c: Context, tree: Uri) {
        runCatching {
            c.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val list = (trees(c) + tree).distinct()
        saveTrees(c, list)
        folderCount = list.size
        loaded = true
        rescan(c)
    }

    /** Stops searching one of the folders. */
    fun removeFolder(c: Context, tree: Uri) {
        runCatching { c.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val list = trees(c).filter { it != tree }
        if (list.isEmpty()) { clearFolder(c); return }
        saveTrees(c, list)
        folderCount = list.size
        rescan(c)
    }

    /** What each folder's paths start with: nothing for the first, the folder's own name for the others. */
    private fun prefixesFor(trees: List<Uri>): List<String> {
        val used = HashSet<String>()
        return trees.mapIndexed { i, tree ->
            if (i == 0) "" else {
                val base = displayName(tree).substringAfterLast('/').ifBlank { "Folder" }
                var p = base; var n = 2
                while (!used.add(p)) p = "$base (${n++})"
                p
            }
        }
    }
    @Volatile private var prefixes: Set<String> = emptySet()

    /**
     * The top-level item a file sits in, inside its own folder ("PS2" for "PS2/Game.iso"; "Downloads/Game" for a file in
     * a second folder named Downloads), for "these files are no longer used" lists.
     */
    fun topOf(path: String): String {
        val first = path.substringBefore('/')
        if (first in prefixes && '/' in path) {
            val rest = path.substringAfter('/')
            return first + "/" + rest.substringBefore('/')
        }
        return first
    }

    /** A folder's name as shown to the player ("Games", "ROMs/PS2"). */
    fun nameOf(tree: Uri): String = displayName(tree)

    /** Forgets the picked folder (Setup's Reset): gives back the access to it and clears what was found there. */
    fun clearFolder(c: Context) {
        trees(c).forEach { tree ->
            runCatching { c.contentResolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        prefs(c).edit().remove(KEY_TREE).remove(KEY_TREES).putLong(KEY_SCANNED, 0L).apply()
        folderCount = 0
        runCatching { indexFile(c).delete() }
        synchronized(docs) { docs.clear() }
        index = emptyList()
        folderName = null
    }

    fun rescan(c: Context) {
        if (scanning) return
        val trees = trees(c).ifEmpty { return }
        scanning = true
        scope.launch {
            runCatching { scan(c.applicationContext, trees) }
            scanning = false
        }
    }

    suspend fun rescanIfStale(c: Context) {
        load(c)
        val at = prefs(c).getLong(KEY_SCANNED, 0L)
        if (treeUri(c) != null && System.currentTimeMillis() - at > 6 * 3_600_000L) rescan(c)
    }

    private fun displayName(tree: Uri): String =
        runCatching { DocumentsContract.getTreeDocumentId(tree).substringAfter(':').ifBlank { "Internal storage" } }
            .getOrDefault("Your folder")

    /**
     * Indexes every picked folder. The first folder's files keep plain paths ("PS2/Game.iso"); the others' start with
     * that folder's name ("Downloads/Game.iso"), so the same name in two folders stays two files.
     */
    private fun scan(c: Context, trees: List<Uri>) {
        val resolver = c.contentResolver
        val found = ArrayList<LocalFile>()
        val foundDocs = HashMap<String, Doc>()
        val prefixList = prefixesFor(trees)
        prefixes = prefixList.filter { it.isNotEmpty() }.toSet()
        for ((i, tree) in trees.withIndex()) {
            val prefix = prefixList[i]
            runCatching { scanTree(resolver, tree, prefix, found, foundDocs) }
                .onFailure { AppLog.w("GameFiles", "Couldn't read ${displayName(tree)}: ${it.message}") }
        }
        finishScan(c, found, foundDocs)
    }

    private fun scanTree(resolver: android.content.ContentResolver, tree: Uri, prefix: String, found: ArrayList<LocalFile>, foundDocs: HashMap<String, Doc>) {
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        fun walk(docId: String, rel: String, depth: Int): Set<String> {
            val names = HashSet<String>()
            if (found.size >= MAX_ENTRIES) return names
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val rows = ArrayList<Array<Any?>>()
            resolver.query(children, cols, null, null, null)?.use { cur ->
                while (cur.moveToNext()) {
                    rows += arrayOf<Any?>(cur.getString(0), cur.getString(1), cur.getString(2), if (cur.isNull(3)) 0L else cur.getLong(3), if (cur.isNull(4)) 0L else cur.getLong(4))
                }
            }
            for (r in rows) {
                val id = r[0] as String
                val name = r[1] as? String ?: continue
                if (name.startsWith(".")) continue
                names += name
                val isDir = r[2] == DocumentsContract.Document.MIME_TYPE_DIR
                val path = if (rel.isEmpty()) name else "$rel/$name"
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                val kids = if (isDir && depth < MAX_DEPTH) walk(id, path, depth + 1) else emptySet()
                found += LocalFile(path, name, isDir, r[3] as Long, kids)
                foundDocs[path] = Doc(uri, r[4] as Long)
                if (found.size >= MAX_ENTRIES) break
            }
            return names
        }
        walk(DocumentsContract.getTreeDocumentId(tree), prefix, if (prefix.isEmpty()) 0 else 1)
    }

    private fun finishScan(c: Context, found: List<LocalFile>, foundDocs: Map<String, Doc>) {
        // Saved for next time.
        val arr = JSONArray()
        for (f in found) {
            val d = foundDocs[f.path] ?: continue
            arr.put(JSONObject().put("p", f.path).put("n", f.name).put("d", f.isDir).put("s", f.size).put("m", d.mtime)
                .put("u", d.uri.toString()).apply { if (f.children.isNotEmpty()) put("k", JSONArray(f.children.toList())) })
        }
        runCatching { indexFile(c).writeText(arr.toString()) }
        synchronized(docs) { docs.clear(); docs.putAll(foundDocs) }
        index = found
        val p = prefs(c)
        val edit = p.edit().putLong(KEY_SCANNED, System.currentTimeMillis())
        // Fingerprints are remembered per file (path, size, last-changed). Files that were deleted or changed leave entries
        // that can never match again, and they'd otherwise pile up forever in this one file, which is rewritten in full on
        // every save. Drop everything the folder no longer holds. (An empty result is more likely a failed read than an
        // empty folder, so then nothing is dropped.)
        if (found.isNotEmpty()) {
            val keep = HashSet<String>(found.size * 2)
            for (f in found) foundDocs[f.path]?.let { keep += hashKey(f, it.mtime) }
            p.all.keys.forEach { k -> if (k.startsWith("hx:") && k !in keep) edit.remove(k) }
        }
        edit.apply()
    }

    fun uriOf(f: LocalFile): Uri? = synchronized(docs) { docs[f.path]?.uri }

    /** Files up to this size are fingerprinted by themselves (a few seconds); bigger ones wait for the player's tap. */
    private const val AUTO_HASH_BYTES = 1L shl 30

    /** Files the player asked to fingerprint ("Check fingerprint"), by path. */
    private val hashAllowed = java.util.Collections.synchronizedSet(HashSet<String>())

    /** The player tapped "Check fingerprint" for [file]: the next check reads it in full. */
    fun allowFingerprint(file: LocalFile) { hashAllowed += file.path }

    /** A probe that reads through Android's document provider and caches fingerprints. */
    private fun probe(c: Context) = object : FileProbe {
        override fun hashes(file: LocalFile) = hashAll(c, file)
        override fun canHash(file: LocalFile): Boolean =
            file.size <= AUTO_HASH_BYTES || file.path in hashAllowed || cachedHashes(c, file) != null
        override fun header(file: LocalFile, offset: Long, length: Int): ByteArray? {
            val uri = uriOf(file) ?: return null
            return runCatching {
                c.contentResolver.openInputStream(uri)?.use { s ->
                    var skipped = 0L
                    while (skipped < offset) { val n = s.skip(offset - skipped); if (n <= 0) break; skipped += n }
                    val buf = ByteArray(length)
                    var read = 0
                    while (read < length) { val n = s.read(buf, read, length - read); if (n < 0) break; read += n }
                    if (read == length) buf else null
                }
            }.getOrNull()
        }
    }

    private fun hashKey(f: LocalFile, mtime: Long) = "hx:${f.path}:${f.size}:$mtime"

    private fun cachedHashes(c: Context, f: LocalFile): FileHashes? {
        val doc = synchronized(docs) { docs[f.path] } ?: return null
        val v = prefs(c).getString(hashKey(f, doc.mtime), null) ?: return null
        val p = v.split('|')
        fun part(i: Int) = p.getOrNull(i)?.takeIf { it.isNotEmpty() }
        val alt = if (part(3) != null) FileHashes(part(3), part(4), part(5)) else null
        return FileHashes(part(0), part(1), part(2), alt)
    }

    /**
     * MD5, SHA-1 and SHA-256 in a single read. NES (.nes, 16-byte iNES header) and SNES (.smc/.sfc/.fig/.swc with a
     * 512-byte copier header) dumps also get the fingerprints without that header, which is how No-Intro lists them.
     */
    private fun hashAll(c: Context, f: LocalFile): FileHashes? {
        cachedHashes(c, f)?.let { return it }
        val doc = synchronized(docs) { docs[f.path] } ?: return null
        val e = f.name.substringAfterLast('.', "").lowercase()
        val skip = when {
            e == "nes" -> 16
            e in setOf("smc", "sfc", "fig", "swc") && f.size % 1024L == 512L -> 512
            else -> 0
        }
        val algos = listOf("MD5", "SHA-1", "SHA-256")
        val full = algos.map { MessageDigest.getInstance(it) }
        val bare = if (skip > 0) algos.map { MessageDigest.getInstance(it) } else null
        var headerOk = skip == 0
        val ok = runCatching {
            c.contentResolver.openInputStream(doc.uri)?.use { s ->
                val buf = ByteArray(1 shl 20)
                var pos = 0L
                while (true) {
                    val n = s.read(buf); if (n < 0) break
                    full.forEach { it.update(buf, 0, n) }
                    if (bare != null) {
                        // NES: only strip a real iNES header ("NES" + 0x1A).
                        if (pos == 0L && e == "nes") headerOk = n >= 4 && buf[0] == 'N'.code.toByte() && buf[1] == 'E'.code.toByte() && buf[2] == 'S'.code.toByte() && buf[3] == 0x1A.toByte()
                        if (pos == 0L && e != "nes") headerOk = true
                        val from = (skip - pos).coerceIn(0L, n.toLong()).toInt()
                        if (from < n) bare.forEach { it.update(buf, from, n - from) }
                    }
                    pos += n
                }
            } != null
        }.getOrDefault(false)
        if (!ok) return null
        fun hex(d: MessageDigest) = d.digest().joinToString("") { "%02x".format(it) }
        val main = full.map(::hex)
        val alt = if (bare != null && headerOk) bare.map(::hex) else null
        prefs(c).edit().putString(hashKey(f, doc.mtime), (main + (alt ?: listOf("", "", ""))).joinToString("|")).apply()
        return FileHashes(main[0], main[1], main[2], alt?.let { FileHashes(it[0], it[1], it[2]) })
    }

    /** Matches a port's recipe against the folder (reads and hashes on a background thread). */
    suspend fun check(c: Context, recipe: GameFilesRecipe, gameName: String = ""): List<FileCheck> = withContext(Dispatchers.IO) {
        checkRecipe(recipe, index, probe(c.applicationContext), gameName = gameName)
    }

    // ---------------------------------------------------------------- delivery

    /** The tree the player granted for a port's shared folder (e.g. Internal storage/MostWanted), if any. */
    fun targetTree(c: Context, path: String): Uri? = prefs(c).getString("target:$path", null)?.let(Uri::parse)

    fun setTargetTree(c: Context, path: String, tree: Uri) {
        runCatching {
            c.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        prefs(c).edit().putString("target:$path", tree.toString()).apply()
    }

    /** Where Android's folder picker should open for a shared folder such as "MostWanted". */
    fun initialUriFor(path: String): Uri =
        DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$path")

    /** Copies [file] into the granted folder [tree], named [name]. Progress goes to [copies] under [key]. */
    fun copyInto(c: Context, file: LocalFile, tree: Uri, name: String, key: String) {
        val src = uriOf(file) ?: return
        val ctx = c.applicationContext
        copies[key] = 0f
        scope.launch {
            val ok = runCatching {
                val resolver = ctx.contentResolver
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                // Replace a file with the same name, so a re-run doesn't leave "name (1).iso" behind.
                val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                resolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cur ->
                    while (cur.moveToNext()) if (cur.getString(1) == name) {
                        runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, cur.getString(0))) }
                    }
                }
                val dest = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name) ?: error("Couldn't create $name")
                resolver.openInputStream(src)!!.use { input ->
                    resolver.openOutputStream(dest, "w")!!.use { out ->
                        val buf = ByteArray(1 shl 20)
                        var done = 0L
                        val total = file.size.coerceAtLeast(1L)
                        var last = 0L
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n); done += n
                            if (done - last > 8L shl 20) { last = done; copies[key] = (done.toFloat() / total).coerceIn(0f, 0.99f) }
                        }
                    }
                }
            }.isSuccess
            copies[key] = if (ok) 1f else -1f
        }
    }

    /** Hands [file] to the port app directly (like "Open with" in a file manager). */
    fun sendTo(c: Context, file: LocalFile, pkg: String): Boolean {
        val uri = uriOf(file) ?: return false
        val type = runCatching { c.contentResolver.getType(uri) }.getOrNull() ?: "application/octet-stream"
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).setPackage(pkg)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val send = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri).setPackage(pkg)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        for (i in listOf(view, send)) {
            try { c.startActivity(i); return true } catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
        }
        return false
    }
}
