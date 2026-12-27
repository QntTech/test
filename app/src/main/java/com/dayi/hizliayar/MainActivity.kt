package com.dayi.hizliayar

import android.app.Activity
import android.os.Bundle
import android.widget.*
import rikka.shizuku.Shizuku
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val onBinder = Shizuku.OnBinderReceivedListener { refresh() }
    private val onPerm = Shizuku.OnRequestPermissionResultListener { _, _ -> refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply { textSize = 18f }
        val dns = EditText(this).apply {
            hint = "Özel DNS adresi (ör. dns.adguard-dns.com)"
            isSingleLine = true
            setText(prefs().getString("dns", ""))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        root.addView(status)
        root.addView(button("Shizuku izni ver") {
            if (!Shizuku.pingBinder()) toast("Önce Shizuku uygulamasını başlat")
            else if (!Shell.ready()) Shizuku.requestPermission(1)
            refresh()
        })
        listOf(false to "60", true to "120").forEach { (high, hz) ->
            root.addView(button("Ayarlar'da $hz Hz seçiliyken bas: kaydet") {
                thread {
                    val msg = runCatching { saveHz(high) }
                        .fold({ "$hz Hz kaydedildi" }, { "Hata: ${it.message}" })
                    runOnUiThread { toast(msg) }
                }
            })
        }
        root.addView(dns)
        root.addView(button("Kalıcı izni ver (bir kez)") {
            thread {
                val msg = runCatching { Shell.run("pm grant $packageName android.permission.WRITE_SECURE_SETTINGS") }
                    .fold({ "Komut çalıştı" }, { "Hata: ${it.message}" })
                runOnUiThread { toast(msg); refresh() }
            }
        })
        root.addView(button("DNS adresini kaydet") {
            val h = dns.text.toString().trim()
            if (validHost(h)) { prefs().edit().putString("dns", h).apply(); toast("Kaydedildi") }
            else toast("Geçersiz adres (https:// yazma)")
        })
        root.addView(button("Peak yazma testi") {
            val msg = runCatching {
                val now = android.provider.Settings.System.getString(contentResolver, "peak_refresh_rate")
                    ?: error("peak_refresh_rate okunamadı")
                check(android.provider.Settings.System.putString(contentResolver, "peak_refresh_rate", now))
            }.fold({ "Peak yazılabiliyor" }, { "Peak yazılamıyor: ${it.message}" })
            toast(msg)
        })
        root.addView(CheckBox(this).apply {
            text = "5G için Shizuku yöntemini kullan (kalıcı izin yöntemi şebekeyi değiştirmezse işaretle)"
            isChecked = prefs().getBoolean("netShell", false)
            setOnCheckedChangeListener { _, on -> prefs().edit().putBoolean("netShell", on).apply() }
        })
        root.addView(TextView(this).apply {
            text = "Sonra hızlı ayarları aç > kalem/düzenle > 3 kutucuğu panele ekle."
        })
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
    private fun refresh() {
        status.text = "Kalıcı izin (Hz, DNS): " + (if (hasWss()) "var ✅" else "yok ❌") +
            "\nShizuku (izin verme ve 5G): " + (if (Shell.ready()) "hazır ✅" else "hazır değil ❌")
    }
    private fun button(t: String, f: () -> Unit) = Button(this).apply { text = t; setOnClickListener { f() } }
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_SHORT).show()
}
