package app.orchard.tv.system

import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class LocalGuardRegistrationTest {
    @get:Rule val temp = TemporaryFolder()
    private val pkg = "app.halotv.launcher"
    private val list = "enabled_accessibility_services"
    private val master = "accessibility_enabled"
    private fun file(key: String) = File(temp.root, key)
    private fun state(key: String) = file(key).takeIf { it.exists() }?.readText()

    @Before fun installTestSettings() {
        org.junit.Assume.assumeTrue(File("/bin/sh").canExecute())
        // Execute the same shell payload sent to adbd, with a settings provider scoped to a temporary folder.
        file("settings").apply {
            writeText($$"""
                #!/bin/sh
                [ "$1" = '--user' ] && [ "$2" = '10' ] && [ "$4" = 'secure' ] || exit 3
                case "$5" in enabled_accessibility_services|accessibility_enabled) ;; *) exit 3 ;; esac
                case "$3" in
                  get) if [ -f "$5" ]; then cat "$5"; else printf 'null'; fi ;;
                  put) [ "$#" = 6 ] && [ ! -e deny ] || exit 2
                       printf '%s' "$6" > "$5"
                       printf '%s\n' "$5" >> writes ;;
                  *) exit 3 ;;
                esac
            """.trimIndent() + "\n")
            check(setExecutable(true))
        }
    }

    private fun runChange(enable: Boolean, packageName: String = pkg, snapshot: String? = state(list)): Int {
        val command = requireNotNull(LocalGuardRegistration.command(packageName, 10, enable, snapshot))
        val process = ProcessBuilder("sh", "-c", command.removePrefix("shell:")).apply {
            directory(temp.root)
            environment()["PATH"] = temp.root.absolutePath + File.pathSeparator + environment()["PATH"]
        }.start()
        return process.waitFor()
    }

    @Test fun freshInstallAndRetryWriteOnlyTheDeclaredGuardOnce() {
        file(master).writeText("0")
        assertEquals(0, runChange(true))
        assertEquals(LocalGuardRegistration.component(pkg).flattenToString(), state(list))
        assertEquals("1", state(master))
        assertEquals(0, runChange(true))
        assertEquals(listOf(list, master), file("writes").readLines())
    }

    @Test fun bothEditionsAndExistingReadersSurviveAddingAndRemovingOneGuard() {
        val lite = "app.halotv.launcher.lite"
        val reader = "vendor.reader/.Reader\$Inner"
        file(list).writeText(reader)
        file(master).writeText("1")
        for (edition in listOf(pkg, lite)) assertEquals(0, runChange(true, edition))
        assertEquals(0, runChange(false, pkg))
        assertEquals(reader + ":" + LocalGuardRegistration.component(lite).flattenToString(), state(list))
        assertEquals(0, runChange(false, lite))
        assertEquals(reader, state(list))
        assertEquals("1", state(master))
        assertFalse(file("writes").readLines().contains(master))
    }

    @Test fun anEmptyVendorListAndTheShellNullMarkerBothMeanNoRegisteredServices() {
        for (empty in listOf("", "null", "[]")) {
            file(list).writeText(empty)
            file(master).writeText("0")
            assertEquals(0, runChange(true, snapshot = if (empty.isEmpty()) null else empty))
            assertEquals(LocalGuardRegistration.component(pkg).flattenToString(), state(list))
            assertEquals("1", state(master))
        }
    }

    @Test fun concurrentChangeRefusalAndDormantForeignServicesArePreserved() {
        file(list).writeText("vendor.reader/.Reader")
        file(master).writeText("1")
        assertNotEquals(0, runChange(true, snapshot = null))
        file("deny").createNewFile()
        assertNotEquals(0, runChange(true))
        file("deny").delete()
        file(master).writeText("0")
        assertNotEquals(0, runChange(true))
        assertEquals("vendor.reader/.Reader", state(list))
        assertEquals("0", state(master))
        assertFalse(file("writes").exists())
    }

    @Test fun malformedOrOversizeSnapshotsDoNotProduceACommand() {
        assertNull(LocalGuardRegistration.command(pkg, 0, true, "vendor.reader/.Unexpected'Quote"))
        assertNull(LocalGuardRegistration.command(pkg, 0, true, List(240) { "vendor.reader/.Reader" }.joinToString(":")))
    }
}
