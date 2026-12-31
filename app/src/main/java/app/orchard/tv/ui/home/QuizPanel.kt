package app.orchard.tv.ui.home

import android.content.Context
import app.orchard.tv.settings.ControlSymbols
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.FocusFinder
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import app.orchard.tv.R
import app.orchard.tv.settings.AerialSettings
import app.orchard.tv.settings.Restricted
import app.orchard.tv.system.DirectionalKeyFilter
import app.orchard.tv.ui.theme.emphasizeHan
import app.orchard.tv.ui.theme.interTypeface
import kotlin.math.roundToInt

/** The same TV-safe quiz is used on Home and over a video app, without replacing its task. */
internal class QuizPanel(
    context: Context,
    private val onPassed: () -> Boolean,
    private val onParent: QuizPanel.() -> Unit,
    // Only the standalone service window needs its own filter. The Home activity filters its quiz.
    private val windowDirectionalKeys: DirectionalKeyFilter? = null,
) : FrameLayout(context) {
    private val voice = QuizVoice(context)
    private var questions = newRound()
    private var passCount = Restricted.quizPassCount.coerceAtMost(questions.size)
    private var index = 0
    private var correct = 0
    private val selected = mutableSetOf<Int>()
    private var scale = 1f
    private var initialFocus: View? = null
    private var reviewing = false
    private var finished = false
    private var grantFailed = false
    private var showingPin = false
    private var pinExit: (() -> Unit)? = null
    private var inputEnabled = true
    private var resumeFocus: View? = null
    private var pressedTarget: View? = null
    private var pressedCode = KeyEvent.KEYCODE_UNKNOWN
    private var pinEntered = ""
    private var pinCheck: Any? = null
    private var pinError = false
    private var pinFeedback: (() -> Unit)? = null
    private val resizePage = Runnable {
        val previous = (findFocus() ?: resumeFocus)?.tag
        if (showingPin) renderParentPin() else render()
        previous?.let { tag -> findViewWithTag<View>(tag)?.let(::focus) }
    }

    init {
        clipChildren = false
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xff394d7f.toInt(), 0xff918bac.toInt(), 0xff242e57.toInt()))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        scale = minOf(w / 960f, h / 540f)
        // A centered 960 x 540 design canvas keeps identical proportions on TV and app overlays.
        removeCallbacks(resizePage)
        post(resizePage)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            voice.pause()
            windowDirectionalKeys?.clear()
            cancelPress()
        }
        if (hasWindowFocus && inputEnabled && !showingPin) voice.resume()
        if (hasWindowFocus && inputEnabled && !hasFocus()) initialFocus?.let(::focus)
    }

    /** Compose's PIN must own focus exclusively while it covers this native view. */
    fun setInteractionEnabled(enabled: Boolean) {
        if (inputEnabled == enabled) return
        inputEnabled = enabled
        cancelPress()
        if (!enabled) {
            voice.pause()
            resumeFocus = findFocus()
            descendantFocusability = FOCUS_BLOCK_DESCENDANTS
            clearFocus()
        } else {
            if (hasWindowFocus()) voice.resume()
            descendantFocusability = FOCUS_AFTER_DESCENDANTS
            (resumeFocus?.takeIf { it.isAttachedToWindow } ?: initialFocus)?.let(::focus)
            resumeFocus = null
        }
    }

    override fun onDetachedFromWindow() {
        voice.close()
        removeCallbacks(resizePage)
        cancelPress()
        pinCheck = null
        pinEntered = ""
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        if (!inputEnabled) true else super.dispatchTouchEvent(event)

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!inputEnabled) return false
        if (windowDirectionalKeys?.consumes(event) == true) return true
        if (!showingPin && voice.replay(event)) return true
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_BACK) {
            cancelPress()
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled && showingPin) returnToQuestions()
            return true
        }
        if (showingPin) {
            val symbol = if (AerialSettings.pinArrows) PIN_ARROWS[code]
                else if (code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) '0' + (code - KeyEvent.KEYCODE_0) else null
            if (symbol != null || code == KeyEvent.KEYCODE_DEL) {
                cancelPress()
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    if (symbol != null) typePin(symbol) else erasePin()
                }
                return true
            }
        }
        if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A) {
            // Never let the release of an old press click a newly rendered question or PIN key.
            when (event.action) {
                KeyEvent.ACTION_DOWN -> if (event.repeatCount == 0) {
                    cancelPress()
                    pressedTarget = findFocus()?.takeIf { it.isEnabled && it.isClickable }
                    pressedCode = code
                    pressedTarget?.isPressed = true
                }
                KeyEvent.ACTION_UP -> {
                    val target = pressedTarget
                    val sameKey = pressedCode == code
                    cancelPress()
                    if (!event.isCanceled && sameKey && target != null && target === findFocus() &&
                        target.isEnabled && target.isAttachedToWindow) target.performClick()
                }
            }
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) cancelPress()
        val direction = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> FOCUS_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> FOCUS_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> FOCUS_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> FOCUS_DOWN
            else -> null
        }
        if (direction != null) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                (FocusFinder.getInstance().findNextFocus(this, findFocus(), direction) ?: initialFocus)?.requestFocus()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun cancelPress() {
        pressedTarget?.isPressed = false
        pressedTarget = null
        pressedCode = KeyEvent.KEYCODE_UNKNOWN
    }

    private fun unit(value: Int) = (value * scale).roundToInt().coerceAtLeast(1)

    private fun newRound() = QuizHistory.newRound(context, Restricted.quizStage, Restricted.quizSubject, Restricted.quizQuestionCount)

    private fun surface(fill: Int, radius: Int, border: Int? = null, stroke: Int = 3) = GradientDrawable().apply {
        cornerRadius = unit(radius).toFloat()
        setColor(fill)
        if (border != null) setStroke(unit(stroke), border)
    }

    private fun label(value: CharSequence, size: Int, color: Int = INK, bold: Boolean = false) = TextView(context).apply {
        text = emphasizeHan(value)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, unit(size).toFloat())
        setTextColor(color)
        typeface = interTypeface(context, if (bold) 700 else 400)
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun fitText(view: TextView, min: Int, max: Int) {
        if (Build.VERSION.SDK_INT >= 26) view.setAutoSizeTextTypeUniformWithConfiguration(unit(min), unit(max), 1, TypedValue.COMPLEX_UNIT_PX)
        else view.setTextSize(TypedValue.COMPLEX_UNIT_PX, unit(min).toFloat())
    }

    private fun frame() = FrameLayout(context).apply { clipChildren = false; clipToPadding = false }

    private fun place(parent: FrameLayout, view: View, x: Int, y: Int, w: Int, h: Int) {
        parent.addView(view, LayoutParams(unit(w), unit(h)).apply { leftMargin = unit(x); topMargin = unit(y) })
    }

    private fun art(resource: Int, symbolDp: Int = 0) = ImageView(context).apply {
        if (symbolDp == 0) setImageResource(resource)
        else setImageDrawable(ControlSymbols.drawable(resources, resource, unit(symbolDp)))
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun button(value: String, action: () -> Unit) = Button(context).apply {
        id = generateViewId()
        isFocusable = true
        isFocusableInTouchMode = true
        text = emphasizeHan(value)
        maxLines = 2
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_PX, unit(25).toFloat())
        typeface = interTypeface(context, 700)
        setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_pressed), intArrayOf(android.R.attr.state_focused), intArrayOf()), intArrayOf(WHITE, WHITE, INK)))
        gravity = Gravity.CENTER
        minimumHeight = 0; minHeight = 0; minimumWidth = 0; minWidth = 0
        includeFontPadding = false
        setPadding(unit(12), 0, unit(12), 0)
        stateListAnimator = null
        fitText(this, 15, 23)
        backgroundTintList = null
        background = StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), surface(0x00ffffff, 22))
            addState(intArrayOf(android.R.attr.state_pressed), surface(FOCUS, 23, WHITE, 2))
            addState(intArrayOf(android.R.attr.state_focused), surface(FOCUS, 23, WHITE, 2))
            addState(intArrayOf(), surface(0xaaffffff.toInt(), 23))
        }
        setOnClickListener { if (inputEnabled && isAttachedToWindow) action() }
    }

    private fun focus(view: View) {
        initialFocus = view
        if (!inputEnabled) return
        // A TV may reassign focus when the old answer tree is removed, or after layout.
        // Transfer it now and retry only if the new page still has no actionable focus.
        fun restore() {
            if (inputEnabled && initialFocus === view && view.isAttachedToWindow && view.isEnabled) {
                view.requestFocus()
                view.refreshDrawableState()
                view.jumpDrawablesToCurrentState()
            }
        }
        val reviewAction = !showingPin && (reviewing || index==questions.size) && view.tag=="submit"
        if (reviewAction) restore()
        view.post {
            if (!reviewAction || findFocus()?.let { it.isEnabled && it.isClickable } != true) restore()
        }
    }

    private fun canvas(): FrameLayout {
        cancelPress()
        initialFocus = null
        removeAllViews()
        return frame().also { addView(it, LayoutParams(unit(960), unit(540), Gravity.CENTER)) }
    }

    private fun render() {
        showingPin = false
        pinCheck = null
        pinFeedback = null
        val page = canvas()
        val scene = KidsScene(context)
        page.addView(scene, LayoutParams(-1,-1))
        val parent = button(context.getString(R.string.scene_parent)) { onParent(this) }.apply {
            tag = "parent"
            fitText(this,12,16)
        }
        place(page,parent,772,467,135,39)
        voice.show(questions.getOrNull(index), reviewing, selected)
        if (index == questions.size) renderResult(page,parent,scene) else {
            val question = questions[index]
            scene.quiz(question,index,questions.size,correct,passCount,if (reviewing) selected else null,false)
            renderQuestion(page,question,parent)
        }
    }

    private inner class AnswerTile(private val letter: Char, private val answer: String, multiple: Boolean, action: () -> Unit) : FrameLayout(context) {
        private val badge = label(letter.toString(), 19, KidsScene.badge[letter - 'A'], bold = true).apply {
            gravity = Gravity.CENTER
            background = surface(0xffedf3ff.toInt(), 13)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private val mark = art(R.drawable.ph_check, 26).apply {
            setColorFilter(INK)
            visibility = View.GONE
        }
        private val answerText = label(answer, 29, bold = true).apply {
            maxLines = 2
            fitText(this, if (answer.length > 12) 13 else 17, 25)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        init {
            id = generateViewId()
            isFocusable = true; isFocusableInTouchMode = true; isClickable = true
            clipChildren = false
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), surface(KidsScene.blue, 25, WHITE, 2))
                addState(intArrayOf(android.R.attr.state_focused), surface(KidsScene.blue, 25, WHITE, 2))
                addState(intArrayOf(android.R.attr.state_selected), surface(0xffd4e5ff.toInt(), 25, KidsScene.blue, 2))
                addState(intArrayOf(), surface(0xeaffffff.toInt(), 25))
            }
            answerText.setTextColor(ColorStateList(arrayOf(intArrayOf(android.R.attr.state_pressed),
                intArrayOf(android.R.attr.state_focused), intArrayOf()), intArrayOf(WHITE, WHITE, INK)))
            answerText.isDuplicateParentStateEnabled = true
            place(this, badge, 13, 15, 35, 35)
            place(this, mark, 18, 20, 25, 25)
            place(this, answerText, 58, 5, 155, 55)
            setOnClickListener { if (inputEnabled && isAttachedToWindow) action() }
            accessibilityDelegate = object : AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = if (multiple) "android.widget.CheckBox" else "android.widget.RadioButton"
                    info.isCheckable = true; info.isChecked = isSelected
                }
            }
            update(false)
        }
        fun review(right: Boolean, chosen: Boolean) {
            isFocusableInTouchMode = false
            isFocusable = false
            isClickable = false
            isEnabled = false
            if (!right && !chosen) return
            val tone = if (right) KidsScene.good else KidsScene.wrong
            val caption = context.getString(if (right) R.string.scene_right else R.string.scene_yours)
            contentDescription = "$letter $answer, $caption"
            background = surface(if (right) 0xffc2f6e2.toInt() else 0xffffeddf.toInt(),25,
                if (right) 0xff0ab884.toInt() else 0xffff955e.toInt(),2)
            badge.setTextColor(tone)
            answerText.setTextColor(tone)
            if (answer.length <= 4 && caption.length <= 8) {
                answerText.layoutParams = (answerText.layoutParams as LayoutParams).apply { width = unit(85) }
                fitText(answerText,13,21)
                if (answer.length <= 3) place(this,QuizMark(context,right,tone),128,24,16,16)
                place(this,label(caption,13,tone,true).apply {
                    gravity = Gravity.CENTER
                    maxLines = 2
                    fitText(this,10,13)
                },146,9,71,47)
            } else {
                badge.text = ""
                place(this,QuizMark(context,right,tone),18,20,25,25)
            }
        }
        fun update(checked: Boolean) {
            isSelected = checked
            badge.text = if (checked) "" else letter.toString()
            mark.visibility = if (checked) View.VISIBLE else View.GONE
            contentDescription = "$letter $answer"
        }
    }

    private fun renderQuestion(card: FrameLayout, question: QuizQuestion, parent: Button) {
        val multiple = question.answers.size > 1
        place(card,label(question.prompt,42,bold = true).apply {
            maxLines = 2
            fitText(this,if (question.prompt.length > 40) 15 else 20,42)
        },60,146,504,77)
        if (reviewing) {
            question.choices.forEachIndexed { n, answer ->
                val tile = AnswerTile('A'+n,answer,multiple) {}
                tile.tag = "answer-$n"
                tile.review(n in question.answers,n in selected)
                place(card,tile,60 + n%2*240,232 + n/2*78,225,65)
            }
            val next = button(context.getString(if (index+1 == questions.size) R.string.scene_result else R.string.scene_next)) {
                if (!reviewing) return@button
                reviewing = false
                index++
                selected.clear()
                render()
            }.apply { tag = "submit"; fitText(this,12,18) }
            place(card,next,60,462,157,45)
            linkActions(next,parent)
            focus(next)
            return
        }
        val options = mutableListOf<AnswerTile>()
        val submit = button(context.getString(R.string.scene_pick)) {
            if (reviewing || selected.isEmpty()) return@button
            if (selected == question.answers) correct++
            reviewing = true
            render()
        }
        submit.tag = "submit"
        fitText(submit,12,17)
        fun refreshSelection() {
            options.forEachIndexed { n, tile -> tile.update(n in selected) }
            submit.text = emphasizeHan(when {
                selected.isEmpty() -> context.getString(R.string.scene_pick)
                multiple -> context.getString(R.string.scene_count,selected.size)
                else -> context.getString(R.string.quiz_submit)
            })
            submit.isEnabled = selected.isNotEmpty()
            options.forEachIndexed { n, tile ->
                tile.nextFocusDownId = options.getOrNull(n + 2)?.id ?: if (submit.isEnabled) submit.id else parent.id
            }
        }
        question.choices.forEachIndexed { n, answer ->
            val tile = AnswerTile('A' + n, answer, multiple) {
                if (!multiple) {
                    if (n in selected) selected.clear() else { selected.clear(); selected.add(n) }
                } else if (!selected.add(n)) selected.remove(n)
                refreshSelection()
            }
            options.add(tile)
            tile.tag = "answer-$n"
            place(card, tile, 60 + n%2*240,232 + n/2*78,225,65)
        }
        place(card, submit, 60, 462, 262, 45)
        linkActions(submit, parent)
        options.forEachIndexed { n, option ->
            option.nextFocusLeftId = if (n % 2 == 1) options[n - 1].id else option.id
            option.nextFocusRightId = if (n % 2 == 0) options.getOrNull(n + 1)?.id ?: parent.id else parent.id
            option.nextFocusUpId = options.getOrNull(n - 2)?.id ?: option.id
            option.nextFocusDownId = options.getOrNull(n + 2)?.id ?: submit.id
            option.setOnFocusChangeListener { _, focused ->
                if (focused) {
                    parent.nextFocusLeftId = option.id
                    voice.focus(n)
                } else voice.cancelChoice()
            }
        }
        submit.nextFocusUpId = options[options.lastIndex / 2 * 2].id
        refreshSelection()
        focus(options.first())
    }

    private fun renderResult(card: FrameLayout, parent: Button, scene: KidsScene) {
        val passed = correct >= passCount
        val award = if (passed && !grantFailed) Restricted.quizAwardPreview() else null
        val reward = if (!passed) null else if (award == null) context.getString(R.string.quiz_reward_unavailable)
            else quizRewardText(context,award)
        scene.result(passed,correct,questions.size,passCount,reward,
            quizRewardLimitLabel(award?.limitedBy)?.let { context.getString(it) })
        val next = button(context.getString(when {
            !passed -> R.string.quiz_again
            award == null -> R.string.bing_retry
            else -> R.string.scene_continue
        })) {
            if (passed) {
                if (finished) return@button
                finished = true
                if (!onPassed()) {
                    finished = false
                    grantFailed = true
                    render()
                }
            } else {
                questions = newRound()
                passCount = Restricted.quizPassCount.coerceAtMost(questions.size)
                index = 0
                correct = 0
                render()
            }
        }
        next.tag = "submit"
        fitText(next,12,18)
        place(card, next, 76, 389, 201, 46)
        linkActions(next, parent)
        focus(next)
    }

    private fun linkActions(primary: Button, parent: View) {
        primary.nextFocusLeftId = primary.id
        primary.nextFocusRightId = parent.id
        primary.nextFocusDownId = primary.id
        // Make the review action visible even on OEM Button implementations which
        // tint a state-list background. Never replace the disabled submit selector.
        if (reviewing || finished || index == questions.size) {
            val active = surface(FOCUS, 23, WHITE, 3)
            val idle = surface(0xeaffffff.toInt(), 23)
            fun paint(focused: Boolean) {
                primary.background = if (focused) active else idle
                primary.setTextColor(if (focused) WHITE else INK)
                primary.scaleX = if (focused) 1.045f else 1f
                primary.scaleY = primary.scaleX
            }
            primary.setOnFocusChangeListener { _, focused ->
                if (focused) parent.nextFocusLeftId = primary.id
                paint(focused)
            }
            paint(primary.hasFocus())
        } else primary.setOnFocusChangeListener { _, focused ->
            if (focused) parent.nextFocusLeftId = primary.id
        }
        // Return to the last focused action/answer in the same card.
        parent.nextFocusLeftId = primary.id
        parent.nextFocusRightId = parent.id
        parent.nextFocusUpId = parent.id
        parent.nextFocusDownId = parent.id
    }

    fun showParentPin(onExit: () -> Unit) {
        if (showingPin) return
        voice.pause()
        showingPin = true
        pinExit = onExit
        pinEntered = ""
        pinError = false
        renderParentPin()
    }

    private fun returnToQuestions() {
        pinEntered = ""
        pinExit = null
        render()
        if (hasWindowFocus()) voice.resume()
        findViewWithTag<View>("parent")?.let(::focus)
    }

    private fun typePin(symbol: Char) {
        if (!showingPin || pinEntered.length >= 4) return
        pinError = false
        pinEntered += symbol
        pinFeedback?.invoke()
        if (pinEntered.length == 4) {
            val request = Any()
            pinCheck = request
            AerialSettings.verifyPinAsync(pinEntered) { right ->
                if (pinCheck !== request) return@verifyPinAsync
                pinCheck = null
                pinEntered = ""
                if (right && inputEnabled && isAttachedToWindow) {
                    val exit = pinExit
                    pinExit = null
                    setInteractionEnabled(false)
                    exit?.invoke()
                } else {
                    pinError = !right
                    pinFeedback?.invoke()
                }
            }
        }
    }

    private fun erasePin() {
        if (pinCheck != null) return
        pinEntered = pinEntered.dropLast(1)
        pinError = false
        pinFeedback?.invoke()
    }

    private fun renderParentPin() {
        val page = canvas()
        val card = frame().apply { background = surface(0xfffaf6ff.toInt(), 28) }
        place(page, card, 260, 34, 440, 472)
        place(card, label(context.getString(R.string.pin_enter), 27, bold = true), 25, 16, 390, 40)
        val useArrows = AerialSettings.pinArrows
        val hint = label("", 16).apply { gravity = Gravity.CENTER; maxLines = 2 }
        place(card, hint, 25, 60, 390, 46)
        val dots = label("", 28, bold = true).apply { gravity = Gravity.CENTER }
        place(card, dots, 25, 109, 390, 38)
        pinFeedback = {
            val hintId = if (pinError) AerialSettings.pinError() else if (useArrows) R.string.pin_arrows_hint else R.string.pin_enter_hint
            hint.text = emphasizeHan(context.getText(hintId))
            hint.setTextColor(if (pinError) 0xffa51f3d.toInt() else INK)
            dots.text = (0 until 4).joinToString("  ") { if (it < pinEntered.length) "●" else "○" }
        }
        pinFeedback?.invoke()
        val back = button(context.getString(R.string.quiz_back_to_questions), ::returnToQuestions).apply { tag = "pin-back" }
        place(card, back, 25, 410, 390, 46)
        if (!useArrows) {
            val keys = mutableListOf<Button>()
            listOf("123", "456", "789", " 0‹").forEachIndexed { row, chars ->
                chars.forEachIndexed { col, char ->
                    if (char != ' ') {
                        val key = button(char.toString()) { if (char == '‹') erasePin() else typePin(char) }
                        if (char == '‹') {
                            key.contentDescription = context.getString(R.string.a11y_delete)
                            key.text = ControlSymbols.inline(context.resources, R.drawable.ph_backspace, "‹")
                        }
                        key.tag = "pin-$char"
                        place(card, key, 25 + col * 133, 155 + row * 59, 124, 49)
                        keys += key
                    }
                }
            }
            keys.forEachIndexed { n, key ->
                val lastRow = n >= 9
                key.nextFocusLeftId = if ((n < 9 && n % 3 > 0) || n == 10) keys[n - 1].id else key.id
                key.nextFocusRightId = if ((n < 9 && n % 3 < 2) || n == 9) keys[n + 1].id else key.id
                key.nextFocusUpId = if (lastRow) keys[n - 2].id else keys.getOrNull(n - 3)?.id ?: key.id
                key.nextFocusDownId = when {
                    n < 6 -> keys[n + 3].id
                    n < 9 -> keys[if (n == 8) 10 else 9].id
                    else -> back.id
                }
            }
            back.nextFocusUpId = keys[9].id
            back.nextFocusLeftId = back.id; back.nextFocusRightId = back.id; back.nextFocusDownId = back.id
            focus(keys.first())
        } else {
            // Arrow PINs are typed directly, matching the normal parental dialog; no IME is needed.
            focus(back)
        }
    }

    private companion object {
        val INK = 0xff142044.toInt()
        val FOCUS = 0xff1254bc.toInt()
        val WHITE = 0xffffffff.toInt()
        val PIN_ARROWS = mapOf(KeyEvent.KEYCODE_DPAD_UP to 'U', KeyEvent.KEYCODE_DPAD_DOWN to 'D',
            KeyEvent.KEYCODE_DPAD_LEFT to 'L', KeyEvent.KEYCODE_DPAD_RIGHT to 'R')
    }
}
