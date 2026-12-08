@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.jurisgames.papeles.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jurisgames.papeles.core.Paper
import com.jurisgames.papeles.core.PhotoPoint
import com.jurisgames.papeles.core.ScanLook
import com.jurisgames.papeles.core.photoCorners
import com.jurisgames.papeles.core.photoPreview
import com.jurisgames.papeles.core.picturesToPdf
import com.jurisgames.papeles.core.scanPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The preview of a photo is drawn at most this many pixels on its longest side. */
private const val PREVIEW_SIDE = 1200u
private val EDGE = Color(0xFF2F80ED)

/** One scanned page: the photo, its size upright, where its paper's corners are (photo pixels), and its look. */
private class ScanItem(val photo: ByteArray, val w: Float, val h: Float, corners: List<Offset>, val preview: ImageBitmap) {
    val corners = mutableStateListOf<Offset>().apply { addAll(corners) }
    var look by mutableStateOf(ScanLook.DOCUMENT)
    fun whole() {
        corners.clear()
        corners.addAll(listOf(Offset(0f, 0f), Offset(w, 0f), Offset(w, h), Offset(0f, h)))
    }
}

/**
 * Scan (plan M5): take or choose a photo of each page; the paper's corners are found (drag them if needed), the page
 * is straightened and cleaned (document, grey or colour), pages can be reordered, and a PDF is saved. Everything
 * stays on the device.
 */
@Composable
fun ScanScreen(host: Host, worker: Worker, back: () -> Unit) {
    val items = remember { mutableStateListOf<ScanItem>() }
    var at by remember { mutableStateOf(0) }
    var paper by remember { mutableStateOf(Paper.A4) }
    var saved by remember { mutableStateOf<Picked?>(null) }
    // the page just removed, for its Undo line (APP-RULE 265: on the screen, not a snackbar over "Save as PDF")
    var removed by remember { mutableStateOf<Pair<Int, ScanItem>?>(null) }
    // U-P17: the cleaned page instead of the photo with its corners (the look was blind until the PDF was saved)
    var showResult by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<ImageBitmap?>(null) }

    fun add(picked: List<Picked>) {
        if (picked.isEmpty()) return
        worker.run({
            picked.map { p ->
                val bytes = p.read()
                // a photo the engine can't read is named (APP-RULES 207), not "This file isn't a PDF"
                val c = try { photoCorners(bytes) } catch (e: com.jurisgames.papeles.core.PpException.Damaged) { throw BadPictureException(p.name) }
                ScanItem(bytes, c[0], c[1], (0 until 4).map { Offset(c[2 + 2 * it], c[3 + 2 * it]) }, host.image(photoPreview(bytes, PREVIEW_SIDE)))
            }
        }) { made ->
            items.addAll(made)
            at = items.size - made.size
            removed = null
            saved = null
        }
    }

    // a photo the camera brought back after Android closed the app (MainActivity keeps it; PapelesApp reopens Scan)
    LaunchedEffect(Unit) { add(host.waitingPhotos()) }
    // photos chosen while Android closed the app (APP-RULES 285)
    LaunchedEffect(Incoming.pictures.size) { Incoming.take(Incoming.pictures).takeIf { it.isNotEmpty() }?.let(::add) }

    // APP-RULES 289: once saved the button says so and waits for a change (pages, order, corners, look or paper)
    // (watched outside composition: a corner drag doesn't redraw the whole screen for it)
    LaunchedEffect(Unit) {
        androidx.compose.runtime.snapshotFlow { items.map { Triple(it, it.look, it.corners.toList()) } to paper }
            .collect { saved = null }
    }
    fun save() {
        removed = null
        val list = items.map { Triple(it.photo, it.corners.map { c -> PhotoPoint(c.x, c.y) }, it.look) }
        val p = paper
        worker.run({ picturesToPdf(list.map { (b, c, l) -> scanPage(b, c, l) }, p) }, tr("Making the PDF…")) { bytes ->
            host.save(scanName(), bytes) { saved = it }
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopRow(tr("Scan"), guardBack(items.isNotEmpty() && saved == null, back))
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) { // U-P4
            Button(onClick = { host.takePhoto { add(it) } }, enabled = !worker.busy, modifier = Modifier.testTag("takePhoto")) {
                Text(if (items.isEmpty()) tr("Take a photo") else tr("Photo of the next page"))
            }
            OutlinedButton(onClick = { host.pickPictures { add(it) } }, enabled = !worker.busy, modifier = Modifier.testTag("add")) { Text(tr("Choose photos")) }
        }
        val cur = items.getOrNull(at)
        if (cur == null) {
            Hint(tr("Take a photo of each page, or choose photos. The pages are straightened and cleaned on this device."))
            Box(Modifier.weight(1f))
        } else {
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.Center) {
                FilterChip(selected = !showResult, onClick = { showResult = false }, label = { Text(tr("Corners")) }, modifier = Modifier.padding(end = 6.dp).testTag("viewCorners"))
                FilterChip(selected = showResult, onClick = { showResult = true }, label = { Text(tr("Result")) }, modifier = Modifier.padding(end = 6.dp).testTag("viewResult"))
                if (!showResult) Text(tr("Drag the corners to the paper's edges."), Modifier.align(Alignment.CenterVertically).testTag("scanHint"))
            }
            // U-P17: the page as it will be saved, made again when the corners or the look change
            val key = Triple(cur, cur.look, cur.corners.toList())
            LaunchedEffect(showResult, key) {
                if (!showResult) return@LaunchedEffect
                result = withContext(Dispatchers.IO) {
                    runCatching { host.image(photoPreview(scanPage(cur.photo, cur.corners.map { PhotoPoint(it.x, it.y) }, cur.look), PREVIEW_SIDE)) }.getOrNull()
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(8.dp),
                contentAlignment = Alignment.Center) {
                val ratio = (cur.w / cur.h).takeIf { it.isFinite() && it > 0.05f } ?: 0.75f
                if (showResult) {
                    val r = result
                    if (r != null) Image(r, tr("The cleaned page"), Modifier.fillMaxSize().testTag("scanResult"))
                } else Corners(cur, minOf(maxWidth, maxHeight * ratio), ratio)
            }
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { // U-P4: wraps on a small phone or a long language instead of breaking words letter by letter
                for ((l, label) in listOf(ScanLook.DOCUMENT to tr("Document"), ScanLook.GREY to tr("Grey"), ScanLook.COLOUR to tr("Colour"))) {
                    FilterChip(selected = cur.look == l, onClick = { cur.look = l }, label = { Text(label) },
                        modifier = Modifier.padding(horizontal = 4.dp).testTag("look${l.name}"))
                }
                TextButton(onClick = { cur.whole() }, modifier = Modifier.testTag("wholePhoto")) { Text(tr("Whole photo")) }
            }
            androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { // U-P4: wraps on a small phone or a long language instead of breaking words letter by letter
                TextButton(onClick = { items.add(at - 1, items.removeAt(at)); at--; saved = null; removed = null }, enabled = at > 0, modifier = Modifier.testTag("earlier")) { Text(tr("Move up")) }
                TextButton(onClick = { items.add(at + 1, items.removeAt(at)); at++; saved = null; removed = null }, enabled = at < items.size - 1, modifier = Modifier.testTag("later")) { Text(tr("Move down")) }
                TextButton(onClick = {
                    val where = at
                    val gone = items.removeAt(where); at = at.coerceAtMost(items.size - 1).coerceAtLeast(0); saved = null
                    // U-P17: Remove can be undone (the line above the page size, until the next change)
                    removed = where to gone
                }, modifier = Modifier.testTag("removeScan")) { Text(tr("Remove")) }
            }
            LazyRow(Modifier.fillMaxWidth().height(72.dp).testTag("scanPages"), horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                itemsIndexed(items) { i, it ->
                    Box(Modifier.height(64.dp).aspectRatio((it.w / it.h).coerceIn(0.3f, 3f)).border(if (i == at) 2.dp else 1.dp,
                        if (i == at) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                        .clickable { at = i }.semantics { contentDescription = tr("Page {n} of {total}", "n" to i + 1, "total" to items.size) }.testTag("scanPage-${i + 1}")) {
                        Image(it.preview, null, Modifier.fillMaxSize())
                    }
                }
            }
        }
        removed?.let { (where, gone) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }.testTag("removedLine"),
                verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Page removed"), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = {
                    items.add(where.coerceAtMost(items.size), gone); at = where.coerceAtMost(items.size - 1); saved = null; removed = null
                }, modifier = Modifier.testTag("undoRemove")) { Text(tr("Undo")) }
            }
        }
        // U-P17: one row of chips (three radio rows took room from the photo)
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.Center) {
            Text(tr("Page size"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp))
            for ((p, label) in listOf(Paper.A4 to tr("A4"), Paper.LETTER to tr("Letter"), Paper.FIT to tr("Same as the picture"))) {
                FilterChip(selected = paper == p, onClick = { paper = p }, label = { Text(label) }, modifier = Modifier.padding(end = 6.dp).testTag("paper-$p"))
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SaveKey(items.isNotEmpty() && saved == null && !worker.busy) { save() } // APP-RULES 291: Ctrl+S
            Button(onClick = { save() }, enabled = items.isNotEmpty() && saved == null && !worker.busy, modifier = Modifier.testTag("make")) { Text(if (saved != null) tr("Saved") else tr("Save as PDF")) }
        }
        SavedRow(host, saved)
    }
}

/** The photo with the paper's outline and four round handles to drag (photo pixels kept in the item). */
@Composable
private fun Corners(item: ScanItem, shown: androidx.compose.ui.unit.Dp, ratio: Float) {
    var held by remember(item) { mutableStateOf(-1) }
    // where the finger went down: the corner nearest to it is the one picked up
    var downAt by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.width(shown).aspectRatio(ratio).testTag("scanPhoto")
        .pointerInput(Unit) {
            awaitEachGesture { downAt = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial).position }
        }
        .pointerInput(item) {
            val k = { size.width / item.w }
            detectDragGestures(
                onDragStart = { _ ->
                    val o = downAt
                    // the nearest corner within a finger's reach (48 dp)
                    val near = item.corners.withIndex().minByOrNull { (_, c) -> (c * k() - o).getDistance() }
                    held = if (near != null && (near.value * k() - o).getDistance() < 48.dp.toPx()) near.index else -1
                },
                onDrag = { change, amount ->
                    val i = held
                    if (i >= 0) {
                        change.consume()
                        val c = item.corners[i] + amount / k()
                        item.corners[i] = Offset(c.x.coerceIn(0f, item.w), c.y.coerceIn(0f, item.h))
                    }
                },
                onDragEnd = { held = -1 },
                onDragCancel = { held = -1 },
            )
        }) {
        Image(item.preview, tr("The photo"), Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            val k = size.width / item.w
            val pts = item.corners.map { it * k }
            if (pts.size == 4) {
                val path = Path().apply { moveTo(pts[0].x, pts[0].y); for (p in pts.drop(1)) lineTo(p.x, p.y); close() }
                drawPath(path, EDGE.copy(alpha = 0.18f))
                drawPath(path, EDGE, style = Stroke(width = 2.dp.toPx()))
                for (p in pts) {
                    drawCircle(Color.White, 12.dp.toPx(), p)
                    drawCircle(EDGE, 12.dp.toPx(), p, style = Stroke(width = 3.dp.toPx()))
                }
            }
        }
    }
}

/** "Scan 2026-11-24.pdf" (U-P23: every scan was "Scan.pdf", in Spanish the verb "Escanear.pdf"); the date sorts. */
fun scanName(today: java.time.LocalDate = java.time.LocalDate.now()): String = tr("Scan {date}", "date" to today) + ".pdf"
