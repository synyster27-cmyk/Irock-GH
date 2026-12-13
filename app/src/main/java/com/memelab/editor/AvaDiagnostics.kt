package com.memelab.editor

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Small, private, bounded diagnostic log. Never uploads data or records document contents. */
object AvaDiagnostics {
    private const val TAG = "AvaDiagnostics"
    private const val MAX_LOG_BYTES = 1024L * 1024L
    private const val MAX_OLD_LOG_BYTES = 512L * 1024L
    @Volatile private var logFile: File? = null
    private val lock = Any()
    @Volatile private var previousHandler: Thread.UncaughtExceptionHandler? = null

    fun initialize(context: Context) {
        logFile = File(context.applicationContext.filesDir, "diagnostics/ava-crash.log").also { it.parentFile?.mkdirs() }
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current !is AvaUncaughtExceptionHandler) {
            previousHandler = current
            Thread.setDefaultUncaughtExceptionHandler(AvaUncaughtExceptionHandler())
        }
    }

    fun record(tag: String, message: String, error: Throwable? = null) {
        val detail = error?.let { stackTrace(it) }.orEmpty()
        Log.e(TAG, "$tag: $message", error)
        append("${timestamp()} NON_FATAL [$tag] $message\n$detail\n")
    }

    fun crashLogFile(context: Context): File = logFile
        ?: File(context.applicationContext.filesDir, "diagnostics/ava-crash.log")

    private fun handleCrash(thread: Thread, error: Throwable) {
        append("${timestamp()} FATAL thread=${thread.name} (${thread.id})\n${stackTrace(error)}\n")
    }

    private fun append(value: String) {
        val file = logFile ?: return
        synchronized(lock) {
            try {
                file.parentFile?.mkdirs()
                if (file.exists() && file.length() + value.toByteArray(Charsets.UTF_8).size > MAX_LOG_BYTES) {
                    val old = File(file.parentFile, "ava-crash.previous.log")
                    if (old.exists()) old.delete()
                    if (!file.renameTo(old)) file.delete()
                    if (old.exists() && old.length() > MAX_OLD_LOG_BYTES) {
                        java.io.RandomAccessFile(old, "rw").use { raf -> raf.seek(old.length() - MAX_OLD_LOG_BYTES); val tail = ByteArray(MAX_OLD_LOG_BYTES.toInt()); raf.readFully(tail); raf.setLength(0); raf.write(tail) }
                    }
                }
                FileOutputStream(file, true).use { stream -> stream.write(value.toByteArray(Charsets.UTF_8)); stream.flush(); stream.fd.sync() }
            } catch (writeError: Exception) {
                Log.e(TAG, "Unable to write diagnostic log", writeError)
            }
        }
    }

    private fun stackTrace(error: Throwable): String = StringWriter().also { writer ->
        PrintWriter(writer).use { error.printStackTrace(it) }
    }.toString()

    private fun timestamp(): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date())

    private class AvaUncaughtExceptionHandler : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            handleCrash(thread, error)
            previousHandler?.uncaughtException(thread, error) ?: run {
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }
}
