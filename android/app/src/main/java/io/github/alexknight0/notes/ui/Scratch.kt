package io.github.alexknight0.notes.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.alexknight0.notes.App
import io.github.alexknight0.notes.InkDoc
import io.github.alexknight0.notes.MainActivity
import io.github.alexknight0.notes.NotesData
import io.github.alexknight0.notes.Session
import io.github.alexknight0.notes.Stroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/** Pen colours; 0 = automatic ink (the theme's text colour: dark on paper, light in dark mode). */
private val INK_COLORS = listOf(0, 0xFFE5484D.toInt(), 0xFF3A7BF0.toInt(), 0xFF30A46C.toInt(), 0xFFF08C28.toInt())
private val INK_WIDTHS = listOf(2f, 4f, 8f)
private const val ERASE_RADIUS = 14f // dp

/** Accumulates the points of the stroke being drawn. */
private class StrokeBuilder(val color: Int, val width: Float) {
    val xs = ArrayList<Float>(); val ys = ArrayList<Float>(); val ps = ArrayList<Int>()
    fun add(x: Float, y: Float, p: Int) {
        if (xs.isNotEmpty() && xs.last() == x && ys.last() == y) return
        xs.add(x); ys.add(y); ps.add(p)
    }
    fun build() = Stroke(color, width, xs.toFloatArray(), ys.toFloatArray(), ps.toIntArray())
}

/** The start screen. Text comes from a local file (never synced); it appears in the first frame. */
@Composable
fun ScratchScreen(initial: String, session: Session?, data: NotesData?, activity: MainActivity, focusSignal: Int) {
    val c = LocalNotes.current
    val scope = rememberCoroutineScope()
    val state = rememberTextFieldState(initial)
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var confirmClear by remember { mutableStateOf(false) }
    var confirmClearInk by remember { mutableStateOf(false) }
    // Every change goes straight to the local file (writes are coalesced on a background thread).
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.drop(1).collect { App.instance.scratch.write(it) }
    }
    LaunchedEffect(focusSignal) { if (focusSignal > 0) focus.requestFocus() }

    // The drawing is loaded after the first frame, so launch never waits for it.
    var drawMode by rememberSaveable { mutableStateOf(false) }
    val doc = remember { InkDoc() }
    var strokes by remember { mutableStateOf<List<Stroke>>(emptyList()) }
    var canUndo by remember { mutableStateOf(false) }
    var canRedo by remember { mutableStateOf(false) }
    var inkLoaded by remember { mutableStateOf(false) }
    var maxY by remember { mutableStateOf(0f) }
    fun sync(save: Boolean = true) {
        strokes = doc.strokes; canUndo = doc.canUndo; canRedo = doc.canRedo; maxY = doc.maxY
        if (save) App.instance.ink.write(doc.strokes)
    }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        val loaded = withContext(Dispatchers.IO) { App.instance.ink.read() }
        doc.reset(loaded)
        sync(save = false)
        inkLoaded = true
    }
    var tool by remember { mutableStateOf("pen") }
    var colorIdx by remember { mutableIntStateOf(0) }
    var widthIdx by remember { mutableIntStateOf(1) }
    val scroll = rememberScrollState()
    val live = remember { mutableStateOf<StrokeBuilder?>(null) }
    var liveTick by remember { mutableIntStateOf(0) }
    var viewportH by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current.density

    LaunchedEffect(drawMode) {
        if (drawMode) { focusManager.clearFocus(); keyboard?.hide() }
    }
    BackHandler(enabled = drawMode) { drawMode = false }

    val pageH = max(viewportH / density, maxY + 240f).dp

    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().onSizeChanged { viewportH = it.height }) {
            Box(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Box(Modifier.fillMaxWidth().heightIn(min = pageH)) {
                    BasicTextField(
                        state, Modifier.fillMaxWidth().heightIn(min = pageH).padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus),
                        enabled = !drawMode,
                        textStyle = TextStyle(color = c.text, fontSize = 17.sp, lineHeight = 25.sp),
                        cursorBrush = SolidColor(c.accent),
                        decorator = { inner ->
                            Box(Modifier.fillMaxSize()) {
                                if (state.text.isEmpty()) Text("Scratch pad (stays on this device)", color = c.muted, fontSize = 17.sp)
                                inner()
                            }
                        },
                    )
                    Canvas(Modifier.matchParentSize()) {
                        val w = size.width
                        val auto = c.text
                        for (s in strokes) drawInk(s, w, density, if (s.color == 0) auto else Color(s.color))
                        liveTick // redraw while drawing
                        live.value?.let { drawInk(it.build(), w, density, if (it.color == 0) auto else Color(it.color)) }
                    }
                }
            }
            if (drawMode) {
                // Touch layer in viewport coordinates (it doesn't scroll): one finger draws or erases,
                // a second finger turns the gesture into a two-finger page scroll.
                Box(Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat()
                        val d = this.density
                        val pageW = w / d
                        fun fx(x: Float) = (x / w).coerceIn(0f, 1f)
                        fun fy(y: Float) = (y + scroll.value) / d
                        val erasing = tool == "eraser"
                        var b: StrokeBuilder? = null
                        fun pressureOf(ch: androidx.compose.ui.input.pointer.PointerInputChange) =
                            if (ch.type == PointerType.Stylus) (ch.pressure * 100).toInt().coerceIn(1, 100) else 0
                        if (erasing) {
                            doc.beginErase()
                            if (doc.eraseAt(fx(down.position.x), fy(down.position.y), pageW, ERASE_RADIUS)) sync()
                        } else {
                            b = StrokeBuilder(INK_COLORS[colorIdx], INK_WIDTHS[widthIdx])
                            b.add(fx(down.position.x), fy(down.position.y), pressureOf(down))
                            live.value = b; liveTick++
                        }
                        down.consume()
                        var scrolling = false
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size > 1 || scrolling) {
                                scrolling = true
                                b = null; live.value = null; liveTick++
                                val dy = pressed.map { it.positionChange().y }.average().toFloat()
                                scroll.dispatchRawDelta(-dy)
                                ev.changes.forEach { it.consume() }
                                continue
                            }
                            val ch = pressed[0]
                            if (erasing) {
                                for (h in ch.historical) if (doc.eraseAt(fx(h.position.x), fy(h.position.y), pageW, ERASE_RADIUS)) sync()
                                if (doc.eraseAt(fx(ch.position.x), fy(ch.position.y), pageW, ERASE_RADIUS)) sync()
                            } else {
                                val p = pressureOf(ch)
                                for (h in ch.historical) b?.add(fx(h.position.x), fy(h.position.y), p)
                                b?.add(fx(ch.position.x), fy(ch.position.y), p)
                                liveTick++
                            }
                            ch.consume()
                        }
                        val done = b
                        live.value = null
                        if (done != null) { doc.add(done.build()); sync() }
                        liveTick++
                    }
                })
            }
            Row(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!drawMode && state.text.isNotEmpty()) Pill("Clear", { confirmClear = true })
                IconButton(
                    onClick = { if (inkLoaded) drawMode = !drawMode },
                    modifier = Modifier.size(40.dp).clip(CircleShape).background(if (drawMode) c.accent else c.surface2),
                ) { Icon(Icons.Outlined.Brush, if (drawMode) "Stop drawing" else "Draw", tint = if (drawMode) Color.White else c.text) }
            }
        }
        if (drawMode) {
            Column(Modifier.fillMaxWidth().background(c.surface).padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    INK_COLORS.forEachIndexed { i, col ->
                        val sel = tool == "pen" && colorIdx == i
                        Box(
                            Modifier.size(30.dp).clip(CircleShape).background(if (col == 0) c.text else Color(col))
                                .border(if (sel) 3.dp else 1.dp, if (sel) c.accent else c.line, CircleShape)
                                .clickable { tool = "pen"; colorIdx = i },
                        )
                    }
                    Box(Modifier.size(1.dp, 24.dp).background(c.line))
                    INK_WIDTHS.forEachIndexed { i, wd ->
                        val sel = widthIdx == i
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(if (sel) c.accentSoft else Color.Transparent)
                                .clickable { widthIdx = i; tool = "pen" },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size((wd + 4).dp).clip(CircleShape).background(c.text)) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Eraser", tool == "eraser", { tool = if (tool == "eraser") "pen" else "eraser" })
                    Pill("Undo", { if (doc.undo()) sync() }, Modifier.alpha(if (canUndo) 1f else 0.4f))
                    Pill("Redo", { if (doc.redo()) sync() }, Modifier.alpha(if (canRedo) 1f else 0.4f))
                    Pill("Clear drawing", { if (strokes.isNotEmpty()) confirmClearInk = true }, Modifier.alpha(if (strokes.isNotEmpty()) 1f else 0.4f), danger = true)
                }
            }
        }
        if (!drawMode && session is Session.SignedOut && data != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Sign in to use tasks, ideas and projects synced with the website.", color = c.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Pill("Sign in", { scope.launch { data.signIn(activity) } }, primary = true)
            }
        }
    }
    if (confirmClear) ConfirmDialog("Clear the scratch pad text?", "Clear", { state.edit { replace(0, length, "") } }) { confirmClear = false }
    if (confirmClearInk) ConfirmDialog("Clear the whole drawing? (Undo brings it back.)", "Clear drawing", { if (doc.clear()) sync() }) { confirmClearInk = false }
}

/** Draws one stroke with quadratic midpoint smoothing; per-segment widths when a stylus gave pressure. */
private fun DrawScope.drawInk(s: Stroke, pageW: Float, density: Float, color: Color) {
    val n = s.size
    val base = s.width * density
    fun px(i: Int) = s.xs[i] * pageW
    fun py(i: Int) = s.ys[i] * density
    if (n == 1) { drawCircle(color, base / 2, Offset(px(0), py(0))); return }
    val pressured = s.pressure.any { it > 0 }
    if (!pressured) {
        val path = Path()
        path.moveTo(px(0), py(0))
        for (i in 1 until n - 1) path.quadraticTo(px(i), py(i), (px(i) + px(i + 1)) / 2, (py(i) + py(i + 1)) / 2)
        path.lineTo(px(n - 1), py(n - 1))
        drawPath(path, color, style = DrawStroke(base, cap = StrokeCap.Round, join = StrokeJoin.Round))
        return
    }
    // Pressure: draw each smoothed piece (midpoint to midpoint around point i) at its own width.
    for (i in 0 until n - 1) {
        val sx = if (i == 0) px(0) else (px(i - 1) + px(i)) / 2
        val sy = if (i == 0) py(0) else (py(i - 1) + py(i)) / 2
        val ex = if (i == n - 2) px(n - 1) else (px(i) + px(i + 1)) / 2
        val ey = if (i == n - 2) py(n - 1) else (py(i) + py(i + 1)) / 2
        val path = Path()
        path.moveTo(sx, sy); path.quadraticTo(px(i), py(i), ex, ey)
        val p = (s.pressure[i].coerceAtLeast(1) + s.pressure[i + 1].coerceAtLeast(1)) / 200f
        drawPath(path, color, style = DrawStroke(base * (0.4f + 1.2f * p), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
