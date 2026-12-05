package com.matrix.launcher

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import androidx.compose.ui.graphics.toArgb

class MatrixWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = RainEngine()

    inner class RainEngine : Engine() {
        private val handler = Handler(Looper.getMainLooper())
        private val data = RainData()
        private val paint = Paint().apply {
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        private var visible = false
        private var width = 0
        private var height = 0
        private var last = 0L
        private var cr = 0
        private var cg = 255
        private var cb = 65
        private val cell = resources.displayMetrics.density * 15f

        private val ticker = object : Runnable {
            override fun run() {
                drawFrame()
                if (visible) handler.postDelayed(this, 33L)
            }
        }

        private fun loadColor() {
            val prefs = getSharedPreferences("matrix", android.content.Context.MODE_PRIVATE)
            val name = prefs.getString("skin", "green") ?: "green"
            val argb = Skin.from(name).color.toArgb()
            cr = Color.red(argb)
            cg = Color.green(argb)
            cb = Color.blue(argb)
        }

        override fun onVisibilityChanged(v: Boolean) {
            visible = v
            handler.removeCallbacks(ticker)
            if (v) {
                loadColor()
                last = 0L
                handler.post(ticker)
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            width = w
            height = h
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            visible = false
            handler.removeCallbacks(ticker)
        }

        override fun onDestroy() {
            super.onDestroy()
            visible = false
            handler.removeCallbacks(ticker)
        }

        private fun drawFrame() {
            if (width == 0 || height == 0) return
            val holder = surfaceHolder
            var c: Canvas? = null
            try {
                c = holder.lockCanvas()
                if (c != null) {
                    val now = System.nanoTime()
                    if (last == 0L) last = now
                    val dt = ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
                    last = now
                    data.ensure(width.toFloat(), height.toFloat(), cell)
                    data.step(dt)
                    c.drawColor(Color.BLACK)
                    paint.textSize = cell
                    val seed = (now / 140_000_000L).toInt()
                    for (col in 0 until data.cols) {
                        val head = data.heads[col].toInt()
                        val trail = data.trails[col]
                        for (i in 0 until trail) {
                            val row = head - i
                            if (row < 0 || row >= data.rows) continue
                            val extra = if (i < 3) seed * 31 else 0
                            val g = GLYPHS[Math.floorMod(col * 7919 + row * 104729 + extra, GLYPHS.size)]
                            paint.color = if (i == 0) {
                                Color.argb(220, 210, 255, 225)
                            } else {
                                Color.argb(((1f - i.toFloat() / trail) * 0.65f * 255).toInt(), cr, cg, cb)
                            }
                            c.drawText(g, col * cell + cell / 2, row * cell + cell, paint)
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                if (c != null) {
                    try { holder.unlockCanvasAndPost(c) } catch (_: Exception) {}
                }
            }
        }
    }
}
