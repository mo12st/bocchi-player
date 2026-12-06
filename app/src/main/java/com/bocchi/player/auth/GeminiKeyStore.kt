package com.bocchi.player.auth

import android.content.Context

/**
 * The listener's own Gemini API key, pasted in Settings.
 *
 * Kept only in an encrypted preferences file opened with
 * [EncryptedPrefs.openSecure], which has no plaintext fallback: when the
 * Keystore cannot be used the key is simply not saved, and the free endpoint is
 * used instead. The key is never logged and never handed back to the UI; the
 * UI gets [hint], the last four characters, and nothing else.
 */
object GeminiKeyStore {
    private const val FILE = "gemini_key"
    private const val KEY = "api_key"

    @Volatile
    private var context: Context? = null

    fun init(app: Context) {
        context = app.applicationContext
    }

    private fun prefs() = context?.let { EncryptedPrefs.openSecure(it, FILE) }

    /** The saved key for a request, or null. Only the translation call reads this. */
    fun get(): String? = prefs()?.getString(KEY, null)?.takeIf { it.isNotBlank() }

    /** True when the key was written and reads back; false when the secure store is unavailable. */
    fun save(key: String): Boolean {
        val store = prefs() ?: return false
        val clean = key.trim()
        if (clean.isEmpty()) return false
        store.edit().putString(KEY, clean).apply()
        return store.getString(KEY, null) == clean
    }

    fun clear() {
        prefs()?.edit()?.remove(KEY)?.apply()
    }

    /** "••••abcd" for a saved key, null for none. */
    fun hint(): String? = get()?.let { "••••" + it.takeLast(4) }
}
