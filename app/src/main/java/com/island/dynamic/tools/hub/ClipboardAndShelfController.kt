package com.island.dynamic.tools.hub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.island.dynamic.core.logging.CrashLogger
import com.island.dynamic.data.local.db.ClipboardDao
import com.island.dynamic.data.local.db.ClipboardEntryEntity
import com.island.dynamic.data.local.db.ShelfDao
import com.island.dynamic.data.local.db.ShelfEntryEntity
import com.island.dynamic.data.repository.SettingsRepository
import com.island.dynamic.domain.model.ClipboardItemUi
import com.island.dynamic.domain.model.ShelfItemUi
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ClipboardHistoryManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val clipboardDao: ClipboardDao,
    private val settingsRepository: SettingsRepository,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cm by lazy { context.getSystemService(ClipboardManager::class.java) }
    private var lastClipText: String? = null
    private var listening = false

    val itemsFlow: Flow<List<ClipboardItemUi>> = clipboardDao.observeAll().map { list ->
        list.map {
            ClipboardItemUi(
                id = it.id,
                contentType = it.contentType,
                textContent = it.textContent,
                imagePath = it.imagePath,
                pinned = it.pinned,
                sourcePackage = it.sourcePackage,
                createdAtMs = it.createdAtMs
            )
        }
    }

    private val primaryClipListener = ClipboardManager.OnPrimaryClipChangedListener {
        captureCurrentClipboard()
    }

    fun startListening() {
        if (listening) return
        listening = true
        runCatching { cm?.addPrimaryClipChangedListener(primaryClipListener) }
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        runCatching { cm?.removePrimaryClipChangedListener(primaryClipListener) }
    }

    /**
     * Reads the current system clipboard when the app or overlay window holds focus.
     * Note on Android 10+ limitation: background apps cannot silently read clipboard without focus.
     */
    fun captureCurrentClipboard(sourcePkgHint: String = "") {
        scope.launch {
            val settings = settingsRepository.getCurrent()
            if (settings.ignorePasswordManagerClipboard &&
                isPasswordManagerPkg(sourcePkgHint)
            ) {
                return@launch
            }
            val clip = runCatching { cm?.primaryClip }.getOrNull() ?: return@launch
            if (settings.ignorePasswordManagerClipboard && clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) {
                return@launch
            }
            val item = clip.getItemAt(0) ?: return@launch
            val text = item.coerceToText(context)?.toString()?.trim().orEmpty()
            val uri = item.uri

            if (uri != null) {
                val mime = context.contentResolver.getType(uri).orEmpty()
                if (mime.startsWith("image/")) {
                    val savedFile = copyUriToClipboardFolder(uri, "clip_${System.currentTimeMillis()}.png")
                    if (savedFile != null) {
                        clipboardDao.insert(
                            ClipboardEntryEntity(
                                contentType = "IMAGE",
                                textContent = savedFile.name,
                                imagePath = savedFile.absolutePath,
                                sourcePackage = sourcePkgHint
                            )
                        )
                    }
                    return@launch
                }
            }
            if (text.isBlank() || text == lastClipText) return@launch
            val latest = clipboardDao.latest()
            if (latest?.textContent == text) {
                lastClipText = text
                return@launch
            }
            lastClipText = text
            val type = classifyClipboardType(text)
            clipboardDao.insert(
                ClipboardEntryEntity(
                    contentType = type,
                    textContent = text,
                    sourcePackage = sourcePkgHint
                )
            )
        }
    }

    private fun classifyClipboardType(text: String): String {
        val trimmed = text.trim()
        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) return "LINK"
        val looksLikeCode = (trimmed.startsWith("{") && trimmed.endsWith("}")) ||
            (trimmed.startsWith("[") && trimmed.endsWith("]")) ||
            trimmed.startsWith("<") && trimmed.contains(">") ||
            listOf("fun ", "val ", "var ", "function ", "const ", "import ", "class ", "SELECT ", "def ", "return ", "=>", ";\n")
                .any { trimmed.contains(it) }
        return if (looksLikeCode) "CODE" else "TEXT"
    }

    fun copyItemBack(item: ClipboardItemUi) {
        val manager = cm ?: return
        lastClipText = item.textContent
        manager.setPrimaryClip(ClipData.newPlainText("Island Clipboard", item.textContent))
    }

    fun togglePin(item: ClipboardItemUi) {
        scope.launch { clipboardDao.setPinned(item.id, !item.pinned) }
    }

    fun deleteItem(id: Long) {
        scope.launch { clipboardDao.delete(id) }
    }

    fun clearUnpinned() {
        scope.launch { clipboardDao.clearUnpinned() }
    }

    private fun copyUriToClipboardFolder(uri: Uri, fileName: String): File? = runCatching {
        val dir = File(context.filesDir, "clipboard_imgs").apply { mkdirs() }
        val dest = File(dir, fileName)
        context.contentResolver.openInputStream(uri)?.use { ins ->
            FileOutputStream(dest).use { out -> ins.copyTo(out) }
        }
        dest.takeIf { it.exists() && it.length() > 0L }
    }.onFailure {
        crashLogger.logError("Clipboard", "Failed saving clip image", it)
    }.getOrNull()

    private fun isPasswordManagerPkg(pkg: String): Boolean {
        val l = pkg.lowercase()
        return l.contains("bitwarden") || l.contains("1password") || l.contains("keepass") ||
            l.contains("dashlane") || l.contains("lastpass") || l.contains("proton.pass") ||
            l.contains("enpass") || l.contains("spass")
    }
}

data class LanShareState(
    val running: Boolean = false,
    val url: String = "",
    val qrBitmap: Bitmap? = null,
    val error: String? = null
)

@Singleton
class ShelfManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val shelfDao: ShelfDao,
    private val crashLogger: CrashLogger
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _lanState = MutableStateFlow(LanShareState())
    val lanState: StateFlow<LanShareState> = _lanState.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null

    val itemsFlow: Flow<List<ShelfItemUi>> = shelfDao.observeAll().map { list ->
        list.map {
            ShelfItemUi(
                id = it.id,
                label = it.label,
                isFile = it.isFile,
                filePath = it.filePath,
                textContent = it.textContent,
                sizeBytes = it.sizeBytes,
                mimeType = it.mimeType,
                addedAtMs = it.addedAtMs
            )
        }
    }

    fun addUris(uris: List<Uri>) {
        scope.launch {
            val dir = File(context.filesDir, "shelf_files").apply { mkdirs() }
            for (uri in uris) {
                runCatching {
                    val (name, _) = queryNameAndSize(uri)
                    val safe = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val dest = File(dir, "${System.currentTimeMillis()}_$safe")
                    context.contentResolver.openInputStream(uri)?.use { ins ->
                        FileOutputStream(dest).use { out -> ins.copyTo(out) }
                    }
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    shelfDao.upsert(
                        ShelfEntryEntity(
                            id = UUID.randomUUID().toString(),
                            label = name,
                            isFile = true,
                            filePath = dest.absolutePath,
                            sizeBytes = dest.length(),
                            mimeType = mime
                        )
                    )
                }.onFailure { crashLogger.logError("Shelf", "addUris error", it) }
            }
        }
    }

    fun addTextItem(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        scope.launch {
            val dir = File(context.filesDir, "shelf_files").apply { mkdirs() }
            val dest = File(dir, "snippet_${System.currentTimeMillis()}.txt")
            dest.writeText(t, Charsets.UTF_8)
            shelfDao.upsert(
                ShelfEntryEntity(
                    id = UUID.randomUUID().toString(),
                    label = t.lines().firstOrNull()?.take(38) ?: "Text note",
                    isFile = false,
                    filePath = dest.absolutePath,
                    textContent = t,
                    sizeBytes = dest.length(),
                    mimeType = "text/plain"
                )
            )
        }
    }

    fun pasteFromClipboard() {
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return
        val item = cm.primaryClip?.getItemAt(0) ?: return
        if (item.uri != null) {
            addUris(listOf(item.uri))
        } else {
            val txt = item.coerceToText(context)?.toString().orEmpty()
            if (txt.isNotBlank()) addTextItem(txt)
        }
    }

    fun removeItem(id: String, filePath: String?) {
        scope.launch {
            shelfDao.delete(id)
            if (!filePath.isNullOrBlank()) runCatching { File(filePath).delete() }
        }
    }

    fun clearAll() {
        scope.launch {
            shelfDao.clearAll()
            runCatching { File(context.filesDir, "shelf_files").deleteRecursively() }
        }
    }

    fun startLanShareServer(itemsSnapshot: List<ShelfItemUi>) {
        stopLanShareServer()
        serverJob = scope.launch {
            runCatching {
                val ss = ServerSocket(0)
                serverSocket = ss
                val port = ss.localPort
                val ip = findLocalIpv4() ?: "127.0.0.1"
                val url = "http://$ip:$port"
                val qr = generateQrBitmap(url, 360)
                _lanState.value = LanShareState(running = true, url = url, qrBitmap = qr)

                while (!ss.isClosed) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    launch(Dispatchers.IO) {
                        handleHttpClient(client, itemsSnapshot)
                    }
                }
            }.onFailure { t ->
                if (serverSocket != null) {
                    crashLogger.logError("ShelfLAN", "Server failed", t)
                    _lanState.value = LanShareState(running = false, error = t.message)
                }
            }
        }
    }

    fun stopLanShareServer() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        _lanState.value = LanShareState(running = false)
    }

    private fun handleHttpClient(socket: Socket, snapshot: List<ShelfItemUi>) {
        socket.use { sock ->
            val ins = BufferedInputStream(sock.getInputStream())
            val out = BufferedOutputStream(sock.getOutputStream())
            val reqLine = readLineAscii(ins) ?: return
            val parts = reqLine.split(' ')
            if (parts.size < 2) return
            val path = parts[1]

            // Drain headers
            while (true) {
                val hdr = readLineAscii(ins)
                if (hdr.isNullOrEmpty()) break
            }

            if (path.startsWith("/file/")) {
                val rawId = URLDecoder.decode(path.removePrefix("/file/"), "UTF-8")
                val item = snapshot.firstOrNull { it.id == rawId }
                val file = item?.filePath?.let { File(it) }?.takeIf { it.exists() }
                if (item != null && file != null) {
                    val safeName = URLEncoder.encode(item.label, "UTF-8").replace("+", "%20")
                    val headers = "HTTP/1.1 200 OK\r\n" +
                        "Content-Type: ${item.mimeType}\r\n" +
                        "Content-Length: ${file.length()}\r\n" +
                        "Content-Disposition: attachment; filename=\"$safeName\"\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(headers.toByteArray(Charsets.US_ASCII))
                    file.inputStream().use { it.copyTo(out) }
                    out.flush()
                    return
                }
            }

            // Serve Shelf index page
            val rowsHtml = if (snapshot.isEmpty()) {
                "<p style='color:#9ca3af'>Shelf is empty.</p>"
            } else {
                snapshot.joinToString("") { item ->
                    val sizeKb = (item.sizeBytes / 1024L).coerceAtLeast(1L)
                    "<div class='card'><div><b>${escapeHtml(item.label)}</b><br/><small>$sizeKb KB • ${escapeHtml(item.mimeType)}</small></div>" +
                        "<a class='btn' href='/file/${URLEncoder.encode(item.id, "UTF-8")}'>Download</a></div>"
                }
            }
            val html = """<!DOCTYPE html><html><head><meta charset='utf-8'/><meta name='viewport' content='width=device-width,initial-scale=1'/>
<title>Dynamic Island Shelf</title>
<style>body{background:#09090b;color:#f4f4f5;font-family:system-ui,sans-serif;max-width:600px;margin:24px auto;padding:0 16px}
.card{background:#18181b;border:1px solid #27272a;border-radius:14px;padding:14px;margin:10px 0;display:flex;justify-content:space-between;align-items:center}
.btn{background:#fff;color:#000;text-decoration:none;padding:8px 14px;border-radius:10px;font-weight:600;font-size:13px}</style>
</head><body><h2>Dynamic Island Shelf</h2><p style='color:#9ca3af'>Tap Download on the same Wi-Fi network.</p>$rowsHtml</body></html>"""
            val bytes = html.toByteArray(Charsets.UTF_8)
            val resp = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
            out.write(resp.toByteArray(Charsets.US_ASCII))
            out.write(bytes)
            out.flush()
        }
    }

    private fun readLineAscii(ins: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = ins.read()
            if (b == -1) return if (buf.size() == 0) null else buf.toString("ISO-8859-1")
            if (b == '\n'.code) break
            if (b != '\r'.code) buf.write(b)
        }
        return buf.toString("ISO-8859-1")
    }

    private fun escapeHtml(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun findLocalIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { addr -> !addr.isLoopbackAddress && addr is Inet4Address }?.hostAddress
    }.getOrNull()

    fun generateQrBitmap(content: String, sizePx: Int): Bitmap? = runCatching {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (y in 0 until sizePx) {
            for (x in 0 until sizePx) {
                bmp.setPixel(x, y, if (matrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
            }
        }
        bmp
    }.getOrNull()

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "shelf_item"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) c.getString(ni)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (si >= 0) size = c.getLong(si)
                }
            }
        }
        return name to size
    }
}
