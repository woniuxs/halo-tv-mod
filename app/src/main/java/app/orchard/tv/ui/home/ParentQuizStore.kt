package app.orchard.tv.ui.home

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The phone edits a revisioned snapshot. Only the chosen bank is read when a TV quiz starts. */
internal object ParentQuizStore {
    private const val MAX_BANKS = 6
    private const val MAX_QUESTIONS = 1000
    const val MAX_FORM_BYTES = 2_097_152L
    private const val MAX_JSON_CHARS = 524_288
    // Includes form URL encoding, where a CJK character can occupy nine bytes.
    fun acceptsLength(length: String?): Boolean = length?.toLongOrNull()?.let { it in 1L..MAX_FORM_BYTES } == true

    private fun prefs(context: Context) = context.getSharedPreferences("halo_parent_questions_v1", Context.MODE_PRIVATE)
    private fun error(reason: String) = JSONObject().put("error", reason)
    private fun text(value: Any?, limit: Int): String {
        require(value is String)
        return value.trim().also { s -> require(s.isNotEmpty() && s.length <= limit && s.none { it < ' ' || it == '\u007f' }) }
    }

    private fun bankQuestions(rows: JSONArray): List<QuizQuestion> {
        require(rows.length() <= MAX_QUESTIONS)
        val seen = HashSet<String>()
        return List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val prompt = text(row.get("prompt"), 56)
            require(seen.add(prompt))
            val options = row.getJSONArray("options")
            require(options.length() in 2..4)
            val choices = List(options.length()) { text(options.get(it), 18) }
            require(choices.distinct().size == choices.size)
            val answer = row.get("answer")
            require(answer is Int && answer in choices.indices)
            QuizQuestion(prompt, choices, setOf(answer), difficulty = 1)
        }
    }

    private data class Bank(val name: String, val count: Int, val rows: String) {
        fun summary() = JSONObject().put("name", name).put("count", count)
        fun export() = JSONObject().put("name", name).put("questions", JSONArray(rows))
    }

    private fun canonicalBank(name: String, raw: JSONArray): Bank {
        val entries = bankQuestions(raw)
        val questions = JSONArray()
        for (q in entries) questions.put(JSONObject().put("prompt", q.prompt)
            .put("options", JSONArray(q.choices)).put("answer", q.answers.single()))
        return Bank(name, entries.size, questions.toString())
    }

    private fun decodeBanks(raw: JSONArray): MutableList<Bank> {
        require(raw.length() <= MAX_BANKS)
        return MutableList(raw.length()) { i ->
            val bank = raw.getJSONObject(i)
            canonicalBank(text(bank.get("name"), 20), bank.getJSONArray("questions"))
        }
    }

    // The old phone stored up to 80 questions in a single array. Split them on the first
    // successful edit, in the same transaction as the new revision and selected bank.
    private fun banks(snapshot: Map<String, *>): MutableList<Bank> {
        val index = snapshot["index"] as? String
            ?: return decodeBanks(JSONArray(snapshot["banks"] as? String ?: "[]"))
        val metadata = JSONArray(index)
        require(metadata.length() <= MAX_BANKS)
        return MutableList(metadata.length()) { i ->
            val row = metadata.getJSONObject(i)
            Bank(row.getString("name"), row.getInt("count"), requireNotNull(snapshot["rows$i"] as? String))
        }
    }

    // Read a consistent snapshot without waiting for phone JSON validation on the TV thread.
    fun active(context: Context): List<QuizQuestion> {
        val snapshot = prefs(context).all
        if (snapshot["enabled"] != true) return emptyList()
        return try {
            val selected = snapshot["selected"] as? Int ?: 0
            val rows = snapshot["rows$selected"] as? String
            if (rows == null) {
                val legacy = JSONArray(snapshot["banks"] as? String ?: "[]").getJSONObject(selected)
                bankQuestions(legacy.getJSONArray("questions"))
            } else bankQuestions(JSONArray(rows))
        } catch (_: JSONException) { emptyList() } catch (_: IllegalArgumentException) { emptyList() }
    }

    private fun array(raw: String?): JSONArray {
        require(raw != null && raw.length <= MAX_JSON_CHARS)
        return JSONArray(raw)
    }

    @Synchronized
    fun manage(context: Context, fields: Map<String, String>): JSONObject {
        val p = prefs(context)
        val snapshot = p.all
        val revision = snapshot["revision"] as? Long ?: 0L
        val action = fields["action"]
        return try {
            if (action != "read" && action != "list" && fields["revision"]?.toLongOrNull() != revision)
                return error("conflict")
            val banks = if (action == "save") decodeBanks(array(fields["banks"])) else banks(snapshot)
            val index = fields["index"]?.toIntOrNull() ?: -1
            when (action) {
                // Keep the original snapshot API for already-open editors.
                "read", "list" -> return JSONObject().put("builtinQuestions", QuizBank.size())
                    .put("revision", revision).put("enabled", snapshot["enabled"] == true)
                    .put("selected", snapshot["selected"] as? Int ?: 0)
                    .put("banks", JSONArray(banks.map { if (action == "read") it.export() else it.summary() }))
                "bank" -> return banks.getOrNull(index)?.export()?.put("revision", revision) ?: error("invalid")
                "edit" -> {
                    require(index in 0..banks.size && index < MAX_BANKS)
                    val name = text(fields["name"], 20)
                    val bank = if ("questions" in fields) canonicalBank(name, array(fields["questions"]))
                        else requireNotNull(banks.getOrNull(index)).copy(name = name)
                    if (index == banks.size) banks.add(bank) else banks[index] = bank
                }
                "remove" -> {
                    require(index in banks.indices)
                    banks.removeAt(index)
                }
                "save", "select" -> Unit
                else -> return error("invalid")
            }
            require(banks.map { it.name }.distinct().size == banks.size && banks.sumOf { it.count } <= MAX_QUESTIONS)
            val selected = fields["selected"]?.toIntOrNull() ?: return error("invalid")
            require(if (banks.isEmpty()) selected == 0 else selected in banks.indices)
            require(fields["enabled"] in listOf("0", "1"))
            val enabled = fields["enabled"] == "1"
            require(!enabled || (banks.getOrNull(selected)?.count ?: 0) > 0)
            val edit = p.edit().remove("banks").putString("index", JSONArray(banks.map { it.summary() }).toString())
                .putInt("selected", selected).putBoolean("enabled", enabled).putLong("revision", revision + 1)
            for (i in 0 until MAX_BANKS) {
                val rows = banks.getOrNull(i)?.rows
                if (rows == null) edit.remove("rows$i")
                else if (rows !== snapshot["rows$i"]) edit.putString("rows$i", rows)
            }
            if (edit.commit()) JSONObject().put("revision", revision + 1) else error("storage")
        } catch (_: JSONException) { error("invalid") } catch (_: IllegalArgumentException) { error("invalid") }
    }
}

/** Keep a full household bank away from the frequently checkpointed viewing counters. */
internal object QuizHistory {
    private const val MAX_RECENT = 1024

    fun newRound(context: Context, stage: Int, subject: Int, count: Int, legacyLite: String? = null): List<QuizQuestion> {
        val prefs = context.getSharedPreferences("halo_quiz_history", Context.MODE_PRIVATE)
        // The old set lost insertion order on reload. Both built-in and parent prompts are single lines.
        val recent = prefs.getString("recent", null) ?: legacyLite
        val seen = if (recent != null) recent.lineSequence().filter { it.isNotBlank() }.toCollection(linkedSetOf())
            else prefs.getStringSet("seen", null).orEmpty().toCollection(linkedSetOf())
        val round = QuizBank.round(seen, stage = stage, subject = subject,
            parentQuestions = ParentQuizStore.active(context), questionCount = count)
        for (question in round) {
            seen.remove(question.prompt)
            seen.add(question.prompt)
        }
        val oldest = seen.iterator()
        while (seen.size > MAX_RECENT) {
            oldest.next()
            oldest.remove()
        }
        prefs.edit().remove("seen").putString("recent", seen.joinToString("\n")).apply()
        return round
    }
}
