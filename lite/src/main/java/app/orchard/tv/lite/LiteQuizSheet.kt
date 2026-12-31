package app.orchard.tv.lite

import android.content.Context
import android.graphics.Canvas
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.FrameLayout

/** Full-screen quiz. Keep the native remote grid and its held-key protection. */
internal class LiteQuizSheet(
    context: Context,
    private val parent: () -> Unit,
    private val finish: () -> Boolean,
) : Sheet(context, {}) {
    private val main = FrameLayout(context)
    private val voice = QuizVoice(context)
    private var reviewing = false
    private var questions = Kids.questions()
    private var passCount = Kids.quizPassCount.coerceAtMost(questions.size)
    private var index = 0
    private var correct = 0
    private var finished = false
    private var grantFailed = false
    private var inputEnabled = true
    private val chosen = mutableSetOf<Int>()

    init {
        setBackgroundColor(0xffdfecff.toInt())
        addView(main, LayoutParams(Ui.pxi(960f),Ui.pxi(540f), Gravity.CENTER))
        render()
    }

    private fun place(view: android.view.View,x: Int,y: Int,w: Int,h: Int) {
        main.addView(view, LayoutParams(Ui.pxi(w.toFloat()),Ui.pxi(h.toFloat())).apply {
            leftMargin = Ui.pxi(x.toFloat())
            topMargin = Ui.pxi(y.toFloat())
        })
    }

    private fun action(text: String, block: () -> Unit) =
        QuizButton(context,text) { false }.apply { action = block }

    private fun render() {
        clearRows()
        main.removeAllViews()
        val scene = KidsScene(context)
        main.addView(scene,LayoutParams(-1,-1))
        val parentButton = action(context.getString(R.string.scene_parent),parent)
        val question = questions.getOrNull(index)
        voice.show(question, reviewing, chosen)
        onFocusMoved = { control ->
            val n = control.tag as? Int
            if (inputEnabled && n != null) voice.focus(n) else voice.cancelChoice()
        }
        val passed = correct >= passCount
        val award = if (question == null && passed && !grantFailed) Kids.quizAwardPreview() else null
        val options = mutableListOf<QuizButton>()
        lateinit var next: QuizButton
        if (question == null) {
            val reward = if (!passed) null else if (award == null) context.getString(R.string.quiz_reward_unavailable)
                else quizRewardText(context,award)
            scene.result(passed,correct,questions.size,passCount,reward,
                quizRewardLimitLabel(award?.limitedBy)?.let { context.getString(it) })
        } else {
            scene.quiz(question,index,questions.size,correct,passCount,if (reviewing) chosen else null)
            question.choices.indices.chunked(2).forEach { indices ->
                val buttons = indices.map { n ->
                    val title = question.choices[n]
                    val grade = when {
                        !reviewing -> 0
                        n in question.answers -> 1
                        n in chosen -> -1
                        else -> 0
                    }
                    QuizButton(context,title,n,grade) { !reviewing && n in chosen }.apply {
                        tag = n
                        contentDescription = title
                        if (!reviewing) action = {
                            if (question.answers.size == 1) { chosen.clear(); chosen += n }
                            else if (!chosen.remove(n)) chosen += n
                            options.forEach { it.invalidate() }
                            next.text = when {
                                chosen.isEmpty() -> context.getString(R.string.scene_pick)
                                question.answers.size > 1 -> context.getString(R.string.scene_count,chosen.size)
                                else -> context.getString(R.string.quiz_submit)
                            }
                        } else {
                            isEnabled = false
                            isClickable = false
                            if (grade != 0) contentDescription = title + " " + context.getString(
                                if (grade == 1) R.string.scene_right else R.string.scene_yours)
                        }
                        options += this
                        place(this,60 + n%2*240,232 + n/2*78,225,65)
                    }
                }
                if (!reviewing) row(*buttons.toTypedArray())
            }
        }
        next = action(context.getString(when {
            question == null && passed -> if (award == null) R.string.bing_retry else R.string.scene_continue
            question == null -> R.string.quiz_again
            reviewing -> if (index+1 == questions.size) R.string.scene_result else R.string.scene_next
            chosen.isEmpty() -> R.string.scene_pick
            else -> R.string.quiz_submit
        })) {
            if (question == null) {
                if (passed) {
                    if (finished) return@action
                    finished = true
                    if (!finish()) {
                        finished = false
                        grantFailed = true
                        render()
                    }
                } else {
                    questions = Kids.questions()
                    passCount = Kids.quizPassCount.coerceAtMost(questions.size)
                    index = 0
                    correct = 0
                    render()
                }
            } else if (reviewing) {
                reviewing = false
                chosen.clear()
                index++
                render()
            } else if (chosen.isNotEmpty()) {
                reviewing = true
                if (chosen == question.answers) correct++
                render()
            }
        }
        if (question == null) place(next,76,389,201,46)
        else place(next,60,462,if (reviewing) 157 else 262,45)
        place(parentButton,772,467,135,39)
        row(next,parentButton)
        focusFirst()
        if (reviewing || question==null) {
            // Review contains exactly two actionable controls. Confirm the custom
            // highlight again after the native sheet has replaced its answer rows.
            next.post {
                if (inputEnabled && next.parent===main && focused===next) {
                    next.focusedLook=true
                    next.invalidate()
                }
            }
        }
    }

    fun setInteractionEnabled(enabled: Boolean) {
        if (inputEnabled == enabled) return
        inputEnabled = enabled
        if (!enabled) voice.pause() else if (hasWindowFocus()) voice.resume()
        // focusFirst also cancels any press that began before a modal covered the quiz.
        focusFirst(position.first, position.second)
        focused?.focusedLook = enabled
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) voice.pause() else if (inputEnabled) voice.resume()
    }

    override fun onDetachedFromWindow() {
        voice.close()
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean = if (!inputEnabled) true else super.dispatchTouchEvent(e)

    override fun onKey(e: KeyEvent) = when {
        !inputEnabled -> false
        voice.replay(e) -> true
        e.keyCode == KeyEvent.KEYCODE_BACK -> true
        else -> super.onKey(e)
    }
}

private class QuizButton(
    context: Context, text: String, private val index: Int = -1, private val grade: Int = 0,
    private val selected: () -> Boolean,
) : Control(context) {
    override val focusScale = 1f
    var text: String = text
        set(value) { field = value; invalidate() }
    private val gradeLabel = if (grade == 0) "" else context.getString(if (grade > 0) R.string.scene_right else R.string.scene_yours)
    private val label = android.text.TextPaint(Ui.text(18f, 700, KidsScene.ink))
    private var wrapped: StaticLayout? = null
    private var wrapHeight = -1

    // A parent can enter an 18-character answer. Build the two-line layout only when the label
    // would otherwise be cut off, and reuse it across focus redraws on older TVs.
    @Suppress("DEPRECATION")
    private fun drawWrapped(canvas: Canvas, display: String, available: Int) {
        var layout = wrapped
        if (layout == null || layout.text.toString() != display || layout.width != available || wrapHeight != height) {
            val paint = TextPaint(label)
            val body = emphasizeHan(display)
            var size = 23
            do {
                paint.textSize = Ui.px(size.toFloat())
                layout = StaticLayout(body, paint, available, Layout.Alignment.ALIGN_CENTER, 1f, 0f, false)
                size--
            } while (size >= 11 && (layout.lineCount > 2 || layout.height > height - Ui.pxi(3f)))
            wrapped = layout
            wrapHeight = height
        }
        val textLayout = layout ?: return
        textLayout.paint.color = label.color
        val previous = canvas.save()
        canvas.translate(Ui.px(56f), (height - textLayout.height) / 2f)
        textLayout.draw(canvas)
        canvas.restoreToCount(previous)
    }

    override fun onDraw(canvas: Canvas) {
        val option = index >= 0
        val mark = selected()
        val tone = when {
            focusedLook -> -1
            grade > 0 -> KidsScene.good
            grade < 0 -> KidsScene.wrong
            else -> KidsScene.ink
        }
        bg.style = android.graphics.Paint.Style.FILL
        val radius = if (option) Ui.px(25f) else height / 2f
        rect.set(0f,0f,width.toFloat(),height.toFloat())
        bg.color = when {
            focusedLook -> if (option) KidsScene.blue else 0xff1254bc.toInt()
            grade > 0 -> 0xffc2f6e2.toInt()
            grade < 0 -> 0xffffeddf.toInt()
            mark -> 0xffd4e5ff.toInt()
            else -> 0xeaffffff.toInt()
        }
        canvas.drawRoundRect(rect,radius,radius,bg)
        if (focusedLook || grade != 0 || mark) {
            bg.style = android.graphics.Paint.Style.STROKE
            bg.strokeWidth = Ui.px(if (!option && focusedLook) 3f else 2f)
            bg.color = if (focusedLook) -1 else if (mark) KidsScene.blue else tone
            rect.inset(Ui.px(1f),Ui.px(1f))
            canvas.drawRoundRect(rect,radius,radius,bg)
            bg.style = android.graphics.Paint.Style.FILL
        }
        label.color = tone
        if (option) {
            val left = Ui.px(13f)
            val top = (height-Ui.px(35f))/2f
            rect.set(left,top,left+Ui.px(35f),top+Ui.px(35f))
            bg.color = if (focusedLook) -1 else 0xffecf1ff.toInt()
            canvas.drawRoundRect(rect,Ui.px(13f),Ui.px(13f),bg)
            val caption = grade != 0 && text.length <= 3 && gradeLabel.length <= 6 && label.measureText(text) < Ui.px(74f)
            if (mark || grade != 0 && !caption) {
                bg.color = if (mark) KidsScene.blue else tone
                drawQuizMark(canvas,bg,left+Ui.px(5f),top+Ui.px(5f),Ui.px(25f),grade >= 0)
            } else {
                label.textSize = Ui.px(19f)
                label.color = if (focusedLook) KidsScene.blue else KidsScene.badge[index]
                val letter = ('A'+index).toString()
                canvas.drawText(letter,rect.centerX()-label.measureText(letter)/2,baseline(label,height/2f),label)
            }
            label.color = tone
            label.textSize = Ui.px(24f)
            if (caption) {
                bg.color = tone
                drawQuizMark(canvas,bg,Ui.px(130f),height/2f-Ui.px(8f),Ui.px(16f),grade>0)
                label.textSize = Ui.px(12f)
                canvas.drawText(gradeLabel,Ui.px(149f),baseline(label,height/2f),label)
                label.textSize = Ui.px(20f)
            }
            val available = (width-Ui.pxi(67f)).coerceAtLeast(1)
            if (label.measureText(text) > available) drawWrapped(canvas,text,available)
            else drawWithHanWeight(canvas,text,Ui.px(56f),baseline(label,height/2f),label)
        } else {
            label.textSize = Ui.px(17f)
            val space = width - Ui.px(16f)
            label.textSize *= minOf(1f,space.coerceAtLeast(1f)/label.measureText(text).coerceAtLeast(1f))
            drawWithHanWeight(canvas,text,(width-label.measureText(text))/2f,baseline(label,height/2f),label)
        }
    }
}
