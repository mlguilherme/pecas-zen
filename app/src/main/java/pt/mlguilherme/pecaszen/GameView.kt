package pt.mlguilherme.pecaszen

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

class GameView(
    context: Context,
    private val sound: Sound,
    private val prog: Progress,
    val level: Int,
    private val dest: Destination
) : View(context) {

    interface Listener {
        fun onWin()
        fun onLose()
        fun onPauseTap()
        fun onBoosterTap(b: Booster)
    }

    private class TrayItem(val tile: Tile, var x: Float, var y: Float, var size: Float, val seq: Int) {
        val sx = x
        val sy = y
        val ss = size
        var fly = 0f
        var matched = false
        var t = 0f
        var cx = 0f
    }

    private class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, val max: Float, val color: Int, val size: Float, val star: Boolean) {
        var t = 0f
    }

    private class FloatText(val x: Float, var y: Float, val text: String, val color: Int) {
        var t = 0f
    }

    private class Petal(var x: Float, var y: Float, val vy: Float, val size: Float, var rot: Float, val spin: Float, val phase: Float, val color: Int)

    companion object {
        const val SLOTS = 7
        private const val FLY = 0.26f
        private const val VANISH = 0.38f
        private val WORDS = listOf("Bom!", "Ótimo!", "Zen!", "Harmonia!", "Sublime!", "Iluminado!")
        private val INK = Color.rgb(70, 45, 20)
    }

    var listener: Listener? = null
    var boostersUsed = 0
    var paused = false
    var locked = false
        private set

    private var board: Board? = null
    private var order: List<Tile> = emptyList()
    private var free = BooleanArray(0)
    private var appear = FloatArray(0)
    private var wiggle = FloatArray(0)
    private val tray = ArrayList<TrayItem>()
    private val vanishing = ArrayList<TrayItem>()
    private val undoStack = ArrayList<Int>()
    private var counter = 0
    private var hintIds = emptySet<Int>()
    private var hintT = 0f
    private var combo = 0
    private var sinceMatch = 99f
    private var comboText = ""
    private var comboT = 9f
    private var shake = 0f
    private var warned = false
    private var pendingLose = false
    private var endTimer = -1f
    private var endWin = false
    private var fireT = 0f
    private var pressed = -1

    private val particles = ArrayList<Particle>()
    private val floats = ArrayList<FloatText>()
    private val petals = ArrayList<Petal>()

    private val rnd = Random(System.nanoTime())
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val tr = RectF()
    private val path = Path()

    private var unit = 0f
    private var depth = 0f
    private var ox = 0f
    private var oy = 0f
    private var minX = 0
    private var minY = 0
    private var pad = 0f
    private var hudH = 0f
    private var botH = 0f
    private var slot = 0f
    private var boardTop = 0f
    private val trayRect = RectF()
    private val hudRect = RectF()
    private val pauseRect = RectF()
    private val boosterRects = LinkedHashMap<Booster, RectF>()
    private var bg: Bitmap? = null

    private var lastNanos = 0L
    private var time = 0f

    private val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator

    fun start(b: Board) {
        board = b
        tray.clear()
        vanishing.clear()
        undoStack.clear()
        particles.clear()
        floats.clear()
        locked = false
        pendingLose = false
        endTimer = -1f
        boostersUsed = 0
        hintIds = emptySet()
        combo = 0
        order = b.tiles.sortedWith(compareBy<Tile>({ it.layer }, { it.y }, { it.x }))
        free = BooleanArray(b.tiles.size)
        wiggle = FloatArray(b.tiles.size)
        appear = FloatArray(b.tiles.size) { i ->
            val t = b.tiles[i]
            -(0.15f + t.layer * 0.16f + (t.x + t.y) * 0.012f)
        }
        refreshFree()
        layoutBoard()
        announce(if (b.hard) "🔥 Nível difícil!" else "Nível $level")
    }

    // ---------------- layout ----------------

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w == 0 || h == 0) return
        pad = w * 0.025f
        hudH = minOf(h * 0.12f, w * 0.27f)
        botH = minOf(h * 0.1f, w * 0.19f)
        slot = (w - pad * 4) / SLOTS
        val trayH = slot + pad * 1.6f
        val trayB = h - botH - pad * 1.5f
        trayRect.set(pad, trayB - trayH, w - pad, trayB)
        hudRect.set(pad, pad, w - pad, pad + hudH)
        boardTop = hudRect.bottom + pad * 1.5f

        val bsz = botH * 0.82f
        val cy = h - botH / 2 - pad / 2
        pauseRect.set(pad * 2, cy - bsz / 2, pad * 2 + bsz, cy + bsz / 2)
        boosterRects.clear()
        val n = Booster.values().size
        val gap = (w - pad * 4 - bsz * (n + 1)) / n
        Booster.values().forEachIndexed { i, b ->
            val l = pauseRect.right + gap + i * (bsz + gap)
            boosterRects[b] = RectF(l, cy - bsz / 2, l + bsz, cy + bsz / 2)
        }

        buildBackground(w, h)
        petals.clear()
        val r = Random(level)
        repeat(12) {
            petals.add(Petal(r.nextFloat() * w, r.nextFloat() * h, h * (0.02f + r.nextFloat() * 0.03f), w * (0.012f + r.nextFloat() * 0.014f),
                r.nextFloat() * 360f, (r.nextFloat() - 0.5f) * 90f, r.nextFloat() * 6.28f,
                if (r.nextBoolean()) Color.argb(150, 255, 214, 230) else Color.argb(130, 255, 255, 255)))
        }
        layoutBoard()
    }

    private fun buildBackground(w: Int, h: Int) {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), dest.top, dest.bottom, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = RadialGradient(w * 0.82f, h * 0.2f, w * 0.55f, Color.argb(110, 255, 250, 225), Color.argb(0, 255, 250, 225), Shader.TileMode.CLAMP)
        c.drawCircle(w * 0.82f, h * 0.2f, w * 0.55f, p)
        p.shader = null
        drawMountains(c, w.toFloat(), h.toFloat(), p, Path())
        val r = Random(level)
        repeat(24) {
            p.color = Color.argb(14 + r.nextInt(26), 255, 255, 255)
            c.drawCircle(r.nextFloat() * w, r.nextFloat() * h, w * (0.015f + r.nextFloat() * 0.09f), p)
        }
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = w * 0.6f
            alpha = 34
        }
        c.drawText(dest.emoji, w / 2f, h * 0.62f, t)
        bg = bmp
    }

    private fun layoutBoard() {
        if (width == 0 || height == 0) return
        val b = board ?: return
        if (b.tiles.isEmpty()) return
        val w = width.toFloat()
        minX = b.tiles.minOf { it.x }
        minY = b.tiles.minOf { it.y }
        val bw = b.tiles.maxOf { it.x } + 2 - minX
        val bh = b.tiles.maxOf { it.y } + 2 - minY
        val maxL = b.tiles.maxOf { it.layer }
        val areaW = w - 2 * pad
        val areaH = trayRect.top - pad * 1.5f - boardTop
        val k = 0.16f
        unit = minOf(areaW / (bw + maxL * k), areaH / (bh + maxL * k), w / 9f)
        depth = unit * k
        ox = pad + (areaW - (bw + maxL * k) * unit) / 2 + maxL * depth
        oy = boardTop + (areaH - (bh + maxL * k) * unit) / 2 + maxL * depth
    }

    private fun tileRect(t: Tile, out: RectF) {
        val l = ox + (t.x - minX) * unit - t.layer * depth
        val top = oy + (t.y - minY) * unit - t.layer * depth
        out.set(l, top, l + unit * 2, top + unit * 2)
    }

    private fun slotX(i: Int) = trayRect.left + (trayRect.width() - slot * SLOTS) / 2 + i * slot
    private fun slotY() = trayRect.centerY() - slot / 2

    private fun refreshFree() {
        val b = board ?: return
        for (t in b.tiles) free[t.id] = !t.removed && b.isFree(t)
    }

    // ---------------- loop ----------------

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (lastNanos == 0L) 0.016f else minOf(0.05f, (now - lastNanos) / 1e9f)
        lastNanos = now
        if (!paused) update(dt)

        bg?.let { c.drawBitmap(it, 0f, 0f, null) }
        drawPetals(c, dt)
        drawHud(c)
        c.save()
        if (shake > 0f) c.translate((rnd.nextFloat() - 0.5f) * shake, (rnd.nextFloat() - 0.5f) * shake)
        drawTiles(c)
        drawTray(c)
        c.restore()
        drawEffects(c)
        drawBottom(c)
        if (comboT < 1.4f) {
            val k = comboT / 1.4f
            val s = if (comboT < 0.2f) 0.5f + comboT * 3f else 1.1f
            val y = (boardTop + trayRect.top) / 2
            c.save()
            c.scale(s, s, width / 2f, y)
            text.alpha = ((1 - k * k) * 255).toInt()
            outlinedText(c, text, comboText, width / 2f, y - k * slot * 0.5f, width * 0.11f, Color.rgb(255, 236, 150), Color.rgb(20, 90, 80))
            text.alpha = 255
            c.restore()
        }
        postInvalidateOnAnimation()
    }

    private fun update(dt: Float) {
        time += dt
        for (i in appear.indices) if (appear[i] < 1f) appear[i] = minOf(1f, appear[i] + dt * 3.2f)
        for (i in wiggle.indices) if (wiggle[i] > 0f) wiggle[i] = maxOf(0f, wiggle[i] - dt * 2.8f)

        tray.forEachIndexed { i, it ->
            val tx = slotX(i)
            val ty = slotY()
            if (it.fly < 1f) {
                it.fly = minOf(1f, it.fly + dt / FLY)
                val e = 1f - (1f - it.fly).let { f -> f * f * f }
                it.x = it.sx + (tx - it.sx) * e
                it.y = it.sy + (ty - it.sy) * e - sin(PI.toFloat() * it.fly) * slot * 0.8f
                it.size = it.ss + (slot - it.ss) * e
            } else {
                val k = minOf(1f, dt * 16f)
                it.x += (tx - it.x) * k
                it.y += (ty - it.y) * k
                it.size = slot
            }
        }
        val ready = tray.filter { it.matched }.groupBy { it.tile.type }.values.filter { g -> g.all { it.fly >= 1f } }
        for (g in ready) startVanish(g)

        val landed = tray.all { it.fly >= 1f }
        val count = tray.count { !it.matched }
        if (landed) {
            if (count >= SLOTS - 1 && !warned && !pendingLose) {
                warned = true
                sound.play(Sfx.WARN, vol = 0.7f)
            } else if (count < SLOTS - 2) warned = false
            if (pendingLose) {
                pendingLose = false
                shake = slot * 0.35f
                sound.play(Sfx.LOSE)
                vibrate(70)
                endWin = false
                endTimer = 0.9f
            }
        }

        for (v in vanishing) {
            v.t += dt
            v.x += (v.cx - v.x) * minOf(1f, dt * 14f)
        }
        vanishing.removeAll { it.t > VANISH }

        for (p in particles) {
            p.t += dt
            p.vy += slot * 4f * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
        }
        particles.removeAll { it.t > it.max }
        for (f in floats) {
            f.t += dt
            f.y -= slot * 0.6f * dt
        }
        floats.removeAll { it.t > 1.1f }
        comboT += dt
        sinceMatch += dt
        if (hintT > 0f) hintT -= dt
        shake = maxOf(0f, shake - dt * slot * 1.2f)

        if (endTimer >= 0f) {
            if (endWin) {
                fireT -= dt
                if (fireT <= 0f) {
                    fireT = 0.16f
                    val x = width * (0.15f + rnd.nextFloat() * 0.7f)
                    val y = boardTop + (trayRect.top - boardTop) * rnd.nextFloat() * 0.8f
                    burst(x, y, Color.HSVToColor(floatArrayOf(rnd.nextFloat() * 360f, 0.6f, 1f)), 18, true)
                }
            }
            endTimer -= dt
            if (endTimer < 0f) {
                endTimer = -1f
                if (endWin) listener?.onWin() else listener?.onLose()
            }
        }
    }

    private fun startVanish(group: List<TrayItem>) {
        val sorted = group.sortedBy { tray.indexOf(it) }
        val mid = sorted[sorted.size / 2]
        sorted.forEach {
            it.t = 0f
            it.cx = mid.x
        }
        tray.removeAll(group.toSet())
        vanishing.addAll(group)
        combo = if (sinceMatch < 4f) combo + 1 else 1
        sinceMatch = 0f
        val type = mid.tile.type
        val x = mid.x + slot / 2
        val y = mid.y + slot / 2
        sound.play(Sfx.MATCH, 1f + 0.06f * minOf(combo - 1, 8))
        burst(x, y, Art.colorOf(type), 14, true)
        burst(x, y, Color.WHITE, 6, false)
        vibrate(18)
        floats.add(FloatText(x, y - slot * 0.55f, if (combo > 1) "Combo ×$combo" else "✓", Art.colorOf(type)))
        if (combo >= 2) announce(WORDS[minOf(combo - 2, WORDS.size - 1)])
        val b = board ?: return
        if (b.cleared() && tray.isEmpty()) {
            locked = true
            endWin = true
            endTimer = 1.3f
            fireT = 0f
            sound.play(Sfx.WIN)
            vibrate(60)
            announce("Tabuleiro limpo!")
        }
    }

    private fun announce(s: String) {
        comboText = s
        comboT = 0f
    }

    @Suppress("DEPRECATION")
    private fun vibrate(ms: Long) {
        if (!prog.vibrate) return
        val v = vibrator ?: return
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        else v.vibrate(ms)
    }

    private fun burst(x: Float, y: Float, color: Int, n: Int, stars: Boolean) {
        val u = slot * 0.6f
        repeat(n) {
            val a = rnd.nextFloat() * 6.283f
            val sp = u * (1.5f + rnd.nextFloat() * 4f)
            particles.add(Particle(x, y, cos(a) * sp, sin(a) * sp - u * 2f, 0.5f + rnd.nextFloat() * 0.4f, color, u * (0.08f + rnd.nextFloat() * 0.1f), stars && rnd.nextBoolean()))
        }
    }

    // ---------------- input ----------------

    private fun buttonAt(x: Float, y: Float): Int {
        if (pauseRect.contains(x, y)) return 0
        var i = 1
        for (r in boosterRects.values) {
            if (r.contains(x, y)) return i
            i++
        }
        return -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = buttonAt(e.x, e.y)
                if (pressed < 0 && !paused) tapBoard(e.x, e.y)
            }
            MotionEvent.ACTION_UP -> {
                val p = pressed
                pressed = -1
                if (p >= 0 && buttonAt(e.x, e.y) == p && !paused) {
                    sound.play(Sfx.CLICK)
                    if (p == 0) listener?.onPauseTap() else listener?.onBoosterTap(Booster.values()[p - 1])
                }
            }
            MotionEvent.ACTION_CANCEL -> pressed = -1
        }
        return true
    }

    private fun tapBoard(x: Float, y: Float) {
        if (board == null || locked || tray.size >= SLOTS) return
        val hit = order.asReversed().firstOrNull { t ->
            !t.removed && appear[t.id] > 0f && run { tileRect(t, tr); tr.contains(x, y) }
        } ?: return
        if (!free[hit.id]) {
            wiggle[hit.id] = 1f
            sound.play(Sfx.INVALID, vol = 0.6f)
            return
        }
        pick(hit)
    }

    private fun pick(t: Tile) {
        tileRect(t, tr)
        t.removed = true
        val item = TrayItem(t, tr.left, tr.top, tr.width(), counter++)
        val idx = tray.indexOfLast { it.tile.type == t.type && !it.matched }
        tray.add(if (idx >= 0) idx + 1 else tray.size, item)
        undoStack.add(t.id)
        hintIds = emptySet()
        hintT = 0f
        refreshFree()
        if (prog.vibrate) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)

        val same = tray.filter { it.tile.type == t.type && !it.matched }
        if (same.size >= 3) {
            val group = same.take(3)
            group.forEach { it.matched = true }
            undoStack.removeAll(group.map { it.tile.id }.toSet())
        } else if (tray.count { !it.matched } >= SLOTS) {
            locked = true
            pendingLose = true
        }
    }

    // ---------------- boosters ----------------

    private fun returnToBoard(item: TrayItem) {
        tray.remove(item)
        item.tile.removed = false
        appear[item.tile.id] = 0f
    }

    fun undo(): Boolean {
        if (locked) return false
        while (undoStack.isNotEmpty()) {
            val id = undoStack.removeAt(undoStack.size - 1)
            val item = tray.firstOrNull { it.tile.id == id && !it.matched } ?: continue
            returnToBoard(item)
            refreshFree()
            sound.play(Sfx.UNDO)
            return true
        }
        return false
    }

    fun continueAfterLose() {
        tray.filter { !it.matched }.sortedByDescending { it.seq }.take(3).forEach {
            returnToBoard(it)
            undoStack.remove(it.tile.id)
        }
        refreshFree()
        locked = false
        pendingLose = false
        endTimer = -1f
        warned = false
        sound.play(Sfx.UNDO)
    }

    fun hint(): Boolean {
        val b = board ?: return false
        if (locked) return false
        val freeTiles = b.active().filter { free[it.id] }
        if (freeTiles.isEmpty()) return false
        val inTray = tray.filter { !it.matched }.groupingBy { it.tile.type }.eachCount()
        val byType = freeTiles.groupBy { it.type }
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
            ?: freeTiles.firstOrNull { inTray.containsKey(it.type) }?.let { listOf(it) }
            ?: listOf(byType.values.maxByOrNull { it.size }!!.first())
        hintIds = chosen.map { it.id }.toSet()
        hintT = 3f
        sound.play(Sfx.HINT)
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
        for ((type, c) in tray.filter { !it.matched }.groupingBy { it.tile.type }.eachCount()) {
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
        for (t in remaining) appear[t.id] = -rnd.nextFloat() * 0.5f
        hintIds = emptySet()
        sound.play(Sfx.SHUFFLE)
        return true
    }

    // ---------------- drawing ----------------

    private fun easeOutBack(a: Float): Float {
        val c1 = 1.7f
        val x = a - 1f
        return 1f + (c1 + 1f) * x * x * x + c1 * x * x
    }

    private fun sprite(c: Canvas, bmp: Bitmap, l: Float, t: Float, size: Float, scale: Float) {
        val s = size * scale
        val cx = l + size / 2
        val cy = t + size / 2
        rect.set(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2)
        c.drawBitmap(bmp, null, rect, bmpPaint)
    }

    private fun drawPetals(c: Canvas, dt: Float) {
        val w = width.toFloat()
        val h = height.toFloat()
        for (p in petals) {
            if (!paused) {
                p.y += p.vy * dt
                p.x += sin(time * 0.8f + p.phase) * w * 0.03f * dt
                p.rot += p.spin * dt
                if (p.y > h + p.size * 2) {
                    p.y = -p.size * 2
                    p.x = rnd.nextFloat() * w
                }
            }
            c.save()
            c.rotate(p.rot, p.x, p.y)
            paint.color = p.color
            rect.set(p.x - p.size, p.y - p.size * 0.55f, p.x + p.size, p.y + p.size * 0.55f)
            c.drawOval(rect, paint)
            c.restore()
        }
    }

    private fun drawTiles(c: Canvas) {
        if (board == null || unit <= 0f) return
        val bsz = (unit * 2).roundToInt()
        val pulse = 1f + 0.06f * sin(time * 9f)
        for (t in order) {
            if (t.removed) continue
            val a = appear[t.id]
            if (a <= 0f) continue
            tileRect(t, tr)
            var s = easeOutBack(a)
            val hinted = hintT > 0f && t.id in hintIds
            if (hinted) s *= pulse
            val dx = if (wiggle[t.id] > 0f) sin(time * 55f) * unit * 0.12f * wiggle[t.id] else 0f
            if (hinted) {
                Art.faceRect(tr.left + dx, tr.top, tr.width(), rect)
                val g = unit * 0.12f
                rect.inset(-g, -g)
                paint.color = Color.argb((120 + 80 * sin(time * 9f)).toInt().coerceIn(0, 255), 255, 215, 60)
                c.drawRoundRect(rect, unit * 0.45f, unit * 0.45f, paint)
            }
            sprite(c, Art.tile(t.type, bsz, !free[t.id]), tr.left + dx, tr.top, tr.width(), s)
        }
    }

    private fun woodPanel(c: Canvas, r: RectF, radius: Float, border: Int) {
        paint.color = Color.argb(70, 0, 0, 0)
        rect.set(r.left, r.top + radius * 0.25f, r.right, r.bottom + radius * 0.25f)
        c.drawRoundRect(rect, radius, radius, paint)
        paint.shader = LinearGradient(0f, r.top, 0f, r.bottom, Color.rgb(255, 250, 236), Color.rgb(236, 218, 182), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, radius, radius, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * 0.18f
        paint.color = border
        c.drawRoundRect(r, radius, radius, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawTray(c: Canvas) {
        val count = tray.count { !it.matched }
        val danger = count >= SLOTS - 2
        val border = if (danger) {
            val k = 0.5f + 0.5f * sin(time * 8f)
            Color.rgb((150 + 90 * k).toInt(), (100 - 60 * k).toInt(), (50 - 20 * k).toInt())
        } else Color.rgb(150, 105, 55)
        if (danger) {
            paint.color = Color.argb((60 + 60 * sin(time * 8f)).toInt().coerceIn(0, 255), 255, 60, 40)
            rect.set(trayRect)
            rect.inset(-pad * 0.6f, -pad * 0.6f)
            c.drawRoundRect(rect, slot * 0.35f, slot * 0.35f, paint)
        }
        woodPanel(c, trayRect, slot * 0.25f, border)
        for (i in 0 until SLOTS) {
            rect.set(slotX(i) + slot * 0.05f, slotY() + slot * 0.05f, slotX(i) + slot * 0.95f, slotY() + slot * 0.95f)
            paint.color = Color.argb(if (i < count) 30 else 50, 110, 70, 25)
            c.drawRoundRect(rect, slot * 0.18f, slot * 0.18f, paint)
        }

        val tsz = slot.roundToInt()
        val bsz = maxOf((unit * 2).roundToInt(), tsz)
        for (it in tray) {
            if (it.fly >= 1f) sprite(c, Art.tile(it.tile.type, tsz), it.x, it.y, it.size, 1f)
        }
        for (it in tray) {
            if (it.fly < 1f) sprite(c, Art.tile(it.tile.type, bsz), it.x, it.y, it.size, 1f + 0.12f * sin(PI.toFloat() * it.fly))
        }
        for (v in vanishing) {
            val s = if (v.t < 0.1f) 1f + v.t * 1.5f else maxOf(0f, 1.15f - (v.t - 0.1f) / (VANISH - 0.1f) * 1.15f)
            bmpPaint.alpha = (255 * (1f - (v.t / VANISH).let { it * it })).toInt().coerceIn(0, 255)
            sprite(c, Art.tile(v.tile.type, tsz), v.x, v.y, slot, s)
        }
        bmpPaint.alpha = 255
    }

    private fun drawEffects(c: Canvas) {
        for (p in particles) {
            paint.color = p.color
            paint.alpha = (255 * (1f - p.t / p.max)).toInt().coerceIn(0, 255)
            if (p.star) {
                c.save()
                c.rotate(p.t * 400f, p.x, p.y)
                c.drawRect(p.x - p.size, p.y - p.size * 0.35f, p.x + p.size, p.y + p.size * 0.35f, paint)
                c.drawRect(p.x - p.size * 0.35f, p.y - p.size, p.x + p.size * 0.35f, p.y + p.size, paint)
                c.restore()
            } else c.drawCircle(p.x, p.y, p.size, paint)
        }
        paint.alpha = 255
        for (f in floats) {
            text.alpha = (255 * (1f - (f.t / 1.1f).let { it * it })).toInt().coerceIn(0, 255)
            outlinedText(c, text, f.text, f.x, f.y, slot * 0.36f, Color.WHITE, Art.darker(f.color))
        }
        text.alpha = 255
    }

    private fun label(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int) {
        text.textSize = size
        text.color = color
        text.style = Paint.Style.FILL
        c.drawText(s, x, y, text)
    }

    private fun drawHud(c: Canvas) {
        val b = board ?: return
        val box = hudRect
        woodPanel(c, box, hudH * 0.16f, Color.rgb(150, 105, 55))
        val teal = Color.rgb(20, 95, 85)

        // nível
        val lw = box.width() * 0.22f
        val lx = box.left + lw / 2 + pad * 0.5f
        label(c, "Nível", lx, box.top + hudH * 0.3f, hudH * 0.15f, INK)
        outlinedText(c, text, "$level", lx, box.top + hudH * 0.78f, hudH * (if (level >= 1000) 0.3f else 0.38f),
            if (b.hard) Color.rgb(255, 150, 60) else Color.WHITE, teal)

        // destino e progresso
        val px0 = box.left + lw + pad
        val px1 = box.right - box.width() * 0.3f
        val pcx = (px0 + px1) / 2
        label(c, "${dest.emoji} ${dest.name}" + if (b.hard) " 🔥" else "", pcx, box.top + hudH * 0.34f, hudH * 0.16f, INK)
        val barT = box.top + hudH * 0.48f
        val barB = barT + hudH * 0.16f
        rect.set(px0, barT, px1, barB)
        paint.color = Color.argb(70, 110, 70, 25)
        c.drawRoundRect(rect, hudH, hudH, paint)
        val total = b.tiles.size
        val left = b.tiles.count { !it.removed } + tray.count { !it.matched }
        val fill = ((total - left).toFloat() / total).coerceIn(0f, 1f)
        if (fill > 0f) {
            rect.set(px0, barT, px0 + (px1 - px0) * fill, barB)
            paint.shader = LinearGradient(px0, 0f, px1, 0f, Color.rgb(120, 220, 180), Color.rgb(30, 150, 120), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, hudH, hudH, paint)
            paint.shader = null
        }
        label(c, if (left == 1) "falta 1 peça" else "faltam $left peças", pcx, barB + hudH * 0.24f, hudH * 0.13f, INK)

        // estrelas previstas e moedas
        val stars = when (boostersUsed) {
            0 -> 3
            1, 2 -> 2
            else -> 1
        }
        val sx = box.right - box.width() * 0.15f
        for (k in 0 until 3) {
            drawStar(c, sx + (k - 1) * hudH * 0.3f, box.top + hudH * (if (k == 1) 0.32f else 0.38f), hudH * 0.15f, k < stars)
        }
        label(c, "🪙 ${prog.coins}", sx, box.top + hudH * 0.82f, hudH * 0.16f, INK)
    }

    private fun drawStar(c: Canvas, x: Float, y: Float, r: Float, on: Boolean) {
        starPath(path, x, y, r)
        paint.color = if (on) Color.rgb(255, 205, 40) else Color.rgb(205, 190, 165)
        c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.18f
        paint.color = if (on) Color.rgb(200, 120, 0) else Color.rgb(160, 140, 115)
        c.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }

    private fun roundButton(c: Canvas, r: RectF, top: Int, bottom: Int, scale: Float) {
        val rad = r.width() / 2 * scale
        paint.color = Color.argb(80, 0, 0, 0)
        c.drawCircle(r.centerX(), r.centerY() + rad * 0.1f, rad, paint)
        paint.shader = LinearGradient(0f, r.centerY() - rad, 0f, r.centerY() + rad, top, bottom, Shader.TileMode.CLAMP)
        c.drawCircle(r.centerX(), r.centerY(), rad, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = rad * 0.1f
        paint.color = Color.WHITE
        c.drawCircle(r.centerX(), r.centerY(), rad * 0.95f, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawBottom(c: Canvas) {
        val ps = if (pressed == 0) 0.9f else 1f
        roundButton(c, pauseRect, Color.rgb(120, 220, 190), Color.rgb(20, 130, 110), ps)
        val rad = pauseRect.width() / 2 * ps
        paint.color = Color.WHITE
        val pcx = pauseRect.centerX()
        val pcy = pauseRect.centerY()
        c.drawRoundRect(pcx - rad * 0.35f, pcy - rad * 0.4f, pcx - rad * 0.1f, pcy + rad * 0.4f, rad * 0.08f, rad * 0.08f, paint)
        c.drawRoundRect(pcx + rad * 0.1f, pcy - rad * 0.4f, pcx + rad * 0.35f, pcy + rad * 0.4f, rad * 0.08f, rad * 0.08f, paint)
        var i = 1
        for ((b, r) in boosterRects) {
            val s = if (pressed == i) 0.9f else 1f
            val active = b == Booster.HINT && hintT > 0f
            roundButton(c, r, if (active) Color.rgb(255, 240, 120) else Color.rgb(255, 236, 200),
                if (active) Color.rgb(255, 170, 0) else Color.rgb(225, 165, 90), s)
            text.textSize = r.width() * 0.42f * s
            text.color = INK
            val fm = text.fontMetrics
            c.drawText(b.emoji, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2, text)
            val n = prog.boosters(b)
            val bx = r.right - r.width() * 0.1f
            val by = r.top + r.width() * 0.1f
            paint.color = if (n > 0) Color.rgb(40, 160, 120) else Color.rgb(255, 140, 0)
            c.drawCircle(bx, by, r.width() * 0.2f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r.width() * 0.03f
            paint.color = Color.WHITE
            c.drawCircle(bx, by, r.width() * 0.2f, paint)
            paint.style = Paint.Style.FILL
            text.textSize = r.width() * 0.22f
            text.color = Color.WHITE
            c.drawText(if (n > 0) "$n" else "+", bx, by + r.width() * 0.08f, text)
            i++
        }
    }
}
