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
import android.text.InputType
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.domain.model.ElapsedTimeFormatter
import com.example.domain.usecase.ManageSessionContextUseCase
import com.example.ui.theme.OverlayColors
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
    private val onMisheardIgnoreClick: () -> Unit,
    private val onAlternativeClick: (String) -> Unit,
    private val onToggleHamzaClick: () -> Unit,
    private val onScreenshotClick: () -> Unit,
    private val onDiscussSubmit: (String) -> Unit = {},
    private val onDiscussVoiceClick: () -> Unit = {},
    private val onDiscussAttachImageClick: () -> Unit = {},
    private val onDismissRequested: () -> Unit = {},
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

    private var pillView: FrameLayout? = null
    private var splitCapsuleView: SplitCapsuleFloatingView? = null
    private var pillParams: WindowManager.LayoutParams? = null
    private var pillBackground: GradientDrawable? = null
    private var micSection: LinearLayout? = null
    private var statusDot: View? = null
    private var micIconView: ImageView? = null
    private var pillLabel: TextView? = null
    private var pillDivider: View? = null
    private var pillVisionButton: LinearLayout? = null
    private var barsContainer: LinearLayout? = null
    private val waveBars = mutableListOf<View>()
    private var pulseAnimator: ObjectAnimator? = null
    private var snapAnimator: ValueAnimator? = null
    private var dismissTargetView: FrameLayout? = null
    private var dismissTargetBg: GradientDrawable? = null
    private var dismissTargetIcon: TextView? = null
    private var isOverDismissTarget: Boolean = false

    private var showScreenshotButton: Boolean = true
    private var riddlesModeActive: Boolean = false
    private var multiAnswerModeActive: Boolean = false
    private var targetPillScale: Float = 1.0f
    private var targetPillAlpha: Float = 0.94f

    private var resultCardView: LinearLayout? = null
    private var resultCardParams: WindowManager.LayoutParams? = null
    private var topicBadge: TextView? = null
    private var latencyText: TextView? = null
    private var hamzaChip: TextView? = null
    private var screenshotBtn: TextView? = null
    private var correctionBanner: TextView? = null
    private var answerTextView: TextView? = null
    private var heardTextView: TextView? = null
    private var alternativesScroll: HorizontalScrollView? = null
    private var alternativesContainer: LinearLayout? = null
    private var accessibilityCtaButton: TextView? = null
    private var feedbackRow: LinearLayout? = null
    private var discussInputRow: LinearLayout? = null
    private var discussTextRow: LinearLayout? = null
    private var discussVoiceBtn: TextView? = null
    private var discussAttachImgBtn: TextView? = null
    private var discussTextToggleBtn: TextView? = null
    private var discussEditText: EditText? = null
    private var isDiscussOpen: Boolean = false
    private var isDiscussTextOpen: Boolean = false
    private var isDiscussVoiceRecording: Boolean = false
    private var discussExtraImageCount: Int = 0
    private var actionsRow: LinearLayout? = null
    private var copyActionButton: TextView? = null
    private var ignoreActionButton: TextView? = null
    private var expandToggleChip: TextView? = null
    private var answerScrollView: ScrollView? = null
    private var errorMetaTextView: TextView? = null
    private var isCardExpanded: Boolean = false

    private var currentState: PillState = PillState.IDLE
    private var currentDisplayedAnswer: String = ""
    private var currentTechnicalDetails: String = ""
    private var currentIsError: Boolean = false
    private var currentRemoveHamza: Boolean = false
    private var pendingAccessibilityAction: (() -> Unit)? = null

    private val dimRunnable = Runnable {
        pillView?.takeIf { it.isAttachedToWindow && it.windowToken != null }
            ?.animate()
            ?.alpha(targetPillAlpha.coerceIn(0.35f, 1.0f))
            ?.setDuration(250L)
            ?.start()
    }

    private val autoHideFlashRunnable = Runnable {
        hideResultInternal()
    }

    private val waveRunnable = object : Runnable {
        override fun run() {
            if (currentState != PillState.RECORDING && currentState != PillState.CORRECTION_RECORDING) return
            val amp = runCatching { amplitudeProvider() }.getOrDefault(0).coerceIn(0, 32767)
            val norm = (amp / 14000f).coerceIn(0.14f, 1.0f)
            splitCapsuleView?.updateAmplitude(norm)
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

    fun setShowScreenshotButton(visible: Boolean) = runOnMain {
        showScreenshotButton = visible
        splitCapsuleView?.setShowScreenshotHalf(visible)
        applySplitVisibility()
    }

    fun setRiddlesModeActive(active: Boolean) = runOnMain {
        riddlesModeActive = active
        splitCapsuleView?.setRiddlesMode(active)
    }

    fun setMultiAnswerModeActive(active: Boolean) = runOnMain {
        multiAnswerModeActive = active
    }

    fun setPillStyle(scale: Float, alpha: Float) = runOnMain {
        targetPillScale = scale.coerceIn(0.75f, 1.35f)
        targetPillAlpha = alpha.coerceIn(0.35f, 1.0f)
        pillView?.let { view ->
            view.scaleX = targetPillScale
            view.scaleY = targetPillScale
            if (currentState == PillState.IDLE) {
                view.alpha = targetPillAlpha
            }
        }
    }

    private fun applySplitVisibility() {
        val showSplit = showScreenshotButton && currentState == PillState.IDLE
        pillDivider?.visibility = View.GONE
        pillVisionButton?.visibility = if (showSplit) View.VISIBLE else View.GONE
        screenshotBtn?.visibility = if (showScreenshotButton) View.VISIBLE else View.GONE
        splitCapsuleView?.setShowScreenshotHalf(showScreenshotButton)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun showPill() = runOnMain {
        val existing = pillView
        if (existing != null) {
            if (!existing.isAttachedToWindow) {
                pillParams?.let { safeAddView(existing, it) }
            }
            existing.visibility = View.VISIBLE
            existing.scaleX = targetPillScale
            existing.scaleY = targetPillScale
            applySplitVisibility()
            return@runOnMain
        }

        // Animated Concept 3 Split Capsule brand mark IS the floating button itself.
        val capsuleView = SplitCapsuleFloatingView(context).apply {
            setRiddlesMode(riddlesModeActive)
            setShowScreenshotHalf(showScreenshotButton)
            layoutParams = FrameLayout.LayoutParams(dp(104), dp(54))
        }
        splitCapsuleView = capsuleView

        val root = FrameLayout(context).apply {
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            scaleX = targetPillScale
            scaleY = targetPillScale
            alpha = targetPillAlpha
            elevation = dp(10).toFloat()
        }
        root.addView(capsuleView)

        val touchRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            layoutParams = FrameLayout.LayoutParams(dp(104), dp(54))
        }

        // Left half of the Split Capsule -> Screenshot capture (MediaProjection)
        val visionHalf = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            contentDescription = context.getString(R.string.action_screenshot)
        }
        pillVisionButton = visionHalf
        touchRow.addView(visionHalf)

        val divider = View(context).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(dp(1), dp(26))
        }
        pillDivider = divider
        touchRow.addView(divider)

        // Right half of the Split Capsule -> Voice / Mic toggle
        val micHalf = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            minimumWidth = dp(48)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            contentDescription = context.getString(R.string.pill_idle)
        }
        micSection = micHalf
        touchRow.addView(micHalf)

        root.addView(touchRow)

        // Keep legacy references detached & valid for state sync / reflection safety
        pillBackground = GradientDrawable().apply { cornerRadius = dp(28).toFloat() }
        statusDot = View(context)
        micIconView = ImageView(context)
        barsContainer = LinearLayout(context).apply { visibility = View.GONE }
        waveBars.clear()
        pillLabel = TextView(context).apply { visibility = View.GONE }

        val metrics = context.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = metrics.widthPixels - dp(140)
            y = (metrics.heightPixels * 0.34f).toInt()
        }
        pillParams = params

        attachDragAndTap(micHalf, root, params) {
            runCatching { onPillClick() }.onFailure { Log.e(TAG, "onPillClick failed", it) }
        }
        attachDragAndTap(visionHalf, root, params) {
            runCatching { onScreenshotClick() }.onFailure { Log.e(TAG, "onScreenshotClick failed", it) }
        }

        pillView = root
        safeAddView(root, params)
        setPillStateInternal(PillState.IDLE)
        scheduleDim()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragAndTap(
        target: View,
        pillRoot: View,
        params: WindowManager.LayoutParams,
        onTap: () -> Unit,
    ) {
        val touchSlop = dp(10)
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isDragging = false

        target.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    mainHandler.removeCallbacks(dimRunnable)
                    snapAnimator?.cancel()
                    pillRoot.animate().alpha(1f).setDuration(100L).start()
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isDragging = false
                    isOverDismissTarget = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).roundToInt()
                    val dy = (event.rawY - initialTouchY).roundToInt()
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                        showDismissTarget()
                    }
                    if (isDragging) {
                        val currentMetrics = context.resources.displayMetrics
                        val screenWidth = currentMetrics.widthPixels
                        val screenHeight = currentMetrics.heightPixels
                        val maxX = (screenWidth - pillRoot.width).coerceAtLeast(0)
                        val maxY = (screenHeight - pillRoot.height - dp(24)).coerceAtLeast(0)
                        params.x = (initialX + dx).coerceIn(0, maxX)
                        params.y = (initialY + dy).coerceIn(dp(24), maxY)
                        safeUpdateViewLayout(pillRoot, params)

                        val inZone = isInsideDismissZone(
                            pointerX = event.rawX,
                            pointerY = event.rawY,
                            screenWidth = screenWidth,
                            screenHeight = screenHeight,
                        )
                        if (inZone != isOverDismissTarget) {
                            isOverDismissTarget = inZone
                            updateDismissTargetStyle(active = inZone)
                            if (inZone) {
                                pillRoot.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                            }
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val shouldDismiss = isDragging && isOverDismissTarget && event.actionMasked == MotionEvent.ACTION_UP
                    hideDismissTarget()
                    isOverDismissTarget = false
                    if (shouldDismiss) {
                        pillRoot.visibility = View.GONE
                        hideResultInternal()
                        runCatching { onDismissRequested() }
                            .onFailure { Log.e(TAG, "onDismissRequested failed", it) }
                    } else if (isDragging) {
                        snapToEdge(pillRoot, params)
                        scheduleDim()
                    } else {
                        if (event.actionMasked == MotionEvent.ACTION_UP) {
                            onTap()
                        }
                        scheduleDim()
                    }
                    true
                }

                else -> false
            }
        }
    }

    private fun isInsideDismissZone(
        pointerX: Float,
        pointerY: Float,
        screenWidth: Int,
        screenHeight: Int,
    ): Boolean {
        val centerX = screenWidth / 2f
        val centerY = screenHeight - dp(80).toFloat()
        val dx = pointerX - centerX
        val dy = pointerY - centerY
        val hitRadius = dp(72).toFloat()
        return (dx * dx + dy * dy) <= (hitRadius * hitRadius)
    }

    private fun showDismissTarget() {
        val existing = dismissTargetView
        if (existing != null) {
            if (!existing.isAttachedToWindow) {
                val params = WindowManager.LayoutParams(
                    dp(64),
                    dp(64),
                    overlayWindowType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                ).apply {
                    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    y = dp(48)
                }
                safeAddView(existing, params)
            }
            updateDismissTargetStyle(active = false)
            existing.visibility = View.VISIBLE
            existing.alpha = 0f
            existing.scaleX = 0.8f
            existing.scaleY = 0.8f
            existing.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140L).start()
            return
        }

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(0xEC111214.toInt())
            setStroke(dp(1.5f), 0xB8C7AB70.toInt())
        }
        dismissTargetBg = bg

        val label = TextView(context).apply {
            text = "✕"
            textSize = 22f
            typeface = camelBold
            setTextColor(OverlayColors.GOLD_PRIMARY)
            gravity = Gravity.CENTER
            contentDescription = "إغلاق استراق"
        }
        dismissTargetIcon = label

        val container = FrameLayout(context).apply {
            background = bg
            elevation = dp(12).toFloat()
            addView(
                label,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            alpha = 0f
            scaleX = 0.8f
            scaleY = 0.8f
        }
        val params = WindowManager.LayoutParams(
            dp(64),
            dp(64),
            overlayWindowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }
        dismissTargetView = container
        safeAddView(container, params)
        container.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140L).start()
    }

    private fun updateDismissTargetStyle(active: Boolean) {
        dismissTargetBg?.apply {
            if (active) {
                setColor(0xEBA63434.toInt())
                setStroke(dp(2f), OverlayColors.CRIMSON)
            } else {
                setColor(0xEC111214.toInt())
                setStroke(dp(1.5f), 0xB8C7AB70.toInt())
            }
        }
        dismissTargetIcon?.setTextColor(if (active) 0xFFFFFFFF.toInt() else OverlayColors.GOLD_PRIMARY)
        dismissTargetView?.animate()
            ?.scaleX(if (active) 1.22f else 1f)
            ?.scaleY(if (active) 1.22f else 1f)
            ?.setDuration(110L)
            ?.start()
    }

    private fun hideDismissTarget() {
        val view = dismissTargetView ?: return
        view.animate().cancel()
        view.visibility = View.GONE
    }

    private fun snapToEdge(view: View, params: WindowManager.LayoutParams) {
        if (!view.isAttachedToWindow || view.windowToken == null) return
        val screenWidth = context.resources.displayMetrics.widthPixels
        val viewWidth = view.width.coerceAtLeast(dp(100))
        val targetX = if (params.x + viewWidth / 2 < screenWidth / 2) {
            dp(13)
        } else {
            (screenWidth - viewWidth - dp(13)).coerceAtLeast(0)
        }
        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                if (view.isAttachedToWindow && view.windowToken != null) {
                    params.x = anim.animatedValue as Int
                    safeUpdateViewLayout(view, params)
                }
            }
            start()
        }
    }

    private fun scheduleDim() {
        mainHandler.removeCallbacks(dimRunnable)
        mainHandler.postDelayed(dimRunnable, 1200L)
    }

    fun setOverlayVisibleForScreenshot(
        visible: Boolean,
        restoreResultCard: Boolean = false,
    ) = runOnMain {
        val visibility = if (visible) View.VISIBLE else View.INVISIBLE
        pillView?.visibility = visibility
        if (!visible) {
            resultCardView?.visibility = View.GONE
        } else if (restoreResultCard) {
            resultCardView?.visibility = View.VISIBLE
            if (isDiscussOpen) {
                discussInputRow?.visibility = View.VISIBLE
            }
        }
    }

    fun setPillState(state: PillState) = runOnMain {
        setPillStateInternal(state)
    }

    private fun setPillStateInternal(state: PillState) {
        currentState = state
        mainHandler.removeCallbacks(waveRunnable)
        pulseAnimator?.cancel()
        pulseAnimator = null
        statusDot?.alpha = 1f
        splitCapsuleView?.updateState(state)
        micSection?.contentDescription = when (state) {
            PillState.IDLE -> context.getString(R.string.pill_idle)
            PillState.RECORDING -> context.getString(R.string.pill_recording)
            PillState.CORRECTION_RECORDING -> context.getString(R.string.pill_correction_recording)
            PillState.SENDING -> context.getString(R.string.pill_sending)
        }

        val bg = pillBackground ?: return
        val dot = statusDot ?: return
        val dotBg = dot.background as? GradientDrawable
        val micIcon = micIconView
        val bars = barsContainer ?: return
        val label = pillLabel ?: return

        pillView?.animate()?.alpha(if (state == PillState.IDLE) targetPillAlpha else 1f)?.setDuration(120L)?.start()

        when (state) {
            PillState.IDLE -> {
                bg.setColor(OverlayColors.OBSIDIAN_PILL_BG)
                bg.setStroke(dp(1), OverlayColors.GOLD_STROKE_SOFT)
                dotBg?.setColor(OverlayColors.GOLD_PRIMARY)
                dot.visibility = View.VISIBLE
                micIcon?.visibility = View.VISIBLE
                bars.visibility = View.GONE
                label.visibility = View.GONE
                applySplitVisibility()
                scheduleDim()
            }

            PillState.RECORDING -> {
                mainHandler.removeCallbacks(dimRunnable)
                bg.setColor(OverlayColors.CRIMSON_SURFACE)
                bg.setStroke(dp(1.2f), OverlayColors.CRIMSON)
                dot.visibility = View.GONE
                micIcon?.visibility = View.GONE
                bars.visibility = View.VISIBLE
                label.visibility = View.VISIBLE
                label.text = context.getString(R.string.pill_recording)
                label.setTextColor(OverlayColors.CRIMSON_TEXT_SOFT)
                applySplitVisibility()
                mainHandler.post(waveRunnable)
            }

            PillState.CORRECTION_RECORDING -> {
                mainHandler.removeCallbacks(dimRunnable)
                bg.setColor(OverlayColors.CRIMSON_SURFACE)
                bg.setStroke(dp(1.2f), OverlayColors.CRIMSON)
                dot.visibility = View.GONE
                micIcon?.visibility = View.GONE
                bars.visibility = View.VISIBLE
                label.visibility = View.VISIBLE
                label.text = context.getString(R.string.pill_correction_recording)
                label.setTextColor(OverlayColors.CRIMSON_TEXT_SOFT)
                applySplitVisibility()
                mainHandler.post(waveRunnable)
            }

            PillState.SENDING -> {
                mainHandler.removeCallbacks(dimRunnable)
                bg.setColor(OverlayColors.SENDING_BG)
                bg.setStroke(dp(1), OverlayColors.GOLD_STROKE_SOFT)
                dotBg?.setColor(OverlayColors.GOLD_LIGHT)
                dot.visibility = View.VISIBLE
                micIcon?.visibility = View.GONE
                bars.visibility = View.GONE
                label.visibility = View.VISIBLE
                label.setTextColor(OverlayColors.GOLD_LIGHT)
                label.text = context.getString(R.string.pill_sending)
                applySplitVisibility()
                pulseAnimator = ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.25f, 1f).apply {
                    duration = 520L
                    repeatCount = ValueAnimator.INFINITE
                    start()
                }
            }
        }
    }

    fun showCorrectionListeningState() = runOnMain {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        closeDiscussBar()
        ensureResultCard()
        val card = resultCardView ?: return@runOnMain
        applyObsidianCardStyle(card, borderColor = OverlayColors.CRIMSON)

        topicBadge?.apply {
            text = "تصحيح صوتي"
            setTextColor(OverlayColors.CRIMSON)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0x26EF4444)
            }
        }
        latencyText?.text = ""
        correctionBanner?.apply {
            text = context.getString(R.string.pill_correction_recording)
            setTextColor(OverlayColors.CRIMSON_TEXT_SOFT)
            visibility = View.VISIBLE
        }
        answerTextView?.apply {
            text = "انطق الجواب الصحيح فقط..."
            setTextColor(OverlayColors.GOLD_PRIMARY)
        }
        isCardExpanded = false
        expandToggleChip?.visibility = View.GONE
        errorMetaTextView?.visibility = View.GONE
        heardTextView?.visibility = View.GONE
        alternativesScroll?.visibility = View.GONE
        accessibilityCtaButton?.visibility = View.GONE
        feedbackRow?.visibility = View.GONE
        actionsRow?.visibility = View.GONE

        card.visibility = View.VISIBLE
        card.alpha = 1f
        card.translationY = 0f
    }

    fun showLearnedFlashAndClose(correctAnswer: String) = runOnMain {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        closeDiscussBar()
        ensureResultCard()
        val card = resultCardView ?: return@runOnMain
        applyObsidianCardStyle(card, borderColor = OverlayColors.EMERALD)

        topicBadge?.apply {
            text = "✓ تم الحفظ"
            setTextColor(OverlayColors.EMERALD)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0x2634D399)
            }
        }
        latencyText?.text = ""
        correctionBanner?.visibility = View.GONE
        answerTextView?.apply {
            text = "تم التعلّم: $correctAnswer"
            setTextColor(OverlayColors.EMERALD)
        }
        isCardExpanded = false
        expandToggleChip?.visibility = View.GONE
        errorMetaTextView?.visibility = View.GONE
        heardTextView?.visibility = View.GONE
        alternativesScroll?.visibility = View.GONE
        accessibilityCtaButton?.visibility = View.GONE
        feedbackRow?.visibility = View.GONE
        actionsRow?.visibility = View.GONE

        card.visibility = View.VISIBLE
        card.alpha = 1f
        card.translationY = 0f
        mainHandler.postDelayed(autoHideFlashRunnable, 1200L)
    }

    fun showAccessibilityActivationAlert(onOpenAccessibility: () -> Unit) = runOnMain {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        closeDiscussBar()
        pendingAccessibilityAction = onOpenAccessibility
        currentIsError = false
        currentTechnicalDetails = ""
        currentDisplayedAnswer = context.getString(R.string.accessibility_required_message)
        ensureResultCard()
        val card = resultCardView ?: return@runOnMain
        applyObsidianCardStyle(card, borderColor = OverlayColors.GOLD_PRIMARY)

        topicBadge?.apply {
            text = "إمكانية الوصول"
            setTextColor(OverlayColors.GOLD_PRIMARY)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0x26C7AB70)
            }
        }
        latencyText?.text = ""
        correctionBanner?.visibility = View.GONE
        answerTextView?.apply {
            text = context.getString(R.string.accessibility_required_message)
            textSize = 16.5f
            setTextColor(OverlayColors.TEXT_PRIMARY)
        }
        isCardExpanded = false
        expandToggleChip?.visibility = View.GONE
        errorMetaTextView?.visibility = View.GONE
        heardTextView?.visibility = View.GONE
        alternativesScroll?.visibility = View.GONE
        accessibilityCtaButton?.visibility = View.VISIBLE
        feedbackRow?.visibility = View.GONE
        copyActionButton?.text = context.getString(R.string.action_copy)
        ignoreActionButton?.visibility = View.VISIBLE
        actionsRow?.visibility = View.VISIBLE

        card.visibility = View.VISIBLE
        card.alpha = 1f
        card.translationY = 0f
    }

    fun showStreamingPartial(
        partialText: String,
        topic: String = "جاري الإجابة...",
    ) = runOnMain {
        val clean = partialText.trim()
        if (clean.isEmpty()) return@runOnMain
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        closeDiscussBar()
        pendingAccessibilityAction = null
        currentIsError = false
        ensureResultCard()
        val card = resultCardView ?: return@runOnMain
        applyObsidianCardStyle(card, borderColor = OverlayColors.OBSIDIAN_DIVIDER)

        topicBadge?.apply {
            text = topic
            setTextColor(OverlayColors.GOLD_PRIMARY)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(0x1FC7AB70)
            }
        }
        latencyText?.apply {
            text = "..."
            setTextColor(OverlayColors.TEXT_SECONDARY)
        }
        correctionBanner?.visibility = View.GONE
        answerTextView?.apply {
            text = clean
            textSize = 24f
            setTextColor(OverlayColors.TEXT_PRIMARY)
        }
        isCardExpanded = false
        expandToggleChip?.visibility = View.GONE
        errorMetaTextView?.visibility = View.GONE
        heardTextView?.visibility = View.GONE
        alternativesScroll?.visibility = View.GONE
        accessibilityCtaButton?.visibility = View.GONE
        feedbackRow?.visibility = View.GONE
        actionsRow?.visibility = View.GONE

        card.visibility = View.VISIBLE
        card.alpha = 1f
        card.translationY = 0f
    }

    fun showResult(
        answer: String,
        topic: String,
        heard: String = "",
        alternatives: List<String> = emptyList(),
        elapsedMs: Long,
        isError: Boolean,
        removeHamza: Boolean,
        technicalDetails: String = "",
    ) = runOnMain {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        closeDiscussBar()
        currentDisplayedAnswer = answer
        currentTechnicalDetails = technicalDetails
        currentIsError = isError
        currentRemoveHamza = removeHamza
        pendingAccessibilityAction = null
        ensureResultCard()
        val card = resultCardView ?: return@runOnMain

        applyObsidianCardStyle(
            card = card,
            borderColor = if (isError) OverlayColors.CRIMSON else OverlayColors.GOLD_STROKE_SOFT,
        )

        val style = sessionContextUseCase.styleFor(topic)
        val accentColor = if (isError) OverlayColors.CRIMSON else style.accentHex.toInt()

        topicBadge?.apply {
            text = if (isError) "تنبيه" else style.topic
            setTextColor(accentColor)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor((accentColor and 0x00FFFFFF) or 0x24000000)
            }
        }

        val formattedLatency = if (isError && elapsedMs == 0L) {
            ""
        } else {
            ElapsedTimeFormatter.formatSeconds(elapsedMs)
        }
        latencyText?.apply {
            text = formattedLatency
            setTextColor(OverlayColors.TEXT_SECONDARY)
        }

        isCardExpanded = false
        val isLongAnswer = answer.length > 90 || answer.count { it == '\n' } >= 2
        expandToggleChip?.apply {
            visibility = if (isLongAnswer) View.VISIBLE else View.GONE
            text = "توسيع"
        }
        answerScrollView?.requestLayout()

        updateHamzaChipStyle(removeHamza)
        screenshotBtn?.visibility = if (showScreenshotButton) View.VISIBLE else View.GONE
        accessibilityCtaButton?.visibility = View.GONE

        correctionBanner?.visibility = View.GONE
        answerTextView?.apply {
            text = answer
            textSize = if (isError) 16.5f else 23f
            setTextColor(if (isError) OverlayColors.CRIMSON else OverlayColors.TEXT_PRIMARY)
        }

        errorMetaTextView?.apply {
            val diag = if (isError) technicalDetails.lineSequence().firstOrNull().orEmpty().take(120) else ""
            if (diag.isNotBlank()) {
                text = diag
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }

        if (heard.isNotBlank()) {
            heardTextView?.apply {
                text = if (isError) "النص: $heard" else "المسموع: $heard"
                visibility = View.VISIBLE
            }
        } else {
            heardTextView?.visibility = View.GONE
        }

        renderAlternatives(if (isError) emptyList() else alternatives)

        feedbackRow?.visibility = if (isError) View.GONE else View.VISIBLE
        copyActionButton?.text = if (isError) "نسخ الخطأ" else context.getString(R.string.action_copy)
        ignoreActionButton?.visibility = if (isError) View.GONE else View.VISIBLE
        actionsRow?.visibility = View.VISIBLE

        card.visibility = View.VISIBLE
        card.animate().cancel()
        card.alpha = 0f
        card.translationY = dp(14).toFloat()
        card.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(190L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun renderAlternatives(alternatives: List<String>) {
        val container = alternativesContainer ?: return
        val scroll = alternativesScroll ?: return
        container.removeAllViews()
        if (alternatives.isEmpty()) {
            scroll.visibility = View.GONE
            return
        }
        val labelPrefix = TextView(context).apply {
            text = if (multiAnswerModeActive) "اختر الإجابة:" else "بدائل:"
            textSize = 12.5f
            typeface = if (multiAnswerModeActive) camelBold else secondaryTypeface
            setTextColor(if (multiAnswerModeActive) OverlayColors.GOLD_PRIMARY else OverlayColors.TEXT_SECONDARY)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, dp(8), 0)
        }
        container.addView(labelPrefix)

        alternatives.forEach { alt ->
            val chip = TextView(context).apply {
                text = alt
                textSize = if (multiAnswerModeActive) 13.5f else 13f
                typeface = camelBold
                setTextColor(OverlayColors.GOLD_PRIMARY)
                gravity = Gravity.CENTER
                minHeight = dp(48)
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(if (multiAnswerModeActive) OverlayColors.GOLD_SOFT_BG else OverlayColors.OBSIDIAN_SURFACE_SOFT)
                    setStroke(dp(1), if (multiAnswerModeActive) OverlayColors.GOLD_PRIMARY else 0x66C7AB70.toInt())
                }
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener { onAlternativeClick(alt) }
            }
            container.addView(chip)
        }
        scroll.visibility = View.VISIBLE
    }

    fun updateDisplayedAnswerOnly(
        updatedAnswer: String,
        removeHamza: Boolean,
        updatedAlternatives: List<String>? = null,
    ) = runOnMain {
        currentDisplayedAnswer = updatedAnswer
        currentRemoveHamza = removeHamza
        answerTextView?.text = updatedAnswer
        updateHamzaChipStyle(removeHamza)
        if (updatedAlternatives != null) {
            renderAlternatives(updatedAlternatives)
        }
    }

    fun hideResult() = runOnMain {
        hideResultInternal()
    }

    private fun hideResultInternal() {
        mainHandler.removeCallbacks(autoHideFlashRunnable)
        closeDiscussBar()
        pendingAccessibilityAction = null
        resultCardView?.visibility = View.GONE
    }

    fun setDiscussVoiceRecording(recording: Boolean) = runOnMain {
        isDiscussVoiceRecording = recording
        val btn = discussVoiceBtn ?: return@runOnMain
        if (recording) {
            btn.text = "إيقاف"
            btn.setTextColor(OverlayColors.TEXT_PRIMARY)
            btn.background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xFFDC2626.toInt())
            }
            btn.contentDescription = "إيقاف تسجيل المناقشة الصوتية وإرسالها"
        } else {
            btn.text = "تكلّم"
            btn.setTextColor(OverlayColors.ON_GOLD)
            btn.background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(OverlayColors.GOLD_PRIMARY)
            }
            btn.contentDescription = "بدء المناقشة الصوتية"
        }
    }

    fun setDiscussExtraImageCount(count: Int) = runOnMain {
        discussExtraImageCount = count.coerceAtLeast(0)
        val btn = discussAttachImgBtn ?: return@runOnMain
        if (discussExtraImageCount > 0) {
            btn.text = "صورة ($discussExtraImageCount)"
            btn.setTextColor(OverlayColors.GOLD_PRIMARY)
            btn.background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(0xFF231F14.toInt())
                setStroke(dp(1), OverlayColors.GOLD_PRIMARY)
            }
        } else {
            btn.text = "صورة +"
            btn.setTextColor(0xFFE4E0D8.toInt())
            btn.background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(OverlayColors.OBSIDIAN_SURFACE_SOFT)
                setStroke(dp(1), 0xFF3A3424.toInt())
            }
        }
        btn.contentDescription = if (discussExtraImageCount > 0) {
            "إرفاق لقطة شاشة إضافية للمناقشة، المرفق حالياً $discussExtraImageCount"
        } else {
            "إرفاق لقطة شاشة إضافية للمناقشة"
        }
    }

    private fun openDiscussBar() {
        val row = discussInputRow ?: return
        isDiscussOpen = true
        isDiscussTextOpen = false
        discussTextRow?.visibility = View.GONE
        setDiscussVoiceRecording(isDiscussVoiceRecording)
        setDiscussExtraImageCount(discussExtraImageCount)
        row.visibility = View.VISIBLE
        setResultCardFocusable(false)
    }

    private fun toggleDiscussTextRow() {
        val textRow = discussTextRow ?: return
        val edit = discussEditText ?: return
        isDiscussTextOpen = !isDiscussTextOpen
        if (isDiscussTextOpen) {
            textRow.visibility = View.VISIBLE
            setResultCardFocusable(true)
            edit.requestFocus()
            mainHandler.postDelayed({
                if (isDiscussOpen && isDiscussTextOpen && edit.isAttachedToWindow) {
                    runCatching {
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.showSoftInput(edit, 0)
                    }
                }
            }, 80L)
        } else {
            runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(edit.windowToken, 0)
            }
            edit.clearFocus()
            textRow.visibility = View.GONE
            setResultCardFocusable(false)
        }
    }

    private fun closeDiscussBar() {
        val edit = discussEditText
        if (edit != null) {
            runCatching {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(edit.windowToken, 0)
            }
            edit.text?.clear()
            edit.clearFocus()
        }
        discussTextRow?.visibility = View.GONE
        discussInputRow?.visibility = View.GONE
        isDiscussTextOpen = false
        if (isDiscussOpen) {
            isDiscussOpen = false
            setResultCardFocusable(false)
        }
    }

    private fun submitDiscussFromBar() {
        val note = discussEditText?.text?.toString()?.trim().orEmpty()
        if (note.isEmpty() && discussExtraImageCount == 0) return
        closeDiscussBar()
        runCatching { onDiscussSubmit(note) }
            .onFailure { Log.e(TAG, "onDiscussSubmit failed", it) }
    }

    private fun setResultCardFocusable(focusable: Boolean) {
        val card = resultCardView ?: return
        val params = resultCardParams ?: return
        val updatedFlags = if (focusable) {
            params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        if (params.flags != updatedFlags) {
            params.flags = updatedFlags
            safeUpdateViewLayout(card, params)
        }
    }

    private fun applyObsidianCardStyle(card: LinearLayout, borderColor: Int) {
        card.background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(OverlayColors.OBSIDIAN_CARD_BG)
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
            setTextColor(if (removeHamza) OverlayColors.GOLD_PRIMARY else OverlayColors.TEXT_SECONDARY)
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(if (removeHamza) OverlayColors.GOLD_SOFT_BG else OverlayColors.OBSIDIAN_SURFACE_SOFT)
                setStroke(dp(1), if (removeHamza) OverlayColors.GOLD_PRIMARY else OverlayColors.OBSIDIAN_DIVIDER)
            }
        }
    }

    private fun ensureResultCard() {
        val existing = resultCardView
        if (existing != null) {
            if (!existing.isAttachedToWindow) {
                val cardWidth = (context.resources.displayMetrics.widthPixels - dp(24)).coerceAtLeast(dp(270))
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
                resultCardParams = params
                safeAddView(existing, params)
            }
            return
        }

        val metrics = context.resources.displayMetrics

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(14), dp(18), dp(16))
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
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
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
            setOnClickListener { runCatching { onToggleHamzaClick() } }
        }
        hamzaChip = hChip
        headerRow.addView(hChip)

        val sBtn = TextView(context).apply {
            text = context.getString(R.string.action_screenshot)
            textSize = 12.5f
            typeface = camelBold
            setTextColor(OverlayColors.GOLD_PRIMARY)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            minWidth = dp(48)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(OverlayColors.OBSIDIAN_SURFACE_SOFT)
                setStroke(dp(1), OverlayColors.OBSIDIAN_DIVIDER)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(6)
            }
            setOnClickListener { runCatching { onScreenshotClick() } }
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

        val scrollWrapper = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(8)
            }
        }
        val scrollView = object : ScrollView(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val screenHeight = context.resources.displayMetrics.heightPixels
                val cap = if (isCardExpanded) {
                    (screenHeight * 0.48f).toInt().coerceAtLeast(dp(180))
                } else {
                    (screenHeight * 0.22f).toInt().coerceAtLeast(dp(90))
                }
                val cappedSpec = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, cappedSpec)
            }
        }
        answerScrollView = scrollView

        val answerView = TextView(context).apply {
            textSize = 23f
            typeface = camelBold
            setLineSpacing(dp(5).toFloat(), 1.12f)
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        answerTextView = answerView
        scrollView.addView(answerView)
        scrollWrapper.addView(scrollView)
        card.addView(scrollWrapper)

        val expandChip = TextView(context).apply {
            text = "توسيع"
            textSize = 12.5f
            typeface = camelBold
            setTextColor(OverlayColors.GOLD_PRIMARY)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = View.GONE
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(OverlayColors.GOLD_SOFT_BG)
                setStroke(dp(1), OverlayColors.GOLD_STROKE_SOFT)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.START
                bottomMargin = dp(8)
            }
            setOnClickListener {
                isCardExpanded = !isCardExpanded
                text = if (isCardExpanded) "تصغير" else "توسيع"
                answerScrollView?.requestLayout()
            }
        }
        expandToggleChip = expandChip
        card.addView(expandChip)

        val errMeta = TextView(context).apply {
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(OverlayColors.TEXT_SECONDARY)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(OverlayColors.OBSIDIAN_SURFACE_SOFT)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }
        errorMetaTextView = errMeta
        card.addView(errMeta)

        val heardView = TextView(context).apply {
            textSize = 12.5f
            typeface = secondaryTypeface
            setTextColor(OverlayColors.TEXT_SECONDARY)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }
        heardTextView = heardView
        card.addView(heardView)

        val altScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
        }
        val altContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        altScroll.addView(altContainer)
        alternativesScroll = altScroll
        alternativesContainer = altContainer
        card.addView(altScroll)

        val accButton = TextView(context).apply {
            text = context.getString(R.string.action_enable_accessibility)
            textSize = 15f
            typeface = camelBold
            setTextColor(OverlayColors.ON_GOLD)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(OverlayColors.GOLD_PRIMARY)
            }
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(10)
            }
            setOnClickListener {
                val action = pendingAccessibilityAction
                hideResultInternal()
                runCatching { action?.invoke() }
            }
        }
        accessibilityCtaButton = accButton
        card.addView(accButton)

        val fbRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val approveBtn = createActionButton(
            label = "✓ ${context.getString(R.string.action_correct)}",
            textColor = 0xFFFFFFFF.toInt(),
            bgColor = OverlayColors.EMERALD_BG,
            strokeColor = OverlayColors.EMERALD,
            weight = 1f,
        ) {
            onApproveClick()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)
        }

        val rejectBtn = createActionButton(
            label = "✕ ${context.getString(R.string.action_wrong)}",
            textColor = 0xFFFFFFFF.toInt(),
            bgColor = OverlayColors.CRIMSON_BG,
            strokeColor = OverlayColors.CRIMSON,
            weight = 1f,
        ) {
            onRejectClick()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(8)
        }

        val discussBtn = createActionButton(
            label = "ناقش",
            textColor = OverlayColors.GOLD_PRIMARY,
            bgColor = OverlayColors.OBSIDIAN_SURFACE_SOFT,
            strokeColor = 0x88C7AB70.toInt(),
            weight = 0.9f,
            textSizeSp = 14f,
        ) {
            if (isDiscussOpen) closeDiscussBar() else openDiscussBar()
        }

        fbRow.addView(approveBtn)
        fbRow.addView(rejectBtn)
        fbRow.addView(discussBtn)
        feedbackRow = fbRow
        card.addView(fbRow)

        val discRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(8)
            }
        }

        val discVoiceBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val discVoiceButton = TextView(context).apply {
            text = "تكلّم"
            textSize = 13.5f
            typeface = camelBold
            setTextColor(OverlayColors.ON_GOLD)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(12), dp(8), dp(12), dp(8))
            contentDescription = "بدء المناقشة الصوتية"
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(OverlayColors.GOLD_PRIMARY)
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1.2f
            ).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                runCatching { onDiscussVoiceClick() }
                    .onFailure { Log.e(TAG, "onDiscussVoiceClick failed", it) }
            }
        }
        discussVoiceBtn = discVoiceButton

        val discAttachButton = TextView(context).apply {
            text = "صورة +"
            textSize = 13f
            typeface = camelBold
            setTextColor(0xFFE4E0D8.toInt())
            gravity = Gravity.CENTER
            minHeight = dp(48)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(10), dp(8), dp(10), dp(8))
            contentDescription = "إرفاق لقطة شاشة إضافية للمناقشة"
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(OverlayColors.OBSIDIAN_SURFACE_SOFT)
                setStroke(dp(1), 0xFF3A3424.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1.0f
            ).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                runCatching { onDiscussAttachImageClick() }
                    .onFailure { Log.e(TAG, "onDiscussAttachImageClick failed", it) }
            }
        }
        discussAttachImgBtn = discAttachButton

        val discTextToggleButton = TextView(context).apply {
            text = "كتابة"
            textSize = 13f
            typeface = camelBold
            setTextColor(OverlayColors.GOLD_PRIMARY)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(10), dp(8), dp(10), dp(8))
            contentDescription = "إظهار أو إخفاء حقل الكتابة للمناقشة"
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(OverlayColors.OBSIDIAN_SURFACE_SOFT)
                setStroke(dp(1), 0x88C7AB70.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                0.85f
            ).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { toggleDiscussTextRow() }
        }
        discussTextToggleBtn = discTextToggleButton

        val discCloseBtn = TextView(context).apply {
            text = "✕"
            textSize = 15f
            typeface = camelBold
            setTextColor(OverlayColors.TEXT_SECONDARY)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            minWidth = dp(48)
            contentDescription = "إغلاق المناقشة"
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(OverlayColors.OBSIDIAN_SURFACE_SOFT)
                setStroke(dp(1), OverlayColors.OBSIDIAN_DIVIDER)
            }
            setOnClickListener { closeDiscussBar() }
        }

        discVoiceBar.addView(discVoiceButton)
        discVoiceBar.addView(discAttachButton)
        discVoiceBar.addView(discTextToggleButton)
        discVoiceBar.addView(discCloseBtn)
        discRow.addView(discVoiceBar)

        val discTextRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(6)
            }
        }

        val discInput = EditText(context).apply {
            hint = "أضف توضيحاً أو عدّل الإجابة..."
            setHintTextColor(OverlayColors.TEXT_SECONDARY)
            setTextColor(OverlayColors.TEXT_PRIMARY)
            textSize = 14f
            typeface = secondaryTypeface
            minHeight = dp(48)
            maxLines = 2
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEND
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(OverlayColors.OBSIDIAN_SURFACE_SOFT)
                setStroke(dp(1), 0x88C7AB70.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = dp(6)
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submitDiscussFromBar()
                    true
                } else {
                    false
                }
            }
        }
        discussEditText = discInput

        val discSendBtn = TextView(context).apply {
            text = "إرسال"
            textSize = 13.5f
            typeface = camelBold
            setTextColor(OverlayColors.ON_GOLD)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            minWidth = dp(56)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(OverlayColors.GOLD_PRIMARY)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { submitDiscussFromBar() }
        }

        discTextRow.addView(discInput)
        discTextRow.addView(discSendBtn)
        discussTextRow = discTextRow
        discRow.addView(discTextRow)

        discussInputRow = discRow
        card.addView(discRow)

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
            textColor = OverlayColors.ON_GOLD,
            bgColor = OverlayColors.GOLD_PRIMARY,
            strokeColor = OverlayColors.GOLD_PRIMARY,
            weight = 0.85f,
            textSizeSp = 14f,
        ) {
            val toCopy = if (currentIsError) {
                currentTechnicalDetails.ifBlank { currentDisplayedAnswer }
            } else {
                currentDisplayedAnswer
            }
            if (toCopy.isNotBlank()) {
                onCopyClick(toCopy)
            }
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6)
        }
        copyActionButton = copyBtn

        val ignoreBtn = createActionButton(
            label = context.getString(R.string.action_misheard_ignore),
            textColor = 0xFFE4E0D8.toInt(),
            bgColor = OverlayColors.OBSIDIAN_SURFACE_SOFT,
            strokeColor = 0xFF3A3424.toInt(),
            weight = 1.3f,
            textSizeSp = 13f,
        ) {
            onMisheardIgnoreClick()
        }.apply {
            (layoutParams as LinearLayout.LayoutParams).marginEnd = dp(6)
        }
        ignoreActionButton = ignoreBtn

        val hideBtn = createActionButton(
            label = context.getString(R.string.action_hide),
            textColor = OverlayColors.TEXT_SECONDARY,
            bgColor = OverlayColors.OBSIDIAN_SURFACE_SOFT,
            strokeColor = OverlayColors.OBSIDIAN_DIVIDER,
            weight = 0.85f,
            textSizeSp = 14f,
        ) {
            hideResultInternal()
        }

        actRow.addView(copyBtn)
        actRow.addView(ignoreBtn)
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
        resultCardParams = params
        safeAddView(card, params)
    }

    private fun createActionButton(
        label: String,
        textColor: Int,
        bgColor: Int,
        strokeColor: Int,
        weight: Float = 1f,
        textSizeSp: Float = 15.5f,
        onClick: () -> Unit,
    ): TextView {
        return TextView(context).apply {
            text = label
            textSize = textSizeSp
            typeface = camelBold
            setTextColor(textColor)
            gravity = Gravity.CENTER
            minHeight = dp(48)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(13).toFloat()
                setColor(bgColor)
                setStroke(dp(1), strokeColor)
            }
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
            setOnClickListener { runCatching { onClick() } }
        }
    }

    fun onConfigurationChanged() = runOnMain {
        val metrics = context.resources.displayMetrics
        val screenWidth = metrics.widthPixels
        val screenHeight = metrics.heightPixels

        val card = resultCardView
        val cardParams = resultCardParams
        if (card != null && cardParams != null && card.isAttachedToWindow) {
            val newCardWidth = (screenWidth - dp(24)).coerceAtLeast(dp(270))
            if (cardParams.width != newCardWidth) {
                cardParams.width = newCardWidth
                safeUpdateViewLayout(card, cardParams)
            }
            answerScrollView?.requestLayout()
        }

        val pill = pillView
        val pParams = pillParams
        if (pill != null && pParams != null && pill.isAttachedToWindow) {
            val maxX = (screenWidth - pill.width).coerceAtLeast(0)
            val maxY = (screenHeight - pill.height - dp(24)).coerceAtLeast(dp(24))
            val clampedX = pParams.x.coerceIn(0, maxX)
            val clampedY = pParams.y.coerceIn(dp(24), maxY)
            if (clampedX != pParams.x || clampedY != pParams.y) {
                pParams.x = clampedX
                pParams.y = clampedY
                safeUpdateViewLayout(pill, pParams)
            }
        }
    }

    fun destroy() = runOnMain {
        mainHandler.removeCallbacksAndMessages(null)
        closeDiscussBar()
        pillView?.animate()?.cancel()
        resultCardView?.animate()?.cancel()
        dismissTargetView?.animate()?.cancel()
        pulseAnimator?.cancel()
        pulseAnimator = null
        snapAnimator?.cancel()
        snapAnimator = null
        safeRemoveView(pillView)
        safeRemoveView(resultCardView)
        safeRemoveView(dismissTargetView)
        pillView = null
        pillParams = null
        pillBackground = null
        micSection = null
        statusDot = null
        micIconView = null
        pillLabel = null
        pillDivider = null
        pillVisionButton = null
        barsContainer = null
        waveBars.clear()
        resultCardView = null
        resultCardParams = null
        topicBadge = null
        latencyText = null
        hamzaChip = null
        screenshotBtn = null
        correctionBanner = null
        answerTextView = null
        heardTextView = null
        alternativesScroll = null
        alternativesContainer = null
        accessibilityCtaButton = null
        feedbackRow = null
        actionsRow = null
        copyActionButton = null
        ignoreActionButton = null
        answerScrollView = null
        expandToggleChip = null
        errorMetaTextView = null
        discussInputRow = null
        discussTextRow = null
        discussVoiceBtn = null
        discussAttachImgBtn = null
        discussTextToggleBtn = null
        discussEditText = null
        dismissTargetView = null
        dismissTargetBg = null
        dismissTargetIcon = null
        splitCapsuleView = null
        pendingAccessibilityAction = null
    }

    private fun safeAddView(view: View, params: WindowManager.LayoutParams) {
        if (view.isAttachedToWindow || view.windowToken != null) return
        runCatching {
            windowManager.addView(view, params)
        }.onFailure {
            Log.e(TAG, "WindowManager.addView failed", it)
        }
    }

    private fun safeUpdateViewLayout(view: View, params: WindowManager.LayoutParams) {
        if (!view.isAttachedToWindow || view.windowToken == null) return
        runCatching {
            windowManager.updateViewLayout(view, params)
        }.onFailure {
            Log.e(TAG, "WindowManager.updateViewLayout failed", it)
        }
    }

    private fun safeRemoveView(view: View?) {
        if (view == null) return
        if (!view.isAttachedToWindow && view.windowToken == null) return
        runCatching {
            windowManager.removeView(view)
        }.onFailure {
            Log.e(TAG, "WindowManager.removeView failed", it)
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { block() }.onFailure { Log.e(TAG, "Overlay UI error", it) }
        } else {
            mainHandler.post {
                runCatching { block() }.onFailure { Log.e(TAG, "Overlay UI posted error", it) }
            }
        }
    }

    private fun dp(value: Int): Int = (value * density).roundToInt()
    private fun dp(value: Float): Int = (value * density).roundToInt()

    companion object {
        private const val TAG = "OverlayController"
    }
}
