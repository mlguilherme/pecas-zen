package pt.mlguilherme.pecaszen

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.random.Random

class GameView(context: Context) : View(context) {

    interface Listener {
        fun onWin()
        fun onLose()
    }

    private class TrayItem(val tile: Tile, var x: Float, var y: Float, var size: Float, val seq: Int) {
        var tx = 0f
        var ty = 0f
        var scale = 1f
    }

    companion object {
        const val SLOTS = 7
    }

    var listener: Listener? = null
    var vibrate = true
    var boostersUsed = 0
    var locked = false
        private set

    private var board: Board? = null
    private val tray = ArrayList<TrayItem>()
    private val vanishing = ArrayList<TrayItem>()
    private val undoStack = ArrayList<Int>()
    private var counter = 0
    private var hintIds = emptySet<Int>()
    private var hintUntil = 0L
    private val rnd = Random(System.nanoTime())

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private val tr = RectF()

    private var unit = 0f
    private var depth = 0f
    private var ox = 0f
    private var oy = 0f
    private var minX = 0
    private var minY = 0
    private val trayRect = RectF()
    private var slot = 0f

    fun start(b: Board) {
        board = b
        tray.clear()
        vanishing.clear()
        undoStack.clear()
        locked = false
        boostersUsed = 0
        hintIds = emptySet()
        layoutBoard()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layoutBoard()
    }

    private fun layoutBoard() {
        if (width == 0 || height == 0) return
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = w * 0.03f
        slot = (w - pad * 4) / SLOTS
        trayRect.set(pad, h - slot - pad * 3, w - pad, h - pad)
        val b = board ?: return
        if (b.tiles.isEmpty()) return
        minX = b.tiles.minOf { it.x }
        minY = b.tiles.minOf { it.y }
        val bw = b.tiles.maxOf { it.x } + 2 - minX
        val bh = b.tiles.maxOf { it.y } + 2 - minY
        val maxL = b.tiles.maxOf { it.layer }
        val areaW = w - 2 * pad
        val areaH = trayRect.top - pad * 3
        val k = 0.16f
        unit = minOf(areaW / (bw + maxL * k), areaH / (bh + maxL * k), w / 9f)
        depth = unit * k
        ox = pad + (areaW - (bw + maxL * k) * unit) / 2 + maxL * depth
        oy = pad + (areaH - (bh + maxL * k) * unit) / 2 + maxL * depth
    }

    private fun tileRect(t: Tile, out: RectF) {
        val l = ox + (t.x - minX) * unit - t.layer * depth
        val top = oy + (t.y - minY) * unit - t.layer * depth
        out.set(l, top, l + unit * 2, top + unit * 2)
    }

    private fun slotX(i: Int) = trayRect.left + (trayRect.width() - slot * SLOTS) / 2 + i * slot
    private fun slotY() = trayRect.centerY() - slot / 2

    override fun onDraw(c: Canvas) {
        val b = board ?: return
        val showHint = SystemClock.uptimeMillis() < hintUntil
        val visible = b.tiles.filter { !it.removed }
            .sortedWith(compareBy<Tile>({ it.layer }, { it.y }, { it.x }))
        for (t in visible) {
            tileRect(t, tr)
            drawTile(c, tr.left, tr.top, tr.width(), t.type, !b.isFree(t), showHint && t.id in hintIds, 1f)
        }

        val r = slot * 0.25f
        fill.color = Color.argb(160, 255, 255, 255)
        c.drawRoundRect(trayRect, r, r, fill)
        stroke.color = Color.argb(200, 120, 90, 50)
        stroke.strokeWidth = slot * 0.04f
        c.drawRoundRect(trayRect, r, r, stroke)
        fill.color = Color.argb(40, 0, 0, 0)
        for (i in 0 until SLOTS) {
            tr.set(slotX(i) + slot * 0.06f, slotY() + slot * 0.06f, slotX(i) + slot * 0.94f, slotY() + slot * 0.94f)
            c.drawRoundRect(tr, slot * 0.15f, slot * 0.15f, fill)
        }

        var animating = showHint
        tray.forEachIndexed { i, item ->
            item.tx = slotX(i)
            item.ty = slotY()
            if (step(item)) animating = true
            drawTile(c, item.x, item.y, item.size, item.tile.type, false, false, 1f)
        }
        val iter = vanishing.iterator()
        while (iter.hasNext()) {
            val v = iter.next()
            if (!step(v)) v.scale -= 0.12f
            if (v.scale <= 0f) iter.remove() else drawTile(c, v.x, v.y, v.size, v.tile.type, false, false, v.scale)
            animating = true
        }
        if (animating) postInvalidateOnAnimation()
    }

    private fun step(item: TrayItem): Boolean {
        val dx = item.tx - item.x
        val dy = item.ty - item.y
        val ds = slot - item.size
        if (abs(dx) < 1f && abs(dy) < 1f && abs(ds) < 1f) {
            item.x = item.tx
            item.y = item.ty
            item.size = slot
            return false
        }
        item.x += dx * 0.3f
        item.y += dy * 0.3f
        item.size += ds * 0.3f
        return true
    }

    private fun drawTile(c: Canvas, x: Float, y: Float, s0: Float, type: Int, dim: Boolean, hint: Boolean, scale: Float) {
        val s = s0 * scale
        val l = x + (s0 - s) / 2
        val t = y + (s0 - s) / 2
        val g = s * 0.035f
        val e = s * 0.07f
        val r = s * 0.16f
        fill.color = if (dim) Color.rgb(140, 118, 85) else Color.rgb(196, 164, 112)
        rect.set(l + g + e * 0.5f, t + g + e, l + s - g, t + s - g)
        c.drawRoundRect(rect, r, r, fill)
        rect.set(l + g, t + g, l + s - g - e * 0.5f, t + s - g - e)
        fill.color = Color.rgb(255, 250, 236)
        c.drawRoundRect(rect, r, r, fill)
        stroke.color = if (hint) Color.rgb(255, 179, 0) else Color.rgb(222, 205, 170)
        stroke.strokeWidth = if (hint) s * 0.09f else s * 0.02f
        c.drawRoundRect(rect, r, r, stroke)
        text.textSize = s * 0.5f
        val fm = text.fontMetrics
        c.drawText(Emojis.ALL[type], rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2, text)
        if (dim) {
            fill.color = Color.argb(115, 40, 30, 20)
            c.drawRoundRect(rect, r, r, fill)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_DOWN) return true
        val b = board ?: return true
        if (locked || tray.size >= SLOTS) return true
        val hit = b.tiles.filter { !it.removed }
            .sortedWith(compareByDescending<Tile> { it.layer }.thenByDescending { it.y }.thenByDescending { it.x })
            .firstOrNull { tileRect(it, tr); tr.contains(e.x, e.y) } ?: return true
        if (b.isFree(hit)) pick(b, hit)
        return true
    }

    private fun pick(b: Board, t: Tile) {
        tileRect(t, tr)
        t.removed = true
        val item = TrayItem(t, tr.left, tr.top, tr.width(), counter++)
        val idx = tray.indexOfLast { it.tile.type == t.type }
        tray.add(if (idx >= 0) idx + 1 else tray.size, item)
        undoStack.add(t.id)
        hintIds = emptySet()
        if (vibrate) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)

        val same = tray.filter { it.tile.type == t.type }
        if (same.size >= 3) {
            same.forEach { s ->
                s.tx = slotX(tray.indexOf(s))
                s.ty = slotY()
            }
            tray.removeAll(same.toSet())
            vanishing.addAll(same)
            undoStack.removeAll(same.map { it.tile.id }.toSet())
            if (b.cleared() && tray.isEmpty()) {
                locked = true
                postDelayed({ if (isAttachedToWindow) listener?.onWin() }, 700)
            }
        } else if (tray.size >= SLOTS) {
            locked = true
            postDelayed({ if (isAttachedToWindow) listener?.onLose() }, 600)
        }
        invalidate()
    }

    fun undo(): Boolean {
        if (locked) return false
        while (undoStack.isNotEmpty()) {
            val id = undoStack.removeAt(undoStack.size - 1)
            val item = tray.firstOrNull { it.tile.id == id } ?: continue
            tray.remove(item)
            item.tile.removed = false
            invalidate()
            return true
        }
        return false
    }

    fun continueAfterLose() {
        tray.sortedByDescending { it.seq }.take(3).forEach {
            tray.remove(it)
            it.tile.removed = false
            undoStack.remove(it.tile.id)
        }
        locked = false
        invalidate()
    }

    fun hint(): Boolean {
        val b = board ?: return false
        if (locked) return false
        val free = b.active().filter { b.isFree(it) }
        if (free.isEmpty()) return false
        val inTray = tray.groupingBy { it.tile.type }.eachCount()
        val byType = free.groupBy { it.type }
        var best: List<Tile>? = null
        loop@ for (c in 2 downTo 0) {
            for ((type, list) in byType) {
                if ((inTray[type] ?: 0) == c && list.size >= 3 - c) {
                    best = list.take(3 - c)
                    break@loop
                }
            }
        }
        val chosen = best
            ?: free.firstOrNull { inTray.containsKey(it.type) }?.let { listOf(it) }
            ?: listOf(byType.values.maxByOrNull { it.size }!!.first())
        hintIds = chosen.map { it.id }.toSet()
        hintUntil = SystemClock.uptimeMillis() + 2500
        invalidate()
        return true
    }

    fun shuffle(): Boolean {
        val b = board ?: return false
        if (locked) return false
        val remaining = b.active()
        if (remaining.size < 2) return false
        val boardCounts = remaining.groupingBy { it.type }.eachCount().toMutableMap()
        val seq = ArrayList<Int>()
        // Tiles completing what's already in the tray come first in the solvable order.
        for ((type, c) in tray.groupingBy { it.tile.type }.eachCount()) {
            val need = minOf((3 - c % 3) % 3, boardCounts[type] ?: 0)
            repeat(need) { seq.add(type) }
            boardCounts[type] = (boardCounts[type] ?: 0) - need
        }
        val triples = ArrayList<Int>()
        for ((type, n) in boardCounts) repeat(n / 3) { triples.add(type) }
        triples.shuffle(rnd)
        triples.forEach { t -> repeat(3) { seq.add(t) } }
        for ((type, n) in boardCounts) repeat(n % 3) { seq.add(type) }
        LevelGenerator.assignSolvable(remaining, seq, rnd)
        hintIds = emptySet()
        invalidate()
        return true
    }
}
