package com.mikudownloader.app

import android.app.Application
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MikuApp : Application() {

    @Volatile
    var isEngineReady: Boolean = false
        private set

    @Volatile
    var isFfmpegReady: Boolean = false
        private set

    @Volatile
    var initError: String? = null
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            ensureInitialized()
        }
    }

    @Synchronized
    fun ensureInitialized(): Boolean {
        if (isEngineReady) return true
        return try {
            YoutubeDL.getInstance().init(this)
            isEngineReady = true
            initError = null
            try {
                FFmpeg.getInstance().init(this)
                isFfmpegReady = true
            } catch (_: Exception) {
                isFfmpegReady = false
            }
            true
        } catch (e: Exception) {
            initError = e.message ?: "Falha ao inicializar o motor de download."
            false
        }
    }
}
