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
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class PillState {
    IDLE,
    RECORDING,
    SENDING,
}

class OverlayController(
    private val context: Context,
    private val sessionContextUseCase: ManageSessionContextUseCase,
    private val amplitudeProvider: () -> Int,
    private val onPillClick: () -> Unit,
    private val onCopyClick: (String) -> Unit,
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
    private var barsContainer: LinearLayout? = null
    private val waveBars = mutableListOf<View>()
    private var pulseAnimator: ObjectAnimator? = null

    private var resultCardView: LinearLayout? = null
    private var topicBadge: TextView? = null
    private var latencyText: TextView? = null
    private var copyStatusBadge: TextView? = null
    private var heardTextView: TextView? = null
    private var answerTextView: TextView? = null

    private var currentState: PillState = PillState.IDLE
    private var currentDisplayedAnswer: String = ""

    private fun isDaytime(): Boolean {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour in 6..17
    }

    private val dimRunnable = Runnable {
        pillView?.animate()?.alpha(0.88f)?.setDuration(250L)?.start()
    }

    private val waveRunnable = object : Runnable {
        override fun run() {
            if (currentState != PillState.RECORDING) return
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
        if (pillView != null) return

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
            setPadding(dp(18), dp(11), dp(18), dp(11))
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
            textSize = 15.5f
            typeface = camelBold
        }
        pillLabel = label
        root.addView(label)

        val metrics = context.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - dp(152)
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
        val viewWidth = view.width.coerceAtLeast(dp(110))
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

        pillView?.animate()?.alpha(1f)?.setDuration(120L)?.start()
        val daytime = isDaytime()

        when (state) {
            PillState.IDLE -> {
                if (daytime) {
                    bg.setColor(0xF5FAF8F3.toInt())
                    bg.setStroke(dp(1), 0x669C7B28)
                    dotBg?.setColor(0xFF9C7B28.toInt())
                    label.setTextColor(0xFF141416.toInt())
                } else {
                    bg.setColor(0xEB09090B.toInt())
                    bg.setStroke(dp(1), 0x80D4AF37.toInt())
                    dotBg?.setColor(0xFFD4AF37.toInt())
                    label.setTextColor(0xFFF6F2E9.toInt())
                }
                dot.visibility = View.VISIBLE
                bars.visibility = View.GONE
                label.text = context.getString(R.string.pill_idle)
                scheduleDim()
            }

            PillState.RECORDING -> {
                mainHandler.removeCallbacks(dimRunnable)
                bg.setColor(0xF22B1115.toInt())
                bg.setStroke(dp(1.2f), 0xFFEF4444.toInt())
                dot.visibility = View.GONE
                bars.visibility = View.VISIBLE
                label.text = context.getString(R.string.pill_recording)
                label.setTextColor(0xFFFEE2E2.toInt())
                mainHandler.post(waveRunnable)
            }

            PillState.SENDING -> {
                mainHandler.removeCallbacks(dimRunnable)
                if (daytime) {
                    bg.setColor(0xF5F3EFE6.toInt())
                    bg.setStroke(dp(1), 0x999C7B28.toInt())
                    dotBg?.setColor(0xFF9C7B28.toInt())
                    label.setTextColor(0xFF5C4715.toInt())
                } else {
                    bg.setColor(0xEE1F1A0E.toInt())
                    bg.setStroke(dp(1), 0x99D4AF37.toInt())
                    dotBg?.setColor(0xFFF5D77F.toInt())
                    label.setTextColor(0xFFF5D77F.toInt())
                }
                dot.visibility = View.VISIBLE
                bars.visibility = View.GONE
                label.text = context.getString(R.string.pill_sending)
                pulseAnimator = ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.25f, 1f).apply {
                    duration = 500L
                    repeatCount = ValueAnimator.INFINITE
                    start()
                }
            }
        }
    }

    fun showResult(
        answer: String,
        topic: String,
        heard: String,
        elapsedMs: Long,
        isError: Boolean,
    ) {
        currentDisplayedAnswer = answer
        ensureResultCard()
        val card = resultCardView ?: return
        val daytime = isDaytime()

        card.background = GradientDrawable().apply {
            cornerRadius = dp(21).toFloat()
            if (daytime) {
                setColor(0xFAFAF8F3.toInt())
                setStroke(dp(1), 0xFFE5DFD2.toInt())
            } else {
                setColor(0xF70E0E11.toInt())
                setStroke(dp(1), 0xFF24242A.toInt())
            }
        }

        val style = sessionContextUseCase.styleFor(topic)
        val accentColor = if (isError) 0xFFDC2626.toInt() else style.accentHex.toInt()

        topicBadge?.apply {
            text = if (isError) "تنبيه" else "✦ ${style.topic}"
            setTextColor(accentColor)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor((accentColor and 0x00FFFFFF) or 0x1A000000)
            }
        }

        val seconds = String.format(Locale.US, "%.1f", elapsedMs / 1000.0)
        latencyText?.apply {
            text = "${seconds} ث"
            setTextColor(if (daytime) 0xFF646058.toInt() else 0xFF9E998E.toInt())
        }

        copyStatusBadge?.apply {
            if (isError) {
                text = context.getString(R.string.status_alert)
                setTextColor(0xFFDC2626.toInt())
            } else {
                text = context.getString(R.string.status_copied)
                setTextColor(if (daytime) 0xFF047857.toInt() else 0xFF34D399.toInt())
            }
        }

        val cleanHeard = heard.trim()
        heardTextView?.apply {
            if (!isError && cleanHeard.isNotEmpty()) {
                text = "المسموع: $cleanHeard"
                setTextColor(if (daytime) 0xFF646058.toInt() else 0xFF9E998E.toInt())
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }

        answerTextView?.apply {
            text = answer
            setTextColor(
                when {
                    isError -> 0xFFDC2626.toInt()
                    daytime -> 0xFF141416.toInt()
                    else -> 0xFFF6F2E9.toInt()
                }
            )
        }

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

    fun hideResult() {
        resultCardView?.visibility = View.GONE
    }

    private fun ensureResultCard() {
        if (resultCardView != null) return

        val metrics = context.resources.displayMetrics
        val daytime = isDaytime()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(21), dp(16), dp(21), dp(16))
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
            textSize = 14f
            typeface = camelRegular
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        topicBadge = tBadge
        headerRow.addView(tBadge)

        val lText = TextView(context).apply {
            textSize = 13f
            typeface = secondaryTypeface
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        latencyText = lText
        headerRow.addView(lText)

        val cBadge = TextView(context).apply {
            textSize = 13.5f
            typeface = camelBold
        }
        copyStatusBadge = cBadge
        headerRow.addView(cBadge)

        card.addView(headerRow)

        val hView = TextView(context).apply {
            textSize = 12.5f
            typeface = secondaryTypeface
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(8)
            }
        }
        heardTextView = hView
        card.addView(hView)

        val maxScrollHeight = (metrics.heightPixels * 0.25f).toInt().coerceAtLeast(dp(110))
        val scrollWrapper = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(16)
            }
        }
        val scrollView = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val cappedSpec = MeasureSpec.makeMeasureSpec(maxScrollHeight, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cappedSpec)
            }
        }

        val answerView = TextView(context).apply {
            textSize = 24f
            typeface = camelBold
            setLineSpacing(dp(6).toFloat(), 1.1f)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        answerTextView = answerView
        scrollView.addView(answerView)
        scrollWrapper.addView(scrollView)
        card.addView(scrollWrapper)

        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        fun createButton(
            label: String,
            textColor: Int,
            bgColor: Int,
            strokeColor: Int,
            onClick: () -> Unit,
        ): TextView {
            return TextView(context).apply {
                text = label
                textSize = 16f
                typeface = camelBold
                setTextColor(textColor)
                gravity = Gravity.CENTER
                minHeight = dp(50)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(13).toFloat()
                    setColor(bgColor)
                    setStroke(dp(1), strokeColor)
                }
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onClick() }
            }
        }

        val copyBtn = createButton(
            label = context.getString(R.string.action_copy),
            textColor = if (daytime) 0xFFFFFFFF.toInt() else 0xFF09090B.toInt(),
            bgColor = if (daytime) 0xFF9C7B28.toInt() else 0xFFD4AF37.toInt(),
            strokeColor = if (daytime) 0xFF9C7B28.toInt() else 0xFFD4AF37.toInt(),
        ) {
            if (currentDisplayedAnswer.isNotBlank()) {
                onCopyClick(currentDisplayedAnswer)
            }
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(13)
        }

        val hideBtn = createButton(
            label = context.getString(R.string.action_hide),
            textColor = if (daytime) 0xFF646058.toInt() else 0xFF9E998E.toInt(),
            bgColor = if (daytime) 0xFFF3EFE6.toInt() else 0xFF1A1A1F.toInt(),
            strokeColor = if (daytime) 0xFFE5DFD2.toInt() else 0xFF24242A.toInt(),
        ) {
            hideResult()
        }

        actionsRow.addView(copyBtn)
        actionsRow.addView(hideBtn)
        card.addView(actionsRow)

        val cardWidth = (metrics.widthPixels - dp(26)).coerceAtLeast(dp(260))
        val params = WindowManager.LayoutParams(
            cardWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(21)
        }

        resultCardView = card
        runCatching { windowManager.addView(card, params) }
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
