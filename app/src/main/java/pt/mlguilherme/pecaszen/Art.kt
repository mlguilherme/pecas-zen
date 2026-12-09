package pt.mlguilherme.pecaszen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader

object Art {
    private val cache = object : LinkedHashMap<Long, Bitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Bitmap>?) = size > 220
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private val path = Path()

    private fun hue(type: Int) = (type * 137.508f) % 360f

    /** Saturated colour of a tile type, for particles and texts. */
    fun colorOf(type: Int): Int = Color.HSVToColor(floatArrayOf(hue(type), 0.65f, 1f))

    fun darker(c: Int, k: Float = 0.45f): Int =
        Color.rgb((Color.red(c) * (1 - k)).toInt(), (Color.green(c) * (1 - k)).toInt(), (Color.blue(c) * (1 - k)).toInt())

    /** Face area of a tile sprite whose footprint is [s] at ([l], [t]). */
    fun faceRect(l: Float, t: Float, s: Float, out: RectF) {
        val g = s * 0.035f
        val e = s * 0.08f
        out.set(l + g, t + g, l + s - g - e * 0.6f, t + s - g - e)
    }

    /** Sprite of a tile ([type] < 0 = blank) with an [s]×[s] footprint. */
    @Synchronized
    fun tile(type: Int, s: Int, dim: Boolean = false): Bitmap {
        val size = maxOf(s, 8)
        val key = (type.toLong() shl 32) or (size.toLong() shl 1) or (if (dim) 1L else 0L)
        cache[key]?.let { return it }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), type, size.toFloat(), dim)
        cache[key] = bmp
        return bmp
    }

    private fun draw(c: Canvas, type: Int, s: Float, dim: Boolean) {
        val g = s * 0.035f
        val e = s * 0.08f
        val r = s * 0.17f
        val face = RectF()
        faceRect(0f, 0f, s, face)

        // sombra
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(55, 0, 0, 0)
        rect.set(g + e * 0.9f, g + e * 1.5f, s - g * 0.2f, s - g * 0.2f)
        c.drawRoundRect(rect, r, r, paint)

        // costas em jade
        rect.set(g + e * 0.6f, g + e, s - g, s - g)
        paint.shader = LinearGradient(0f, rect.top, 0f, rect.bottom,
            if (dim) Color.rgb(50, 120, 100) else Color.rgb(90, 195, 160),
            if (dim) Color.rgb(20, 70, 60) else Color.rgb(25, 115, 95), Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, r, r, paint)
        paint.shader = null

        // camada de marfim intermédia
        rect.set(g + e * 0.3f, g + e * 0.5f, s - g - e * 0.3f, s - g - e * 0.5f)
        paint.color = if (dim) Color.rgb(170, 155, 130) else Color.rgb(232, 216, 184)
        c.drawRoundRect(rect, r, r, paint)

        // face
        paint.shader = LinearGradient(0f, face.top, 0f, face.bottom,
            Color.rgb(255, 254, 247), Color.rgb(240, 228, 200), Shader.TileMode.CLAMP)
        c.drawRoundRect(face, r, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = s * 0.016f
        paint.color = Color.rgb(200, 178, 135)
        c.drawRoundRect(face, r, r, paint)
        rect.set(face)
        rect.inset(s * 0.035f, s * 0.035f)
        paint.strokeWidth = s * 0.018f
        paint.color = Color.argb(150, 255, 255, 255)
        c.drawRoundRect(rect, r * 0.75f, r * 0.75f, paint)
        paint.style = Paint.Style.FILL

        val cx = face.centerX()
        val cy = face.centerY()
        val fw = face.width()
        if (type >= 0) {
            val h = hue(type)
            val br = fw * 0.36f
            paint.shader = RadialGradient(cx - br * 0.3f, cy - br * 0.35f, br * 1.3f,
                Color.HSVToColor(floatArrayOf(h, 0.08f, 1f)), Color.HSVToColor(floatArrayOf(h, 0.3f, 1f)), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, br, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = s * 0.014f
            paint.color = Color.HSVToColor(140, floatArrayOf(h, 0.5f, 0.85f))
            c.drawCircle(cx, cy, br, paint)
            paint.style = Paint.Style.FILL

            text.textSize = fw * 0.5f
            text.alpha = 255
            val fm = text.fontMetrics
            c.drawText(Emojis.ALL[type], cx, cy - (fm.ascent + fm.descent) / 2, text)
        }

        // brilho
        c.save()
        path.reset()
        path.addRoundRect(face, r, r, Path.Direction.CW)
        c.clipPath(path)
        paint.shader = LinearGradient(0f, face.top, 0f, face.top + face.height() * 0.45f,
            Color.argb(140, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        rect.set(face.left - fw * 0.1f, face.top - face.height() * 0.3f, face.right + fw * 0.1f, face.top + face.height() * 0.45f)
        c.drawOval(rect, paint)
        paint.shader = null
        if (dim) {
            paint.color = Color.argb(120, 45, 35, 25)
            c.drawRoundRect(face, r, r, paint)
        }
        c.restore()
    }
}
