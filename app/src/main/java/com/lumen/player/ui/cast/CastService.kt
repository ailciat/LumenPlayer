package com.lumen.player.ui.cast

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.lumen.player.MainActivity
import com.lumen.player.R

/**
 * 投屏期间的保活前台服务。
 *
 * 电视是从手机上直接拉流的：手机一进后台被冻结，socket 就停住，画面卡在半路；
 * 锁屏之后 Wi-Fi 省电还可能把收包降频。所以「正在投屏」这段时间挂一个 mediaPlayback
 * 类型的前台服务，外加一把 PARTIAL_WAKE_LOCK（只保 CPU，不亮屏），
 * 通知上带 暂停/继续 与 停止投屏，不解锁手机也能收手。
 * 断开或释放时立刻 stopSelf，平时不留常驻通知。
 */
class CastService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val session = CastManager.current
        if (session == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        // 先处理通知上的动作，再刷通知，按钮文案才是点完之后该显示的那个
        when (intent?.action) {
            ACTION_TOGGLE -> session.togglePlay()
            ACTION_STOP -> session.disconnect()
        }
        showNotification(session)
        holdCpu()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        releaseCpu()
        super.onDestroy()
    }

    private fun showNotification(session: CastManager) {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.cast_channel_name), NotificationManager.IMPORTANCE_LOW)
                    .apply { description = getString(R.string.cast_channel_desc) }
            )
        }
        val playing = session.remotePlaying
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_cast_notify)
            .setContentTitle(getString(R.string.cast_notification_title, session.deviceName))
            .setContentText(session.castTitle)
            .setSubText(getString(R.string.app_name))
            .setContentIntent(openAppIntent(this))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                0,
                getString(if (playing) R.string.cast_notification_pause else R.string.cast_notification_resume),
                actionIntent(this, ACTION_TOGGLE)
            )
            .addAction(0, getString(R.string.cast_notification_stop), actionIntent(this, ACTION_STOP))
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun holdCpu() {
        if (wakeLock?.isHeld == true) return
        val manager = getSystemService(PowerManager::class.java) ?: return
        wakeLock = runCatching {
            manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, WAKE_TAG).apply {
                setReferenceCounted(false)
                // 带超时：万一收尾没跑到，4 小时后自己放掉，不会一直耗电
                acquire(4 * 60 * 60 * 1000L)
            }
        }.getOrNull()
    }

    private fun releaseCpu() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    companion object {
        private const val CHANNEL = "cast"
        private const val NOTIFICATION_ID = 48080
        private const val WAKE_TAG = "LumenPlayer::cast"
        const val ACTION_TOGGLE = "com.lumen.player.action.CAST_TOGGLE"
        const val ACTION_STOP = "com.lumen.player.action.CAST_STOP"

        /** 投屏开始后调用；已经在跑就只是刷新通知里的设备名、片名和播放/暂停。 */
        fun refresh(context: Context) {
            if (CastManager.current == null) {
                stop(context)
                return
            }
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, CastService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, CastService::class.java)) }
        }
    }
}

/** 31+ 必须显式声明可变性，这里统一不可变；更低版本没有这个标志位，默认即可变。 */
private fun pendingFlags(): Int = PendingIntent.FLAG_UPDATE_CURRENT or
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_IMMUTABLE else 0

private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    0,
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    },
    pendingFlags()
)

private fun actionIntent(context: Context, action: String): PendingIntent = PendingIntent.getService(
    context,
    action.hashCode(),
    Intent(context, CastService::class.java).setAction(action),
    pendingFlags()
)
