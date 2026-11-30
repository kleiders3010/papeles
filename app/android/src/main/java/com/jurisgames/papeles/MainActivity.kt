package com.jurisgames.papeles

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.jurisgames.papeles.core.Picture
import com.jurisgames.papeles.core.loadEngine
import com.jurisgames.papeles.ui.AppInfo
import com.jurisgames.papeles.ui.AppTheme
import com.jurisgames.papeles.ui.Host
import com.jurisgames.papeles.ui.PapelesApp
import com.jurisgames.papeles.ui.Picked
import com.jurisgames.papeles.ui.darkMode
import com.jurisgames.papeles.ui.tr
import java.io.File
import java.nio.ByteBuffer

/**
 * Android: files come and go through the system's file picker (no storage permission). A picked file's read access
 * is kept (persistable permission) so the recent list can open it again.
 */
/** How many files handed in by other apps are kept as copies (for the Recent list); older copies are deleted. */
private const val KEPT = 10

/** Lasting grants held before the ones no longer in Recent are let go: under Android's oldest cap (128). */
private const val GRANTS_PRUNE_AT = 100

/** Firma, the app and site for asking other people to sign (same publisher). */
const val FIRMA = "https://sign.jurisgames.com/"

class MainActivity : ComponentActivity(), Host {
    override val appFiles: File get() = filesDir

    private var onPdfs: ((List<Picked>) -> Unit)? = null
    private var onPictures: ((List<Picked>) -> Unit)? = null
    private var onSaved: ((Picked?) -> Unit)? = null
    private var pendingSave: ByteArray? = null

    /** A PDF handed to the app ("Open with"), opened once the screen is up. */
    private var incoming by mutableStateOf<Picked?>(null)

    /** Photos shared to the app (Gallery "Share"): Pictures to PDF starts with them. */
    private var incomingPictures by mutableStateOf<List<Picked>>(emptyList())

    private val pickOne = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        deliver(onPdfs, listOfNotNull(uri), com.jurisgames.papeles.ui.Incoming.pdfs); onPdfs = null
    }
    private val pickMany = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        deliver(onPdfs, uris, com.jurisgames.papeles.ui.Incoming.pdfs); onPdfs = null
    }
    private val pickPics = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        deliver(onPictures, uris, com.jurisgames.papeles.ui.Incoming.pictures); onPictures = null
    }
    // the scanner's camera: the system camera app writes the photo to a file of ours, read once and deleted
    private var onPhoto: ((List<Picked>) -> Unit)? = null
    private var photoFile: java.io.File? = null
    // a photo that came back after Android closed the app while the camera was open (rule 171, U-P1): the scanner,
    // brought back by PapelesApp, takes it
    private val waiting = mutableListOf<Picked>()
    private val shoot = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = photoFile
        val done = onPhoto
        photoFile = null
        onPhoto = null
        val bytes = if (ok && f != null && f.length() > 0) runCatching { f.readBytes() }.getOrNull() else null
        f?.delete()
        val got = if (bytes == null) emptyList() else listOf(Picked("photo.jpg", "photo:" + System.currentTimeMillis()) { bytes })
        if (done != null) done(got) else waiting.addAll(got)
    }

    override fun waitingPhotos(): List<Picked> = waiting.toList().also { waiting.clear() }

    /** The bytes waiting for the "Save as" picker, also on disk: Android may close the app while the picker is open. */
    private val pendingFile get() = File(filesDir, "pending-save.pdf")

    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        // after Android closed the app while the picker was open, the bytes come from disk and nobody waits for the
        // answer: say it here (U-P1: the file was left empty, 0 bytes, and nothing was said)
        val bytes = pendingSave ?: pendingFile.takeIf { it.exists() }?.let { runCatching { it.readBytes() }.getOrNull() }
        pendingSave = null
        pendingFile.delete()
        val done = onSaved
        onSaved = null
        if (uri == null) { done?.invoke(null); return@registerForActivityResult }
        val ok = bytes != null && runCatching { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) } }.isSuccess
        // never an empty file (APP-RULE 226), but never someone's older file either: only one we began writing or an empty one (S4-3)
        if (!ok && (bytes != null || runCatching { contentResolver.openAssetFileDescriptor(uri, "r")!!.use { it.length == 0L } }.getOrDefault(false))) runCatching { android.provider.DocumentsContract.deleteDocument(contentResolver, uri) }
        val got = if (ok) picked(uri) else null
        if (done != null) done(got)
        else android.widget.Toast.makeText(this, if (got != null) tr("Saved: {name}", "name" to got.name) else tr("Nothing was saved. Try again."), android.widget.Toast.LENGTH_LONG).show()
    }

    private fun deliver(to: ((List<Picked>) -> Unit)?, uris: List<Uri>, inbox: MutableList<Picked>) {
        prune()
        for (u in uris) runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val got = uris.map(::picked)
        // APP-RULES 285: nobody waiting = Android recreated the activity while the picker was open; the screen it brings back takes them
        if (to != null) to(got) else inbox.addAll(got)
    }

    /**
     * U-P28: Android keeps at most 128 lasting grants per app (512 from Android 11; AOSP UriGrantsManagerService, checked
     * 2026-11-24: https://commonsware.com/blog/2020/06/13/count-your-saf-uri-permission-grants.html); past that new ones
     * fail without a word and Recent stops reopening files. Near the cap, grants for files no longer in Recent go.
     */
    private fun prune() = runCatching {
        val held = contentResolver.persistedUriPermissions
        if (held.size < GRANTS_PRUNE_AT) return@runCatching
        val keep = com.jurisgames.papeles.ui.Recent.load(filesDir).map { it.key }.toSet()
        for (g in held) if (g.uri.toString() !in keep) contentResolver.releasePersistableUriPermission(g.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun nameOf(uri: Uri): String = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "PDF"

    private fun picked(uri: Uri) = Picked(nameOf(uri), uri.toString()) {
        contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("cannot read $uri")
    }

    override fun pickPdfs(multiple: Boolean, done: (List<Picked>) -> Unit) {
        onPdfs = done
        if (multiple) pickMany.launch(arrayOf("application/pdf")) else pickOne.launch(arrayOf("application/pdf"))
    }

    override fun pickPictures(done: (List<Picked>) -> Unit) {
        onPictures = done
        pickPics.launch(arrayOf("image/jpeg", "image/png"))
    }

    override fun takePhoto(done: (List<Picked>) -> Unit) {
        val dir = java.io.File(cacheDir, "camera").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // a photo left by an interrupted shot
        val f = java.io.File(dir, "page-${System.currentTimeMillis()}.jpg")
        photoFile = f
        onPhoto = done
        runCatching { shoot.launch(androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", f)) }.onFailure {
            // no camera app on this device: choose photos instead
            photoFile = null
            onPhoto = null
            pickPictures(done)
        }
    }

    override fun save(suggested: String, bytes: ByteArray, done: (Picked?) -> Unit) {
        pendingSave = bytes
        runCatching { pendingFile.writeBytes(bytes) }
        onSaved = done
        create.launch(suggested)
    }

    /**
     * The folder a "Save as" went to, from the document's id where the provider says it ("primary:Download/x.pdf" ->
     * "Download"); the Downloads provider -> "Download". Other providers (Drive, ...): null, the row says only the name.
     */
    override fun folderOf(file: Picked): String? = runCatching {
        val uri = Uri.parse(file.key)
        when (uri.authority) {
            "com.android.providers.downloads.documents" -> "Download"
            "com.android.externalstorage.documents" ->
                android.provider.DocumentsContract.getDocumentId(uri).substringAfter(':').substringBeforeLast('/', "").ifEmpty { null }
            else -> null
        }
    }.getOrNull()

    override fun reopen(name: String, key: String): Picked? {
        val uri = Uri.parse(key)
        // still readable? (the file may be gone, or its permission dropped)
        val ok = runCatching { contentResolver.openInputStream(uri)?.close() != null }.getOrDefault(false)
        return if (ok) Picked(name, key) { contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("cannot read") } else null
    }

    /** A link another app may read: our own copies go out through the FileProvider (a file:// link may not leave). */
    private fun outUri(file: Picked): Uri? {
        val k = Uri.parse(file.key)
        return if (k.scheme == "file") runCatching { androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", File(k.path!!)) }.getOrNull() else k
    }

    override fun share(file: Picked) {
        val out = outUri(file) ?: return
        val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, out)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { startActivity(Intent.createChooser(send, tr("Share"))) }
    }

    override fun openWith(file: Picked) {
        val out = outUri(file) ?: return
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(out, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { startActivity(Intent.createChooser(view, tr("Open in another app"))) }
    }

    /** The Firma hand-off: the PDF goes straight to the Firma app; without it, the Firma site opens (it cannot take the file). */
    override fun askToSign(file: Picked, done: (String?) -> Unit) {
        val out = outUri(file)
        if (out != null) {
            val send = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, out)
                .setPackage("com.jurisgames.firma").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { startActivity(send); return done(null) } catch (_: android.content.ActivityNotFoundException) {} catch (_: SecurityException) {}
        }
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FIRMA))) }
        done(tr("Firma opened in your browser. Choose {file} there.").replace("{file}", file.name))
    }

    override val canPrint: Boolean get() = true

    /** U-P8: Android's print dialog takes the PDF's bytes as they are (PrintManager + a PDF document adapter). */
    override fun print(file: Picked) {
        val pm = getSystemService(PRINT_SERVICE) as? android.print.PrintManager ?: return
        val adapter = object : android.print.PrintDocumentAdapter() {
            override fun onLayout(old: android.print.PrintAttributes?, new: android.print.PrintAttributes?, cancel: android.os.CancellationSignal?,
                                  cb: LayoutResultCallback, extras: Bundle?) {
                if (cancel?.isCanceled == true) { cb.onLayoutCancelled(); return }
                cb.onLayoutFinished(android.print.PrintDocumentInfo.Builder(file.name)
                    .setContentType(android.print.PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true)
            }
            override fun onWrite(pages: Array<out android.print.PageRange>?, dest: android.os.ParcelFileDescriptor, cancel: android.os.CancellationSignal?,
                                 cb: WriteResultCallback) {
                runCatching { android.os.ParcelFileDescriptor.AutoCloseOutputStream(dest).use { it.write(file.read()) } }
                    .onSuccess { cb.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES)) }
                    .onFailure { cb.onWriteFailed(it.message) }
            }
        }
        runCatching { pm.print(file.name, adapter, null) }
    }

    override fun image(p: Picture): ImageBitmap {
        val bmp = Bitmap.createBitmap(p.width.toInt(), p.height.toInt(), Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(p.rgba)) // ARGB_8888 is stored as R, G, B, A bytes: PDFium's order
        return bmp.asImageBitmap()
    }

    private fun take(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { incoming = kept(it) }
            Intent.ACTION_SEND -> {
                val uri = androidx.core.content.IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return
                val type = intent.type ?: contentResolver.getType(uri) ?: ""
                if (type.startsWith("image/")) incomingPictures = listOf(picked(uri)) else incoming = kept(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = androidx.core.content.IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) ?: return
                incomingPictures = uris.map(::picked)
            }
        }
    }

    /**
     * A file handed in by another app ("Open with" from WhatsApp, Gmail, Downloads): its read permission ends with
     * that visit, so the Recent list couldn't open it again and said "no longer there" (U-P5). A lasting permission
     * when the sender offers one; else a copy of ours (the latest [KEPT] only), opened from there.
     */
    private fun kept(uri: Uri): Picked {
        if (runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess) return picked(uri)
        val name = nameOf(uri)
        val dir = File(filesDir, "opened").apply { mkdirs() }
        val copy = File(dir, "${System.currentTimeMillis()}-" + name.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(80))
        // copied on first read (the worker's thread, not the screen's); a failed copy throws and open() says why
        return Picked(name, Uri.fromFile(copy).toString()) {
            if (!copy.exists()) {
                runCatching { contentResolver.openInputStream(uri)!!.use { i -> copy.outputStream().use { i.copyTo(it) } } }
                    .onFailure { copy.delete(); throw it }
                dir.listFiles()?.sortedByDescending { it.name.substringBefore('-').toLongOrNull() ?: 0L }?.drop(KEPT)?.forEach { it.delete() }
            }
            copy.readBytes()
        }
    }

    // APP-RULES 216: the activity keeps running through rotation and dark mode (configChanges in the manifest), so the
    // bars' colours are set again here instead of by a fresh start
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        enableEdgeToEdge()
    }

    // where the camera writes the photo, kept in saved state: the result may reach a recreated activity (U-P1)
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        photoFile?.let { outState.putString("photo", it.path) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString("photo")?.let { photoFile = File(it) }
        enableEdgeToEdge()
        // A missing engine shows on first open as a plain message (PpException.NoEngine); page work still runs.
        AppInfo.version = "1.0.0 android"
        AppInfo.engine = runCatching { loadEngine(applicationInfo.nativeLibraryDir) }.fold({ "started" }, { "did not start" })
        if (savedInstanceState == null) take(intent)
        setContent {
            var mode by androidx.compose.runtime.remember { mutableStateOf(darkMode(appFiles)) }
            // The family's own blue, not wallpaper colors: the app looks the same on every phone and in the store pictures.
            AppTheme(mode) {
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    PapelesApp(this@MainActivity, incoming = incoming, onIncomingDone = { incoming = null },
                        pictures = incomingPictures, onPicturesDone = { incomingPictures = emptyList() }) { mode = it }
                }
            }
        }
        // Back does what the screen's back arrow does (asking first when work isn't saved); on the home screen it leaves
        // as usual (APP-RULES 170/203: before, Back on any screen closed the app and dropped what was being done)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                com.jurisgames.papeles.ui.SystemBack.current?.let { it(); return }
                // APP-RULES 284 (Cambia U-C3 sweep): never finish the activity (Android 9-11 dropped work in progress)
                moveTaskToBack(true)
            }
        })
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }
}
