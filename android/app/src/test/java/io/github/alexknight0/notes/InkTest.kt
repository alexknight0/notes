package io.github.alexknight0.notes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InkTest {
    private fun line(x0: Float, y0: Float, x1: Float, y1: Float, color: Int = 0) =
        Stroke(color, 3f, floatArrayOf(x0, x1), floatArrayOf(y0, y1), intArrayOf(0, 0))

    @Test fun roundTrip() {
        val a = Stroke(-0x1b7b3, 4.5f, floatArrayOf(0.1f, 0.25f, 0.9f), floatArrayOf(10f, 20.5f, 300f), intArrayOf(0, 40, 100))
        val b = Stroke(0, 2f, floatArrayOf(0.5f), floatArrayOf(7f), intArrayOf(0))
        val back = Ink.decode(Ink.encode(listOf(a, b)))
        assertEquals(2, back.size)
        assertEquals(a.color, back[0].color)
        assertEquals(4.5f, back[0].width)
        assertEquals(listOf(0.1f, 0.25f, 0.9f), back[0].xs.toList())
        assertEquals(listOf(10f, 20.5f, 300f), back[0].ys.toList())
        assertEquals(listOf(0, 40, 100), back[0].pressure.toList())
        assertEquals(1, back[1].size)
    }

    @Test fun decodeIsTolerant() {
        assertTrue(Ink.decode("").isEmpty())
        assertTrue(Ink.decode("garbage\n0,2.0,1;0.5,1.0,0\n").isEmpty())
        val ok = Ink.encode(listOf(line(0f, 0f, 1f, 1f)))
        val damaged = ok + "0,2.0,3;0.1,1.0,0\n" + "x,y\n"
        assertEquals(1, Ink.decode(damaged).size)
    }

    @Test fun eraseRemovesOnlyHitStrokes() {
        val doc = InkDoc()
        doc.add(line(0.1f, 50f, 0.9f, 50f))
        doc.add(line(0.1f, 400f, 0.9f, 400f))
        doc.beginErase()
        assertFalse(doc.eraseAt(0.5f, 200f, 400f, 12f))
        assertTrue(doc.eraseAt(0.5f, 55f, 400f, 12f))
        assertEquals(1, doc.strokes.size)
        assertEquals(400f, doc.strokes[0].ys[0])
    }

    @Test fun eraseGestureIsOneUndoStep() {
        val doc = InkDoc()
        doc.add(line(0.1f, 50f, 0.9f, 50f))
        doc.add(line(0.1f, 80f, 0.9f, 80f))
        doc.beginErase()
        doc.eraseAt(0.5f, 50f, 400f, 10f)
        doc.eraseAt(0.5f, 80f, 400f, 10f)
        assertEquals(0, doc.strokes.size)
        assertTrue(doc.undo())
        assertEquals(2, doc.strokes.size)
    }

    @Test fun undoRedoAndClear() {
        val doc = InkDoc()
        assertFalse(doc.undo()); assertFalse(doc.redo()); assertFalse(doc.clear())
        doc.add(line(0f, 0f, 1f, 0f))
        doc.add(line(0f, 9f, 1f, 9f))
        assertTrue(doc.undo())
        assertEquals(1, doc.strokes.size)
        assertTrue(doc.canRedo)
        assertTrue(doc.redo())
        assertEquals(2, doc.strokes.size)
        assertTrue(doc.clear())
        assertEquals(0, doc.strokes.size)
        assertTrue(doc.undo())
        assertEquals(2, doc.strokes.size)
        doc.undo()
        doc.add(line(0f, 3f, 1f, 3f)) // a new stroke drops the redo history
        assertFalse(doc.canRedo)
    }

    @Test fun widthChangeScalesX() {
        // The same page fraction hits on a narrow and a wide page at different dp positions.
        val s = line(0.5f, 10f, 0.5f, 100f)
        assertTrue(Ink.hits(s, 0.5f, 50f, 300f, 5f))
        assertTrue(Ink.hits(s, 0.5f, 50f, 800f, 5f))
        assertFalse(Ink.hits(s, 0.6f, 50f, 800f, 5f))
    }

    @Test fun maxYTracksLowestPoint() {
        val doc = InkDoc()
        assertEquals(0f, doc.maxY)
        doc.add(line(0f, 10f, 1f, 640f))
        assertEquals(640f, doc.maxY)
    }
}
