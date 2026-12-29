package com.dayi.hizliayar

import android.content.Context
import android.net.Uri
import android.os.Bundle

// Samsung Rutinler'in belgelenmemiş arayüzü; One UI güncellemesiyle bozulabilir.
const val ROUTINE_PERMISSION = "com.samsung.android.app.routines.permission.READ_ROUTINE_INFO"
private const val PROVIDER = "content://com.samsung.android.app.routines.externalprovider"

data class Routine(val uuid: Long, val name: String, val running: Boolean)

fun Context.manualRoutines(): List<Routine> {
    val uri = Uri.parse("$PROVIDER/routine_list?routine_type=normal&condition_type=manual")
    val c = contentResolver.query(uri, null, null, null, null) ?: error("Rutinler arayüzü yanıt vermedi")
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
