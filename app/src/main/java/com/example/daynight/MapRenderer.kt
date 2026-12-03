package com.example.daynight

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object MapRenderer {
    private const val COLS = 96
    private const val ROWS = 48

    private var land: Array<BooleanArray>? = null

    private fun loadLand(ctx: Context): Array<BooleanArray> {
        land?.let { return it }
        val lines = ctx.assets.open("land.txt").bufferedReader().readLines().filter { it.isNotBlank() }
        val g = Array(ROWS) { r -> BooleanArray(COLS) { c -> lines[r][c] == '1' } }
        land = g
        return g
    }

    private fun smooth(x: Double): Double {
        val t = x.coerceIn(0.0, 1.0)
        return t * t * (3 - 2 * t)
    }

    fun render(ctx: Context, now: Long, cities: List<City>, w: Int = 900, h: Int = 450): Bitmap {
        val sun = Solar.sun(now)
        val sinD = sin(sun.decl)
        val cosD = cos(sun.decl)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        cv.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // ---- точки суши: ночью тусклые, днём белые, плавный переход у границы ----
        val g = loadLand(ctx)
        val cellW = w.toFloat() / COLS
        val cellH = h.toFloat() / ROWS
        val radius = cellW * 0.34f
        for (r in 0 until ROWS) {
            val lat = 90.0 - (r + 0.5) * 180.0 / ROWS
            val y = (r + 0.5f) * cellH
            for (c in 0 until COLS) {
                if (!g[r][c]) continue
                val fx = c + if (r % 2 == 0) 0.25 else 0.75
                val lon = fx / COLS * 360.0 - 180.0
                val sa = Solar.sinAlt(sun, lat, lon).coerceIn(-1.0, 1.0)
                val altDeg = Solar.deg(asin(sa))
                val t = smooth((altDeg - Solar.HORIZON_DEG) / 6.0 + 0.5)
                val level = (46 + 209 * t).toInt()
                paint.color = Color.rgb(level, level, level)
                cv.drawCircle((fx / COLS * w).toFloat(), y, radius, paint)
            }
        }

        // ---- линия терминатора (высота Солнца = -0.833°), тонкая, со сглаживанием ----
        val s = sin(Solar.rad(Solar.HORIZON_DEG))
        val cosH = DoubleArray(w + 2) { x ->
            cos(Solar.rad(((x + 0.5) / w * 360.0 - 180.0) - sun.subLon))
        }
        val a = DoubleArray(h + 2)
        val b = DoubleArray(h + 2)
        for (y in 0 until h + 2) {
            val lat = Solar.rad(90.0 - (y + 0.5) * 180.0 / h)
            a[y] = sin(lat) * sinD - s
            b[y] = cos(lat) * cosD
        }
        val px = IntArray(w * h)
        val lineWidth = 1.7
        for (y in 0 until h) {
            for (x in 0 until w) {
                val f0 = a[y] + b[y] * cosH[x]
                if (abs(f0) > 0.02) continue
                val fx = a[y] + b[y] * cosH[x + 1] - f0
                val fy = a[y + 1] + b[y + 1] * cosH[x] - f0
                val grad = sqrt(fx * fx + fy * fy) + 1e-9
                val d = abs(f0) / grad
                if (d < lineWidth) {
                    val alpha = ((1.0 - d / lineWidth) * 235).toInt()
                    px[y * w + x] = (alpha shl 24) or 0xFFFFFF
                }
            }
        }
        val overlay = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        overlay.setPixels(px, 0, w, 0, 0, w, h)
        cv.drawBitmap(overlay, 0f, 0f, null)
        overlay.recycle()

        // ---- города ----
        for (city in cities) {
            val x = ((city.lon + 180.0) / 360.0 * w).toFloat()
            val y = ((90.0 - city.lat) / 180.0 * h).toFloat()
            paint.color = Color.argb(70, 255, 74, 26)
            cv.drawCircle(x, y, radius * 3.4f, paint)
            paint.color = Color.rgb(255, 74, 26)
            cv.drawCircle(x, y, radius * 1.6f, paint)
        }
        return bmp
    }
}
