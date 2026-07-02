package com.grinmain.proxy

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicLong

class ProxyService : Service() {

    companion object {
        const val CH = "gmp_ch"
        const val NID = 7

        const val A_START = "START"
        const val A_STOP  = "STOP"

        const val E_HOST  = "host"
        const val E_PORT  = "port"
        const val E_USER  = "user"
        const val E_PASS  = "pass"
        const val E_LPORT = "lport"
        const val E_NAME  = "name"

        @Volatile var running  = false
        @Volatile var startMs  = 0L
        val down = AtomicLong(0)
        val up   = AtomicLong(0)

        var ticker: ((downB: Long, upB: Long, sec: Long) -> Unit)? = null
    }

    private var bridge: Socks5Bridge? = null
    private val handler = Handler(Looper.getMainLooper())
    private var tick: Runnable? = null

    override fun onCreate() { super.onCreate(); makeChannel() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            A_START -> {
                val host  = intent.getStringExtra(E_HOST)  ?: return START_NOT_STICKY
                val port  = intent.getIntExtra(E_PORT, 0)
                val user  = intent.getStringExtra(E_USER)  ?: ""
                val pass  = intent.getStringExtra(E_PASS)  ?: ""
                val lport = intent.getIntExtra(E_LPORT, 1080)
                val name  = intent.getStringExtra(E_NAME)  ?: host

                startForeground(NID, buildNotif(name, 0, 0, 0))

                down.set(0); up.set(0)
                startMs = System.currentTimeMillis()
                running = true

                bridge = Socks5Bridge(lport, host, port, user, pass).also { it.start() }

                tick = object : Runnable {
                    override fun run() {
                        val sec = (System.currentTimeMillis() - startMs) / 1000
                        ticker?.invoke(down.get(), up.get(), sec)
                        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
                        nm.notify(NID, buildNotif(name, down.get(), up.get(), sec))
                        handler.postDelayed(this, 1000)
                    }
                }
                handler.post(tick!!)
            }
            A_STOP -> doStop()
        }
        return START_STICKY
    }

    private fun doStop() {
        running = false
        tick?.let { handler.removeCallbacks(it) }
        bridge?.stop(); bridge = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotif(name: String, d: Long, u: Long, sec: Long): Notification {
        val stopPi = PendingIntent.getService(
            this, 1,
            Intent(this, ProxyService::class.java).apply { action = A_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return NotificationCompat.Builder(this, CH)
            .setContentTitle("GrinMain Proxy ● $name")
            .setContentText("%02d:%02d:%02d  ↓%s  ↑%s".format(h, m, s, fmt(d), fmt(u)))
            .setSmallIcon(android.R.drawable.ic_menu_share)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Стоп", stopPi)
            .build()
    }

    private fun fmt(b: Long) = when {
        b < 1024        -> "${b}B"
        b < 1024*1024   -> "%.0fK".format(b/1024.0)
        else            -> "%.1fM".format(b/1024.0/1024.0)
    }

    private fun makeChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CH, "GrinMain Proxy", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { super.onDestroy(); running = false; bridge?.stop() }
}
