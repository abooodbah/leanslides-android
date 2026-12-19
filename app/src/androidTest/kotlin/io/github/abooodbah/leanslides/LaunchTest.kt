package io.github.abooodbah.leanslides

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun launch(): ActivityScenario<Activity> {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertNotNull("the app has a launcher entry", launch)
        return ActivityScenario.launch(launch!!)
    }

    @Test
    fun launcherStartsTheApp() {
        launch().use { scenario ->
            scenario.onActivity { activity -> assertFalse(activity.isFinishing) }
        }
    }

    @Test
    fun theEmptyScreenOffersAnOpenButton() {
        launch().use { scenario ->
            val id = context.resources.getIdentifier("open", "id", context.packageName)
            assertTrue("the layout has an Open button (id/open)", id != 0)
            scenario.onActivity { activity ->
                val button = activity.findViewById<View>(id)
                assertNotNull(button)
                assertEquals(View.VISIBLE, button.visibility)
                assertTrue(button.isEnabled)
            }
        }
    }

    @Test
    fun theOpenButtonAsksTheSystemPickerForPresentations() {
        // Answers the picker request at once, so no system picker appears.
        val asked = mutableListOf<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action != Intent.ACTION_OPEN_DOCUMENT) return null
                synchronized(asked) { asked += intent }
                return Instrumentation.ActivityResult(Activity.RESULT_CANCELED, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            launch().use { scenario ->
                val id = context.resources.getIdentifier("open", "id", context.packageName)
                assertTrue("the layout has an Open button (id/open)", id != 0)
                scenario.onActivity { activity -> activity.findViewById<View>(id).performClick() }
                instrumentation.waitForIdleSync()
                val picker = synchronized(asked) { asked.toList() }
                assertEquals("the picker was asked once", 1, picker.size)
                assertTrue(picker[0].hasCategory(Intent.CATEGORY_OPENABLE))
                val types = picker[0].getStringArrayExtra(Intent.EXTRA_MIME_TYPES).orEmpty().toList()
                for (type in PRESENTATION_TYPES) assertTrue("$type in $types", type in types)
                // Gmail, Drive and browsers can label a presentation as
                // generic binary data; the core reads the content, not the name.
                assertTrue("octet-stream in $types", "application/octet-stream" in types)
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun presentationsFromAnotherAppOpenHere() {
        for (type in PRESENTATION_TYPES + PRESENTATION_TYPES.map { it.lowercase() }) {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse("content://example.files/deck"), type)
            assertTrue("$type resolves to LeanSlides", resolvesHere(view))
        }
    }

    @Test
    fun genericBinaryDataWithAPresentationNameOpensHere() {
        for (name in listOf("deck.pptx", "deck.final.ppsx", "a.b.c.potm", "Quarterly review.pptx")) {
            for (type in listOf("application/octet-stream", "application/zip")) {
                val view = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(Uri.parse("content://example.files/downloads/$name"), type)
                assertTrue("$name as $type resolves to LeanSlides", resolvesHere(view))
            }
        }
        val other = Intent(Intent.ACTION_VIEW)
            .setDataAndType(Uri.parse("content://example.files/downloads/archive.zip"), "application/zip")
        assertFalse("a plain ZIP file is not claimed", resolvesHere(other))
    }

    @Test
    fun installedAppHoldsNoPermissions() {
        val info = context.packageManager
            .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertEquals(emptyList<String>(), info.requestedPermissions?.toList().orEmpty())
    }

    private fun resolvesHere(intent: Intent): Boolean =
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.packageName == context.packageName }

    companion object {
        val PRESENTATION_TYPES = listOf(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
            "application/vnd.openxmlformats-officedocument.presentationml.template",
            "application/vnd.ms-powerpoint.presentation.macroEnabled.12",
            "application/vnd.ms-powerpoint.slideshow.macroEnabled.12",
            "application/vnd.ms-powerpoint.template.macroEnabled.12",
        )
    }
}
