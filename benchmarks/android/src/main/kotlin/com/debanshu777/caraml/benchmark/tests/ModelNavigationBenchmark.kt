package com.debanshu777.caraml.benchmark.tests

import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Measures the production navigation stack, including the first visit to Downloads. */
@RunWith(AndroidJUnit4::class)
@MeasurementExperiment
class ModelNavigationBenchmark {
    @get:Rule val benchmark = MacrobenchmarkRule()

    @Before fun requireReadyDevice() = requireUnlockedDevice()

    @Test
    fun modelsAndDownloads() = benchmark.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = warmedCompilation(),
        iterations = benchmarkIterations,
        setupBlock = {
            killProcess()
            pressHome()
            prepareBenchmarkPreferences()
            startActivityAndWait(launcherIntent())
            device.await(By.res("caraml-app-ready"))
            // A clean benchmark install may still show the optional setup page.
            device.findObject(By.res("onboarding-continue-later"))?.click()
            device.await(By.desc("Open navigation menu")).click()
            device.await(By.desc("Models")).click()
            // Search remains available when the remote catalog is empty or offline.
            device.await(By.desc("Search models"))
            device.waitForIdle()
        },
    ) {
        repeat(2) {
            device.await(By.desc("Downloads")).click()
            device.awaitRoute("Search downloads", leaving = "Search models")
            check(device.pressBack()) { "Back input failed on Downloads" }
            device.awaitRoute("Search models", leaving = "Search downloads")
        }
        check(device.currentPackageName == TARGET_PACKAGE) { "CaraML lost the foreground" }
    }

    private fun UiDevice.awaitRoute(search: String, leaving: String) {
        // Both entries can be visible during the transition. Wait for the old one to leave.
        await(By.desc(search))
        check(wait(Until.gone(By.desc(leaving)), UI_TIMEOUT_MS)) { "Still showing $leaving" }
        waitForIdle()
    }

    private fun UiDevice.await(selector: BySelector) =
        checkNotNull(wait(Until.findObject(selector), UI_TIMEOUT_MS)) {
            "Missing $selector in $currentPackageName"
        }
}
