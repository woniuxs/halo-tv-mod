package app.orchard.tv.ui.home

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import app.orchard.tv.R
import app.orchard.tv.ui.components.TvSheet
import java.io.DataInputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/** A validated index followed by independent MP3s. No extraction, filenames or code from the server. */
internal object VoicePacks {
    data class Pack(val stage: Int, val name: Int, val size: Long, val sha: String) {
        val fileName get() = "fox-$stage-${sha.take(12)}.bin"
    }
    // Older clips mix voices and embedded prefixes. Detect them only for the update badge.
    private val previous = listOf(
        Pack(5, R.string.quiz_stage_intro, 3246325L, "f661d16af68988d9f8226745cd3c67bba0e20bcf71d9e90a454769395d959174"),
        Pack(1, R.string.quiz_stage_preschool, 5927875L, "c8066dc49bd318a421075e15124b94fc2e6bfc48642d2e4e09ee6ee4ede69d81"),
        Pack(5, R.string.quiz_stage_intro, 10534459L, "68fe78a88c047d78b98c589e52be190d3a1c83b5271853a1d2896628b543b0d1"),
        Pack(1, R.string.quiz_stage_preschool, 13376921L, "78fbc68c7ed38c5a1ea6bdc593770e1802028b27068b69e25da0b35ee08d9797"),
        Pack(5, R.string.quiz_stage_intro, 13941755L, "dc6550d12c4255c3b1bdaa2ed0518d1c54b28b756b1c5cf2e80ce519820bdd80"),
        Pack(1, R.string.quiz_stage_preschool, 16115853L, "8df9738f065c0bed82a27915213ded1f3d67d003f0854ca09d0c4f74cdac7d19"),
    )
    val packs: List<Pack> = listOf(
        Pack(5, R.string.quiz_stage_intro, 4056762L, "3923a1bfcf5196ea313f399c3353780d7ce455aa326f38b35280172e25b20ab2"),
        Pack(1, R.string.quiz_stage_preschool, 5024203L, "333b5926073a42cb2404621eeb68b342efef438ef357f2cd61e7f4b0c72b0ddf"),
    )

    data class Slice(val start: Long, val size: Long)
    private val busy = AtomicBoolean()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private fun location(ctx: Context, pack: Pack) = File(ctx.filesDir, pack.fileName)

    fun enabled(ctx: Context): Boolean {
        @Suppress("DEPRECATION")
        val chinese = ctx.resources.configuration.locale.language == "zh"
        return ctx.getSharedPreferences("quiz_voice", 0).getBoolean("speak", chinese)
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }

    internal fun index(file: File, pack: Pack): Map<String, Slice> {
        require(pack.size > 0 && file.length() == pack.size)
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(16384)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        require(digest.digest().hex() == pack.sha)
        return DataInputStream(file.inputStream().buffered()).use { input ->
            require(input.readInt() == 0x48565131)
            val count = input.readInt()
            require(count in 1..5000)
            var bytes = 8L
            val result = HashMap<String, Slice>(count)
            repeat(count) {
                val text = input.readUTF()
                val start = input.readInt().toLong()
                val length = input.readInt().toLong()
                bytes += 10 + text.toByteArray(Charsets.UTF_8).size
                require(text.isNotBlank() && start >= 8 && length in 1..131072 && start + length <= pack.size)
                require(result.put(text, Slice(start, length)) == null)
            }
            require(result.values.all { it.start >= bytes })
            result
        }
    }

    /** Authenticated phone upload. Never construct a path from the incoming name. */
    internal fun importFile(context: Context, file: File): Boolean {
        if (!busy.compareAndSet(false, true)) return false
        return try {
            val pack = packs.firstOrNull { it.size == file.length() && runCatching { index(file, it) }.isSuccess }
                ?: return false
            commit(context, file, pack)
            main.post { publish(pack.stage,Progress(Status.Ready)) }
            true
        } catch (_: java.io.IOException) {
            false
        } finally {
            busy.set(false)
        }
    }

    private fun commit(ctx: Context, temp: File, pack: Pack) {
        if (!temp.renameTo(location(ctx, pack))) throw java.io.IOException("Voice pack rename failed")
        // Old files are disposable only after the verified replacement was moved into place.
        removeSuperseded(ctx.filesDir, pack)
    }

    internal fun removeSuperseded(root: File, installed: Pack) {
        if (!File(root, installed.fileName).isFile) return
        val sameGrade = Regex("fox-" + installed.stage + "-[a-f0-9]{12}[.]bin")
        root.listFiles()?.forEach { candidate ->
            if (candidate.name != installed.fileName && sameGrade.matches(candidate.name) && candidate.isFile) {
                candidate.delete()
            }
        }
    }

    /** Owned by a single active quiz. Only the current grade's offsets are retained. */
    class Reader {
        private var current: Pack? = null
        private var table: Map<String, Slice> = emptyMap()
        fun read(ctx: Context, stage: Int, text: String, block: (RandomAccessFile, Long, Long) -> Unit) {
            val pack = packs.firstOrNull { it.stage == stage } ?: return
            val file = location(ctx, pack)
            if (!file.isFile) return
            if (pack != current) {
                table = index(file, pack)
                current = pack
            }
            val slice = table[text] ?: return
            RandomAccessFile(file, "r").use { block(it, slice.start, slice.size) }
        }
    }

    // Reading the final byte is not success. Verification and atomic rename must also pass.
    internal fun downloadedPercent(total: Long, remaining: Long): Int {
        require(total in 1..(Long.MAX_VALUE / 100) && remaining in 0..total)
        return ((total - remaining) * 100 / total).toInt().coerceAtMost(99)
    }

    private class Unavailable : java.io.IOException()
    private fun install(ctx: Context, pack: Pack, connect: (String) -> java.net.HttpURLConnection) {
        val tmp = File(ctx.filesDir, "fox-download.tmp")
        val url = "https://halo-tv.pages.dev/voice/${pack.fileName}"
        val conn = connect(url)
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept-Encoding", "identity")
            when (conn.responseCode) {
                200 -> Unit
                404, 410 -> throw Unavailable()
                else -> throw java.io.IOException("Voice pack unavailable")
            }
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(16384)
                    var remaining = pack.size
                    var sent = 0
                    while (remaining > 0) {
                        val n = input.read(buffer)
                        require(n > 0 && n <= remaining)
                        out.write(buffer, 0, n)
                        remaining -= n
                        val percent = downloadedPercent(pack.size,remaining)
                        if (percent > sent) {
                            sent = percent
                            main.post { publish(pack.stage,Progress(Status.Getting,percent)) }
                        }
                    }
                    require(input.read() < 0)
                }
            }
            main.post { publish(pack.stage, Progress(Status.Checking)) }
            index(tmp, pack)
            commit(ctx, tmp, pack)
        } finally {
            conn.disconnect()
            tmp.delete()
        }
    }

    // Process-owned downloads outlive the settings window. No Activity or View enters the worker.
    internal enum class Status { Checking, Missing, Previous, Getting, Ready, Failed, Offline }
    internal data class Progress(val state: Status, val percent: Int = 0)
    private val state = HashMap<Int, Progress>()
    private val watchers = LinkedHashSet<() -> Unit>()
    private var scanning = false

    private fun publish(stage: Int, next: Progress) {
        if (state[stage] == next) return
        state[stage] = next
        watchers.toList().forEach { it() }
    }

    // Single inventory worker, at most one stamp per bundled descriptor. Do not retain MP3s or
    // indices across quizzes. Every playback reader and every incoming file still checks the hash.
    private val validFiles = HashMap<String, Long>()
    private fun available(app: Context, pack: Pack): Boolean {
        val file = location(app, pack)
        val stamp = file.lastModified()
        val name = file.absolutePath
        if (stamp <= 0 || file.length() != pack.size) {
            validFiles.remove(name)
            return false
        }
        if (validFiles[name] == stamp) return true
        if (runCatching { index(file,pack) }.isFailure) return false
        validFiles[name] = stamp
        return true
    }

    private fun refresh(app: Context) {
        if (scanning) return
        scanning = true
        val before = HashMap(state)
        val pending = packs.filter { state[it.stage]?.state !in
            listOf(Status.Getting,Status.Checking,Status.Failed,Status.Offline) }
        kotlin.concurrent.thread(name = "voice-inventory") {
            try {
                for (pack in pending) {
                    val status = when {
                        available(app, pack) -> Status.Ready
                        previous.any { it.stage == pack.stage && available(app,it) } -> Status.Previous
                        else -> Status.Missing
                    }
                    main.post {
                        // Ignore an older scan that raced an install, phone upload or removal.
                        if (state[pack.stage] === before[pack.stage]) {
                            publish(pack.stage, Progress(status))
                        }
                    }
                }
            } finally { main.post { scanning = false } }
        }
    }

    internal fun change(context: Context, pack: Pack, remove: Boolean,
        connect: (String) -> java.net.HttpURLConnection = { url -> app.orchard.tv.system.CompatibleHttp.open(url) }
    ) {
        val app = context.applicationContext
        if (!busy.compareAndSet(false,true)) {
            Toast.makeText(app,R.string.voice_busy,Toast.LENGTH_SHORT).show()
            return
        }
        val updatingOlderPack = state[pack.stage]?.state == Status.Previous
        publish(pack.stage,Progress(if (remove) Status.Checking else Status.Getting))
        kotlin.concurrent.thread(name = "voice-pack") {
            val failure = runCatching {
                if (remove) check(location(app,pack).delete()) else install(app, pack, connect)
            }.exceptionOrNull()
            val ok = failure == null
            main.post {
                busy.set(false)
                val result = when {
                    !ok && remove -> Status.Ready
                    !ok && updatingOlderPack -> Status.Previous
                    failure is Unavailable -> Status.Offline
                    !ok -> Status.Failed
                    remove -> Status.Missing
                    else -> Status.Ready
                }
                publish(pack.stage,Progress(result))
                val message = when {
                    failure is Unavailable -> R.string.voice_not_online_help
                    !ok -> R.string.voice_error
                    remove -> R.string.voice_removed
                    else -> R.string.voice_ready
                }
                if (watchers.isNotEmpty()) Toast.makeText(app,message,Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun details(sheet: TvSheet, pack: Pack) {
        val context = sheet.host
        val app = context.applicationContext
        val status = state[pack.stage]?.state ?: return
        if (status == Status.Getting || status == Status.Checking) return
        val installed = status == Status.Ready
        val name = context.getString(pack.name)
        val label = name + "   " + "%.1f MB".format(pack.size / 1000000.0)
        val sample: (() -> Unit)? = if (!installed || !enabled(context)) null else ({
            kotlin.concurrent.thread(name = "voice-preview") {
                val q = runCatching { QuizBank.round(emptySet(), stage = pack.stage, questionCount = 1).firstOrNull() }.getOrNull()
                main.post {
                    if (q == null || !sheet.dialog.isShowing || sheet.dialog.window?.decorView?.windowToken == null ||
                        (context as? android.app.Activity)?.isFinishing == true) return@post
                    val voice = QuizVoice(app)
                    runCatching {
                        val demo = TvSheet(context)
                        demo.append(demo.text(context.getString(R.string.voice_preview),20,bold = true))
                        demo.copy(q.prompt + "\n\n" + q.choices.mapIndexed { i, text ->
                            ('A' + i).toString() + "    " + text
                        }.joinToString("\n"), 640, 268, left = true)
                        val done = demo.button(context.getString(android.R.string.ok)) { demo.dialog.dismiss() }
                        demo.append(done,16)
                        demo.dialog.setOnDismissListener { voice.close() }
                        demo.present(640,done)
                        voice.sample(q)
                    }.onFailure { voice.close() }
                }
            }
            Unit
        })
        showPackDialog(context, label, name, installed, sample) {
            if (sheet.dialog.isShowing && state[pack.stage]?.state == status) change(app,pack,installed)
        }
    }

    fun manage(context: Context, stage: Int) {
        val app = context.applicationContext
        val sheet = TvSheet(context)
        val current = packs.firstOrNull { it.stage == stage }
        val heading = context.getString(R.string.voice_title) + "  ·  " +
            context.getString(current?.name ?: R.string.voice_brief)
        sheet.append(sheet.text(heading,21,bold = true))
        fun caption() = context.getString(if (enabled(context)) R.string.voice_on else R.string.voice_off)
        val toggle = sheet.button(caption()) {}
        toggle.setOnClickListener {
            app.getSharedPreferences("quiz_voice", 0).edit().putBoolean("speak", !enabled(context)).apply()
            toggle.text = caption()
        }
        sheet.append(toggle, 13)
        val refreshes = ArrayList<() -> Unit>()
        val columns = sheet.stack(true)
        for ((i, group) in packs.chunked(1).withIndex()) {
            val col = sheet.stack()
            for (pack in group) {
                val tile = sheet.stack()
                val button = sheet.button("") { details(sheet, pack) }
                // Keep the first Down predictable even though both columns are equidistant.
                button.id = 0x00ab1000 + pack.stage
                if (pack == (current ?: packs.first())) toggle.nextFocusDownId = button.id
                button.maxLines = 2
                button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, sheet.px(14).toFloat())
                val bar = android.widget.ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                    isIndeterminate = false
                    max = 100
                    isFocusable = false
                }
                tile.addView(button, android.widget.LinearLayout.LayoutParams(-1, sheet.px(54)))
                tile.addView(bar, android.widget.LinearLayout.LayoutParams(-1,sheet.px(5)))
                col.addView(tile,android.widget.LinearLayout.LayoutParams(-1,-2).apply { topMargin = sheet.px(6) })
                val title = context.getString(pack.name) + "   " + "%.1f MB".format(pack.size / 1000000.0)
                var last: Progress? = null
                refreshes.add {
                    val p = state[pack.stage] ?: Progress(Status.Checking)
                    if (p != last) {
                        last = p
                        val status = when (p.state) {
                            Status.Ready -> context.getString(R.string.voice_present)
                            Status.Missing -> context.getString(R.string.voice_empty)
                            Status.Previous -> context.getString(R.string.voice_previous)
                            Status.Checking -> context.getString(R.string.voice_work)
                            Status.Offline -> context.getString(R.string.voice_not_online)
                            Status.Failed -> context.getString(R.string.voice_retry)
                            Status.Getting -> context.getString(R.string.voice_getting,p.percent)
                        }
                        val text = android.text.SpannableString(title + "\n" + status)
                        text.setSpan(android.text.style.RelativeSizeSpan(.87f),title.length+1,text.length,0)
                        button.text = text
                        bar.visibility = if (p.state == Status.Getting) android.view.View.VISIBLE else android.view.View.INVISIBLE
                        if (p.state == Status.Getting) bar.progress = p.percent
                    }
                }
            }
            columns.addView(col,android.widget.LinearLayout.LayoutParams(0,-2,1f).apply {
                if (i != 0) leftMargin = sheet.px(14)
            })
        }
        sheet.append(columns,5)
        sheet.append(sheet.text(context.getString(R.string.voice_continue),13,sheet.muted),7)
        val observer = { refreshes.forEach { draw -> draw() } }
        observer()
        // Window destruction can skip Dialog.onDismiss. Never retain the Activity after detach.
        sheet.panel.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: android.view.View) { watchers.add(observer) }
            override fun onViewDetachedFromWindow(v: android.view.View) { watchers.remove(observer) }
        })
        sheet.dialog.setOnDismissListener { watchers.remove(observer) }
        sheet.present(720,toggle)
        refresh(app)
    }

    // TV remotes can repeat OK. Dismiss the previous window before opening another one.
    internal fun showPackDialog(
        context: Context, label: String, grade: String, installed: Boolean,
        preview: (() -> Unit)?, change: () -> Unit
    ): android.app.Dialog {
        val sheet = TvSheet(context)
        sheet.append(sheet.text(label,20,bold = true))
        val hint = if (installed) context.getString(R.string.voice_remove_hint)
            else context.getString(R.string.voice_get_hint,grade)
        sheet.copy(hint,640,150)
        val row = sheet.stack(true)
        fun action(text: Int, block: () -> Unit): android.widget.TextView {
            val button = sheet.button(context.getString(text)) {
                sheet.dialog.dismiss()
                block()
            }
            row.addView(button, android.widget.LinearLayout.LayoutParams(0,-2,1f).apply {
                if (row.getChildAt(0) != null) leftMargin = sheet.px(10)
            })
            return button
        }
        val cancel = action(android.R.string.cancel) {}
        val initial = when {
            !installed -> action(R.string.voice_get, change)
            preview != null -> action(R.string.voice_preview, preview)
            else -> cancel
        }
        if (installed) action(R.string.voice_remove) {
            TvSheet(context).ask(context.getString(R.string.voice_confirm_remove,grade),
                context.getString(R.string.voice_remove_hint), context.getString(R.string.voice_remove),
                danger = true, onAccept = change)
        }
        sheet.append(row, 22)
        sheet.present(640,initial)
        return sheet.dialog
    }
}
