package pt.mlguilherme.pecaszen

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

fun starPath(path: Path, x: Float, y: Float, r: Float) {
    path.reset()
    for (i in 0 until 10) {
        val a = Math.toRadians(-90.0 + i * 36.0)
        val rad = if (i % 2 == 0) r else r * 0.45f
        val px = x + (rad * cos(a)).toFloat()
        val py = y + (rad * sin(a)).toFloat()
        if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
    }
    path.close()
}

fun outlinedText(c: Canvas, p: Paint, s: String, x: Float, y: Float, size: Float, fill: Int, stroke: Int) {
    val a = p.alpha
    p.textSize = size
    p.style = Paint.Style.STROKE
    p.strokeWidth = size * 0.16f
    p.color = stroke
    p.alpha = a
    c.drawText(s, x, y, p)
    p.style = Paint.Style.FILL
    p.color = fill
    p.alpha = a
    c.drawText(s, x, y, p)
}

/** Two soft mountain ranges in the lower part of the screen. */
fun drawMountains(c: Canvas, w: Float, h: Float, p: Paint, path: Path) {
    val ranges = listOf(
        Triple(0.66f, 0.12f, Color.argb(42, 255, 255, 255)),
        Triple(0.78f, 0.09f, Color.argb(36, 0, 45, 45))
    )
    ranges.forEachIndexed { k, (base, amp, color) ->
        path.reset()
        path.moveTo(0f, h)
        val steps = 9
        for (i in 0..steps) {
            val x = w * i / steps
            val peak = 0.5f + 0.5f * sin(i * 1.7f + k * 2.3f)
            path.lineTo(x, h * (base - amp * peak * (0.6f + 0.4f * abs(sin(i * 0.53f + k)))))
        }
        path.lineTo(w, h)
        path.close()
        p.shader = null
        p.color = color
        c.drawPath(path, p)
    }
}

private fun View.dpf(v: Float) = v * resources.displayMetrics.density

private fun hardLevel(n: Int) = LevelGenerator.params(n).hard

class MapView(context: Context, private val prog: Progress) : View(context) {
    var onLevel: ((Int) -> Unit)? = null

    private val spacing = dpf(105f)
    private val radius = dpf(27f)
    private val pad = dpf(260f)
    private val scroller = OverScroller(context)
    private var camY = 0f
    private var pendingFocus = -1
    private var time = 0f
    private var last = 0L

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    private val rect = RectF()

    private val max = LevelGenerator.MAX_LEVEL
    private val worldH get() = max * spacing + pad * 2
    private val maxCam get() = maxOf(0f, worldH - height)

    private fun block(n: Int) = (n - 1) / Destinations.LEVELS_PER
    private fun worldY(n: Int) = worldH - pad - (n - 0.5f) * spacing
    private fun nodeX(n: Int) = width / 2f + sin(n * 0.85f) * width * 0.27f

    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            scroller.forceFinished(true)
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            camY = (camY + dy).coerceIn(0f, maxCam)
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            scroller.fling(0, camY.toInt(), 0, -vy.toInt(), 0, 0, 0, maxCam.toInt())
            return true
        }

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val wy = e.y + camY
            val n = ((worldH - pad - wy) / spacing + 0.5f).toInt()
            for (k in n - 1..n + 1) {
                if (k !in 1..max) continue
                val dx = e.x - nodeX(k)
                val dy = wy - worldY(k)
                if (dx * dx + dy * dy < radius * radius * 2.2f && k <= prog.level) {
                    onLevel?.invoke(k)
                    return true
                }
            }
            return false
        }
    })

    fun focus(level: Int) {
        if (height == 0) {
            pendingFocus = level
            return
        }
        camY = (worldY(level) - height * 0.6f).coerceIn(0f, maxCam)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (pendingFocus > 0) {
            val l = pendingFocus
            pendingFocus = -1
            focus(l)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = detector.onTouchEvent(event) || true

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        if (last != 0L) time += minOf(0.05f, (now - last) / 1e9f)
        last = now
        if (scroller.computeScrollOffset()) camY = scroller.currY.toFloat().coerceIn(0f, maxCam)
        val w = width.toFloat()
        val h = height.toFloat()
        val current = prog.level

        val nTop = ((worldH - pad - camY) / spacing + 1).toInt().coerceIn(1, max)
        val nBot = ((worldH - pad - camY - h) / spacing - 1).toInt().coerceIn(1, max)
        val bTop = block(nTop)
        val bBot = block(nBot)

        // fundo por destino
        for (bk in bBot..bTop) {
            val first = bk * Destinations.LEVELS_PER + 1
            val lastL = first + Destinations.LEVELS_PER - 1
            val d = Destinations.forLevel(first)
            val yBottom = if (bk == 0) h + 10 else worldY(first) + spacing / 2 - camY
            val yTop = if (lastL >= max) -10f else worldY(lastL) - spacing / 2 - camY
            paint.shader = LinearGradient(0f, yTop, 0f, yBottom, d.bottom, d.top, Shader.TileMode.CLAMP)
            c.drawRect(0f, yTop, w, yBottom, paint)
            paint.shader = null
            val r = Random(bk)
            repeat(8) {
                paint.color = Color.argb(22 + r.nextInt(25), 255, 255, 255)
                c.drawCircle(r.nextFloat() * w, yTop + r.nextFloat() * (yBottom - yTop), w * (0.04f + r.nextFloat() * 0.1f), paint)
            }
        }

        // decorações
        val deco = (radius * 1.25f).toInt()
        for (n in nBot..nTop) {
            if (n % 2 != 0) continue
            val r = Random(n * 13)
            val side = if (sin(n * 0.85f) > 0) -1 else 1
            val x = w / 2 + side * w * (0.3f + r.nextFloat() * 0.12f)
            val y = worldY(n) - camY + (r.nextFloat() - 0.5f) * spacing
            c.save()
            c.rotate((r.nextFloat() - 0.5f) * 40f, x, y)
            bmpPaint.alpha = 190
            rect.set(x - deco / 2f, y - deco / 2f, x + deco / 2f, y + deco / 2f)
            c.drawBitmap(Art.tile(r.nextInt(Emojis.ALL.size), deco), null, rect, bmpPaint)
            c.restore()
        }
        bmpPaint.alpha = 255

        // caminho
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        for (n in nBot until nTop) {
            val x1 = nodeX(n); val y1 = worldY(n) - camY
            val x2 = nodeX(n + 1); val y2 = worldY(n + 1) - camY
            paint.strokeWidth = radius * 0.7f
            paint.color = Color.argb(140, 255, 255, 255)
            c.drawLine(x1, y1, x2, y2, paint)
            paint.strokeWidth = radius * 0.22f
            paint.color = if (n < current) Color.rgb(40, 160, 130) else Color.argb(120, 120, 120, 120)
            c.drawLine(x1, y1, x2, y2, paint)
        }
        paint.style = Paint.Style.FILL

        // faixas de destino
        for (bk in bBot..bTop) {
            val first = bk * Destinations.LEVELS_PER + 1
            val y = worldY(first) + spacing * 0.5f - camY
            if (y < -50 || y > h + 50) continue
            val d = Destinations.forLevel(first)
            val round = Destinations.round(first)
            rect.set(w * 0.1f, y - radius * 0.6f, w * 0.9f, y + radius * 0.6f)
            paint.color = Color.argb(90, 0, 0, 0)
            c.drawRoundRect(rect.left, rect.top + 6, rect.right, rect.bottom + 6, radius, radius, paint)
            paint.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, Color.rgb(90, 200, 170), Color.rgb(20, 120, 100), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, radius, radius, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = radius * 0.1f
            paint.color = Color.WHITE
            c.drawRoundRect(rect, radius, radius, paint)
            paint.style = Paint.Style.FILL
            val title = "✈ ${d.emoji} ${d.name}" + if (round > 0) "  (${round + 1}ª volta)" else ""
            outlinedText(c, text, title, w / 2, y + radius * 0.2f, radius * 0.55f, Color.WHITE, Color.rgb(10, 70, 60))
        }

        // nós
        for (n in nBot..nTop) {
            val x = nodeX(n)
            val y = worldY(n) - camY
            val stars = prog.levelStars(n)
            val isCurrent = n == current
            val rad = if (isCurrent) radius * (1.1f + 0.06f * sin(time * 5f)) else radius
            paint.color = Color.argb(90, 0, 0, 0)
            c.drawCircle(x, y + rad * 0.15f, rad, paint)
            val (ca, cb) = when {
                isCurrent -> Color.rgb(255, 230, 90) to Color.rgb(255, 150, 0)
                n < current -> Color.rgb(130, 230, 195) to Color.rgb(20, 130, 105)
                else -> Color.rgb(200, 195, 190) to Color.rgb(125, 120, 115)
            }
            paint.shader = RadialGradient(x - rad * 0.3f, y - rad * 0.4f, rad * 1.4f, ca, cb, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, rad, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = rad * 0.12f
            paint.color = Color.WHITE
            c.drawCircle(x, y, rad * 0.94f, paint)
            paint.style = Paint.Style.FILL
            outlinedText(c, text, "$n", x, y + rad * 0.22f, rad * (if (n >= 1000) 0.48f else 0.62f), Color.WHITE, Color.argb(200, 20, 70, 60))
            if (hardLevel(n)) {
                text.textSize = rad * 0.7f
                c.drawText("🔥", x + rad * 0.95f, y + rad * 0.95f, text)
            }
            if (stars > 0) {
                for (k in 0 until 3) {
                    starPath(path, x + (k - 1) * rad * 0.62f, y - rad * 1.12f - (if (k == 1) rad * 0.12f else 0f), rad * 0.3f)
                    paint.color = if (k < stars) Color.rgb(255, 205, 40) else Color.argb(160, 110, 110, 110)
                    c.drawPath(path, paint)
                }
            }
            if (isCurrent) {
                val py = y - rad * 2.2f - abs(sin(time * 3f)) * rad * 0.4f
                path.reset()
                path.moveTo(x, py + rad * 0.9f)
                path.lineTo(x - rad * 0.45f, py + rad * 0.2f)
                path.lineTo(x + rad * 0.45f, py + rad * 0.2f)
                path.close()
                paint.color = Color.rgb(230, 60, 60)
                c.drawPath(path, paint)
                c.drawCircle(x, py, rad * 0.55f, paint)
                paint.color = Color.WHITE
                c.drawCircle(x, py, rad * 0.28f, paint)
            }
        }
        postInvalidateOnAnimation()
    }
}

class TitleView(context: Context) : View(context) {
    private class Fly(var x: Float, var y: Float, val speed: Float, val type: Int, val size: Float, var rot: Float, val spin: Float)

    private val flies = ArrayList<Fly>()
    private val rnd = Random(5)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()
    private var last = 0L
    private var time = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        flies.clear()
        repeat(18) {
            flies.add(Fly(rnd.nextFloat() * w, rnd.nextFloat() * h, h * (0.03f + rnd.nextFloat() * 0.06f),
                rnd.nextInt(Emojis.ALL.size), w * (0.12f + rnd.nextFloat() * 0.1f), (rnd.nextFloat() - 0.5f) * 50f, (rnd.nextFloat() - 0.5f) * 40f))
        }
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else minOf(0.05f, (now - last) / 1e9f)
        last = now
        time += dt
        val w = width.toFloat()
        val h = height.toFloat()
        paint.shader = LinearGradient(0f, 0f, 0f, h, Color.rgb(150, 225, 205), Color.rgb(35, 85, 130), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = RadialGradient(w * 0.5f, h * 0.3f, w * 0.6f, Color.argb(120, 255, 245, 210), Color.argb(0, 255, 245, 210), Shader.TileMode.CLAMP)
        c.drawCircle(w * 0.5f, h * 0.3f, w * 0.6f, paint)
        paint.shader = null
        drawMountains(c, w, h, paint, path)
        for (f in flies) {
            f.y -= f.speed * dt
            f.rot += f.spin * dt
            if (f.y < -f.size) {
                f.y = h + f.size
                f.x = rnd.nextFloat() * w
            }
            c.save()
            c.rotate(f.rot, f.x, f.y)
            rect.set(f.x - f.size / 2, f.y - f.size / 2, f.x + f.size / 2, f.y + f.size / 2)
            bmpPaint.alpha = 200
            c.drawBitmap(Art.tile(f.type, f.size.toInt()), null, rect, bmpPaint)
            c.restore()
        }
        val s = 1f + 0.03f * sin(time * 2f)
        c.save()
        c.scale(s, s, w / 2, h * 0.25f)
        c.rotate(-3f, w / 2, h * 0.25f)
        outlinedText(c, text, "Peças", w / 2, h * 0.22f, w * 0.22f, Color.rgb(255, 236, 150), Color.rgb(15, 80, 70))
        outlinedText(c, text, "Zen", w / 2, h * 0.34f, w * 0.2f, Color.WHITE, Color.rgb(15, 80, 70))
        c.restore()
        postInvalidateOnAnimation()
    }
}

class WheelView(context: Context, private val labels: List<String>, private val sound: Sound) : View(context) {
    private var angle = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()
    private val path = Path()
    var spinning = false
        private set

    fun spin(target: Int, done: () -> Unit) {
        if (spinning) return
        spinning = true
        val seg = 360f / labels.size
        val norm = ((-(target + 0.5f) * seg) % 360f + 360f) % 360f
        val end = angle - angle % 360f + 360f * 6 + norm
        var lastSeg = floor(angle / seg).toInt()
        ValueAnimator.ofFloat(angle, end).apply {
            duration = 4200
            interpolator = DecelerateInterpolator(2.2f)
            addUpdateListener {
                angle = it.animatedValue as Float
                val s = floor(angle / seg).toInt()
                if (s != lastSeg) {
                    lastSeg = s
                    sound.play(Sfx.TICK, vol = 0.5f)
                }
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    spinning = false
                    done()
                }
            })
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = minOf(w, h) / 2 * 0.86f
        val cx = w / 2
        val cy = h / 2 + r * 0.06f
        val seg = 360f / labels.size
        paint.color = Color.argb(90, 0, 0, 0)
        c.drawCircle(cx, cy + r * 0.05f, r * 1.06f, paint)
        paint.color = Color.rgb(160, 115, 60)
        c.drawCircle(cx, cy, r * 1.06f, paint)
        rect.set(cx - r, cy - r, cx + r, cy + r)
        val colors = intArrayOf(Color.rgb(40, 160, 130), Color.rgb(255, 250, 236), Color.rgb(240, 150, 60), Color.rgb(236, 222, 190))
        for (i in labels.indices) {
            paint.color = colors[i % colors.size]
            c.drawArc(rect, -90f + angle + i * seg, seg, true, paint)
        }
        for (i in labels.indices) {
            c.save()
            c.rotate(angle + (i + 0.5f) * seg, cx, cy)
            text.textSize = r * 0.17f
            text.color = if (i % 2 == 0) Color.WHITE else Color.rgb(80, 50, 20)
            c.drawText(labels[i], cx, cy - r * 0.62f, text)
            c.restore()
        }
        for (i in 0 until labels.size * 2) {
            val a = Math.toRadians((angle + i * seg / 2 - 90).toDouble())
            paint.color = Color.WHITE
            c.drawCircle(cx + (r * cos(a)).toFloat(), cy + (r * sin(a)).toFloat(), r * 0.025f, paint)
        }
        paint.shader = RadialGradient(cx - r * 0.05f, cy - r * 0.05f, r * 0.2f, Color.rgb(255, 240, 150), Color.rgb(230, 120, 0), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r * 0.16f, paint)
        paint.shader = null
        path.reset()
        path.moveTo(cx, cy - r * 0.82f)
        path.lineTo(cx - r * 0.12f, cy - r * 1.14f)
        path.lineTo(cx + r * 0.12f, cy - r * 1.14f)
        path.close()
        paint.color = Color.rgb(15, 110, 95)
        c.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.02f
        paint.color = Color.WHITE
        c.drawPath(path, paint)
        paint.style = Paint.Style.FILL
    }
}
