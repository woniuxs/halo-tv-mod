package app.orchard.tv.ui.home

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.KeyEvent
import android.os.Build
import android.widget.Toast
import app.orchard.tv.R
import java.io.File
import java.io.RandomAccessFile

/** Main-thread state. Repeated focus after layout must not interrupt or repeat a question. */
internal class QuestionSpeech {
    private var reading = false
    private var deferred: Int? = null
    fun begin() { reading = true; deferred = null }
    fun cancelChoice() { deferred = null }
    fun stop() { reading = false; deferred = null }
    fun choice(index: Int): Int? {
        if (!reading) return index
        deferred = index
        return null
    }
    fun complete(): Int? = deferred.also { stop() }
    fun interrupted() = reading
}

/** One short-lived playback worker per visible scene. */
internal class QuizVoice(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val reader = VoicePacks.Reader()
    private var thread: HandlerThread? = null
    private var closed = false
    private var handler: Handler? = null
    private var player: MediaPlayer? = null // only accessed by playback worker
    @Volatile private var generation = 0
    private var last: QuizQuestion? = null
    private var feedback = false
    private val speech = QuestionSpeech()
    private var result = emptyList<Clip>()
    private var resultPlaying = false
    private var focused = -1
    private var interrupted = false
    private var warned = false
    private var invited = false
    private var pending: Runnable? = null

    private data class Clip(val text: String, val stage: Int = -1)
    private fun warn(token: Int, message: Int, stage: Int) {
        main.post {
            if (token != generation || warned) return@post
            warned = true
            val name = VoicePacks.packs.firstOrNull { it.stage == stage }?.name
            val text = if (name != null) app.getString(message, app.getString(name)) else app.getString(message)
            Toast.makeText(app, text, Toast.LENGTH_LONG).show()
        }
    }

    private fun queue(clips: List<Clip>, finish: Boolean = false, question: Boolean = false, reviewing: Boolean = false) {
        stop()
        if (closed || clips.isEmpty() || !VoicePacks.enabled(app)) return
        resultPlaying = reviewing
        if (question) speech.begin()
        val token = generation
        val worker = handler ?: Handler(HandlerThread("quiz-audio").also {
            it.start()
            thread = it
        }.looper).also { handler = it }
        fun play(i: Int) {
            if (generation != token) return
            release()
            if (i >= clips.size) {
                if (question) main.post {
                    if (generation == token) speech.complete()?.let(::readChoice)
                }
                if (reviewing) main.post { if (generation == token) resultPlaying = false }
                if (finish) main.post { if (generation == token) close() }
                return
            }
            val clip = clips[i]
            fun advance() {
                if (generation != token) return
                if (i + 1 == clips.size) play(i + 1)
                else worker.postDelayed({ play(i + 1) }, if (reviewing) 260L else 160L)
            }
            fun failed() {
                if (clip.stage != -1) warn(token, R.string.voice_failed, clip.stage)
                play(i + 1)
            }
            fun media(source: (MediaPlayer) -> Unit) {
                val sound = MediaPlayer()
                player = sound
                @Suppress("DEPRECATION")
                sound.setAudioStreamType(AudioManager.STREAM_MUSIC)
                source(sound)
                sound.setOnErrorListener { mp, _, _ ->
                    if (generation == token && player === mp) failed()
                    true
                }
                sound.setOnCompletionListener { if (player === it) advance() }
                fun start(mp:MediaPlayer) {
                    if (generation == token && player === mp) runCatching { mp.start() }.onFailure { failed() }
                }
                sound.setOnPreparedListener { mp -> start(mp) }
                sound.prepareAsync()
            }
            runCatching {
                if (clip.stage == -1) {
                    // Bundle clips use the same worker and decode path as the question.
                    // A compressed asset or an incompatible extractor still has a file fallback.
                    val played = Build.VERSION.SDK_INT >= 21 && runCatching {
                        app.assets.openFd("voice/${clip.text}.mp3").use {
                            QuizSpeechPcm.play(it.fileDescriptor, it.startOffset, it.length, common = true) { generation == token }
                        }
                    }.isSuccess
                    if (played) advance()
                    else if (generation == token) {
                        val tmp = File.createTempFile("fox-", ".mp3", app.cacheDir)
                        try {
                            app.assets.open("voice/${clip.text}.mp3").use { src ->
                                tmp.outputStream().use { dst -> src.copyTo(dst) }
                            }
                            RandomAccessFile(tmp, "r").use { input -> media { it.setDataSource(input.fd) } }
                        } finally { tmp.delete() }
                    }
                } else {
                    var found = false
                    var done = false
                    reader.read(app, clip.stage, clip.text) { file, start, size ->
                        found = true
                        if (generation == token && Build.VERSION.SDK_INT >= 21) {
                            done = runCatching {
                                QuizSpeechPcm.play(file.fd, start, size) { generation == token }
                            }.isSuccess
                        }
                        if (!done && generation == token) {
                            // Old TVs may ignore non-zero offsets in a media file. Hand the
                            // fallback player just this MP3. Its fd is duplicated synchronously.
                            val tmp = File.createTempFile("fox-", ".mp3", app.cacheDir)
                            try {
                                RandomAccessFile(tmp, "rw").use { out ->
                                    copySpeech(file, start, size, out)
                                    media { it.setDataSource(out.fd) }
                                }
                            } finally { tmp.delete() }
                        }
                    }
                    if (!found) warn(token, R.string.voice_missing, clip.stage)
                    if (done || !found) advance()
                }
            }.onFailure { failed() }
        }
        worker.post { play(0) }
    }

    private fun release() {
        player?.release()
        player = null
    }

    fun pause() {
        if (speech.interrupted() || resultPlaying) interrupted = true
        stop()
    }

    fun resume() {
        if (!interrupted || closed) return
        interrupted = false
        val q = last ?: return
        if (feedback) { queue(result, reviewing = true); return }
        if (readable(q)) queue(listOf(Clip(q.prompt, q.stage)), question = true)
    }

    fun stop() {
        speech.stop()
        resultPlaying = false
        generation++
        cancelChoice()
        handler?.post { release() }
    }

    fun close() {
        closed = true
        generation++
        cancelChoice()
        val owner = thread
        handler?.post {
            release()
            owner?.quit()
        }
        thread = null
        handler = null
    }

    // Sample without affecting quiz history, watch time or rewards.
    fun sample(q: QuizQuestion) {
        if (readable(q)) queue(listOf(Clip(q.prompt, q.stage)) + q.choices.indices.map { answer(q, it) })
    }

    fun rest() = queue(listOf(Clip("rest")), finish = true)

    fun show(q: QuizQuestion?, review: Boolean, selected: Set<Int>) {
        if (q === last && feedback == review) return
        last = q
        feedback = review
        focused = -1
        result = emptyList()
        interrupted = false
        if (q == null) { stop(); return }
        if (review) {
            val plan = quizFeedback(q, selected)
            result = listOf(Clip(if (plan.first) "right" else "wrong")) +
                if (readable(q)) plan.second.map { answer(q, it) } else emptyList()
            queue(result, reviewing = true)
        } else {
            val intro = if (!invited) listOf(Clip("invite")) else emptyList()
            invited = true
            if (readable(q)) queue(intro + Clip(q.prompt, q.stage), question = true)
            else queue(intro)
        }
    }

    private fun readable(q: QuizQuestion) = VoicePacks.packs.any { it.stage == q.stage }

    fun replay(key: KeyEvent): Boolean {
        val q = last ?: return false
        if (key.keyCode != KeyEvent.KEYCODE_MENU || (!feedback && !readable(q))) return false
        if (feedback) {
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) queue(result, reviewing = true)
            return true
        }
        if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) queue(listOf(Clip(q.prompt, q.stage)), question = true)
        return true
    }

    fun cancelChoice() {
        speech.cancelChoice()
        pending?.let { main.removeCallbacks(it) }
        pending = null
    }

    fun focus(index: Int) {
        cancelChoice()
        val q = last ?: return
        if (feedback || index !in q.choices.indices || !readable(q) || !VoicePacks.enabled(app)) return
        if (focused == index && speech.interrupted()) { speech.choice(index); return }
        focused = index
        pending = Runnable {
            if (last === q && !feedback) speech.choice(index)?.let(::readChoice)
        }.also { main.postDelayed(it, 350) }
    }

    private fun answer(q: QuizQuestion, i: Int) = Clip(q.choices[i], q.stage)

    private fun readChoice(index: Int) {
        val q = last ?: return
        queue(listOf(answer(q,index)))
    }
}

internal fun quizFeedback(q:QuizQuestion, selected:Set<Int>):Pair<Boolean,List<Int>> {
    val correct = selected == q.answers
    return correct to if (correct) emptyList() else q.choices.indices.filter { it in q.answers }
}

internal fun copySpeech(input: RandomAccessFile, offset: Long, length: Long, out: RandomAccessFile) {
    require(length in 1..131072L)
    val bytes = ByteArray(length.toInt())
    input.seek(offset)
    input.readFully(bytes)
    out.write(bytes)
    out.seek(0)
}
