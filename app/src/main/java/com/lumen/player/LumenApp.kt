package com.lumen.player

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * 全局播放器：进程内复用一份 ExoPlayer，页面切换不会打断播放。
 */
@OptIn(UnstableApi::class)
class LumenApp : Application() {

    lateinit var player: ExoPlayer
        private set

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(DEFAULT_SKIP_MS)
            .setSeekForwardIncrementMs(DEFAULT_SKIP_MS)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply { playWhenReady = true }
    }

    companion object {
        const val DEFAULT_SKIP_MS = 10_000L
    }
}
