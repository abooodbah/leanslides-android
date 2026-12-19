package io.github.abooodbah.leanslides

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Presentations from other apps: Open with, generic types and Share. */
@RunWith(AndroidJUnit4::class)
class OpenWithTest {
    private fun view(type: String) = Intent(Intent.ACTION_VIEW)
        .setDataAndType(FixtureProvider.uri(Reader.SMOKE), type)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .setPackage(Reader.context.packageName)

    private fun share() = Intent(Intent.ACTION_SEND)
        .setType(Reader.PPTX)
        .putExtra(Intent.EXTRA_STREAM, FixtureProvider.uri(Reader.SMOKE))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .setPackage(Reader.context.packageName)

    @Test
    fun withItsType() = shows(view(Reader.PPTX))

    @Test
    fun asGenericBinaryData() = shows(view("application/octet-stream"))

    @Test
    fun shared() = shows(share())

    private fun shows(intent: Intent) {
        Reader.assumeReader()
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            Reader.waitForDeck(scenario)
            assertEquals("smoke.pptx", Reader.text(scenario, "#fileName"))
        }
    }

    @Test
    fun anOldWebViewGetsAPlainMessageInsteadOfTheReader() {
        org.junit.Assume.assumeTrue("this WebView shows the reader", Reader.webViewMajor < WebViewSupport.MINIMUM_MAJOR)
        ActivityScenario.launch<MainActivity>(view(Reader.PPTX)).use { scenario ->
            var message: String? = null
            val deadline = System.currentTimeMillis() + 10_000
            while (message == null && System.currentTimeMillis() < deadline) {
                scenario.onActivity { activity ->
                    message = activity.findViewById<android.widget.TextView?>(R.id.message)?.text?.toString()
                }
                Thread.sleep(100)
            }
            assertTrue("$message", message.orEmpty().contains("${WebViewSupport.MINIMUM_MAJOR}"))
            assertTrue("$message", message.orEmpty().contains("Android System WebView"))
        }
    }
}
