package com.facelapse.app

import android.app.Activity
import android.app.Instrumentation
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.io.File

class StudioTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun waitFor(label: String) {
        ui.waitUntil(60000) { ui.onAllNodesWithText(label, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun welcomeToFilmstripAndExport() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val source = File(context.cacheDir, "studio-fixture.jpg")
        instrumentation.context.assets.open("astronaut.jpg").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        val other = source.copyTo(File(context.cacheDir, "studio-second.jpg"), overwrite = true)
        val uri = Uri.fromFile(source)
        val result = Intent().apply {
            clipData = ClipData.newRawUri("portraits", uri).apply {
                addItem(ClipData.Item(Uri.fromFile(other)))
            }
        }
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action == "android.provider.action.PICK_IMAGES" || intent.action == Intent.ACTION_OPEN_DOCUMENT) {
                    return Instrumentation.ActivityResult(Activity.RESULT_OK, result)
                }
                return null
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            context.getSharedPreferences("welcome", Context.MODE_PRIVATE).edit().clear().commit()
            ui.activityRule.scenario.recreate()
            waitFor("Skip")
            ui.onNodeWithText("Skip", useUnmergedTree = true).performClick()
            waitFor("Create timelapse")
            ui.onNodeWithText("Create timelapse", useUnmergedTree = true).performClick()
            waitFor("Style")
            source.delete()
            other.delete()
            ui.onNodeWithContentDescription("Go to frame 2").performClick()
            ui.onNodeWithText("Style", useUnmergedTree = true).performClick()
            waitFor("Growing Up")
            ui.onNodeWithText("Growing Up", useUnmergedTree = true).performClick()
            ui.waitUntil(10000) { ui.onAllNodesWithContentDescription("Pause").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("Pause").performClick()
            ui.onNodeWithText("Format", useUnmergedTree = true).performClick()
            waitFor("720p")
            ui.onNodeWithText("720p", useUnmergedTree = true).performClick()
            androidx.test.espresso.Espresso.pressBack()
            ui.waitUntil(10000) { ui.onAllNodesWithText("720p", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
            ui.onNodeWithText("Export", useUnmergedTree = true).performClick()
            waitFor("Share")
            ui.onNodeWithText("Save", useUnmergedTree = true).assertExists()
        } finally {
            instrumentation.removeMonitor(monitor)
            source.delete()
            other.delete()
        }
    }
}
