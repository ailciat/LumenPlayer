package com.lumen.player

import android.app.Application
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory

/**
 * 全局播放器：进程内复用一份 ExoPlayer，页面切换不会打断播放。
 */
@OptIn(UnstableApi::class)
class LumenApp : Application() {

    lateinit var player: ExoPlayer
        private set

    override fun onCreate() {
        super.onCreate()
        // 容器解析仍用 Media3 的默认组合（MP4 / MKV / WebM / TS / PS / FLV / ADTS / OGG…都在里面），
        // 只额外打开按码率估算的拖动：没有索引的裸流（MP3、ADTS、AMR、部分 .mpg / .ts）
        // 默认根本 seek 不动，打开之后进度条能拖，位置是近似值。
        val extractors = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(true)
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this, extractors))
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
