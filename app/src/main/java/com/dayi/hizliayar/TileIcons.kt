package com.dayi.hizliayar

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

/** Hz kutucuğu için sayı + yay halkası çizen ikon. progress 0..1 animasyon ilerlemesi. */
object HzIcon {
    fun draw(c: Context, hz: Int, progress: Float, active: Boolean): Bitmap {
        val px = 96
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val accent = if (active) Color.parseColor("#0381FE") else Color.parseColor("#8A8F98")
        val stroke = 8f
        val rect = RectF(stroke, stroke, px - stroke, px - stroke)
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
        }
        ring.color = Color.parseColor("#33888888")
        canvas.drawArc(rect, 0f, 360f, false, ring)
        ring.color = accent
        canvas.drawArc(rect, -90f, 360f * progress.coerceIn(0f, 1f), false, ring)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            textAlign = Paint.Align.CENTER
            textSize = if (hz >= 100) 30f else 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val y = px / 2f - (tp.ascent() + tp.descent()) / 2f
        canvas.drawText("$hz", px / 2f, y, tp)
        return bmp
    }
}
