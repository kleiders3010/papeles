package com.jurisgames.papeles.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assert
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.runComposeUiTest
import com.jurisgames.papeles.core.PdfInput
import com.jurisgames.papeles.core.Picture
import com.jurisgames.papeles.core.countPages
import com.jurisgames.papeles.core.formFields
import com.jurisgames.papeles.core.loadEngine
import com.jurisgames.papeles.core.openPdf
import com.jurisgames.papeles.ui.AppTheme
import com.jurisgames.papeles.ui.DarkMode
import com.jurisgames.papeles.ui.Host
import com.jurisgames.papeles.ui.PapelesApp
import com.jurisgames.papeles.ui.Picked
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A PDF with one line of Helvetica text per page, xref offsets counted, so every reader accepts it. */
fun textPdf(vararg pages: String): ByteArray {
    val objs = mutableListOf<String>()
    val n = pages.size
    // 1 catalog, 2 pages, 3 font, then per page: page, contents
    objs += "<< /Type /Catalog /Pages 2 0 R >>"
    objs += "<< /Type /Pages /Kids [${(0 until n).joinToString(" ") { "${4 + it * 2} 0 R" }}] /Count $n >>"
    objs += "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>"
    for ((i, text) in pages.withIndex()) {
        val stream = "BT /F1 20 Tf 72 760 Td ($text) Tj ET"
        objs += "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R >> >> /Contents ${5 + i * 2} 0 R >>"
        objs += "<< /Length ${stream.length} >>\nstream\n$stream\nendstream"
    }
    val out = StringBuilder("%PDF-1.7\n")
    val offsets = objs.mapIndexed { i, o -> out.length.also { out.append("${i + 1} 0 obj\n$o\nendobj\n") } }
    val xref = out.length
    out.append("xref\n0 ${objs.size + 1}\n0000000000 65535 f \n")
    for (o in offsets) out.append(String.format("%010d 00000 n \n", o))
    out.append("trailer\n<< /Size ${objs.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
    return out.toString().toByteArray(Charsets.ISO_8859_1)
}

/** Objects 1..n written as a PDF with counted xref offsets (object 1 is the catalog). */
fun rawPdf(objs: List<String>): ByteArray {
    val out = StringBuilder("%PDF-1.7\n")
    val offsets = objs.mapIndexed { i, o -> out.length.also { out.append("${i + 1} 0 obj\n$o\nendobj\n") } }
    val xref = out.length
    out.append("xref\n0 ${objs.size + 1}\n0000000000 65535 f \n")
    for (o in offsets) out.append(String.format("%010d 00000 n \n", o))
    out.append("trailer\n<< /Size ${objs.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
    return out.toString().toByteArray(Charsets.ISO_8859_1)
}

/** A one-page form: a text field "name" (holding "old") and a checkbox "news" whose on-state is "Si". */
fun formPdf(): ByteArray {
    val label = "BT /F1 12 Tf 72 745 Td (Your name) Tj 0 -40 Td (Send me news) Tj ET"
    val box = "0 g 2 2 8 8 re f"
    return rawPdf(listOf(
        "<< /Type /Catalog /Pages 2 0 R /AcroForm 6 0 R >>",
        "<< /Type /Pages /Kids [4 0 R] /Count 1 >>",
        "<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
        "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R >> >> /Contents 5 0 R /Annots [7 0 R 8 0 R] >>",
        "<< /Length ${label.length} >>\nstream\n$label\nendstream",
        "<< /Fields [7 0 R 8 0 R] /DA (/Helv 12 Tf 0 g) /DR << /Font << /Helv 3 0 R >> >> >>",
        "<< /Type /Annot /Subtype /Widget /FT /Tx /T (name) /V (old) /Rect [200 740 400 760] /P 4 0 R /DA (/Helv 12 Tf 0 g) >>",
        "<< /Type /Annot /Subtype /Widget /FT /Btn /T (news) /V /Off /AS /Off /Rect [200 700 212 712] /P 4 0 R /AP << /N << /Si 9 0 R /Off 10 0 R >> >> >>",
        "<< /Type /XObject /Subtype /Form /BBox [0 0 12 12] /Length ${box.length} >>\nstream\n$box\nendstream",
        "<< /Type /XObject /Subtype /Form /BBox [0 0 12 12] /Length 0 >>\nstream\n\nendstream",
    ))
}

fun png(w: Int, h: Int): ByteArray {
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    for (x in 0 until w) for (y in 0 until h) img.setRGB(x, y, (x * 255 / w shl 16) or (y * 255 / h shl 8))
    return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
}

/** Picks come from queues the test fills; saves are kept in memory. */
class FakeHost : Host {
    override val appFiles: File = Files.createTempDirectory("papeles-test").toFile()
    val pdfs = ArrayDeque<List<Picked>>()
    val pictures = ArrayDeque<List<Picked>>()
    val saved = mutableListOf<Pair<String, ByteArray>>()
    val shared = mutableListOf<String>()
    val files = mutableMapOf<String, ByteArray>()

    fun file(name: String, bytes: ByteArray): Picked {
        files[name] = bytes
        return Picked(name, "mem:$name") { files[name] ?: error("gone") }
    }

    override fun pickPdfs(multiple: Boolean, done: (List<Picked>) -> Unit) = done(pdfs.removeFirstOrNull() ?: emptyList())
    override fun pickPictures(done: (List<Picked>) -> Unit) = done(pictures.removeFirstOrNull() ?: emptyList())
    override fun save(suggested: String, bytes: ByteArray, done: (Picked?) -> Unit) {
        saved += suggested to bytes
        done(file(suggested, bytes))
    }
    override fun reopen(name: String, key: String): Picked? = files[name]?.let { Picked(name, key) { it } }
    override fun share(file: Picked) { shared += file.name }
    var note: String? = null
    override val shareNote: String? get() = note
    val printed = mutableListOf<String>()
    val openedWith = mutableListOf<String>()
    override val canPrint = true
    override fun print(file: Picked) { printed += file.name }
    override fun openWith(file: Picked) { openedWith += file.name }
    val askedToSign = mutableListOf<String>()
    override fun askToSign(file: Picked, done: (String?) -> Unit) { askedToSign += file.name; done("Firma opened in your browser. Choose ${file.name} there.") }
    override fun image(p: Picture): ImageBitmap = skiaImage(p)
}

@OptIn(ExperimentalTestApi::class)
class AppFlowTest {
    @BeforeTest
    fun engine() {
        loadEngine(System.getProperty("pp.pdfium")!!)
    }

    private fun pages(b: ByteArray) = countPages(PdfInput(b, null)).toInt()

    @Test
    fun open_read_search_and_recent() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("noRecent").assertExists()
        host.pdfs += listOf(host.file("cats.pdf", textPdf("The cat sat on the mat", "No animals here", "One more cat")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("page-1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("title").assertTextContains("cats.pdf")
        onNodeWithTag("pageOf").assertTextContains("Page 1 of 3")
        // the strip of small pages: a tap goes to that page
        onNodeWithTag("thumb-3").performClick()
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithTag("pageOf").assertTextContains("Page 1 of 3") }.isFailure } // (page 3 may share the screen with page 2: it only has to move on)
        onNodeWithTag("thumb-1").performClick()
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithTag("pageOf").assertTextContains("Page 1 of 3") }.isSuccess }
        onNodeWithTag("search").performClick()
        onNodeWithTag("searchField").performTextInput("CAT")
        onNodeWithTag("searchGo").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("hitCount")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("hitCount").assertTextContains("2 found", substring = true)
        onNodeWithTag("hitNext").performClick()
        onNodeWithTag("hitCount").assertTextContains("2/2", substring = true)
        onNodeWithTag("back").performClick() // closes the search first (U-P22)
        onNodeWithTag("searchField").assertDoesNotExist()
        onNodeWithTag("back").performClick()
        onNodeWithTag("recent-cats.pdf").assertExists()
        // the recent list survives a restart (it lives in a file)
        assertTrue(File(host.appFiles, "recent.tsv").readText().contains("cats.pdf"))
        onNodeWithTag("recent-cats.pdf").performClick()
        // it opens where it was last read (U-P11: the second hit, on page 3), so wait for the reader, not page 1
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("pageOf")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("back").performClick()
        onNodeWithTag("forget-cats.pdf").performClick()
        onNodeWithTag("noRecent").assertExists()
    }

    @Test
    fun fill_a_form_and_save_a_copy() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("form.pdf", formPdf()))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("fill")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("fill").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("input-name")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("make").assertIsNotEnabled()
        onNodeWithTag("input-name").performTextClearance()
        onNodeWithTag("input-name").performTextInput("Ana")
        onNodeWithTag("input-news").performClick()
        onAllNodes(hasTestTag("peek")).fetchSemanticsNodes().let { assertTrue(it.isNotEmpty(), "each field shows the page around it") }
        onNodeWithTag("make").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        val out = host.saved.single().second
        val f = formFields(PdfInput(out, null)).associateBy { it.name }
        assertEquals("Ana", f["name"]!!.value) // pinned: what was typed
        assertEquals("Si", f["news"]!!.value) // pinned: the box's own on-state, not "Yes"
        // the open file itself is never changed
        assertEquals("old", formFields(PdfInput(host.files["form.pdf"]!!, null)).first { it.name == "name" }.value) // pinned: source untouched
    }

    @Test
    fun draw_a_signature_place_it_and_save_a_signed_copy() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("letter.pdf", textPdf("Dear sir")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("sign")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("sign").performClick()
        // no signature kept yet: the pad opens by itself
        onNodeWithTag("useSignature").assertIsNotEnabled()
        onNodeWithTag("pad").performTouchInput {
            down(Offset(width * 0.1f, height * 0.7f))
            moveTo(Offset(width * 0.3f, height * 0.2f)); moveTo(Offset(width * 0.5f, height * 0.7f)); moveTo(Offset(width * 0.9f, height * 0.3f))
            up()
        }
        onNodeWithTag("useSignature").assertIsEnabled().performClick()
        assertTrue(File(host.appFiles, "signature.txt").readText().isNotBlank(), "the signature is kept on the device")
        onNodeWithTag("make").assertIsNotEnabled()
        // (the page is taller than the window: tap in its part that shows, a fifth of the way down)
        onNodeWithTag("signPage-1").performTouchInput { click(Offset(width * 0.5f, height * 0.2f)) }
        onNodeWithTag("signHint").assertTextContains("1", substring = true)
        onNodeWithTag("make").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        val out = host.saved.single().second
        assertEquals("letter (signed).pdf", host.saved.single().first) // pinned: named after the open file
        // the saved page has ink around its middle (where it was tapped), and none at the top corner
        openPdf(out, null).use { f ->
            val p = f.render(1u, 595)
            fun dark(x: Int, y: Int, r: Int) = (-r..r).any { dx -> (-r..r).any { dy ->
                val i = ((y + dy) * p.width.toInt() + (x + dx)) * 4
                p.rgba[i].toInt() and 0xFF < 120 && p.rgba[i + 2].toInt() and 0xFF > 60 } }
            // (a test tap is placed on the part of the page that shows, so where exactly it lands on a page taller
            // than the window is not known here; stamp_test.rs checks the exact spot)
            val cx = p.width.toInt() / 2
            assertTrue((40 until p.height.toInt() * 3 / 10 step 10).any { dark(cx, it, 30) }, "ink in the upper part, across the middle")
            assertTrue((p.height.toInt() / 2 until p.height.toInt() - 20 step 10).none { dark(cx, it, 10) }, "none lower down")
            assertTrue(!dark(30, 30, 10), "no ink in the top corner")
        }
        assertEquals(1, pages(host.files["letter.pdf"]!!)) // pinned: the open file is untouched
    }

    @Test
    fun type_highlight_and_write_on_a_page_and_save_a_marked_copy() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("letter.pdf", textPdf("Dear sir")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("mark")).fetchSemanticsNodes().isNotEmpty() }
        val direct = runCatching {
            com.jurisgames.papeles.core.addMarks(PdfInput(host.files["letter.pdf"]!!, null), listOf(
                com.jurisgames.papeles.core.Mark.Text(1u, 60f, 250f, "Hola, sí", 16f),
                com.jurisgames.papeles.core.Mark.Highlight(1u, listOf(com.jurisgames.papeles.core.Area(60f, 400f, 200f, 30f)), 0xFFEB3Bu),
                com.jurisgames.papeles.core.Mark.Pen(1u, listOf(com.jurisgames.papeles.core.InkLine(listOf(
                    com.jurisgames.papeles.core.InkPoint(60f, 650f), com.jurisgames.papeles.core.InkPoint(400f, 650f)))), 2f, 0x1A237Eu)))
        }
        assertTrue(direct.isSuccess, "addMarks on its own: ${direct.exceptionOrNull()}")
        onNodeWithTag("mark").performClick()
        onNodeWithTag("make").assertIsNotEnabled()
        // highlighter: drag across the middle; pen: a line low on the page
        onNodeWithTag("toolHighlight").performClick()
        onNodeWithTag("toolHighlight").assertIsSelected()
        onNodeWithTag("markPage-1").performTouchInput {
            down(Offset(width * 0.1f, height * 0.5f)); moveTo(Offset(width * 0.4f, height * 0.52f)); moveTo(Offset(width * 0.6f, height * 0.55f)); up()
        }
        onNodeWithTag("toolPen").performClick()
        onNodeWithTag("toolPen").assertIsSelected()
        onNodeWithTag("markPage-1").performTouchInput {
            down(Offset(width * 0.1f, height * 0.8f)); moveTo(Offset(width * 0.3f, height * 0.8f)); moveTo(Offset(width * 0.5f, height * 0.8f))
            moveTo(Offset(width * 0.8f, height * 0.8f)); up()
        }
        // undo takes the last one away, and it can be drawn again
        onNodeWithTag("undoMark").performClick()
        onNodeWithTag("markPage-1").performTouchInput {
            down(Offset(width * 0.1f, height * 0.8f)); moveTo(Offset(width * 0.3f, height * 0.8f)); moveTo(Offset(width * 0.5f, height * 0.8f))
            moveTo(Offset(width * 0.8f, height * 0.8f)); up()
        }
        // text: back to the text tool, tap, type, a size up, add
        onNodeWithTag("toolText").performClick()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.1f, height * 0.3f)) }
        onNodeWithTag("addText").assertIsNotEnabled()
        onNodeWithTag("markText").performTextInput("Hola, sí")
        onNodeWithTag("textBigger").performClick()
        onNodeWithTag("textSize").assertTextContains("16", substring = true)
        onNodeWithTag("addText").assertIsEnabled().performClick()
        waitForIdle()
        // the dialog is gone before the next tap (a tap while it closes lands on its fading layer)
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("markText")).fetchSemanticsNodes().isEmpty() }
        mainClock.advanceTimeBy(1_000)
        waitForIdle()
        // (through its action, not a tap: tells a tap lost after the dialog from a save that fails)
        onNodeWithTag("make").assertIsEnabled().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        runCatching { waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() } }.onFailure {
            println("MARK not saved: " + com.jurisgames.papeles.ui.Worker.lastError + " " + onRoot().printToString()); throw it }
        assertEquals("letter (marked).pdf", host.saved.single().first) // pinned: named after the open file
        openPdf(host.saved.single().second, null).use { f ->
            val p = f.render(1u, 600)
            val (w, h) = p.width.toInt() to p.height.toInt()
            fun px(x: Float, y: Float): IntArray { val i = ((y * h).toInt() * w + (x * w).toInt()) * 4; return IntArray(3) { p.rgba[i + it].toInt() and 0xFF } }
            fun near(x: Float, y: Float, r: Int, ok: (IntArray) -> Boolean) = (-r..r).any { dx -> (-r..r).any { dy -> ok(px(x + dx / w.toFloat(), y + dy / h.toFloat())) } }
            val dark = { c: IntArray -> c[0] < 110 && c[1] < 110 }
            val yellow = { c: IntArray -> c[0] > 200 && c[1] > 180 && c[2] < 140 }
            assertTrue(near(0.15f, 0.31f, 12, dark), "the typed text where it was tapped")
            assertTrue(yellow(px(0.35f, 0.525f)), "highlighted in the middle")
            assertTrue(!yellow(px(0.35f, 0.45f)), "nothing highlighted above it")
            assertTrue(near(0.45f, 0.8f, 3, dark), "the pen line low on the page")
            assertTrue(!near(0.45f, 0.7f, 3, dark), "and only there")
        }
        assertEquals(1, pages(host.files["letter.pdf"]!!)) // pinned: the open file is untouched
    }

    @Test
    fun a_pdf_without_fields_has_no_fill_button() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("plain.pdf", textPdf("no form here")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("page-1")).fetchSemanticsNodes().isNotEmpty() }
        waitForIdle()
        onNodeWithTag("fill").assertDoesNotExist()
    }

    @Test
    fun zoom_in_and_out() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("zoom.pdf", textPdf("small print")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("page-1")).fetchSemanticsNodes().isNotEmpty() }
        val w1 = onNodeWithTag("page-1").fetchSemanticsNode().size.width
        onNodeWithTag("zoomOut").assertIsNotEnabled()
        onNodeWithTag("zoomIn").performClick()
        onNodeWithTag("zoomLevel").assertTextContains("${(com.jurisgames.papeles.ui.ZOOMS[1] * 100).toInt()}%")
        val w2 = onNodeWithTag("page-1").fetchSemanticsNode().size.width
        assertTrue(w2 > w1 * (com.jurisgames.papeles.ui.ZOOMS[1] - 0.1f), "the page got wider: $w1 -> $w2")
        repeat(com.jurisgames.papeles.ui.ZOOMS.size) { runCatching { onNodeWithTag("zoomIn").assertIsEnabled().performClick() } }
        onNodeWithTag("zoomIn").assertIsNotEnabled()
        onNodeWithTag("zoomOut").assertIsEnabled().performClick()
        onNodeWithTag("zoomLevel").assertTextContains("${(com.jurisgames.papeles.ui.ZOOMS[com.jurisgames.papeles.ui.ZOOMS.size - 2] * 100).toInt()}%")
    }

    @Test
    fun a_file_that_is_not_a_pdf_says_so() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("notes.pdf", "just some text".toByteArray()))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("This file isn't a PDF, or it is damaged.")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("noRecent").assertExists()
    }

    /** A PDF with no pages says so (it opened an empty reader reading "Page 1 of 0"), stays on Home and off Recent. */
    @Test
    fun a_pdf_with_no_pages_says_so() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        val empty = rawPdf(listOf("<< /Type /Catalog /Pages 2 0 R >>", "<< /Type /Pages /Kids [] /Count 0 >>"))
        host.pdfs += listOf(host.file("empty.pdf", empty))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasText("This PDF has no pages.")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("pages").assertDoesNotExist()
        onNodeWithTag("noRecent").assertExists()
    }

    @Test
    fun join_two_pdfs_in_the_chosen_order() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("join").performClick()
        onNodeWithTag("make").assertIsNotEnabled()
        // APP-RULES 212 guard: with one PDF, Save is greyed and the screen says why
        host.pdfs += listOf(host.file("a.pdf", textPdf("first A", "second A")))
        onNodeWithTag("add").performClick()
        onNodeWithTag("make").assertIsNotEnabled()
        onNodeWithTag("needMore").assertExists()
        host.pdfs += listOf(host.file("b.pdf", textPdf("only B")))
        onNodeWithTag("add").performClick()
        onNodeWithTag("needMore").assertDoesNotExist()
        onNodeWithTag("down-0").performClick() // b first, then a
        // the row's name is a child node (the row itself merges nothing)
        onNodeWithText("1. b.pdf").assertExists()
        onNodeWithText("2. a.pdf").assertExists()
        onNodeWithTag("make").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        val out = host.saved.single().second
        assertEquals(3, pages(out)) // pinned: 1 + 2 pages
        openPdf(out, null).use { assertTrue(it.text(1u).contains("only B")) }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("saved")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("share").performClick()
        assertEquals(1, host.shared.size) // pinned: one share
        // U-P23: the name says what the file is, not the button ("b (join pdfs).pdf")
        assertEquals("b (joined).pdf", host.saved.single().first) // pinned: the first file's name + "(joined)"
        // U-P6: Open takes the new file straight to the reader
        onNodeWithTag("openSaved").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("search")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("title").assertTextContains("b (joined).pdf")
    }

    @Test
    fun pictures_become_pages() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("pictures").performClick()
        host.pictures += listOf(host.file("one.png", png(300, 200)), host.file("two.png", png(200, 300)))
        onNodeWithTag("add").performClick()
        onNodeWithTag("paper-FIT").performClick()
        onNodeWithTag("make").performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        assertEquals("one.pdf", host.saved.single().first) // pinned: named after the first picture
        assertEquals(2, pages(host.saved.single().second)) // pinned: two pictures
    }

    /** APP-RULES 207: a picture the app can't read (a WebP shared in) is named; it was "This file isn't a PDF, or it is damaged." */
    @Test
    fun an_unreadable_picture_is_named() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        val webp = "RIFF$\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1) + ByteArray(40)
        onNodeWithTag("pictures").performClick()
        host.pictures += listOf(host.file("one.png", png(300, 200)), host.file("sticker.webp", webp))
        onNodeWithTag("add").performClick()
        onNodeWithTag("make").performClick()
        val named = runCatching { waitUntil(timeoutMillis = 30_000) { onAllNodes(hasText("Couldn't read the picture “sticker.webp”", substring = true)).fetchSemanticsNodes().isNotEmpty() } }
        assertTrue(named.isSuccess, "not named; last error: ${com.jurisgames.papeles.ui.Worker.lastError}; saved: ${host.saved.map { it.first }}\n${onRoot().printToString()}")
        onAllNodes(hasText("isn't a PDF", substring = true)).assertCountEquals(0)
        assertTrue(host.saved.isEmpty())
        // Scan names it the same way
        onNodeWithTag("back").performClick()
        onNodeWithTag("scan").performClick()
        host.pictures += listOf(host.file("broken.jpg", ByteArray(64) { 7 }))
        onNodeWithTag("takePhoto").performClick()
        waitUntil(timeoutMillis = 30_000) { onAllNodes(hasText("Couldn't read the picture “broken.jpg”", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasText("isn't a PDF", substring = true)).assertCountEquals(0)
    }

    @Test
    fun scan_two_photos_reorder_and_save_clean_pages() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("scan").performClick()
        onNodeWithTag("make").assertIsNotEnabled()
        // a cream sheet with one dark bar on a dark table, a little tilted; the second with two bars
        fun photo(bars: Int): ByteArray {
            val img = BufferedImage(600, 700, BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            g.color = java.awt.Color(70, 45, 30); g.fillRect(0, 0, 600, 700)
            g.color = java.awt.Color(235, 228, 205); g.fillPolygon(intArrayOf(110, 500, 530, 80), intArrayOf(70, 95, 600, 570), 4)
            g.color = java.awt.Color(30, 30, 35)
            for (b in 0 until bars) g.fillRect(180, 250 + b * 150, 240, 24)
            g.dispose()
            return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
        }
        host.pictures += listOf(host.file("a.png", photo(1)), host.file("b.png", photo(2)))
        onNodeWithTag("takePhoto").performClick() // no camera here: it chooses photos
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("scanPhoto")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("scanPage-2").assertExists()
        // the second page goes first; the first gets the grey look
        onNodeWithTag("earlier").assertIsNotEnabled() // the first new photo shows first
        onNodeWithTag("scanPage-2").performClick()
        onNodeWithTag("later").assertIsNotEnabled()
        onNodeWithTag("earlier").performClick()
        onNodeWithTag("earlier").assertIsNotEnabled()
        onNodeWithTag("scanPage-2").performClick()
        onNodeWithTag("lookGREY").performClick()
        onNodeWithTag("lookGREY").assertIsSelected()
        onNodeWithTag("make").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 20_000) { host.saved.isNotEmpty() }
        assertEquals(com.jurisgames.papeles.ui.scanName(), host.saved.single().first) // the scanner's name: "Scan <date>.pdf"
        assertEquals("Scan 2026-11-24.pdf", com.jurisgames.papeles.ui.scanName(java.time.LocalDate.of(2026, 11, 24))) // pinned: U-P23
        val out = host.saved.single().second
        assertEquals(2, pages(out)) // pinned: two photos
        openPdf(out, null).use { f ->
            // page 1 is the two-bar photo, cleaned as a document: white around, two dark bars down the middle column
            val p = f.render(1u, 400)
            val (w, h) = p.width.toInt() to p.height.toInt()
            fun v(x: Int, y: Int) = p.rgba[(y * w + x) * 4].toInt() and 0xFF
            var runs = 0
            var inRun = false
            for (y in 0 until h) {
                val dark = v(w / 2, y) < 90
                if (dark && !inRun) runs++
                inRun = dark
            }
            assertEquals(2, runs, "two bars on the first page") // pinned: the photo drawn with two
            assertTrue(v(w / 2, h / 10) > 230, "white paper above them")
        }
    }

    @Test
    fun shrink_says_when_nothing_gets_smaller() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("shrink").performClick()
        onNodeWithTag("make").assertIsNotEnabled()
        host.pdfs += listOf(host.file("plain.pdf", textPdf("no pictures at all")))
        onNodeWithTag("add").performClick()
        onNodeWithTag("chosen").assertTextContains("plain.pdf")
        onNodeWithTag("level-SMALL").performClick()
        onNodeWithTag("make").performClick()
        // a text-only PDF may still pack a little; either it saves smaller or it says it can't
        waitUntil(timeoutMillis = 10_000) {
            host.saved.isNotEmpty() || onAllNodes(hasText("This PDF is already as small as it gets here.")).fetchSemanticsNodes().isNotEmpty()
        }
        host.saved.firstOrNull()?.let { assertEquals(1, pages(it.second)) } // pinned: page kept
    }

    @Test
    fun edit_pages_turn_move_delete_then_save() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("three.pdf", textPdf("page one", "page two", "page three")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("editPages")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("editPages").performClick()
        onNodeWithTag("deletePages").assertIsNotEnabled()
        onNodeWithTag("card-2").performClick()
        onNodeWithTag("deletePages").performClick()
        onNodeWithTag("card-3").performClick()
        onNodeWithTag("moveUp").performClick() // now: three, one
        onNodeWithTag("turnRight").performClick()
        onNodeWithTag("make").performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        val out = host.saved.single().second
        openPdf(out, null).use { f ->
            assertEquals(2u, f.pageCount()) // pinned: one deleted
            val t1 = f.text(1u)
            val t2 = f.text(2u)
            assertTrue(t1.contains("page three"), "page 1 reads: '$t1' (page 2: '$t2')")
            assertTrue(t2.contains("page one"), "page 2 reads: '$t2' (page 1: '$t1')")
            val box = f.pageSize(1u)
            assertTrue(box.width > box.height, "the turned page is wide: $box")
        }
        // the open file itself is never changed
        assertEquals(3, pages(host.files["three.pdf"]!!)) // pinned: source untouched
    }

    /** APP-RULES 203/170 guard: Back over unsaved work asks first (it dropped the work in one tap); the system Back does the same */
    @Test
    fun back_over_unsaved_work_asks_first() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("three.pdf", textPdf("page one", "page two", "page three")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("editPages")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("editPages").performClick()
        onNodeWithTag("back").performClick()
        onNodeWithTag("editPages").assertExists() // nothing changed yet: back goes straight back
        onNodeWithTag("editPages").performClick()
        onNodeWithTag("card-2").performClick()
        onNodeWithTag("turnRight").performClick()
        onNodeWithTag("back").performClick()
        onNodeWithTag("keepWorking").performClick()
        onNodeWithTag("turnRight").assertExists() // still on the page editor, the turn kept
        com.jurisgames.papeles.ui.SystemBack.current!!.invoke() // the system's Back (Android) goes the same way
        waitForIdle()
        onNodeWithTag("leaveAnyway").performClick()
        onNodeWithTag("editPages").assertExists()
    }

    /** U-P2 guard: Sign / Fill in a form / Mark up / Edit pages are on the first screen and go straight into the tool */
    @Test
    fun home_entries_pick_a_file_and_go_straight_into_the_tool() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("one.pdf", textPdf("page one", "page two")))
        onNodeWithTag("homeSign").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("signPage-1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("back").performClick() // nothing placed: back to the file's reader
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("tools")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("back").performClick()
        // a paper with no fields: "Fill in a form" types on it (Mark's text tool)
        host.pdfs += listOf(host.file("flat.pdf", textPdf("no fields here")))
        onNodeWithTag("homeFill").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("markPage-1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("toolText").assertIsSelected()
        onNodeWithTag("back").performClick()
        onNodeWithTag("back").performClick()
        host.pdfs += listOf(host.file("one.pdf", textPdf("page one", "page two")))
        onNodeWithTag("homePages").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("card-2")).fetchSemanticsNodes().isNotEmpty() }
    }

    /** U-P14 guard: Edit pages saves only the chosen pages, and splits after a page into two PDFs */
    @Test
    fun edit_pages_saves_chosen_pages_and_splits() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("three.pdf", textPdf("page one", "page two", "page three")))
        onNodeWithTag("homePages").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("card-2")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("keepChosen").assertIsNotEnabled()
        onNodeWithTag("splitAfter").assertIsNotEnabled()
        onNodeWithTag("card-2").performClick()
        onNodeWithTag("keepChosen").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.size == 1 }
        assertEquals("three (chosen pages).pdf", host.saved[0].first) // pinned: U-P23 names say what the file is
        assertEquals(1, pages(host.saved[0].second)) // pinned: page 2 only
        openPdf(host.saved[0].second, null).use { assertTrue(it.text(1u).contains("page two")) }
        onNodeWithTag("splitAfter").assertIsEnabled().performClick() // after page 2: pages 1-2, then page 3
        waitUntil(timeoutMillis = 10_000) { host.saved.size == 3 }
        assertEquals("three (part 1).pdf", host.saved[1].first) // pinned: U-P23 names say what the file is
        assertEquals(2, pages(host.saved[1].second)) // pinned: pages 1 and 2
        assertEquals(1, pages(host.saved[2].second)) // pinned: page 3
        openPdf(host.saved[2].second, null).use { assertTrue(it.text(1u).contains("page three")) }
        onNodeWithTag("card-3").performClick() // two chosen: no split
        onNodeWithTag("splitAfter").assertIsNotEnabled()
    }

    /** U-P12 + U-P11 guard: "Page n of N" opens Go to page; reopening the file starts where it was read */
    @Test
    fun go_to_page_and_reopen_where_it_was() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("five.pdf", textPdf("p1", "p2", "p3", "p4", "p5")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("pageOf")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("pageOf").performClick()
        onNodeWithTag("goPage").assertIsNotEnabled()
        onNodeWithTag("pageNumber").performTextInput("9") // past the last page: Go stays greyed
        onNodeWithTag("goPage").assertIsNotEnabled()
        onNodeWithTag("pageNumber").performTextClearance()
        onNodeWithTag("pageNumber").performTextInput("4")
        onNodeWithTag("goPage").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 5_000) { runCatching { onNodeWithTag("pageOf").assertTextContains("Page 4 of 5") }.isSuccess }
        onNodeWithTag("back").performClick()
        onNodeWithTag("recent-five.pdf").performClick()
        waitUntil(timeoutMillis = 10_000) { runCatching { onNodeWithTag("pageOf").assertTextContains("Page 4 of 5") }.isSuccess }
    }

    /** U-P13 guard: a Delete in Edit pages can be undone, the page back where it was */
    @Test
    fun deleted_pages_come_back_with_undo() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("three.pdf", textPdf("page one", "page two", "page three")))
        onNodeWithTag("homePages").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("card-2")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("card-2").performClick()
        onNodeWithTag("deletePages").performClick()
        onNodeWithTag("card-2").assertDoesNotExist()
        onNodeWithTag("undoDelete").performClick()
        onNodeWithTag("card-2").assertExists()
        onNodeWithTag("make").performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        assertEquals(3, pages(host.saved.single().second)) // pinned: all three pages back
        openPdf(host.saved.single().second, null).use { assertTrue(it.text(2u).contains("page two")) }
    }

    /** U-P7 guard: photos shared to the app start Pictures to PDF with them */
    @Test
    fun shared_photos_start_pictures_to_pdf() = runComposeUiTest {
        val host = FakeHost()
        val photo = host.file("photo.png", png(300, 200))
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host, pictures = listOf(photo)) {} } }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("file-0")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("1. photo.png").assertExists()
    }

    /** APP-RULES 291: Ctrl+S (a Save key command from the window) saves the screen's result, once. */
    @Test
    fun ctrl_s_saves_the_result() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host, pictures = listOf(host.file("a.png", png(300, 200)))) {} } }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("file-0")).fetchSemanticsNodes().isNotEmpty() }
        runOnIdle { com.jurisgames.papeles.ui.Keys.commands.tryEmit(com.jurisgames.papeles.ui.KeyCommand.Save) }
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("make") and hasText("Saved")).fetchSemanticsNodes().isNotEmpty() }
        runOnIdle { com.jurisgames.papeles.ui.Keys.commands.tryEmit(com.jurisgames.papeles.ui.KeyCommand.Save) }
        waitForIdle()
        assertEquals(1, host.saved.size, "a second Ctrl+S on a saved result makes no copy") // pinned: APP-RULES 289 + 291
    }

    /** APP-RULES 289/290: rows show the picture and name it for TalkBack; after Save the button says "Saved" until the order changes. */
    @Test
    fun saved_waits_for_a_change_and_rows_show_the_pictures() = runComposeUiTest {
        val host = FakeHost()
        val a = host.file("a.png", png(300, 200))
        val b = host.file("b.png", png(200, 300))
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host, pictures = listOf(a, b)) {} } }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("file-1")).fetchSemanticsNodes().isNotEmpty() }
        onAllNodes(hasTestTag("thumb")).assertCountEquals(2)
        onNode(hasContentDescription("Move b.png up")).assertExists() // pinned: the row's name in the button's words
        onNodeWithTag("make").assertIsEnabled().performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("make") and hasText("Saved")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("make").assertIsNotEnabled()
        onNodeWithTag("down-0").performClick()
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("make") and hasText("Save as PDF")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("make").assertIsEnabled()
    }

    /**
     * APP-RULES 289 on the file tools (the 2026-11-30 sweep covered Join, Pictures and Make smaller only): after a save
     * Fill, Sign and Edit pages say "Saved" and make no second copy until something changes; Ctrl+S works in Sign too.
     */
    @Test
    fun file_tools_say_saved_until_something_changes() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        fun savedShows() = waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("make") and hasText("Saved")).fetchSemanticsNodes().isNotEmpty() }
        // Fill
        host.pdfs += listOf(host.file("form.pdf", formPdf()))
        onNodeWithTag("homeFill").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("input-name")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("input-name").performTextClearance()
        onNodeWithTag("input-name").performTextInput("Ana")
        onNodeWithTag("make").performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.size == 1 }
        savedShows()
        onNodeWithTag("make").assertIsNotEnabled()
        onNodeWithTag("input-name").performTextInput(" B")
        onNodeWithTag("make").assertIsEnabled()
        onNodeWithTag("back").performClick()
        onNodeWithTag("leaveAnyway").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("tools")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("back").performClick()
        // Sign, saved with Ctrl+S
        host.pdfs += listOf(host.file("letter.pdf", textPdf("Dear sir")))
        onNodeWithTag("homeSign").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("pad")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("pad").performTouchInput {
            down(Offset(width * 0.1f, height * 0.7f)); moveTo(Offset(width * 0.5f, height * 0.2f)); moveTo(Offset(width * 0.9f, height * 0.6f)); up()
        }
        onNodeWithTag("useSignature").performClick()
        onNodeWithTag("signPage-1").performTouchInput { click(Offset(width * 0.5f, height * 0.2f)) }
        runOnIdle { com.jurisgames.papeles.ui.Keys.commands.tryEmit(com.jurisgames.papeles.ui.KeyCommand.Save) }
        waitUntil(timeoutMillis = 10_000) { host.saved.size == 2 }
        savedShows()
        onNodeWithTag("make").assertIsNotEnabled()
        runOnIdle { com.jurisgames.papeles.ui.Keys.commands.tryEmit(com.jurisgames.papeles.ui.KeyCommand.Save) }
        waitForIdle()
        assertEquals(2, host.saved.size, "a second Ctrl+S on a saved signed copy makes no copy")
        onNodeWithTag("signPage-1").performTouchInput { click(Offset(width * 0.5f, height * 0.1f)) }
        onNodeWithTag("make").assertIsEnabled()
        onNodeWithTag("back").performClick()
        onNodeWithTag("leaveAnyway").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("tools")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("back").performClick()
        // Edit pages: a save of chosen pages leaves the whole-PDF Save as it was
        host.pdfs += listOf(host.file("three.pdf", textPdf("page one", "page two", "page three")))
        onNodeWithTag("homePages").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("card-2")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("card-2").performClick()
        onNodeWithTag("turnRight").performClick()
        onNodeWithTag("make").performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.size == 3 }
        savedShows()
        onNodeWithTag("make").assertIsNotEnabled()
        onNodeWithTag("keepChosen").assertIsEnabled()
        onNodeWithTag("turnRight").performClick()
        onNodeWithTag("make").assertIsEnabled()
    }

    /** APP-RULES 289 guard over every screen: each "make" (save) button has its "Saved" state, so none saves twice. */
    @Test
    fun every_save_button_has_a_saved_state() {
        val missing = File("../shared/src").walkTopDown().filter { it.isFile && it.extension == "kt" }.flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> l.contains("testTag(\"make\")") }.map { (i, l) -> Triple(f.name, i + 1, l) }
        }.filter { (f, i, l) ->
            // the button's label is on its own line or the next one
            val next = File("../shared/src").walkTopDown().first { it.name == f }.readLines().getOrNull(i) ?: ""
            !(l + next).contains("tr(\"Saved\")") || !(l.contains("saved == null") || l.contains("!savedAll"))
        }.map { (f, i, _) -> "$f:$i" }.toList()
        assertTrue(missing.isEmpty(), "save buttons without a Saved state (APP-RULES 289): $missing")
    }

    /** U-P19 guard: a locked PDF in Join asks for its password, then joins (it only said "locked with a password") */
    @Test
    fun join_asks_for_a_locked_files_password() = runComposeUiTest {
        val host = FakeHost()
        val locked = javaClass.getResourceAsStream("/locked-gato.pdf")!!.readBytes() // pypdf AES-128, password "gato"
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("join").performClick()
        host.pdfs += listOf(host.file("open.pdf", textPdf("page one")), host.file("locked.pdf", locked))
        onNodeWithTag("add").performClick()
        onNodeWithTag("make").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("pwField")).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(host.saved.isEmpty())
        onNodeWithTag("pwField").performTextInput("gato")
        onNodeWithTag("pwOpen").performClick()
        waitUntil(timeoutMillis = 10_000) { host.saved.isNotEmpty() }
        assertEquals(2, pages(host.saved.single().second)) // pinned: one page from each file
    }

    /** U-P8 / APP-RULE 222 guard: the open PDF can be printed and opened in another app from More (neither existed) */
    @Test
    fun the_open_pdf_prints_and_opens_in_another_app() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("lease.pdf", textPdf("page one")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("page-1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("more").performClick()
        onNodeWithTag("printDoc").performClick()
        assertEquals(listOf("lease.pdf"), host.printed)
        onNodeWithTag("more").performClick()
        onNodeWithTag("openWith").performClick()
        assertEquals(listOf("lease.pdf"), host.openedWith)
    }

    /** Firma hand-off guard: More has Ask someone to sign; the open PDF goes to the host and its note is shown */
    @Test
    fun the_open_pdf_goes_to_firma_to_be_signed() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("lease.pdf", textPdf("page one")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("page-1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("more").performClick()
        onNodeWithTag("askSign").performClick()
        assertEquals(listOf("lease.pdf"), host.askedToSign) // pinned: the one open file
        waitUntil(timeoutMillis = 5_000) { onAllNodes(androidx.compose.ui.test.hasText("Choose lease.pdf there", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    /** U-P30 guard: More has Dark pages, and the choice holds for the next PDF (pages were always bright white) */
    @Test
    fun dark_pages_stay_dark_for_the_next_pdf() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("night.pdf", textPdf("page one")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("page-1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("more").performClick()
        onNodeWithTag("darkPages").assertTextContains("Dark pages").performClick()
        assertTrue(com.jurisgames.papeles.ui.DarkPages.get(host.appFiles))
        onNodeWithTag("more").performClick()
        onNodeWithTag("darkPages").assertTextContains("Light pages")
    }

    /** U-P25 guard: Settings says what the app is and links its source and privacy policy (only Appearance before) */
    @Test
    fun settings_say_what_the_app_is() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("menu").performClick()
        onNodeWithTag("settings").performClick()
        onNodeWithTag("about").assertExists()
        onNodeWithTag("sourceLink").assertExists()
        onNodeWithTag("privacyLink").assertExists()
    }

    /** U-P26 guard: a single tap on the pad is a mark (the dot of an i drew nothing) */
    @Test
    fun a_tap_on_the_signature_pad_is_a_dot() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("letter.pdf", textPdf("Dear sir")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("sign")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("sign").performClick()
        onNodeWithTag("useSignature").assertIsNotEnabled()
        onNodeWithTag("pad").performTouchInput { click(center) }
        onNodeWithTag("useSignature").assertIsEnabled()
    }

    /** U-P27 guard: a PDF from another app over unsaved work asks first (it replaced the screen and the work was lost) */
    @Test
    fun a_file_arriving_over_unsaved_work_asks_first() = runComposeUiTest {
        val host = FakeHost()
        var incoming by mutableStateOf<Picked?>(null)
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host, incoming = incoming, onIncomingDone = { incoming = null }) {} } }
        host.pdfs += listOf(host.file("three.pdf", textPdf("page one", "page two", "page three")))
        onNodeWithTag("homePages").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("card-2")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("card-2").performClick()
        onNodeWithTag("deletePages").performClick()
        incoming = host.file("other.pdf", textPdf("another"))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("keepArrived")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("keepArrived").performClick()
        onNodeWithTag("card-3").assertExists() // still editing three.pdf
        onNodeWithTag("card-2").assertDoesNotExist()
        incoming = host.file("other.pdf", textPdf("another"))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("openArrived")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("openArrived").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("title")).fetchSemanticsNodes().any { n ->
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.any { it.text.contains("other.pdf") } == true } }
    }

    /** U-P31 guard: Recent says when a file was opened, and removing one has Undo (name only, no Undo before) */
    @Test
    fun recent_says_when_and_a_removed_file_comes_back() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("invoice.pdf", textPdf("total")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("page-1")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("back").performClick()
        onNodeWithTag("opened-invoice.pdf", useUnmergedTree = true).assertTextContains("Opened today")
        onNodeWithTag("forget-invoice.pdf").performClick()
        onNodeWithTag("recent-invoice.pdf").assertDoesNotExist()
        onNodeWithText("Undo").performClick()
        onNodeWithTag("recent-invoice.pdf").assertExists()
    }

    @Test
    fun opened_label_reads_today_yesterday_and_a_date() {
        val today = java.time.LocalDate.of(2026, 11, 24)
        fun ms(d: java.time.LocalDate) = d.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("Opened today", com.jurisgames.papeles.ui.openedLabel(ms(today), today))
        assertEquals("Opened yesterday", com.jurisgames.papeles.ui.openedLabel(ms(today.minusDays(1)), today))
        assertTrue(com.jurisgames.papeles.ui.openedLabel(ms(today.minusDays(21)), today).contains("2026"))
    }

    /** U-P21 guard: files handed to the desktop window (command line, drop): a PDF opens, else photos, else nothing */
    @Test
    fun files_given_to_the_window_are_routed() {
        val dir = Files.createTempDirectory("papeles-route").toFile()
        fun f(n: String) = File(dir, n).apply { writeBytes(byteArrayOf(1)) }
        val pdf = f("a.PDF"); val png = f("b.png"); val txt = f("c.txt")
        assertEquals("a.PDF", routeFiles(listOf(txt, png, pdf)).first?.name)
        assertTrue(routeFiles(listOf(txt, png, pdf)).second.isEmpty())
        assertEquals(listOf("b.png"), routeFiles(listOf(txt, png)).second.map { it.name })
        assertEquals(null, routeFiles(listOf(txt, File(dir, "missing.pdf"))).first)
    }

    /** U-P16 guard: the page crop above a field carries what was typed (it showed the empty field) */
    @Test
    fun the_crop_shows_what_was_typed() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("form.pdf", formPdf()))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("fill")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("fill").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("peekValue-name")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("input-name").performTextClearance()
        onNodeWithTag("input-name").performTextInput("Ana")
        onNodeWithTag("peekValue-name").assert(androidx.compose.ui.test.hasContentDescription("Ana"))
    }

    /** U-P15 guard: a placed text can be picked, moved, edited and deleted on its own (only Undo of the last before) */
    @Test
    fun a_placed_mark_is_picked_moved_edited_and_deleted() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("letter.pdf", textPdf("Dear sir")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("mark")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("mark").performClick()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.3f, height * 0.3f)) }
        onNodeWithTag("markText").performTextInput("Hola")
        onNodeWithTag("addText").performClick()
        onNodeWithTag("toolSelect").performClick()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.3f + 4f, height * 0.3f + 4f)) }
        onNodeWithTag("deleteMark").assertExists()
        // drag it down a fifth of the page: the old place is empty, the new one has it
        onNodeWithTag("markPage-1").performTouchInput {
            down(Offset(width * 0.3f + 4f, height * 0.3f + 4f)); moveTo(Offset(width * 0.3f + 4f, height * 0.4f)); moveTo(Offset(width * 0.3f + 4f, height * 0.5f + 4f)); up()
        }
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.3f + 4f, height * 0.3f + 4f)) }
        onNodeWithTag("deleteMark").assertDoesNotExist()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.3f + 4f, height * 0.5f + 4f)) }
        onNodeWithTag("editMark").performClick()
        onNodeWithTag("markText").assertTextContains("Hola")
        onNodeWithTag("markText").performTextInput(" otra vez")
        onNodeWithTag("addText").performClick()
        onNodeWithTag("make").assertIsEnabled()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.3f + 4f, height * 0.5f + 4f)) }
        onNodeWithTag("deleteMark").performClick()
        onNodeWithTag("make").assertIsNotEnabled() // the only mark is gone
    }

    /** Guard: desktop Share says what it did (it opened the PDF app, the same as Open with, and said nothing) */
    @Test
    fun desktop_share_says_the_file_was_copied() {
        val f = File.createTempFile("papeles-share", ".pdf").apply { writeBytes(byteArrayOf(1, 2, 3)); deleteOnExit() }
        val t = FileOnClipboard(f)
        assertEquals(listOf(f), t.getTransferData(java.awt.datatransfer.DataFlavor.javaFileListFlavor))
        assertEquals(f.absolutePath, t.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor))
        runComposeUiTest {
            val host = FakeHost().apply { note = "Copied" }
            setContent { AppTheme(DarkMode.Light) { com.jurisgames.papeles.ui.SavedRow(host, Picked("a.pdf", f.path) { f.readBytes() }) } }
            onNodeWithTag("shareNote").assertDoesNotExist()
            onNodeWithTag("share").performClick()
            onNodeWithTag("shareNote").assert(androidx.compose.ui.test.hasText("Copied"))
            assertEquals(listOf("a.pdf"), host.shared)
        }
    }

    /** U-P15 guard: the pen draws in the colour and width picked (it was always thin dark blue) */
    @Test
    fun the_pen_draws_in_the_picked_colour_and_width() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("letter.pdf", textPdf("Dear sir")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("mark")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("mark").performClick()
        onNodeWithTag("toolPen").performClick()
        onNodeWithTag("colour-Red").performClick()
        onNodeWithTag("width-Thick").performClick()
        onNodeWithTag("markPage-1").performTouchInput {
            down(Offset(width * 0.3f, height * 0.7f)); moveTo(Offset(width * 0.45f, height * 0.7f)); moveTo(Offset(width * 0.6f, height * 0.7f)); up()
        }
        waitForIdle()
        val img = onNodeWithTag("markPage-1").captureToImage().toPixelMap()
        val p = img[(img.width * 0.45f).toInt(), (img.height * 0.7f).toInt()]
        assertTrue(p.red > 0.6f && p.green < 0.4f && p.blue < 0.4f, "the stroke is red: $p") // pinned: 0xD32F2F
        // thick: 4 pt is still red 1 pt off the middle of the line (thin dark blue was 2 pt)
        val s = img.width / 595f // pinned: textPdf pages are A4, 595 pt wide
        val q = img[(img.width * 0.45f).toInt(), (img.height * 0.7f + 1.5f * s).toInt()]
        assertTrue(q.red > 0.6f && q.green < 0.5f, "the stroke is thick: $q")
        onNodeWithTag("toolHighlight").performClick()
        onNodeWithTag("colour-Pink").assertExists()
        onNodeWithTag("width-Thick").assertDoesNotExist()
    }

    /** Guard: a picked text or pen mark gets bigger and smaller (it could only be deleted and typed again) */
    @Test
    fun a_picked_mark_gets_bigger_and_smaller() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("letter.pdf", textPdf("Dear sir")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("mark")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("mark").performClick()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.3f, height * 0.2f)) }
        onNodeWithTag("markText").performTextInput("Hola")
        onNodeWithTag("addText").performClick()
        onNodeWithTag("toolSelect").performClick()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.3f + 4f, height * 0.2f + 4f)) }
        onNodeWithTag("markBigger").performClick()
        onNodeWithTag("editMark").performClick()
        onNodeWithTag("textSize").assertTextContains("16", substring = true) // pinned: default 12 -> next TEXT_SIZES step 16
        onNodeWithTag("addText").performClick()
        // a pen stroke a tenth of the page wide; three steps bigger (1.25^3 ~ 1.95x) it reaches past 0.47 of the width
        onNodeWithTag("toolPen").performClick()
        onNodeWithTag("markPage-1").performTouchInput {
            down(Offset(width * 0.3f, height * 0.6f)); moveTo(Offset(width * 0.35f, height * 0.6f)); moveTo(Offset(width * 0.4f, height * 0.6f)); up()
        }
        onNodeWithTag("toolSelect").performClick()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.47f, height * 0.6f)) }
        onNodeWithTag("deleteMark").assertDoesNotExist() // nothing there yet
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.35f, height * 0.6f)) }
        repeat(3) { onNodeWithTag("markBigger").performClick() }
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.9f, height * 0.9f)) } // let go of it
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.47f, height * 0.6f)) }
        onNodeWithTag("deleteMark").assertExists()
        onNodeWithTag("markSmaller").performClick()
        onNodeWithTag("markSmaller").assertIsEnabled()
    }

    /** U-P17 guard: the cleaned page can be seen before saving, and a removed page comes back with Undo */
    @Test
    fun scan_shows_the_result_and_remove_has_undo() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("scan").performClick()
        host.pictures += listOf(host.file("a.png", png(300, 400)), host.file("b.png", png(300, 400)))
        onNodeWithTag("takePhoto").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("scanPhoto")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("takePhoto").assertTextContains("Photo of the next page")
        onNodeWithTag("viewResult").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("scanResult")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("viewCorners").performClick()
        onNodeWithTag("scanPhoto").assertExists()
        onNodeWithTag("removeScan").performClick()
        onNodeWithTag("scanPage-2").assertDoesNotExist()
        onNodeWithTag("undoRemove").performClick()
        onNodeWithTag("scanPage-2").assertExists()
        onNodeWithTag("removedLine").assertDoesNotExist()
        // APP-RULE 265: after Remove, no snackbar sits over "Save as PDF": the next tap saves, and the Undo line goes
        onNodeWithTag("removeScan").performClick()
        onNodeWithTag("removedLine").assertExists()
        onAllNodes(hasText("Page removed")).assertCountEquals(1) // pinned: the line only, no snackbar copy
        onNodeWithTag("make").performClick()
        waitUntil(timeoutMillis = 15_000) { host.saved.isNotEmpty() }
        onNodeWithTag("removedLine").assertDoesNotExist()
    }

    /** U-P21 guard: the reader answers the computer's keys: Ctrl+F opens search, Page Down turns the page */
    @Test
    fun the_reader_answers_find_and_page_keys() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("three.pdf", textPdf("one", "two", "three")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("page-1")).fetchSemanticsNodes().isNotEmpty() }
        com.jurisgames.papeles.ui.Keys.commands.tryEmit(com.jurisgames.papeles.ui.KeyCommand.Find)
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("searchField")).fetchSemanticsNodes().isNotEmpty() }
        com.jurisgames.papeles.ui.Keys.commands.tryEmit(com.jurisgames.papeles.ui.KeyCommand.NextPage)
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasTestTag("pageOf")).fetchSemanticsNodes().any { n ->
            n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.any { it.text.contains("Page 2") } == true } }
    }

    /** U-P16 guard: the filled pages can be seen before saving (no look at the result before) */
    @Test
    fun the_filled_pages_can_be_seen_before_saving() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("form.pdf", formPdf()))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("fill")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("fill").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("input-name")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("previewFill").assertIsNotEnabled()
        onNodeWithTag("input-name").performTextInput("Ana")
        onNodeWithTag("previewFill").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("previewPages")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("previewClose").performClick()
        assertTrue(host.saved.isEmpty()) // seeing it saves nothing
    }

    /** U-P15 guard: Sign and Mark zoom in: the page gets bigger than it was (neither could zoom) */
    @Test
    fun sign_and_mark_zoom_in() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("letter.pdf", textPdf("Dear sir")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("mark")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("mark").performClick()
        val before = onNodeWithTag("markPage-1").fetchSemanticsNode().size.width
        onNodeWithTag("markZoomIn").performClick()
        waitForIdle()
        assertTrue(onNodeWithTag("markPage-1").fetchSemanticsNode().size.width > before * 1.3f)
        onNodeWithTag("back").performClick()
        onNodeWithTag("sign").performClick()
        onNodeWithTag("pad").performTouchInput { click(center) }
        onNodeWithTag("useSignature").performClick()
        val signBefore = onNodeWithTag("signPage-1").fetchSemanticsNode().size.width
        onNodeWithTag("signZoomIn").performClick()
        waitForIdle()
        assertTrue(onNodeWithTag("signPage-1").fetchSemanticsNode().size.width > signBefore * 1.3f)
    }

    /** U-P22 guard: with the search box or Mark's text bar open, Back closes that first (it closed the whole PDF) */
    @Test
    fun back_closes_the_search_and_the_text_bar_first() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        host.pdfs += listOf(host.file("three.pdf", textPdf("page one", "page two", "page three")))
        onNodeWithTag("open").performClick()
        waitUntil(timeoutMillis = 10_000) { onAllNodes(hasTestTag("search")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("search").performClick()
        onNodeWithTag("searchField").assertExists()
        com.jurisgames.papeles.ui.SystemBack.current!!.invoke()
        waitForIdle()
        onNodeWithTag("searchField").assertDoesNotExist()
        onNodeWithTag("search").assertExists() // still reading the PDF
        onNodeWithTag("mark").performClick()
        onNodeWithTag("toolText").performClick()
        onNodeWithTag("markPage-1").performTouchInput { click(Offset(width * 0.1f, height * 0.3f)) }
        onNodeWithTag("markText").assertExists()
        com.jurisgames.papeles.ui.SystemBack.current!!.invoke()
        waitForIdle()
        onNodeWithTag("markText").assertDoesNotExist()
        onNodeWithTag("toolText").assertExists() // still marking
    }

    @Test
    fun feedback_is_in_the_main_menu_and_says_what_is_sent() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("menu").performClick()
        onNodeWithTag("feedbackMenu").performClick()
        onNodeWithTag("feedbackSee").performClick()
        // the report names the app the endpoint expects and carries no file names (APP-RULES 67)
        onNodeWithTag("feedbackPreview").assertTextContains("\"app\": \"papeles\"", substring = true) // pinned: the endpoint's app id
        onNodeWithTag("feedbackMessage").assertExists()
    }

    @Test
    fun spanish_words_cover_every_tr_call() {
        // every literal passed to tr(...) in the shared UI has a Spanish entry (a missing one shows English to Spanish speakers)
        val src = File("../shared/src").walk().filter { it.extension == "kt" }.map { it.readText() }.joinToString("\n")
        val used = Regex("""\btr\("((?:[^"\\]|\\.)*)"""").findAll(src).map { it.groupValues[1] }.toSet()
        val missing = used.filter { it !in com.jurisgames.papeles.ui.ES }
        assertTrue(missing.isEmpty(), "no Spanish for: $missing")
    }

    /** APP-RULES 285: PDFs a picker returned while Android recreated the app reach the Join screen it brings back. */
    @Test
    fun files_picked_while_the_app_was_recreated_reach_the_screen() = runComposeUiTest {
        val host = FakeHost()
        setContent { AppTheme(DarkMode.Light) { PapelesApp(host) {} } }
        onNodeWithTag("join").performClick()
        com.jurisgames.papeles.ui.Incoming.pdfs += listOf(host.file("late.pdf", textPdf("late")), host.file("late2.pdf", textPdf("late 2")))
        waitUntil(timeoutMillis = 5_000) { onAllNodes(hasText("1. late.pdf")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("2. late2.pdf").assertExists()
        assertTrue(com.jurisgames.papeles.ui.Incoming.pdfs.isEmpty(), "the inbox is emptied by the screen that took them")
    }
}
