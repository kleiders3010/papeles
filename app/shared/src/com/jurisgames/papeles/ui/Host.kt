package com.jurisgames.papeles.ui

import androidx.compose.ui.graphics.ImageBitmap
import com.jurisgames.papeles.core.Picture

/** A file the person chose: its name to show, a key to find it again (a path or a content URI) and its bytes. */
class Picked(val name: String, val key: String, val read: () -> ByteArray)

/**
 * What differs between Android and the desktop: choosing and saving files, turning page pictures into images, where
 * small app data lives. Every callback runs on the main thread. Picking nothing calls back with an empty list / null.
 */
interface Host {
    /** Folder for the app's own small files (recent list, settings). */
    val appFiles: java.io.File

    fun pickPdfs(multiple: Boolean, done: (List<Picked>) -> Unit)

    fun pickPictures(done: (List<Picked>) -> Unit)

    /** A new photo from the camera (scanner); where there is none, choosing photos. */
    fun takePhoto(done: (List<Picked>) -> Unit) = pickPictures(done)

    /** Photos the camera brought back after Android closed the app meanwhile (taken once; Android only). */
    fun waitingPhotos(): List<Picked> = emptyList()

    /** Saves `bytes` where the person chooses, `suggested` as the starting name; calls back with what was saved. */
    fun save(suggested: String, bytes: ByteArray, done: (Picked?) -> Unit)

    /** The folder a saved file went to, in the person's words ("Download"), when it can be told; else null. */
    fun folderOf(file: Picked): String? = null

    /** A file from the recent list, if it can still be read. */
    fun reopen(name: String, key: String): Picked?

    /** Hands a saved file to another app (Android: the share sheet; desktop: the clipboard and its folder). */
    fun share(file: Picked)

    /** What to tell the person after share when the system shows nothing of its own (desktop); else null. */
    val shareNote: String? get() = null

    /** U-P8: the system's print dialog for a PDF (Android PrintManager, desktop print); false where there is none. */
    val canPrint: Boolean get() = false
    fun print(file: Picked) {}

    /** U-P8: the PDF in another app the person picks (Android "Open with"; desktop: the system's PDF app). */
    fun openWith(file: Picked) = share(file)

    /**
     * Ask someone else to sign this PDF: hands it to Firma (Android: the Firma app if installed, else the Firma site;
     * desktop: the Firma site in the browser, where the person picks the file). Calls back with what to tell them, or null.
     */
    fun askToSign(file: Picked, done: (String?) -> Unit) = done(null)

    fun image(p: Picture): ImageBitmap
}
