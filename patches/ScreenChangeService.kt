package com.beautylock.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import kotlin.concurrent.thread

class ScreenChangeService : Service() {
    private var receiver: BroadcastReceiver? = null
    @Volatile private var changing = false

    override fun onCreate() {
        super.onCreate()
        val channel = "beautylock_auto"
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(channel, "BeautyLock 自动换壁纸", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle("BeautyLock 正在运行")
            .setContentText("亮屏时从免费开放图片库更换锁屏")
            .setOngoing(true).build()
        startForeground(101, notification)
        receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_SCREEN_ON) changeWallpaper()
            }
        }
        ContextCompat.registerReceiver(this, receiver, IntentFilter(Intent.ACTION_SCREEN_ON), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    private fun changeWallpaper() {
        if (changing) return
        changing = true
        thread {
            try {
                val q = if (System.currentTimeMillis() % 2L == 0L)
                    "adult woman fashion portrait photography"
                else "adult woman smiling outdoor portrait photography"
                val photo = CommonsImages.search(q).randomOrNull()
                if (photo == null) { changing = false; return@thread }
                Handler(mainLooper).post {
                    Glide.with(applicationContext).asBitmap().load(photo.original)
                        .into(object : CustomTarget<Bitmap>() {
                            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                                try {
                                    WallpaperManager.getInstance(this@ScreenChangeService)
                                        .setBitmap(resource, null, true, WallpaperManager.FLAG_LOCK)
                                } catch (_: Exception) { }
                                changing = false
                            }
                            override fun onLoadCleared(placeholder: Drawable?) { changing = false }
                        })
                }
            } catch (_: Exception) { changing = false }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY
    override fun onDestroy() {
        receiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { } }
        receiver = null
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
}