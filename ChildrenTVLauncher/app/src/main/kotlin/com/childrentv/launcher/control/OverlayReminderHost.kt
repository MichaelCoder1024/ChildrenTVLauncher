package com.childrentv.launcher.control

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.childrentv.launcher.domain.timing.ReminderEvent

/**
 * O01 non-focusable, non-touchable single-pill countdown reminder overlay (UI-12, REQ-034, DEC-010/011).
 *
 * Uses TYPE_ACCESSIBILITY_OVERLAY from GuardAccessibilityService and auto-dismisses after 8 seconds.
 */
class OverlayReminderHost(
    private val serviceContext: Context,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager: WindowManager? = serviceContext.getSystemService(WindowManager::class.java)
    private var currentView: View? = null
    private val dismissRunnable = Runnable { dismissNow() }

    fun showReminder(event: ReminderEvent) {
        mainHandler.post {
            dismissInternal()
            val wm = windowManager ?: return@post
            val pillView = buildPillView(event)
            val params =
                WindowManager
                    .LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT,
                    ).apply {
                        gravity = Gravity.TOP or Gravity.END
                        x = dpToPx(SAFE_MARGIN_HORIZONTAL_DP)
                        y = dpToPx(SAFE_MARGIN_VERTICAL_DP)
                    }
            runCatching {
                wm.addView(pillView, params)
                currentView = pillView
                mainHandler.postDelayed(dismissRunnable, AUTO_DISMISS_MS)
            }
        }
    }

    fun dismissNow() {
        mainHandler.post { dismissInternal() }
    }

    private fun dismissInternal() {
        mainHandler.removeCallbacks(dismissRunnable)
        val view = currentView ?: return
        currentView = null
        runCatching { windowManager?.removeViewImmediate(view) }
    }

    private fun buildPillView(event: ReminderEvent): TextView {
        val isUrgent = event == ReminderEvent.ONE_MINUTE
        val borderColor = if (isUrgent) COLOR_DANGER else COLOR_WARN
        val text =
            if (isUrgent) {
                "距离本次观看结束还剩 1 分钟"
            } else {
                "距离本次观看结束还剩 5 分钟"
            }
        val bg =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(999).toFloat()
                setColor(COLOR_SURFACE_PILL)
                setStroke(dpToPx(2), borderColor)
            }
        return TextView(serviceContext).apply {
            this.text = text
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = bg
            setPadding(dpToPx(18), dpToPx(10), dpToPx(18), dpToPx(10))
        }
    }

    private fun dpToPx(dp: Int): Int =
        TypedValue
            .applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                dp.toFloat(),
                serviceContext.resources.displayMetrics,
            ).toInt()

    companion object {
        private const val AUTO_DISMISS_MS = 8_000L
        private const val SAFE_MARGIN_HORIZONTAL_DP = 48
        private const val SAFE_MARGIN_VERTICAL_DP = 27
        private val COLOR_SURFACE_PILL = Color.parseColor("#E61E2E4A")
        private val COLOR_TEXT_PRIMARY = Color.parseColor("#F8FAFC")
        private val COLOR_WARN = Color.parseColor("#F59E0B")
        private val COLOR_DANGER = Color.parseColor("#EF4444")
    }
}
