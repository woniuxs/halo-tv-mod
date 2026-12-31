package app.orchard.tv.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesTest {
    @Test fun showsNotesForTheActualUpdateAndKeepsIssueReferences() {
        val result = ReleaseNotes.fromBody("6.1", "## New\n- **Dock** (#123)\r\n---\n* 设置优化  ")
        assertEquals(listOf(ReleaseNotes("6.1", listOf("Dock (#123)", "设置优化"))), result)
    }

    @Test fun noReaderEntryForMissingContent() {
        assertTrue(ReleaseNotes.fromBody("6.1", "   \n## Fixes\n---\n**").isEmpty())
    }

    @Test fun displayBudgetCountsOnlyNonBlankChanges() {
        val lines = (1..40).joinToString("\n\n") { "- change $it" }
        val notes = ReleaseNotes.fromBody("6.1", lines).single()
        assertEquals(30, notes.changes.size)
        assertEquals("change 30", notes.changes.last())
    }
}
