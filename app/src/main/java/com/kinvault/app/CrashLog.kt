package com.kinvault.app

import android.content.Context
import java.io.File

private fun crashFile(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

/** Saves the stack trace of the last crash so it can be read in Settings and shared for diagnosis. */
fun installCrashRecorder(ctx: Context) {
    val app = ctx.applicationContext
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { t, e ->
        runCatching { crashFile(app).writeText("Thread: ${t.name}\n" + e.stackTraceToString().take(6000)) }
        previous?.uncaughtException(t, e)
    }
}

fun lastCrash(ctx: Context): String? = crashFile(ctx).takeIf { it.exists() }?.readText()
fun clearCrash(ctx: Context) { crashFile(ctx).delete() }
