package io.github.alexknight0.notes

import java.util.Locale
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * One freehand stroke on the scratch pad. Coordinates live in the page's content space so they
 * scroll with the text: x is a fraction of the page width (0..1, so a rotation or width change
 * rescales it), y is in dp from the top of the page. [pressure] is 0 for a finger (constant
 * width) or 1..100 for a stylus. [color] 0 = automatic ink (the theme's text colour).
 */
class Stroke(val color: Int, val width: Float, val xs: FloatArray, val ys: FloatArray, val pressure: IntArray) {
    val size get() = xs.size
    val maxY get() = ys.maxOrNull() ?: 0f
}

object Ink {
    private const val HEADER = "ink1"

    /** Text format: header line, then one line per stroke: `color,width,n;x,y,p;x,y,p…`. */
    fun encode(strokes: List<Stroke>): String {
        val sb = StringBuilder(HEADER).append('\n')
        for (s in strokes) {
            sb.append(s.color).append(',').append(String.format(Locale.ROOT, "%.1f", s.width)).append(',').append(s.size)
            for (i in 0 until s.size) {
                sb.append(';').append(String.format(Locale.ROOT, "%.4f,%.1f,%d", s.xs[i], s.ys[i], s.pressure[i]))
            }
            sb.append('\n')
        }
        return sb.toString()
    }

    /** Tolerant: a wrong header gives an empty drawing, a damaged line is skipped. */
    fun decode(text: String): List<Stroke> {
        val lines = text.lineSequence()
        val it = lines.iterator()
        if (!it.hasNext() || it.next() != HEADER) return emptyList()
        val out = ArrayList<Stroke>()
        while (it.hasNext()) {
            val line = it.next()
            if (line.isEmpty()) continue
            runCatching {
                val parts = line.split(';')
                val h = parts[0].split(',')
                val n = h[2].toInt()
                if (n < 1 || parts.size != n + 1) return@runCatching
                val xs = FloatArray(n); val ys = FloatArray(n); val ps = IntArray(n)
                for (i in 0 until n) {
                    val p = parts[i + 1].split(',')
                    xs[i] = p[0].toFloat(); ys[i] = p[1].toFloat(); ps[i] = p[2].toInt()
                }
                out.add(Stroke(h[0].toInt(), h[1].toFloat(), xs, ys, ps))
            }
        }
        return out
    }

    /** Distance from (px,py) to segment a-b. */
    fun segDist(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else min(1f, max(0f, ((px - ax) * dx + (py - ay) * dy) / len2))
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** Is the point (x as page fraction, y dp) within [radius] dp of the stroke, on a page [pageW] dp wide? */
    fun hits(s: Stroke, x: Float, y: Float, pageW: Float, radius: Float): Boolean {
        val px = x * pageW
        val r = radius + s.width / 2
        if (s.size == 1) return hypot(px - s.xs[0] * pageW, y - s.ys[0]) <= r
        for (i in 0 until s.size - 1) {
            if (segDist(px, y, s.xs[i] * pageW, s.ys[i], s.xs[i + 1] * pageW, s.ys[i + 1]) <= r) return true
        }
        return false
    }
}

/** The drawing plus snapshot-based undo/redo (strokes are immutable, so snapshots are cheap). */
class InkDoc(initial: List<Stroke> = emptyList(), private val limit: Int = 100) {
    var strokes: List<Stroke> = initial
        private set
    private val undoStack = ArrayList<List<Stroke>>()
    private val redoStack = ArrayList<List<Stroke>>()
    private var freshErase = false

    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()
    val maxY get() = strokes.maxOfOrNull { it.maxY } ?: 0f

    private fun push() {
        undoStack.add(strokes)
        if (undoStack.size > limit) undoStack.removeAt(0)
        redoStack.clear()
    }

    /** Replace the drawing (initial load) with no undo history. */
    fun reset(list: List<Stroke>) { strokes = list; undoStack.clear(); redoStack.clear() }

    fun add(s: Stroke) { push(); strokes = strokes + s }

    /** Start one erase gesture: all strokes removed until the next call become a single undo step. */
    fun beginErase() { freshErase = true }

    fun eraseAt(x: Float, y: Float, pageW: Float, radius: Float): Boolean {
        val keep = strokes.filterNot { Ink.hits(it, x, y, pageW, radius) }
        if (keep.size == strokes.size) return false
        if (freshErase) { push(); freshErase = false }
        strokes = keep
        return true
    }

    fun clear(): Boolean {
        if (strokes.isEmpty()) return false
        push(); strokes = emptyList(); return true
    }

    fun undo(): Boolean {
        if (undoStack.isEmpty()) return false
        redoStack.add(strokes); strokes = undoStack.removeAt(undoStack.size - 1); return true
    }

    fun redo(): Boolean {
        if (redoStack.isEmpty()) return false
        undoStack.add(strokes); strokes = redoStack.removeAt(redoStack.size - 1); return true
    }
}
