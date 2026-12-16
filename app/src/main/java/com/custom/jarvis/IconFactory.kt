package com.custom.jarvis

import android.content.res.Resources
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Environment
import java.io.File

object IconFactory {

    fun getIcon(type: String, color: Int, sizePx: Int = 56): Drawable {
        val custom = tryLoadCustomIcon(type, sizePx)
        if (custom != null) return custom

        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.08f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }

        val w = sizePx.toFloat()
        val h = sizePx.toFloat()

        when (type) {
            "home" -> {
                val path = Path().apply {
                    moveTo(w * 0.2f, h * 0.48f)
                    lineTo(w * 0.5f, h * 0.2f)
                    lineTo(w * 0.8f, h * 0.48f)
                    moveTo(w * 0.28f, h * 0.43f)
                    lineTo(w * 0.28f, h * 0.8f)
                    lineTo(w * 0.72f, h * 0.8f)
                    lineTo(w * 0.72f, h * 0.43f)
                }
                c.drawPath(path, p)
            }
            "logs" -> {
                for (i in 0..2) {
                    val y = h * (0.3f + i * 0.2f)
                    c.drawCircle(w * 0.24f, y, w * 0.04f, fillP)
                    c.drawLine(w * 0.36f, y, w * 0.78f, y, p)
                }
            }
            "settings" -> {
                for (i in 0..2) {
                    val y = h * (0.3f + i * 0.2f)
                    c.drawLine(w * 0.2f, y, w * 0.8f, y, p)
                    val knobX = w * (if (i == 1) 0.62f else 0.38f)
                    c.drawCircle(knobX, y, w * 0.07f, fillP)
                }
            }
            "mic" -> {
                val rect = RectF(w * 0.38f, h * 0.18f, w * 0.62f, h * 0.56f)
                c.drawRoundRect(rect, w * 0.12f, w * 0.12f, p)
                val arc = RectF(w * 0.28f, h * 0.32f, w * 0.72f, h * 0.68f)
                c.drawArc(arc, 0f, 180f, false, p)
                c.drawLine(w * 0.5f, h * 0.68f, w * 0.5f, h * 0.82f, p)
                c.drawLine(w * 0.36f, h * 0.82f, w * 0.64f, h * 0.82f, p)
            }
            "send" -> {
                val path = Path().apply {
                    moveTo(w * 0.22f, h * 0.22f)
                    lineTo(w * 0.82f, h * 0.5f)
                    lineTo(w * 0.22f, h * 0.78f)
                    lineTo(w * 0.34f, h * 0.5f)
                    close()
                }
                c.drawPath(path, fillP)
            }
        }
        return BitmapDrawable(Resources.getSystem(), bmp)
    }

    private fun tryLoadCustomIcon(type: String, sizePx: Int): Drawable? {
        return try {
            val dir = File(Environment.getExternalStorageDirectory(), "JarvisIcons")
            if (!dir.exists()) return null
            val file = listOf("png", "webp", "jpg")
                .map { File(dir, "$type.$it") }
                .firstOrNull { it.exists() } ?: return null
            val raw = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val scaled = Bitmap.createScaledBitmap(raw, sizePx, sizePx, true)
            BitmapDrawable(Resources.getSystem(), scaled)
        } catch (_: Exception) {
            null
        }
    }
}
