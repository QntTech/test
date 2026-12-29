package com.dayi.hizliayar

import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var ui: Ui
    private lateinit var chipWss: TextView
    private lateinit var chipShizuku: TextView
    private lateinit var chipRoutine: TextView
    private lateinit var dnsHost: TextView
    private lateinit var dnsModeChip: TextView
    private lateinit var routineName: TextView

    private val onBinder = Shizuku.OnBinderReceivedListener { refresh() }
    private val onPerm = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Ui(this)
        val root = ui.root()
        root.addView(ui.header("Hızlı Ayar", "Samsung One UI hızlı ayar kutucukları"))

        chipWss = ui.chip("", false)
        chipShizuku = ui.chip("", false)
        chipRoutine = ui.chip("", false)
        root.addView(ui.card("Durum") {
            addView(ui.row("Kalıcı izin (Hz, DNS)", chipWss))
            addView(ui.row("Shizuku (bir kez izin için)", chipShizuku))
            addView(ui.row("Rutin izni (şebeke)", chipRoutine))
        })

        root.addView(ui.card("Yenileme hızı") {
            addView(ui.body("Ayarlar > Ekran > Akıcı hareket'te ilgili modu seç, sonra o modun değerlerini kaydet. Kutucuk kayıtlı 60 ve 120 Hz değerleri arasında geçiş yapar."))
            addView(ui.secondary("60 Hz kaydet") { saveHzClick(false, "60") })
            addView(ui.secondary("120 Hz kaydet") { saveHzClick(true, "120") })
            addView(ui.secondary("Peak yazma testi") { peakTest() })
        })

        dnsHost = ui.value("—")
        dnsModeChip = ui.chip("", false)
        root.addView(ui.card("Özel DNS") {
            addView(ui.body("Adres Ayarlar'da kayıtlı olmalı: Bağlantılar > Diğer bağlantı ayarları > Özel DNS. Kutucuk yalnızca Özel DNS ↔ Otomatik arasında geçiş yapar."))
            addView(ui.row("Kayıtlı adres", dnsHost))
            addView(ui.row("Durum", dnsModeChip))
        })

        routineName = ui.value("Seçilmedi")
        root.addView(ui.card("Şebeke (4.5G / 5G)") {
            addView(ui.body("Samsung Rutinler ile çalışır, Shizuku gerekmez (Android 14+). Rutinler'de elle başlatılan bir rutin oluştur: koşul 'Elle başlatıldı', eylem 'Şebeke modu = 5G'; rutin bitince LTE'ye döner. Sonra aşağıdan seç."))
            addView(ui.row("Seçili rutin", routineName))
            addView(ui.primary("Rutin seç") { pickRoutine() })
        })

        root.addView(ui.card("İzinler") {
            addView(ui.body("Hz ve DNS için Shizuku ile bir kez kalıcı izin ver yeter; yeniden başlatınca da kalır. Şebeke kutucuğu Shizuku istemez."))
            addView(ui.secondary("Shizuku izni ver") { grantShizuku() })
            addView(ui.primary("Kalıcı izni ver (bir kez)") { grantPermanent() })
        })

        root.addView(ui.body("Hızlı ayarları aç > kalem/düzenle > 3 kutucuğu panele ekle."))
        setContentView(ScrollView(this).apply { addView(root) })

        Shizuku.addBinderReceivedListenerSticky(onBinder)
        Shizuku.addRequestPermissionResultListener(onPerm)
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(onBinder)
        Shizuku.removeRequestPermissionResultListener(onPerm)
        super.onDestroy()
    }

    private fun saveHzClick(high: Boolean, hz: String) {
        thread {
            val msg = runCatching { saveHz(high) }
                .fold({ "$hz Hz kaydedildi" }, { "Hata: ${it.message}" })
            runOnUiThread { toast(msg) }
        }
    }

    private fun peakTest() {
        val msg = runCatching {
            val now = Settings.System.getString(contentResolver, "peak_refresh_rate")
                ?: error("peak_refresh_rate okunamadı")
            check(Settings.System.putString(contentResolver, "peak_refresh_rate", now))
        }.fold({ "Peak yazılabiliyor" }, { "Peak yazılamıyor: ${it.message}" })
        toast(msg)
    }

    private fun grantShizuku() {
        if (!Shizuku.pingBinder()) toast("Önce Shizuku uygulamasını başlat")
        else if (!Shell.ready()) Shizuku.requestPermission(1)
        refresh()
    }

    private fun grantPermanent() {
        thread {
            val msg = runCatching {
                Shell.run("pm grant $packageName android.permission.WRITE_SECURE_SETTINGS")
                Shell.run("appops set $packageName WRITE_SETTINGS allow")
            }.fold({ "Kalıcı izin verildi (Hz, DNS)" }, { "Hata: ${it.message}" })
            runOnUiThread { toast(msg); refresh() }
        }
    }

    private fun pickRoutine() {
        if (!hasRoutinePerm()) requestPermissions(arrayOf(ROUTINE_PERMISSION), 2)
        else loadRoutines()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        if (code == 2) loadRoutines()
    }

    private fun loadRoutines() {
        thread {
            val result = runCatching { manualRoutines() }
            runOnUiThread {
                val list = result.getOrElse { showError(it); return@runOnUiThread }
                if (list.isEmpty()) toast("Elle başlatılan rutin yok")
                else AlertDialog.Builder(this)
                    .setTitle("Rutin seç")
                    .setItems(list.map { it.name }.toTypedArray()) { _, i ->
                        prefs().edit()
                            .putLong("routine", list[i].uuid)
                            .putString("routine_name", list[i].name)
                            .apply()
                        toast("Seçildi: ${list[i].name}")
                        refresh()
                    }.show()
            }
        }
    }

    private fun showError(e: Throwable) {
        @Suppress("DEPRECATION")
        val level = runCatching { packageManager.getPermissionInfo(ROUTINE_PERMISSION, 0).protectionLevel.toString() }
            .getOrDefault("tanımlı değil")
        val text = TextView(this).apply {
            setPadding(48, 24, 48, 0)
            setTextIsSelectable(true)
            text = "İzin verildi mi: ${hasRoutinePerm()}\nİzin seviyesi: $level\n\n$e"
        }
        AlertDialog.Builder(this).setTitle("Rutin hatası").setView(text).setPositiveButton("Tamam", null).show()
    }

    private fun refresh() {
        ui.setChip(chipWss, if (hasWss()) "var ✅" else "yok ❌", hasWss())
        val shizuku = Shell.ready()
        ui.setChip(chipShizuku, if (shizuku) "hazır ✅" else "hazır değil ❌", shizuku)
        val rutin = hasRoutinePerm()
        ui.setChip(chipRoutine, if (rutin) "var ✅" else "yok ❌", rutin)

        dnsHost.text = Settings.Global.getString(contentResolver, "private_dns_specifier")
            .orEmpty().ifBlank { "—" }
        val private = Settings.Global.getString(contentResolver, "private_dns_mode") == "hostname"
        ui.setChip(dnsModeChip, if (private) "Özel" else "Otomatik", private)

        routineName.text = prefs().getString("routine_name", "Seçilmedi")
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}
