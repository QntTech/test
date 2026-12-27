package com.dayi.hizliayar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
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
    open val watched: List<Uri> = emptyList()
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = work(false)
    }
    abstract fun toggle()

    override fun onStartListening() {
        watched.forEach { runCatching { contentResolver.registerContentObserver(it, false, observer) } }
        work(false)
    }
    override fun onStopListening() = contentResolver.unregisterContentObserver(observer)
    override fun onDestroy() {
        contentResolver.unregisterContentObserver(observer)
        super.onDestroy()
    }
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

fun Context.hasWss() =
    checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

private fun Context.requireWss() = check(hasWss()) { "Uygulamayı aç ve kalıcı izni ver" }

private fun Context.hzMode() = Settings.Secure.getString(contentResolver, "refresh_rate_mode")?.toIntOrNull()
    ?: error("refresh_rate_mode okunamadı")

private val rateKeys = listOf("peak_refresh_rate", "min_refresh_rate")

// Samsung'un Ayarlar'da kendisinin yazdığı değerler saklanır: mod;peak;min
fun Context.saveHz(high: Boolean) {
    val mode = hzMode()
    check((mode != 0) == high) { "Ayarlar'da şu an diğer mod seçili" }
    val rates = rateKeys.map { k ->
        runCatching { Settings.System.getString(contentResolver, k) }.getOrNull() ?: "null"
    }
    prefs().edit().putString(if (high) "hz120" else "hz60", (listOf("$mode") + rates).joinToString(";")).apply()
}

class HzTile : BaseTile() {
    override val watched get() = listOf(Settings.Secure.getUriFor("refresh_rate_mode"))

    override fun read() = if (hzMode() != 0) State(true, "120 Hz") else State(false, "60 Hz")

    override fun toggle() {
        requireWss()
        val high = hzMode() == 0
        val v = prefs().getString(if (high) "hz120" else "hz60", null)?.split(";")
            ?: error("Önce uygulamada 60 ve 120 Hz'i kaydet")
        val old = rateKeys.map { it to runCatching { Settings.System.getString(contentResolver, it) }.getOrNull() }
        // peak/min özel system anahtarları: Android reddedebilir, asıl belirleyici mod.
        rateKeys.zip(v.drop(1)).forEach { (k, value) ->
            if (value != "null") runCatching { Settings.System.putString(contentResolver, k, value) }
        }
        val ok = Settings.Secure.putString(contentResolver, "refresh_rate_mode", v[0]) &&
            (hzMode() != 0) == high
        if (!ok) {
            old.forEach { (k, o) -> if (o != null) runCatching { Settings.System.putString(contentResolver, k, o) } }
            error("Mod uygulanamadı, eski değerler geri yazıldı")
        }
    }
}

class DnsTile : BaseTile() {
    override val watched get() = listOf(Settings.Global.getUriFor("private_dns_mode"))

    private fun isPrivate() = Settings.Global.getString(contentResolver, "private_dns_mode") == "hostname"
    override fun read() = if (isPrivate()) State(true, "Özel DNS") else State(false, "Otomatik DNS")

    private fun put(key: String, value: String) =
        check(Settings.Global.putString(contentResolver, key, value)) { "DNS yazılamadı" }

    override fun toggle() {
        requireWss()
        if (isPrivate()) put("private_dns_mode", "opportunistic")
        else {
            val host = prefs().getString("dns", "").orEmpty()
            check(validHost(host)) { "Önce uygulamada DNS adresini kaydet" }
            put("private_dns_specifier", host)
            put("private_dns_mode", "hostname")
        }
    }
}

fun validHost(h: String) = h.matches(Regex("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+"))

class NetTile : BaseTile() {
    private val subId get() = SubscriptionManager.getDefaultDataSubscriptionId()
    private val keys get() = listOf("preferred_network_mode$subId", "preferred_network_mode")
    private val useShell get() = prefs().getBoolean("netShell", false)

    override val watched get() = keys.map { Settings.Global.getUriFor(it) }

    private fun has5g(): Boolean {
        if (!useShell) {
            val mode = keys.firstNotNullOfOrNull { Settings.Global.getString(contentResolver, it) }
                ?.substringBefore(',')?.toIntOrNull() ?: error("Şebeke ayarı okunamadı, Shizuku yöntemini seç")
            return mode >= 23 // 23 ve üstü NR içeren modlar
        }
        return Shell.run("cmd phone get-allowed-network-types-for-users -s ${slot()}")
            .split('|').any { it.trim() == "NR" }
    }

    private fun slot(): Int {
        val s = SubscriptionManager.getSlotIndex(subId)
        check(s >= 0) { "Mobil veri SIM'i seçili değil" }
        return s
    }

    // Global yöntemde gösterilen şey kayıtlı ayardır, modemin gerçek durumu değil.
    override fun read() = if (has5g()) State(true, "5G") else State(false, "4.5G")

    override fun toggle() {
        val on = has5g()
        if (useShell) {
            val mask = (if (on) "0" else "1") + "1".repeat(19)
            Shell.run("cmd phone set-allowed-network-types-for-users -s ${slot()} $mask")
            return
        }
        requireWss()
        val value = if (on) "9" else "26" // 9 = LTE/GSM/WCDMA, 26 = NR/LTE/GSM/WCDMA
        val old = keys.map { it to Settings.Global.getString(contentResolver, it) }
        val ok = keys.all { Settings.Global.putString(contentResolver, it, value) }
        if (!ok) {
            old.forEach { (k, v) -> if (v != null) Settings.Global.putString(contentResolver, k, v) }
            error("Şebeke ayarı yazılamadı")
        }
    }
}
