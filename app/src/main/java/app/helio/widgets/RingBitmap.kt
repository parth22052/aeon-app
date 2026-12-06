package app.helio.widgets

import android.graphics.*

/** Draws a ring as a bitmap for Glance widgets (Glance has no Canvas). fraction null = empty track. */
object RingBitmap {
    fun render(px: Int, fraction: Float?, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val sw = px * 0.11f
        val rect = RectF(sw / 2, sw / 2, px - sw / 2, px - sw / 2)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = sw; strokeCap = Paint.Cap.ROUND }
        p.color = 0xFF262B38.toInt(); c.drawArc(rect, 0f, 360f, false, p)
        if (fraction != null && fraction > 0f) { p.color = color; c.drawArc(rect, -90f, 360f * fraction.coerceIn(0f, 1f), false, p) }
        return bmp
    }
}
