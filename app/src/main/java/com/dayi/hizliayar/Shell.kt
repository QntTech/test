package com.dayi.hizliayar

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/** Shizuku içinde shell yetkisiyle çalışan süreç. */
class ShellService : IShell.Stub() {
    override fun destroy() { exitProcess(0) }
    override fun exec(cmd: String): String {
        val p = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText().trim()
        if (p.waitFor() != 0) throw IllegalStateException(out)
        return out
    }
}

object Shell {
    @Volatile private var service: IShell? = null
    @Volatile private var latch = CountDownLatch(1)

    private val args = Shizuku.UserServiceArgs(
        ComponentName("com.dayi.hizliayar", ShellService::class.java.name)
    ).daemon(false).processNameSuffix("shell").version(BuildConfig.VERSION_CODE)

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) {
            service = IShell.Stub.asInterface(b)
            latch.countDown()
        }
        override fun onServiceDisconnected(n: ComponentName?) { service = null }
    }

    fun ready() = try {
        Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (e: Exception) { false }

    /** Ana thread'den ÇAĞRILMAZ. */
    @Synchronized
    fun run(cmd: String): String {
        // Süreç yeni açıldıysa Shizuku binder'ı biraz geç gelebilir.
        var i = 0
        while (!ready() && i++ < 20) Thread.sleep(100)
        check(ready()) { "Shizuku çalışmıyor veya izin yok" }
        var s = service?.takeIf { it.asBinder().pingBinder() }
        if (s == null) {
            runCatching { Shizuku.unbindUserService(args, conn, false) }
            latch = CountDownLatch(1)
            Shizuku.bindUserService(args, conn)
            check(latch.await(8, TimeUnit.SECONDS)) { "Shizuku servisi bağlanamadı" }
            s = service
        }
        return checkNotNull(s).exec(cmd)
    }
}
