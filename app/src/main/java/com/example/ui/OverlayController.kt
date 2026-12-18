package com.example.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.domain.usecase.ManageSessionContextUseCase
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class PillState {
    IDLE,
    RECORDING,
    CORRECTION_RECORDING,
    SENDING,
}

class OverlayController(
    private val context: Context,
    private val sessionContextUseCase: ManageSessionContextUseCase,
    private val amplitudeProvider: () -> Int,
    private val onPillClick: () -> Unit,
    private val onCopyClick: (String) -> Unit,
    private val onApproveClick: () -> Unit,
    private val onRejectClick: () -> Unit,
    private val onToggleHamzaClick: () -> Unit,
    private val onScreenshotClick: () -> Unit,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val density = context.resources.displayMetrics.density
    private val camelRegular: Typeface =
        ResourcesCompat.getFont(context, R.font.camel_regular) ?: Typeface.DEFAULT
    private val camelBold: Typeface =
        ResourcesCompat.getFont(context, R.font.camel_bold) ?: Typeface.DEFAULT_BOLD
    private val secondaryTypeface: Typeface =
        ResourcesCompat.getFont(context, R.font.ibm_plex_sans_arabic) ?: Typeface.DEFAULT

    private var pillView: LinearLayout? = null
    private var pillBackground: GradientDrawable? = null
    private var statusDot: View? = null
    private var pillLabel: TextView? = null
    private var pillVisionButton: TextView? = null
    private var barsContainer: LinearLayout? = null
    private val waveBars = mutableListOf<View>()
    private var pulseAnimator: ObjectAnimator? = null

    private var resultCardView: LinearLayout? = null
    private var topicBadge: TextView? = null
    private var latencyText: TextView? = null
    private var hamzaChip: TextView? = null
    private var screenshotBtn: TextView? = null
    private var correctionBanner: TextView? = null
    private var answerTextView: TextView? = null
    private var feedbackRow: LinearLayout? = null
    private var actionsRow: LinearLayout? = null

    private var currentState: PillState = PillState.IDLE
    private var currentDisplayedAnswer: String = ""
    private var currentRemoveHamza: Boolean = false

    private val dimRunnable = Runnable {
        pillView?.animate()?.alpha(0.88f)?.setDuration(250L)?.start()
    }

    private val autoHideFlashRunnable = Runnable {
        hideResult()
    }

    private val waveRunnable = object : Runnable {
        override fun run() {
            if (currentState != PillState.RECORDING && currentState != PillState.CORRECTION_RECORDING) return
            val amp = amplitudeProvider().coerceIn(0, 32767)
            val norm = (amp / 14000f).coerceIn(0.14f, 1.0f)
            val multipliers = floatArrayOf(0.55f, 1.0f, 0.78f, 0.45f)
            waveBars.forEachIndexed { index, bar ->
                val targetHeight = dp(6 + (14 * norm * multipliers[index]).roundToInt())
                val lp = bar.layoutParams
                lp.height = targetHeight
                bar.layoutParams = lp
            }
            mainHandler.postDelayed(this, 90L)
        }
    }

    private val overlayWindowType: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    @SuppressLint("ClickableViewAccessibility")
    fun showPill() {
        if (pillView != null) {
            pillView?.visibility = View.VISIBLE
            return
        }

        val bg = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            setColor(0xEB09090B.toInt())
            setStroke(dp(1), 0x80D4AF37.toInt())
        }
        pillBackground = bg

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = bg
            setPadding(dp(14), dp(8), dp(14), dp(8))
            elevation = dp(10).toFloat()
        }

        val dotBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xFFD4AF37.toInt())
        }
        val dot = View(context).apply {
            background = dotBg
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply {
                marginEnd = dp(8)
            }
        }
        statusDot = dot
        root.addView(dot)

        val bars = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(20)
            ).apply {
                marginEnd = dp(8)
            }
        }
        waveBars.clear()
        repeat(4) { idx ->
            val bar = View(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(2).toFloat()
                    setColor(0xFFEF4444.toInt())
                }
                layoutParams = LinearLayout.LayoutParams(dp(3), dp(8)).apply {
                    if (idx < 3) marginEnd = dp(3)
                }
            }
            waveBars.add(bar)
            bars.addView(bar)
        }
        barsContainer = bars
        root.addView(bars)

        val label = TextView(context).apply {
            text = context.getString(R.string.pill_idle)
            setTextColor(0xFFF6F2E9.toInt())
            textSize = 15f
            typeface = camelBold
            minHeight = dp(36)
            gravity = Gravity.CENTER_VERTICAL
        }
        pillLabel = label
        root.addView(label)

        val visionBtn = TextView(context).apply {
            text = "📷"
            textSize = 15f
            gravity = Gravity.CENTER
            minWidth = dp(48)
            minHeight = dp(48)
            setPadding(dp(8), dp(4), dp(4), dp(4))
            contentDescription = context.getString(R.string.action_screenshot)
            setOnClickListener { onScreenshotClick() }
        }
        pillVisionButton = visionBtn
        root.addView(visionBtn)

        val metrics = context.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - dp(190)
            y = (metrics.heightPixels * 0.34f).toInt()
        }

        val touchSlop = dp(10)
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        root.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    mainHandler.removeCallbacks(dimRunnable)
                    root.animate().alpha(1f).setDuration(100L).start()
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).roundToInt()
                    val dy = (event.rawY - initialTouchY).roundToInt()
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val maxX = (metrics.widthPixels - root.width).coerceAtLeast(0)
                        val maxY = (metrics.heightPixels - root.height - dp(24)).coerceAtLeast(0)
                        params.x = (initialX + dx).coerceIn(0, maxX)
                        params.y = (initialY + dy).coerceIn(dp(24), maxY)
                        runCatching { windowManager.updateViewLayout(root, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (isDragging) {
                        snapToEdge(root, params)
                    } else {
                        onPillClick()
                    }
                    scheduleDim()
                    true
                }

                else -> false
            }
        }

        pillView = root
        runCatching { windowManager.addView(root, params) }
        setPillState(PillState.IDLE)
        scheduleDim()
    }

    private fun snapToEdge(view: View, params: WindowManager.LayoutParams) {
        val screenWidth = context.resources.displayMetrics.widthPixels
        val viewWidth = view.width.coerceAtLeast(dp(120))
        val targetX = if (params.x + viewWidth / 2 < screenWidth / 2) {
            dp(13)
        } else {
            (screenWidth - viewWidth - dp(13)).coerceAtLeast(0)
        }
        ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                params.x = anim.animatedValue as Int
                runCatching { windowManager.updateViewLayout(view, params) }
            }
            start()
        }
    }

    private fun scheduleDim() {
        mainHandler.removeCallbacks(dimRunnable)
        mainHandler.postDelayed(dimRunnable, 1200L)
    }

    fun setOverlayVisibleForScreenshot(visible: Boolean) {
        val visibility = if (visible) View.VISIBLE else View.INVISIBLE
        pillView?.visibility = visibility
        if (!visible) {
            resultCardView?.visibility = View.GONE
        }
    }

    fun setPillState(state: PillState) {
        currentState = state
        mainHandler.removeCallbacks(waveRunnable)
        pulseAnimator?.cancel()
        pulseAnimator = null
        statusDot?.alpha = 1f

        val bg = pillBackground ?: return
        val dot = statusDot ?: return
        val dotBg = dot.background as? GradientDrawable
        val bars = barsContainer ?: return
        val label = pillLabel ?: return
        val visionBtn = pillVisionButton

        pillView?.animate()?.alpha(1f)?.setDuration(120L)?.start()

        when (state) {
            PillState.IDLE -> {
                bg.setColor(0xEB09090B.toInt())
                bg.setStroke(dp(1), 0x80D4AF37.toInt())
                dotBg?.setColor(0xFFD4AF37.toInt())
                label.setTextColor(0xFFF6F2E9.toInt())
                dot.visibility = View.VISIBLE
                bars.visibility = View.GONE
                visionBtn?.visibility = View.VISIBLE
                label.text = context.getString(R.string.pill_idle)
                scheduleDim()
            }

            PillState.RECORDING -> {
                mainHandler.removeCallbacks(dimRunnable)
                bg.setColor(0xF22B1115.toInt())
                bg.setStroke(dp(1.2f), 0xFFEF4444.toInt())
                dot.visibility = View.GONE
                bars.visibility = View.VISIBLE
                visionBtn?.visibility = View.GONE
                label.text = context.getString(R.string.pill_recording)
                label.setTextColor(0xFFFEE2E2.toInt())
                mainHandler.post(waveRunnable)
            }

            PillState.CORRECTION_RECORDING -> {
                mainHandler.removeCallbacks(dimRunnable)
                bg.setColor(0xF22B1115.toInt())
                bg.setStroke(dp(1.2f), 0xFFEF4444.toInt())
                dot.visibility = View.GONE
                bars.visibility = View.VISIBLE
                visionBtn?.visibility = View.GONE
                label.text = context.getString(R.string.pill_correction_recording)
                label.setTextColor(0xFFFEE2E2.toInt())
                mainHandler.post(waveRunnable)
            }

            PillState.SENDING -> {
                mainHandler.removeCallbacks(dimRunnable)
                bg.setColor(0xEE1F1A0E.toInt())
                bg.setStroke(dp(1), 0x99D4AF37.toInt())
                dotBg?.setColor(0xFFF5D77F.toInt())
                label.setTextColor(0xFFF5D77F.toInt())
                dot.visibility = View.VISIBLE
                bars.visibility = View.GONE
                visionBtn?.visibility = View.GONE
                label.text = context.getString(R.string.pill_sending)
                pulseAnimator = ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.25f, 1f).apply {
                    duration = 500L
                    repeatCount = ValueAnimator.INFINITE
                    start()
                }
            }
        }
    }

    fun showCorrectionListeningState() {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        ensureResultCard()
        val card = resultCardView ?: return
        applyObsidianCardStyle(card, borderColor = 0xFFEF4444.toInt())

        topicBadge?.apply {
            text = "تصحيح صوتي"
            setTextColor(0xFFEF4444.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0x26EF4444)
            }
        }
        latencyText?.text = ""
        correctionBanner?.apply {
            text = context.getString(R.string.pill_correction_recording)
            setTextColor(0xFFFEE2E2.toInt())
            visibility = View.VISIBLE
        }
        answerTextView?.apply {
            text = "انطق الجواب الصحيح فقط..."
            setTextColor(0xFFD4AF37.toInt())
        }
        feedbackRow?.visibility = View.GONE
        actionsRow?.visibility = View.GONE

        card.visibility = View.VISIBLE
        card.alpha = 1f
        card.translationY = 0f
    }

    fun showLearnedFlashAndClose(correctAnswer: String) {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        ensureResultCard()
        val card = resultCardView ?: return
        applyObsidianCardStyle(card, borderColor = 0xFF34D399.toInt())

        topicBadge?.apply {
            text = "✓ تم الحفظ"
            setTextColor(0xFF34D399.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0x2634D399)
            }
        }
        latencyText?.text = ""
        correctionBanner?.visibility = View.GONE
        answerTextView?.apply {
            text = "تم التعلّم: $correctAnswer"
            setTextColor(0xFF34D399.toInt())
        }
        feedbackRow?.visibility = View.GONE
        actionsRow?.visibility = View.GONE

        card.visibility = View.VISIBLE
        card.alpha = 1f
        card.translationY = 0f
        mainHandler.postDelayed(autoHideFlashRunnable, 1200L)
    }

    fun showResult(
        answer: String,
        topic: String,
        elapsedMs: Long,
        isError: Boolean,
        removeHamza: Boolean,
    ) {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        currentDisplayedAnswer = answer
        currentRemoveHamza = removeHamza
        ensureResultCard()
        val card = resultCardView ?: return

        applyObsidianCardStyle(card, borderColor = 0xFF24242A.toInt())

        val style = sessionContextUseCase.styleFor(topic)
        val accentColor = if (isError) 0xFFEF4444.toInt() else style.accentHex.toInt()

        topicBadge?.apply {
            text = if (isError) "تنبيه" else "✦ ${style.topic}"
            setTextColor(accentColor)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor((accentColor and 0x00FFFFFF) or 0x1F000000)
            }
        }

        val seconds = String.format(Locale.US, "%.1f", elapsedMs / 1000.0)
        latencyText?.apply {
            text = "${seconds} ث"
            setTextColor(0xFF9E998E.toInt())
        }

        updateHamzaChipStyle(removeHamza)

        correctionBanner?.visibility = View.GONE
        answerTextView?.apply {
            text = answer
            setTextColor(
                if (isError) 0xFFEF4444.toInt() else 0xFFF6F2E9.toInt()
            )
        }

        feedbackRow?.visibility = if (isError) View.GONE else View.VISIBLE
        actionsRow?.visibility = View.VISIBLE

        card.visibility = View.VISIBLE
        card.alpha = 0f
        card.translationY = dp(16).toFloat()
        card.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    fun updateDisplayedAnswerOnly(updatedAnswer: String, removeHamza: Boolean) {
        currentDisplayedAnswer = updatedAnswer
        currentRemoveHamza = removeHamza
        answerTextView?.text = updatedAnswer
        updateHamzaChipStyle(removeHamza)
    }

    fun hideResult() {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        resultCardView?.visibility = View.GONE
    }

    private fun applyObsidianCardStyle(card: LinearLayout, borderColor: Int) {
        card.background = GradientDrawable().apply {
            cornerRadius = dp(21).toFloat()
            setColor(0xF70E0E11.toInt())
            setStroke(dp(1), borderColor)
        }
    }

    private fun updateHamzaChipStyle(removeHamza: Boolean) {
        hamzaChip?.apply {
            text = if (removeHamza) {
                context.getString(R.string.action_no_hamza)
            } else {
                context.getString(R.string.action_with_hamza)
            }
            setTextColor(if (removeHamza) 0xFFD4AF37.toInt() else 0xFF9E998E.toInt())
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(if (removeHamza) 0xFF211C10.toInt() else 0xFF1A1A1F.toInt())
                setStroke(dp(1), if (removeHamza) 0xFFD4AF37.toInt() else 0xFF24242A.toInt())
            }
        }
    }

    private fun ensureResultCard() {
        if (resultCardView != null) return

        val metrics = context.resources.displayMetrics

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(14), dp(20), dp(16))
            elevation = dp(14).toFloat()
            visibility = View.GONE
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val tBadge = TextView(context).apply {
            textSize = 13.5f
            typeface = camelRegular
            setPadding(dp(10), dp(5), dp(10), dp(5))
        }
        topicBadge = tBadge
        headerRow.addView(tBadge)

        val lText = TextView(context).apply {
            textSize = 12.5f
            typeface = secondaryTypeface
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        latencyText = lText
        headerRow.addView(lText)

        val hChip = TextView(context).apply {
            textSize = 12.5f
            typeface = camelBold
            gravity = Gravity.CENTER
            minHeight = dp(48)
            minWidth = dp(48)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { onToggleHamzaClick() }
        }
        hamzaChip = hChip
        headerRow.addView(hChip)

        val sBtn = TextView(context).apply {
            text = "📷 ${context.getString(R.string.action_screenshot)}"
            textSize = 12.5f
            typeface = camelBold
            setTextColor(0xFFD4AF37.toInt())
            gravity = Gravity.CENTER
            minHeight = dp(48)
            minWidth = dp(48)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0xFF1A1A1F.toInt())
                setStroke(dp(1), 0xFF24242A.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(6)
            }
            setOnClickListener { onScreenshotClick() }
        }
        screenshotBtn = sBtn
        headerRow.addView(sBtn)

        card.addView(headerRow)

        val banner = TextView(context).apply {
            textSize = 13f
            typeface = secondaryTypeface
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        }
        correctionBanner = banner
        card.addView(banner)

        val maxScrollHeight = (metrics.heightPixels * 0.24f).toInt().coerceAtLeast(dp(96))
        val scrollWrapper = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(14)
            }
        }
        val scrollView = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cappedSpec = MeasureSpec.makeMeasureSpec(maxScrollHeight, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cappedSpec)
            }
        }

        val answerView = TextView(context).apply {
            textSize = 25f
            typeface = camelBold
            setLineSpacing(dp(6).toFloat(), 1.12f)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        answerTextView = answerView
        scrollView.addView(answerView)
        scrollWrapper.addView(scrollView)
        card.addView(scrollWrapper)

        val fbRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }

        val approveBtn = createActionButton(
            label = "✓ ${context.getString(R.string.action_correct)}",
            textColor = 0xFFFFFFFF.toInt(),
            bgColor = 0xFF047857.toInt(),
            strokeColor = 0xFF34D399.toInt(),
        ) {
            onApproveClick()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(10)
        }

        val rejectBtn = createActionButton(
            label = "✕ ${context.getString(R.string.action_wrong)}",
            textColor = 0xFFFFFFFF.toInt(),
            bgColor = 0xFFB91C1C.toInt(),
            strokeColor = 0xFFEF4444.toInt(),
        ) {
            onRejectClick()
        }

        fbRow.addView(approveBtn)
        fbRow.addView(rejectBtn)
        feedbackRow = fbRow
        card.addView(fbRow)

        val actRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val copyBtn = createActionButton(
            label = context.getString(R.string.action_copy),
            textColor = 0xFF09090B.toInt(),
            bgColor = 0xFFD4AF37.toInt(),
            strokeColor = 0xFFD4AF37.toInt(),
        ) {
            if (currentDisplayedAnswer.isNotBlank()) {
                onCopyClick(currentDisplayedAnswer)
            }
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(10)
        }

        val hideBtn = createActionButton(
            label = context.getString(R.string.action_hide),
            textColor = 0xFF9E998E.toInt(),
            bgColor = 0xFF1A1A1F.toInt(),
            strokeColor = 0xFF24242A.toInt(),
        ) {
            hideResult()
        }

        actRow.addView(copyBtn)
        actRow.addView(hideBtn)
        actionsRow = actRow
        card.addView(actRow)

        val cardWidth = (metrics.widthPixels - dp(24)).coerceAtLeast(dp(270))
        val params = WindowManager.LayoutParams(
            cardWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(18)
        }

        resultCardView = card
        runCatching { windowManager.addView(card, params) }
    }

    private fun createActionButton(
        label: String,
        textColor: Int,
        bgColor: Int,
        strokeColor: Int,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = label
            textSize = 15.5f
            typeface = camelBold
            setTextColor(textColor)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(bgColor)
                setStroke(dp(1), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onClick() }
        }
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        pulseAnimator?.cancel()
        pulseAnimator = null
        pillView?.let { runCatching { windowManager.removeView(it) } }
        resultCardView?.let { runCatching { windowManager.removeView(it) } }
        pillView = null
        resultCardView = null
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
    private fun dp(value: Float): Int = (value * density).roundToInt()
}
