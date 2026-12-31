package app.orchard.tv.update

/** The release body stored by the active update feed, rendered as plain text on the TV. */
data class ReleaseNotes(val version: String, val changes: List<String>) {
    companion object {
        internal fun fromBody(version: String, body: String): List<ReleaseNotes> {
            val lines = body.lineSequence().map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("---") }
                .map { it.removePrefix("- ").removePrefix("* ").replace("**", "").trim() }
                .filter { it.isNotBlank() }.take(30).toList()
            return if (lines.isEmpty()) emptyList() else listOf(ReleaseNotes(version, lines))
        }
    }
}
