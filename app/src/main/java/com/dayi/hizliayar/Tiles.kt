package com.dayi.hizliayar

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.telephony.SubscriptionManager
import android.widget.Toast
import java.util.concurrent.Executors

private val worker = Executors.newSingleThreadExecutor()

data class State(val active: Boolean, val label: String)

fun Context.prefs() = getSharedPreferences("ayar", Context.MODE_PRIVATE)

abstract class BaseTile : TileService() {
    abstract fun read(): State
    abstract fun toggle()
    protected fun refresh() = work(false)

    override fun onStartListening() = work(false)
    override fun onClick() {
        if (isLocked) unlockAndRun { work(true) } else work(true)
    }

    private fun work(click: Boolean) {
        worker.execute {
            try {
                if (click) toggle()
                val s = read()
                mainExecutor.execute {
                    qsTile?.apply {
                        state = if (s.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                        label = s.label
                        updateTile()
                    }
                }
            } catch (e: Exception) {
                if (click) mainExecutor.execute {
                    Toast.makeText(applicationContext, "Hata: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}

// Samsung'un Ayarlar'da kendisinin yazdığı üç değer aynen saklanır ve geri yazılır.
private val hzKeys = listOf("secure refresh_rate_mode", "system peak_refresh_rate", "system min_refresh_rate")

private fun readHz() = hzKeys.map { Shell.run("settings get $it") }

/** Ana thread'den çağrılmaz. */
fun Context.saveHz(high: Boolean) {
    val v = readHz()
    val mode = v[0].toIntOrNull() ?: error("refresh_rate_mode okunamadı")
    check((mode != 0) == high) { "Ayarlar'da şu an diğer mod seçili" }
    prefs().edit().putString(if (high) "hz120" else "hz60", v.joinToString(";")).apply()
}

class HzTile : BaseTile() {
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh()
    }

    override fun onStartListening() {
        super.onStartListening()
        listOf(
            Settings.Secure.getUriFor("refresh_rate_mode"),
            Settings.System.getUriFor("peak_refresh_rate"),
            Settings.System.getUriFor("min_refresh_rate")
        ).forEach { runCatching { contentResolver.registerContentObserver(it, false, observer) } }
    }

    override fun onStopListening() = contentResolver.unregisterContentObserver(observer)
    override fun onDestroy() {
        contentResolver.unregisterContentObserver(observer)
        super.onDestroy()
    }

    private fun isHigh() = (Shell.run("settings get secure refresh_rate_mode").toIntOrNull()
        ?: error("Bu cihazda refresh_rate_mode yok")) != 0

    override fun read() = if (isHigh()) State(true, "120 Hz") else State(false, "60 Hz")

    override fun toggle() {
        val target = if (isHigh()) "hz60" else "hz120"
        val v = prefs().getString(target, null)?.split(";")
            ?: error("Önce uygulamada 60 ve 120 Hz'i kaydet")
        val cmd = hzKeys.zip(v).joinToString(" && ") { (key, value) ->
            if (value == "null") "settings delete $key"
            else { check(value.toFloatOrNull() != null); "settings put $key $value" }
        }
        Shell.run(cmd)
        check(isHigh() == (target == "hz120")) { "Ayar uygulanmadı" }
    }
}

class DnsTile : BaseTile() {
    private fun isPrivate() = Shell.run("settings get global private_dns_mode") == "hostname"
    override fun read() = if (isPrivate()) State(true, "Özel DNS") else State(false, "Otomatik DNS")
    override fun toggle() {
        if (isPrivate()) {
            Shell.run("settings put global private_dns_mode opportunistic")
        } else {
            val host = prefs().getString("dns", "").orEmpty()
            check(validHost(host)) { "Önce uygulamada DNS adresini kaydet" }
            Shell.run("settings put global private_dns_specifier $host && settings put global private_dns_mode hostname")
        }
    }
}

fun validHost(h: String) = h.matches(Regex("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+"))

class NetTile : BaseTile() {
    private fun slot(): Int {
        val s = SubscriptionManager.getSlotIndex(SubscriptionManager.getDefaultDataSubscriptionId())
        check(s >= 0) { "Mobil veri SIM'i seçili değil" }
        return s
    }
    private fun has5g() = Shell.run("cmd phone get-allowed-network-types-for-users -s ${slot()}")
        .split('|').any { it.trim() == "NR" }
    override fun read() = if (has5g()) State(true, "5G") else State(false, "4.5G")
    override fun toggle() {
        // 20 bit; en soldaki bit NR (5G). Modem desteklemediklerini yok sayar.
        val mask = (if (has5g()) "0" else "1") + "1".repeat(19)
        Shell.run("cmd phone set-allowed-network-types-for-users -s ${slot()} $mask")
    }
}
