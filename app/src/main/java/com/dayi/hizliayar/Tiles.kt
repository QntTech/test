package com.dayi.hizliayar

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import java.util.concurrent.Executors

private val worker = Executors.newSingleThreadExecutor()

data class State(val active: Boolean, val label: String)

fun Context.prefs() = getSharedPreferences("ayar", Context.MODE_PRIVATE)

abstract class BaseTile : TileService() {
    abstract fun read(): State
    open val watched: List<Uri> = emptyList()
    private var observing = false
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = work(false)
    }
    abstract fun toggle()
    open fun iconFor(s: State): Icon? = null
    open fun onToggled(from: State?, to: State) {}

    override fun onStartListening() {
        if (!observing) {
            watched.forEach { runCatching { contentResolver.registerContentObserver(it, false, observer) } }
            observing = true
        }
        work(false)
    }
    override fun onStopListening() {
        if (observing) { contentResolver.unregisterContentObserver(observer); observing = false }
    }
    override fun onDestroy() {
        if (observing) contentResolver.unregisterContentObserver(observer)
        super.onDestroy()
    }
    override fun onClick() {
        if (isLocked) unlockAndRun { work(true) } else work(true)
    }

    private fun work(click: Boolean) {
        worker.execute {
            var from: State? = null
            try {
                if (click) {
                    from = runCatching { read() }.getOrNull()
                    toggle()
                }
                val s = read()
                mainExecutor.execute {
                    apply(s)
                    if (click) onToggled(from, s)
                }
            } catch (e: Exception) {
                val s = runCatching { read() }.getOrNull()
                mainExecutor.execute {
                    if (s != null) apply(s)
                    if (click) Toast.makeText(applicationContext, "Hata: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun apply(s: State) {
        qsTile?.apply {
            state = if (s.active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = s.label
            iconFor(s)?.let { icon = it }
            updateTile()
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

    override fun iconFor(s: State) =
        Icon.createWithBitmap(HzIcon.draw(this, if (s.active) 120 else 60, 1f, s.active))

    override fun onToggled(from: State?, to: State) {
        val oldHz = if (from?.active == true) 120 else 60
        val newHz = if (to.active) 120 else 60
        if (oldHz == newHz) return
        ValueAnimator.ofFloat(0f, 1f).setDuration(650).apply {
            addUpdateListener {
                val p = it.animatedValue as Float
                val hz = Math.round(oldHz + (newHz - oldHz) * p)
                qsTile?.apply {
                    icon = Icon.createWithBitmap(HzIcon.draw(this@HzTile, hz, p, to.active))
                    updateTile()
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: Animator) {
                    qsTile?.apply { icon = iconFor(to); updateTile() }
                }
            })
            start()
        }
    }

    override fun toggle() {
        requireWss()
        val high = hzMode() == 0
        val v = prefs().getString(if (high) "hz120" else "hz60", null)?.split(";")
            ?: error("Önce uygulamada 60 ve 120 Hz'i kaydet")
        val oldMode = Settings.Secure.getString(contentResolver, "refresh_rate_mode")
        val old = rateKeys.map { it to runCatching { Settings.System.getString(contentResolver, it) }.getOrNull() }
        // peak/min özel system anahtarları: WRITE_SETTINGS gerekir, asıl belirleyici mod.
        rateKeys.zip(v.drop(1)).forEach { (k, value) ->
            if (value != "null") runCatching { Settings.System.putString(contentResolver, k, value) }
        }
        val ok = Settings.Secure.putString(contentResolver, "refresh_rate_mode", v[0]) &&
            (hzMode() != 0) == high
        if (!ok) {
            old.forEach { (k, o) -> if (o != null) runCatching { Settings.System.putString(contentResolver, k, o) } }
            if (oldMode != null) runCatching { Settings.Secure.putString(contentResolver, "refresh_rate_mode", oldMode) }
            error("Mod uygulanamadı, eski değerler geri yazıldı")
        }
    }
}

class DnsTile : BaseTile() {
    override val watched get() = listOf(Settings.Global.getUriFor("private_dns_mode"))

    private fun isPrivate() = Settings.Global.getString(contentResolver, "private_dns_mode") == "hostname"
    override fun read() = if (isPrivate()) State(true, "Özel DNS") else State(false, "Otomatik DNS")

    override fun toggle() {
        requireWss()
        if (isPrivate()) {
            check(Settings.Global.putString(contentResolver, "private_dns_mode", "opportunistic")) { "DNS yazılamadı" }
        } else {
            // Adres zaten Ayarlar'da kayıtlı; yalnızca modu değiştiriyoruz.
            val host = Settings.Global.getString(contentResolver, "private_dns_specifier").orEmpty()
            check(host.isNotBlank()) { "Ayarlar > Bağlantılar > Özel DNS'ten adresi gir" }
            check(Settings.Global.putString(contentResolver, "private_dns_mode", "hostname")) { "DNS yazılamadı" }
        }
    }
}

class NetTile : BaseTile() {
    private fun selected(): Routine {
        val id = prefs().getLong("routine", Long.MIN_VALUE)
        check(id != Long.MIN_VALUE) { "Uygulamada bir rutin seç" }
        return manualRoutines().firstOrNull { it.uuid == id } ?: error("Seçili rutin bulunamadı")
    }

    override fun read() = selected().let { State(it.running, it.name) }

    override fun toggle() {
        check(hasRoutinePerm()) { "Rutin izni yok (Android 14+ gerekli)" }
        val before = selected()
        toggleRoutine(before.uuid)
        val target = !before.running
        var now = before.running
        // Rutinin başlaması biraz sürebilir; sabit bekleme yerine kısa aralıklarla kontrol.
        repeat(15) {
            Thread.sleep(200)
            now = runCatching { selected().running }.getOrDefault(now)
            if (now == target) return
        }
        error("Rutin tetiklenmedi")
    }
}
