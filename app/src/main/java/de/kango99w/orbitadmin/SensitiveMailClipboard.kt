package de.kango99w.orbitadmin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import java.util.UUID

/** Main-thread, best-effort expiry. Never retain the copied plaintext or clear an unrelated clip. */
object SensitiveMailClipboard {
    private const val OWNER = "de.kango99w.orbitadmin.clip.owner"
    private const val TTL_MS = 90_000L
    private val handler = Handler(Looper.getMainLooper())
    private var token: String? = null
    private var expires = 0L
    private var pending: Runnable? = null
    private var clearRequested = false

    fun copy(context: Context, clip: ClipData): Boolean {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val marker = UUID.randomUUID().toString()
        clip.description.extras = PersistableBundle().apply {
            putBoolean("android.content.extra.IS_SENSITIVE", true)
            putString(OWNER, marker)
        }
        try { manager.setPrimaryClip(clip) } catch (_: RuntimeException) { return false }
        pending?.let(handler::removeCallbacks)
        token = marker
        clearRequested = false
        expires = SystemClock.elapsedRealtime() + TTL_MS
        val task = Runnable { clearExpired(app) }
        pending = task
        handler.postDelayed(task, TTL_MS)
        return true
    }

    fun clearExpired(context: Context) {
        if (token != null && (clearRequested || SystemClock.elapsedRealtime() >= expires)) clearOwned(context)
    }

    fun clearOwned(context: Context) {
        val marker = token ?: return
        clearRequested = true
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        try {
            // Android may deny access in the background; retry when the window gains focus.
            val description = manager.primaryClipDescription ?: return
            if (description.extras?.getString(OWNER) == marker) manager.clearPrimaryClip()
            token = null
            clearRequested = false
            expires = 0
            pending?.let(handler::removeCallbacks)
            pending = null
        } catch (_: RuntimeException) { /* No permission: keep marker for foreground retry. */ }
    }
}
