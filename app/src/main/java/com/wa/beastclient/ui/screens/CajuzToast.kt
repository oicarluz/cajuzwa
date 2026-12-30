package com.wa.beastclient.ui.screens

import android.content.Context
import android.widget.Toast

/** Brief action feedback only. Forms, destructive choices and recovery actions remain interactive. */
internal fun cajuzToast(context: Context, message: String, long: Boolean = false) {
    if (message.isBlank()) return
    Toast.makeText(context.applicationContext, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}
