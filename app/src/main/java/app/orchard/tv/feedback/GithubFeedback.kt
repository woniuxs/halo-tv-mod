package app.orchard.tv.feedback

import android.os.Build
import org.json.JSONObject

internal object GithubFeedback {
    const val URL = "https://github.com/Null9797/halo-tv/issues/new?template=bug_report.yml"

    const val PHONE_PATH = "#diagnostics"

    /** Compact public fields only. Full logs remain on the phone until the user shares them. */
    fun summary(version: String, edition: String, screen: String, health: String): JSONObject = JSONObject()
        .put("model", sanitize(Build.MODEL.orEmpty()).filterNot { it.isISOControl() }.take(80))
        .put("android", "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        .put("version", sanitize(version))
        .put("edition", sanitize(edition))
        .put("evidence", sanitize("Screen: $screen\n$health"))

    private val rule0 = Regex("(?i)(?:https?|content|file|rtsp)://[^\\s<>\"']+")
    private val rule1 = Regex("(?i)(?:/storage/|/sdcard/|/data/user/|/data/user_de/|/data/data/|/mnt/media_rw/)[^\\s]+")
    private val rule2 = Regex("(?<![\\w.])(?:\\d{1,3}\\.){3}\\d{1,3}(?![\\w.])")
    private val rule3 = Regex("(?i)\\b(?:[0-9a-f]{2}:){5}[0-9a-f]{2}\\b")
    // Consume whole IPv6 groups iteratively, leaving the double colon to the
    // middle of the pattern. Long colon-delimited logs must not exhaust the stack.
    private val rule4 = Regex("""(?i)(?<![\w:])(?:[a-f0-9]{1,4}:){7}[a-f0-9]{1,4}(?:%[\w.-]+)?(?![\w:])|(?<![\w:])(?:[a-f0-9]{1,4}:(?=[a-f0-9]|::))*+[a-f0-9]{0,4}::(?:[a-f0-9]{1,4}:)*+[a-f0-9]{0,4}(?:%[\w.-]+)?(?![\w:])""")
    // Start only at a token boundary or the end of the previous match (\G).
    // Retrying at every offset of a long unbroken
    // log line after an earlier email makes public-report generation quadratic.
    private val rule5 = Regex("""(?i)(?:\G|(?<![a-z0-9._%+-]))[a-z0-9._%+-]++@[a-z0-9.-]+\.[a-z]{2,}""")
    private val rule6 = Regex("""(?im)\b(authorization|proxy-authorization|cookie|set-cookie|password|passwd|api[_-]?key|(?:access[_-]?|refresh[_-]?)?token|secret|session|pin|ssid|passcode|pairing[_-]?code)[ \t]*[:=][ \t]*[^\r\n]*""")
    fun sanitize(value: String): String {
        var text = value.take(100_000)
        if ("://" in text) text = rule0.replace(text, "<url>")
        if ('/' in text) text = rule1.replace(text, "<private-path>")
        if ('.' in text) text = rule2.replace(text, "<ip>")
        if (':' in text) {
            text = rule3.replace(text, "<mac>")
            text = rule4.replace(text, "<ip>")
        }
        if ('@' in text) text = rule5.replace(text, "<email>")
        if ('=' in text || ':' in text) text = rule6.replace(text, "$1=<redacted>")
        return text.take(80_000)
    }
}
