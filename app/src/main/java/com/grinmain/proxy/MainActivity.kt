package com.grinmain.proxy

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.grinmain.proxy.databinding.ActivityMainBinding
import com.grinmain.proxy.databinding.ItemServerBinding
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {

    private lateinit var ui: ActivityMainBinding
    private val servers = Servers.list
    private var selectedId = servers[0].id
    private val cards = mutableMapOf<Int, ItemServerBinding>()

    // ────────────────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = ActivityMainBinding.inflate(layoutInflater)
        setContentView(ui.root)

        askNotifPerm()
        buildList()

        ui.btnStart.setOnClickListener { doStart() }
        ui.btnStop.setOnClickListener  { doStop()  }
        ui.btnCopy.setOnClickListener  { copyLink() }
        ui.btnPing.setOnClickListener  { pingAll() }

        ProxyService.ticker = { d, u, s -> runOnUiThread { updateStats(d, u, s) } }

        if (ProxyService.running) setRunning(true)
    }

    override fun onDestroy() { super.onDestroy(); ProxyService.ticker = null }

    // ── server list ──────────────────────────────────────────────────────────

    private fun buildList() {
        for (srv in servers) {
            val c = ItemServerBinding.inflate(LayoutInflater.from(this), ui.serverList, false)
            c.tvName.text  = srv.name
            c.tvAddr.text  = "${srv.host}:${srv.port}  •  HTTP"
            c.tvCreds.text = "Аккаунтов: ${srv.creds.size}"
            cards[srv.id] = c
            c.root.setOnClickListener { select(srv.id) }
            ui.serverList.addView(c.root)
        }
        select(selectedId)
    }

    private fun select(id: Int) {
        selectedId = id
        for (srv in servers) {
            val c = cards[srv.id] ?: continue
            val sel = srv.id == id
            c.root.setBackgroundColor(if (sel) Color.parseColor("#252A35") else Color.parseColor("#22252f"))
            c.selBar.visibility = if (sel) View.VISIBLE else View.GONE
        }
        val srv = servers.find { it.id == id }
        if (srv != null) {
            ui.gauge.setPing(srv.pingMs)
            ui.tvGaugeHint.text = if (srv.pingMs >= 0) "${srv.name}: ${srv.pingMs} ms"
                                  else "${srv.name}: нет данных"
        }
    }

    // ── ping ─────────────────────────────────────────────────────────────────

    private fun pingAll() {
        ui.btnPing.isEnabled = false
        ui.btnPing.text = "Идёт пинг…"
        var done = 0
        for (srv in servers) {
            thread {
                srv.pingMs = tcpPing(srv.host, srv.port)
                done++
                runOnUiThread {
                    refreshBadges()
                    if (srv.id == selectedId) {
                        ui.gauge.setPing(srv.pingMs)
                        ui.tvGaugeHint.text = if (srv.pingMs >= 0) "${srv.name}: ${srv.pingMs} ms"
                                              else "${srv.name}: недоступен"
                    }
                    if (done == servers.size) {
                        ui.btnPing.isEnabled = true
                        ui.btnPing.text = "⚡ Пинговать всё"
                    }
                }
            }
        }
    }

    private fun tcpPing(host: String, port: Int): Long {
        return try {
            val t = System.currentTimeMillis()
            Socket().use { it.connect(InetSocketAddress(host, port), 5_000) }
            System.currentTimeMillis() - t
        } catch (_: Exception) { -1L }
    }

    private fun refreshBadges() {
        for (srv in servers) {
            val badge = cards[srv.id]?.tvPing ?: continue
            if (srv.pingMs < 0) {
                badge.text = "— ms"
                badge.setTextColor(Color.parseColor("#888EA0"))
            } else {
                badge.text = "${srv.pingMs} ms"
                badge.setTextColor(when {
                    srv.pingMs < 100  -> Color.parseColor("#3DDC84")
                    srv.pingMs < 250  -> Color.parseColor("#FFC107")
                    else              -> Color.parseColor("#FF5252")
                })
            }
        }
    }

    // ── start / stop ─────────────────────────────────────────────────────────

    private fun doStart() {
        val srv = servers.find { it.id == selectedId } ?: return
        val lport = ui.etPort.text.toString().toIntOrNull() ?: 1080
        val cred  = srv.creds[0]

        val i = Intent(this, ProxyService::class.java).apply {
            action = ProxyService.A_START
            putExtra(ProxyService.E_HOST,  srv.host)
            putExtra(ProxyService.E_PORT,  srv.port)
            putExtra(ProxyService.E_USER,  cred.user)
            putExtra(ProxyService.E_PASS,  cred.pass)
            putExtra(ProxyService.E_LPORT, lport)
            putExtra(ProxyService.E_NAME,  srv.name)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            ContextCompat.startForegroundService(this, i)
        else
            startService(i)

        ui.tvConnected.text = "Подключено: ${srv.name}"
        ui.tvTgLink.text    = "tg://socks?server=0.0.0.0&port=$lport"
        setRunning(true)
    }

    private fun doStop() {
        startService(Intent(this, ProxyService::class.java).apply { action = ProxyService.A_STOP })
        setRunning(false)
        ui.tvUptime.text   = "Время:   00:00:00"
        ui.tvTraffic.text  = "Трафик:  ↓ 0 B   ↑ 0 B"
        ui.tvConnected.text = "–"
    }

    private fun setRunning(on: Boolean) {
        ui.btnStart.isEnabled = !on
        ui.btnStop.isEnabled  =  on
        ui.etPort.isEnabled   = !on
        ui.tvStatus.text      = if (on) "Работает" else "Остановлено"
        val col = ContextCompat.getColor(this, if (on) R.color.green else R.color.red)
        ui.tvStatus.setTextColor(col)
        ui.dot.setBackgroundColor(col)
    }

    private fun updateStats(d: Long, u: Long, sec: Long) {
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        ui.tvUptime.text  = "Время:   %02d:%02d:%02d".format(h, m, s)
        ui.tvTraffic.text = "Трафик:  ↓ ${fmt(d)}   ↑ ${fmt(u)}"
    }

    private fun fmt(b: Long) = when {
        b < 1024       -> "$b B"
        b < 1024*1024  -> "%.1f KB".format(b/1024.0)
        else           -> "%.1f MB".format(b/1024.0/1024.0)
    }

    private fun copyLink() {
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("link", ui.tvTgLink.text))
        Toast.makeText(this, "Ссылка скопирована", Toast.LENGTH_SHORT).show()
    }

    private fun askNotifPerm() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 99)
        }
    }
}
