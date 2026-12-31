package ru.kartaopasnosti.bootstrap

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Space
import android.widget.TextView

/** Единственный экран бутстрапа: текст-канон, фон «Страж» и кнопка получения полного APK. */
class BootstrapActivity : Activity() {
    private lateinit var updater: BootstrapUpdater
    private lateinit var action: TextView
    private lateinit var status: TextView
    private lateinit var releaseInfo: TextView
    private lateinit var scrollView: ScrollView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        updater = BootstrapUpdater(this) { render(it) }
        setContentView(buildScreen())
        render(BootstrapState.Idle)
    }

    override fun onResume() {
        super.onResume()
        updater.onResume()
    }

    override fun onDestroy() {
        updater.close()
        super.onDestroy()
    }

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).toInt()
    private fun color(hex: String): Int = Color.parseColor(hex)
    private fun typeface(style: Int = Typeface.NORMAL) = Typeface.create("sans-serif", style)

    private fun buildScreen(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(color("#06101B")) }
        val strazh = ImageView(this).apply {
            setImageResource(R.drawable.brand_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            alpha = 0.32f
            contentDescription = "Страж ИНФОРМ БЮРО"
        }
        root.addView(strazh, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(View(this).apply { setBackgroundColor(color("#D906101B")) }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        scrollView = ScrollView(this).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
        }
        root.addView(scrollView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(24f), dp(22f), dp(24f), dp(36f))
        }
        scrollView.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val logo = ImageView(this).apply {
            setImageResource(R.drawable.brand_logo)
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Знак ИНФОРМ БЮРО"
        }
        content.addView(logo, LinearLayout.LayoutParams(dp(38f), dp(38f)))
        content.addView(spacer(18f))
        content.addView(text(BootstrapText.GREETING, 14f, "#FFD39A", Typeface.BOLD, Gravity.CENTER, letterSpacing = 0.08f))
        content.addView(spacer(10f))
        content.addView(text(BootstrapText.TITLE, 27f, "#F4F8FD", Typeface.BOLD, Gravity.CENTER, letterSpacing = 0.015f))
        content.addView(spacer(26f))
        content.addView(text(BootstrapText.ANNOUNCEMENT, 16f, "#E8F1FA", Typeface.NORMAL, Gravity.START, lineExtra = 5f))
        content.addView(spacer(24f))
        content.addView(text(BootstrapText.CALL, 16.5f, "#FFFFFF", Typeface.BOLD, Gravity.START, lineExtra = 4f))
        content.addView(spacer(22f))

        // v2: сначала выбранный релиз и SHA-256/прогресс, затем действие — важные строки не уходят под системный установщик.
        releaseInfo = text("", 12.5f, "#D7E7F7", Typeface.BOLD, Gravity.CENTER, lineExtra = 2f)
        content.addView(releaseInfo, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        status = text("", 14f, "#FFD39A", Typeface.BOLD, Gravity.CENTER, lineExtra = 3f)
        content.addView(status, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.addView(spacer(10f))
        action = TextView(this).apply {
            text = BootstrapText.BUTTON
            gravity = Gravity.CENTER
            textSize = 17.5f
            setTextColor(Color.WHITE)
            typeface = typeface(Typeface.BOLD)
            letterSpacing = 0.055f
            isAllCaps = false
            isClickable = true
            isFocusable = true
            setPadding(dp(18f), dp(18f), dp(18f), dp(18f))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(color("#FF5966"), color("#CB1B34"))).apply {
                cornerRadius = dp(18f).toFloat()
                setStroke(dp(1f), color("#66FFFFFF"))
            }
            contentDescription = BootstrapText.BUTTON
            setOnClickListener { updater.onButton() }
        }
        content.addView(action, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4f) })
        content.addView(spacer(10f))
        content.addView(text(BootstrapText.CAPTION, 12.5f, "#A7BCD1", Typeface.NORMAL, Gravity.CENTER))
        content.addView(spacer(24f))
        val finalText = text(BootstrapText.FINAL, 25f, "#FF6B78", Typeface.BOLD, Gravity.CENTER, letterSpacing = 0.07f).apply {
            setShadowLayer(8f, 0f, 0f, Color.BLACK)
            background = GradientDrawable().apply {
                setColor(Color.argb(51, 0, 0, 0))
                setStroke(dp(1f), color("#66FF5A68"))
                cornerRadius = dp(14f).toFloat()
            }
            setPadding(dp(18f), dp(15f), dp(18f), dp(15f))
        }
        content.addView(finalText, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        return root
    }

    private fun text(
        value: String,
        size: Float,
        hex: String,
        style: Int,
        gravity: Int,
        letterSpacing: Float = 0.0f,
        lineExtra: Float = 0.0f,
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color(hex))
        typeface = typeface(style)
        this.gravity = gravity
        this.letterSpacing = letterSpacing
        includeFontPadding = false
        setLineSpacing(dp(lineExtra).toFloat(), 1.12f)
    }

    private fun spacer(height: Float) = Space(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun render(state: BootstrapState) {
        action.text = bootstrapButtonLabel(state)
        val busy = state == BootstrapState.Resolving || state is BootstrapState.Downloading || state is BootstrapState.Verifying
        action.isEnabled = !busy
        action.alpha = if (busy) 0.78f else 1f
        val info = bootstrapReleaseInfo(state)
        releaseInfo.text = info ?: if (state == BootstrapState.Resolving) "Поиск актуального релиза…" else ""
        releaseInfo.visibility = if (info == null && state != BootstrapState.Resolving) View.GONE else View.VISIBLE
        status.text = bootstrapStatusText(state)
        status.visibility = if (status.text.isEmpty()) View.GONE else View.VISIBLE
        status.setTextColor(
            when (state) {
                is BootstrapState.Error -> color("#FF8D98")
                is BootstrapState.Ready -> color("#8FE3B0")
                else -> color("#FFD39A")
            },
        )
        if (state == BootstrapState.Resolving || state is BootstrapState.Downloading ||
            state is BootstrapState.Verifying || state is BootstrapState.Ready || state is BootstrapState.Error
        ) {
            scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
        }
    }
}
