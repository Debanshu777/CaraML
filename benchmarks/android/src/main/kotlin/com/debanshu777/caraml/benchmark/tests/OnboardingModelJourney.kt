package com.debanshu777.caraml.benchmark.tests

import android.os.SystemClock
import android.util.Log
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

@RunWith(AndroidJUnit4::class)
@MeasurementExperiment
class OnboardingModelJourney {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val arguments = InstrumentationRegistry.getArguments()
    private val device = UiDevice.getInstance(instrumentation)
    private val composer = By.res("chat-composer")
    private val assistantReply = By.res(Pattern.compile("chat-assistant-reply-.+"))
    private val microphoneMillis = arguments.getString("microphoneMillis", "0").toLong()
    private val runId = requireNotNull(arguments.getString("journeyRun"))

    @Test
    fun offlineWelcome() {
        launch()
        await(By.text("Set up local AI"))
        await(By.res("onboarding-install").enabled(true))
        await(By.text("LFM2.5 350M QAD Q4_0"))
        check(!device.hasObject(By.res("onboarding-ready").enabled(true)))
        await(By.res("onboarding-total-size").text("209.2 MiB download"))
        await(By.res("onboarding-row-dictation").checked(false)).click()
        await(By.res("onboarding-total-size").text("308 MiB download"))
        await(By.res("onboarding-row-read-aloud").checked(false)).click()
        await(By.res("onboarding-total-size").text("343.8 MiB download"))
        emit("offlineWelcome")
        await(By.res("onboarding-install").enabled(true)).click()
        device.wait(androidx.test.uiautomator.Until.findObject(
            By.res(Pattern.compile(".+:id/permission_allow_button")),
        ), 3_000)?.click()
        waitFor("durable onboarding transfer intent", 25_000) {
            val state = device.findObject(By.res("onboarding-row-state-chat"))?.text
            state?.takeIf { it == "Waiting for connection" || it == "Queued" }
        }
        emit("offlineQueued")
    }

    @Test
    fun install() {
        val started = now()
        launch()
        openSetup()
        // A process stop during transfer can leave a resumable batch.
        device.findObject(By.text("Resume setup").hasAncestor(By.res("onboarding-install")))?.click()
        waitFor("all onboarding models to become ready", 480_000) {
            device.findObject(By.res("onboarding-action-error"))?.let { error("Onboarding setup: ${it.text}") }
            val rows = capabilities.mapNotNull { device.findObject(By.res("onboarding-row-state-$it"))?.text }
            check(rows.none { it == "Failed" || it == "Repair required" }) { "Onboarding installation failed: $rows" }
            if (rows.size == capabilities.size && rows.all { it == "Ready" }) {
                device.findObject(By.res("onboarding-ready").enabled(true))
            } else null
        }
        capabilities.forEach { await(By.res("onboarding-row-state-$it").text("Ready")) }
        emit("installed", "onlineResumeToReadyMs" to elapsed(started))
        await(By.res("onboarding-ready").enabled(true)).click()
        awaitComposer()
        emit("chatHandoff", "optimizationNoticeVisible" to optimizationNoticeVisible())
    }

    @Test
    fun upgradeChat() {
        launch()
        awaitComposer()
        openSetup()
        await(By.text("LFM2.5 350M QAD Q4_0"))
        for (id in listOf("dictation", "read-aloud")) {
            await(By.res("onboarding-row-state-$id").text("Ready"))
        }
        await(By.res("onboarding-total-size").text("209.2 MiB download"))
        emit("beforeChatUpgrade")
        await(By.res("onboarding-install").enabled(true)).click()
        await(By.res("onboarding-ready").enabled(true), 480_000)
        emit("chatUpgradeReady")
    }

    @Test
    fun nativeSpeechFixture() {
        requireUnlockedDevice()
        val activity = "com.debanshu777.caraml.benchmark.OnboardingSpeechFixtureActivity"
        val localModels = arguments.getString("localModels") == "true"
        device.executeShellCommand("am start -n $TARGET_PACKAGE/$activity --ez localModels $localModels").also {
            check("Error" !in it) { it }
        }
        val node = await(By.desc("onboarding-speech-fixture-result"), 120_000)
        val data = JSONObject(node.text)
        check(!data.has("error")) { data.toString() }
        emit("nativeSpeechFixture", "measurement" to data)
    }

    @Test
    fun offlineChat() {
        val launchStarted = now()
        launch()
        awaitComposer()
        emit("offlineReady", "launchToComposerMs" to elapsed(launchStarted),
            "optimizationNoticeVisible" to optimizationNoticeVisible())
        val coldMessageId = chat("Reply with just the number. What is two plus three?", "cold")
        val warmPrompt = if (microphoneMillis == 0L) {
            "Give one short fact about the Moon."
        } else {
            dictate()
        }
        val messageId = chat(warmPrompt, "warm", typePrompt = microphoneMillis == 0L)
        var scrollAttempts = 0
        val (readAloud, replyKind) = waitFor("Read aloud for a completed reply", 15_000) {
            device.findObject(By.res("chat-read-aloud-$messageId"))?.let { return@waitFor it to "warm" }
            if (scrollAttempts >= 2) {
                device.findObject(By.res("chat-read-aloud-$coldMessageId"))?.let { return@waitFor it to "cold" }
            }
            // The composer overlays the bottom of the message list. Start the gesture above it.
            val x = device.displayWidth / 2
            val height = device.displayHeight
            device.swipe(x, height * 7 / 10, x, height * 4 / 10, 100)
            scrollAttempts++
            null
        }
        val playbackStarted = now()
        clickAccessibilityAction(requireNotNull(readAloud.resourceName))
        await(By.res("chat-read-aloud-pause"), 60_000)
        emit("playback", "replyKind" to replyKind, "tapElapsedRealtimeMs" to playbackStarted,
            "tapToPlayingUiMs" to elapsed(playbackStarted))
        SystemClock.sleep(350)
        val stopStarted = now()
        await(By.res("chat-read-aloud-stop"))
        clickAccessibilityAction("chat-read-aloud-stop")
        waitFor("playback controls to clear", 10_000) {
            if (device.hasObject(By.res("chat-read-aloud-stop"))) null else Unit
        }
        emit("playbackStopped", "tapElapsedRealtimeMs" to stopStarted, "tapToIdleUiMs" to elapsed(stopStarted))
    }

    @Test
    fun cancelDictation() {
        launch()
        awaitComposer()
        val originalDraft = "Keep this draft"
        await(composer).text = originalDraft
        await(By.res("chat-dictate").enabled(true)).click()
        await(By.res("chat-dictation-stop"), 20_000)
        emit("recording")
        SystemClock.sleep(microphoneMillis)
        await(By.res("chat-dictation-stop")).click()
        await(By.desc("Cancel transcription"))
        await(By.res("chat-dictate")).click()
        await(By.desc("Dictate"))
        await(By.res("chat-dictate")).click()
        await(By.res("chat-dictation-stop"), 30_000)
        await(By.res("chat-dictation-discard")).click()
        await(By.desc("Dictate"))
        check(await(composer).text == originalDraft) { "Cancelled dictation changed the draft" }
        emit("dictationCancelled")
    }

    private fun chat(prompt: String, kind: String, typePrompt: Boolean = true): String {
        val previousReplies = device.findObjects(assistantReply).mapNotNull { it.resourceName }.toSet()
        if (typePrompt) await(composer).text = prompt
        val enabledSend = await(By.res("chat-send").enabled(true))
        val started = now()
        enabledSend.click()
        val firstChunk = waitFor("visible assistant text", 60_000) {
            newReply(previousReplies)?.let(::visibleText)?.takeIf(String::isNotBlank)
        }
        val firstChunkMs = elapsed(started)
        val (id, message) = waitFor("completed assistant reply", 120_000) {
            val reply = newReply(previousReplies) ?: return@waitFor null
            val id = reply.resourceName?.substringAfter("chat-assistant-reply-") ?: return@waitFor null
            if (!device.hasObject(By.res("chat-send").enabled(false))) return@waitFor null
            visibleText(reply).takeIf(String::isNotBlank)?.let { id to it }
        }
        emit("chat", "kind" to kind, "prompt" to prompt, "tapToVisibleTextMs" to firstChunkMs,
            "tapToCompletedMs" to elapsed(started), "firstChunk" to firstChunk, "reply" to message)
        return id
    }

    private fun dictate(): String {
        val draft = await(composer).text.orEmpty()
        await(By.res("chat-dictate").enabled(true)).click()
        device.wait(androidx.test.uiautomator.Until.findObject(By.text("While using the app")), 2_000)?.click()
        await(By.res("chat-dictation-stop"), 20_000)
        emit("recording")
        SystemClock.sleep(microphoneMillis)
        val started = now()
        await(By.res("chat-dictation-stop")).click()
        val transcript = waitFor("dictation in the composer", 60_000) {
            device.findObject(composer)?.text?.takeIf { it.isNotBlank() && it != draft }
        }
        emit("dictation", "tapElapsedRealtimeMs" to started, "tapToDraftMs" to elapsed(started), "transcript" to transcript)
        return transcript
    }

    private fun newReply(previousReplies: Set<String>): UiObject2? =
        device.findObjects(assistantReply).lastOrNull { it.resourceName !in previousReplies }

    private fun visibleText(node: UiObject2): String =
        node.text?.takeIf(String::isNotBlank) ?: node.children.joinToString(" ", transform = ::visibleText).trim()

    private fun clickAccessibilityAction(resource: String) {
        fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (node.isVisibleToUser && node.isEnabled && node.isClickable && node.viewIdResourceName == resource) {
                return node
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(::find)?.let { return it }
            }
            return null
        }
        waitFor("clickable action $resource", UI_TIMEOUT_MS) {
            val node = instrumentation.uiAutomation.rootInActiveWindow?.let(::find)
            if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) Unit else null
        }
    }

    private fun launch() {
        requireUnlockedDevice()
        val result = device.executeShellCommand("am start -n $TARGET_PACKAGE/com.debanshu777.caraml.MainActivity")
        check("Error" !in result) { result }
        await(By.pkg(TARGET_PACKAGE).depth(0))
    }

    private fun openSetup() {
        val setup = By.text("Set up local AI")
        val menu = By.desc("Open navigation menu")
        val settings = By.desc("Settings")
        val alreadyOpen = waitFor("setup or app navigation", 30_000) {
            when {
                device.hasObject(setup) -> true
                device.hasObject(menu) || device.hasObject(settings) -> false
                else -> null
            }
        }
        if (alreadyOpen) return
        // Upgrades with both speech models installed have no Chat setup shortcut.
        val resume = device.findObject(By.res("chat-resume-onboarding-setup"))
        if (resume != null) {
            resume.click()
        } else {
            device.findObject(menu)?.click()
            await(settings).click()
            clickAccessibilityAction("settings-onboarding-setup")
        }
        await(setup)
    }

    private fun awaitComposer() = await(composer, 60_000)

    // A brief notice can disappear before accessibility observes it.
    private fun optimizationNoticeVisible() = device.hasObject(By.text("Optimized model settings for your device"))

    private fun await(selector: BySelector, timeout: Long = UI_TIMEOUT_MS): UiObject2 =
        waitFor(selector.toString(), timeout) { device.findObject(selector) }

    private fun <T : Any> waitFor(label: String, timeout: Long, get: () -> T?): T {
        val deadline = now() + timeout
        while (now() < deadline) {
            try {
                get()?.let { return it }
            } catch (_: androidx.test.uiautomator.StaleObjectException) {
                // Compose can replace the accessibility node between discovery and inspection.
            }
            SystemClock.sleep(50)
        }
        error("Timed out waiting for $label; foreground package: ${device.currentPackageName}")
    }

    private fun emit(event: String, vararg values: Pair<String, Any>) {
        val record = JSONObject(mapOf("event" to event, "elapsedRealtimeMs" to now(), "run" to runId) + values)
        Log.i("CaraMLOnboardingJourney", record.toString())
        instrumentation.sendStatus(2, Bundle().apply { putString("onboardingEvent", record.toString()) })
    }

    private fun now() = SystemClock.elapsedRealtime()
    private fun elapsed(started: Long) = now() - started

    private companion object {
        val capabilities = listOf("chat", "dictation", "read-aloud")
    }
}
