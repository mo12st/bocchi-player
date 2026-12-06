package com.bocchi.player

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/** Plain-views page that shows the last crash. Runs in its own process, uses no app code. */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crash = runCatching { File(filesDir, CrashReporter.FILE_NAME).readText() }
            .getOrDefault("No uncaught-exception report.")
        val steps = runCatching { File(filesDir, "startup.log").readLines().takeLast(60).joinToString("\n") }
            .getOrDefault("No startup log.")
        val exits = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                val am = getSystemService(android.app.ActivityManager::class.java)
                am.getHistoricalProcessExitReasons(packageName, 0, 6).joinToString("\n") {
                    java.util.Date(it.timestamp).toString() + " " + it.processName + " reason=" + it.reason +
                        " status=" + it.status + " " + (it.description ?: "")
                }
            } else "exit reasons need Android 11+"
        }.getOrElse { "exit reasons failed: $it" }
        val text = "== EXIT REASONS (system) ==\n$exits\n\n== LAST STARTUP STEPS ==\n$steps\n\n== UNCAUGHT EXCEPTION ==\n$crash"
        val body = TextView(this).apply {
            this.text = text
            textSize = 11f
            setTextColor(Color.WHITE)
            setTextIsSelectable(true)
            setPadding(24, 24, 24, 24)
        }
        val share = Button(this).apply {
            this.text = "Share report"
            setOnClickListener {
                startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                        "Share crash report",
                    ),
                )
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(0, 80, 0, 0)
            addView(share, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(ScrollView(this@CrashActivity).apply { addView(body) })
        }
        setContentView(root)
    }
}
