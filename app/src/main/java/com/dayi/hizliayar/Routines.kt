package com.dayi.hizliayar

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle

// Samsung Rutinler'in belgelenmemiş arayüzü; One UI güncellemesiyle bozulabilir.
// READ_ROUTINE_INFO Android 14+'ta kurulumda verilir; Shizuku/root gerekmez.
const val ROUTINE_PERMISSION = "com.samsung.android.app.routines.permission.READ_ROUTINE_INFO"
private const val PROVIDER = "content://com.samsung.android.app.routines.externalprovider"

data class Routine(val uuid: Long, val name: String, val running: Boolean)

fun Context.hasRoutinePerm() =
    checkSelfPermission(ROUTINE_PERMISSION) == PackageManager.PERMISSION_GRANTED

fun Context.manualRoutines(): List<Routine> {
    // Tasker'da kullanılan iki liste adresi; biri reddederse diğeri denenir.
    val uris = listOf(
        "$PROVIDER/routine_list?routine_type=normal&condition_type=manual",
        "content://com.samsung.android.app.routines.routineinfoprovider/manual_enabled_routines"
    )
    var first: Throwable? = null
    val c = uris.firstNotNullOfOrNull { u ->
        runCatching { contentResolver.query(Uri.parse(u), null, null, null, null) }
            .onFailure { if (first == null) first = it }.getOrNull()
    } ?: throw first ?: IllegalStateException("Rutinler arayüzü yanıt vermedi")
    return c.use {
        val list = mutableListOf<Routine>()
        while (it.moveToNext()) {
            val run = it.getString(it.getColumnIndexOrThrow("is_running"))
            list += Routine(
                it.getLong(it.getColumnIndexOrThrow("uuid")),
                it.getString(it.getColumnIndexOrThrow("name")) ?: "?",
                run == "1" || run == "true"
            )
        }
        list
    }
}

fun Context.toggleRoutine(uuid: Long) {
    val extras = Bundle().apply { putLong("uuid", uuid) }
    contentResolver.call(Uri.parse(PROVIDER), "toggle_manual_routine", null, extras)
}
