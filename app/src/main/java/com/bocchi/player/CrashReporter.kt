package com.bocchi.player

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Writes an uncaught exception to disk and logcat, then shows it on screen.
 *
 * Installed from attachBaseContext so that a throw anywhere in startup is caught.
 * The report is kept in the app's files dir and, when available, the external
 * files dir (Android/data/com.bocchi.player/files/crash-latest.txt).
 */
object CrashReporter {
    private const val TAG = "BocchiCrash"
    const val FILE_NAME = "crash-latest.txt"

    fun install(context: Context) {
        Crumb.init(context)
        Crumb.mark("attachBaseContext, process=" + (if (Build.VERSION.SDK_INT >= 28) android.app.Application.getProcessName() else "?"))
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                val report = buildString {
                    append("Bocchi crash\n")
                    append("time: ").append(java.util.Date()).append('\n')
                    append("thread: ").append(thread.name).append('\n')
                    append("device: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
                    append("android: ").append(Build.VERSION.RELEASE).append(" (sdk ").append(Build.VERSION.SDK_INT).append(")\n")
                    append("abis: ").append(Build.SUPPORTED_ABIS.joinToString()).append("\n\n")
                    append(trace)
                }
                Log.e(TAG, report)
                runCatching { File(context.filesDir, FILE_NAME).writeText(report) }
                runCatching {
                    context.getExternalFilesDir(null)?.let { File(it, FILE_NAME).writeText(report) }
                }
                runCatching {
                    context.startActivity(
                        Intent(context, CrashActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                    )
                    Thread.sleep(1500)
                }
            }
            previous?.uncaughtException(thread, error)
        }
    }
}

/**
 * Startup breadcrumbs: one line per step, synced to disk as it is written, so a
 * process that dies without a Java exception (native abort, kill) still leaves
 * the last step it reached in files/startup.log.
 */
object Crumb {
    private var file: File? = null
    private val start = System.currentTimeMillis()

    fun init(context: Context) {
        file = File(context.filesDir, "startup.log")
        runCatching {
            val f = file!!
            if (f.length() > 60_000) f.delete()
        }
        mark("---- new process ----")
    }

    @Synchronized
    fun mark(step: String) {
        val line = "+" + (System.currentTimeMillis() - start) + "ms [" + Thread.currentThread().name + "] " + step + "\n"
        Log.i("BocchiStep", line.trim())
        runCatching {
            java.io.FileOutputStream(file ?: return, true).use { out ->
                out.write(line.toByteArray())
                out.fd.sync()
            }
        }
    }

    /** Loads each native library on its own breadcrumb, so a native fault names the library. */
    fun probeNativeLibs() {
        for (name in listOf(
            "bocchi_analysis", "bocchi_dsd", "bocchi_dst", "bocchi_exclusive", "bocchi_loopmix",
            "bocchi_usb", "conscrypt_jni", "ffmpegJNI", "onnxruntime", "onnxruntime4j_jni",
            "quickjs", "spake2", "androidx.graphics.path",
        )) {
            mark("loadLibrary $name ...")
            val result = runCatching { System.loadLibrary(name) }
            mark("loadLibrary $name " + (if (result.isSuccess) "ok" else "FAILED " + result.exceptionOrNull()))
        }
    }
}
