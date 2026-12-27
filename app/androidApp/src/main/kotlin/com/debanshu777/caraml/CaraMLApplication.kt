package com.debanshu777.caraml

import android.app.Application
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import com.debanshu777.caraml.core.di.initKoin
import com.debanshu777.caraml.core.download.DownloadRuntime
import com.debanshu777.caraml.core.settings.initPreferencesDataStore
import java.io.File
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.logger.Level
import org.koin.mp.KoinPlatform

class CaraMLApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        configureVulkanShaderCache()
        initPreferencesDataStore(applicationContext)
        initKoin {
            androidContext(this@CaraMLApplication)
            androidLogger(Level.WARNING)
        }
        KoinPlatform.getKoin().get<DownloadRuntime>().start()
    }

    // Both native engines share GGML. Configure the process once before either
    // engine starts. Android may evict code cache entries at any time.
    private fun configureVulkanShaderCache() {
        try {
            val path = File(codeCacheDir, "caraml-vulkan").absolutePath
            try {
                Os.mkdir(path, OsConstants.S_IRWXU)
            } catch (error: ErrnoException) {
                if (error.errno != OsConstants.EEXIST) return
            }
            // The native cache independently verifies ownership and permissions.
            Os.setenv("CARAML_VK_SPIRV_CACHE", path, true)
        } catch (_: ErrnoException) {
            // A read-only or unavailable cache must never prevent app startup.
        } catch (_: SecurityException) {
            // Shaderc can always compile the variant in memory.
        }
    }
}
