package com.dayi.hizliayar

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Samsung One UI esintili, bağımlılıksız arayüz parçaları. */
class Ui(private val c: Context) {
    private val dark =
        (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private val bg = if (dark) 0xFF121212.toInt() else 0xFFF4F5F7.toInt()
    private val card = if (dark) 0xFF1E1F22.toInt() else 0xFFFFFFFF.toInt()
    private val textColor = if (dark) 0xFFF2F3F5.toInt() else 0xFF1A1A1A.toInt()
    private val sub = if (dark) 0xFF9AA0A6.toInt() else 0xFF8A8F98.toInt()
    private val accent = if (dark) 0xFF4C9FFF.toInt() else 0xFF0381FE.toInt()
    private val secondaryBg = if (dark) 0xFF2A2B2F.toInt() else 0xFFEEF0F3.toInt()
    private val chipOkBg = if (dark) 0xFF14301C.toInt() else 0xFFE6F4EA.toInt()
    private val chipOkText = if (dark) 0xFF6FCF8B.toInt() else 0xFF1B8A3A.toInt()
    private val chipNoBg = if (dark) 0xFF3A1A17.toInt() else 0xFFFCE8E6.toInt()
    private val chipNoText = if (dark) 0xFFFF8A80.toInt() else 0xFFB3261E.toInt()
    private val press = if (dark) 0x33FFFFFF else 0x22000000

    private fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }
    private fun lp(top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(top); bottomMargin = dp(bottom)
        }

    fun root() = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(bg)
        setPadding(dp(20), dp(30), dp(20), dp(30))
    }

    fun header(title: String, subtitle: String) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = lp(bottom = 22)
        addView(TextView(c).apply {
            text = title; textSize = 30f; setTextColor(textColor)
            setTypeface(typeface, Typeface.BOLD)
        })
        addView(TextView(c).apply { text = subtitle; textSize = 14f; setTextColor(sub) })
    }

    fun card(title: String? = null, content: LinearLayout.() -> Unit) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = shape(card, 28)
        setPadding(dp(22), dp(20), dp(22), dp(22))
        layoutParams = lp(bottom = 16)
        if (title != null) addView(TextView(c).apply {
            text = title; textSize = 17f; setTextColor(textColor)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        })
        content()
    }

    fun body(s: String) = TextView(c).apply {
        text = s; textSize = 14f; setTextColor(sub)
        setLineSpacing(dp(3).toFloat(), 1f)
        layoutParams = lp(top = 4, bottom = 6)
    }

    fun value(s: String) = TextView(c).apply {
        text = s; textSize = 15f; setTextColor(textColor)
        setTypeface(typeface, Typeface.BOLD)
    }

    fun chip(label: String, ok: Boolean) = TextView(c).apply {
        text = label; textSize = 13f
        setTextColor(if (ok) chipOkText else chipNoText)
        background = shape(if (ok) chipOkBg else chipNoBg, 14)
        setPadding(dp(12), dp(5), dp(12), dp(5))
    }

    fun setChip(chip: TextView, label: String, ok: Boolean) {
        chip.text = label
        chip.setTextColor(if (ok) chipOkText else chipNoText)
        chip.background = shape(if (ok) chipOkBg else chipNoBg, 14)
    }

    fun row(label: String, chip: TextView) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(7), 0, dp(7))
        addView(TextView(c).apply {
            text = label; textSize = 15f; setTextColor(textColor)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(chip)
    }

    fun primary(label: String, onClick: () -> Unit) = button(label, accent, 0xFFFFFFFF.toInt(), onClick)
    fun secondary(label: String, onClick: () -> Unit) = button(label, secondaryBg, textColor, onClick)

    private fun button(label: String, bgc: Int, tc: Int, onClick: () -> Unit) = Button(c).apply {
        text = label; isAllCaps = false; textSize = 15f; setTextColor(tc)
        background = RippleDrawable(ColorStateList.valueOf(press), shape(bgc, 26), null)
        stateListAnimator = null
        setPadding(dp(20), dp(14), dp(20), dp(14))
        minHeight = dp(50)
        layoutParams = lp(top = 8)
        setOnClickListener { onClick() }
    }
}
