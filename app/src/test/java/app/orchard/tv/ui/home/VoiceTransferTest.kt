package app.orchard.tv.ui.home

import android.app.Activity
import android.app.Dialog
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import app.orchard.tv.R
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class VoiceTransferTest {
    private fun labels(v: View): List<String> = when (v) {
        is TextView -> listOf(v.text.toString())
        is ViewGroup -> (0 until v.childCount).flatMap { labels(v.getChildAt(it)) }
        else -> emptyList()
    }

    private fun awaitLabel(d: Dialog, text: String) {
        repeat(400) {
            shadowOf(Looper.getMainLooper()).idle()
            if (labels(d.window!!.decorView).any { text in it }) return
            Thread.sleep(10)
        }
        fail("Missing $text in " + labels(d.window!!.decorView))
    }

    @Test fun leaveAt32PercentReopenVerifyAndRetryUnavailableWithoutLosingTheFile() {
        val owner = Robolectric.buildActivity(Activity::class.java).setup()
        val context = owner.get()
        val app = context.applicationContext
        val payload = ByteArrayOutputStream().apply {
            DataOutputStream(this).use {
                it.writeInt(0x48565131)
                it.writeInt(1)
                it.writeUTF("星星")
                it.writeInt(24)
                it.writeInt(50_000)
                it.write(ByteArray(50_000))
            }
        }.toByteArray()
        val sha = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it.toInt() and 255) }
        val pack = VoicePacks.packs.first().copy(size=payload.size.toLong(),sha=sha)
        val target = File(app.filesDir,pack.fileName)
        val next = CountDownLatch(1)
        fun fake(url: String, status: Int) = object : HttpURLConnection(URL(url)) {
            override fun connect() = Unit
            override fun disconnect() = Unit
            override fun usingProxy() = false
            override fun getResponseCode() = status
            override fun getInputStream() = object : ByteArrayInputStream(payload) {
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (pos > 0) check(next.await(15,TimeUnit.SECONDS))
                    return super.read(b,off,len)
                }
            }
        }
        fun page(): Dialog {
            VoicePacks.manage(context,pack.stage)
            return ShadowDialog.getLatestDialog()
        }
        try {
            val first = page()
            VoicePacks.change(app,pack,false) { fake(it,200) }
            val partial = context.getString(R.string.voice_getting,32)
            awaitLabel(first,partial)
            first.dismiss()
            assertFalse(target.exists())
            val reopened = page()
            awaitLabel(reopened,partial)
            reopened.dismiss()
            next.countDown()
            val end = System.nanoTime() + 5_000_000_000L
            while (!target.exists() && System.nanoTime() < end) Thread.sleep(10)
            assertTrue(target.isFile)
            assertEquals(1, VoicePacks.index(target,pack).size)
            shadowOf(Looper.getMainLooper()).idle()
            val last = page()
            VoicePacks.change(app,pack,false) { fake(it,404) }
            awaitLabel(last,context.getString(R.string.voice_not_online))
            assertTrue(target.readBytes().contentEquals(payload))
            assertFalse(File(app.filesDir,"fox-download.tmp").exists())
            last.dismiss()
        } finally {
            next.countDown()
            target.delete()
            owner.pause().stop().destroy()
        }
    }
}
