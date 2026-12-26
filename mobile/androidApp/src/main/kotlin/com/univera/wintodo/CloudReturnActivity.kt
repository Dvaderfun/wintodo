package com.univera.wintodo

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import java.net.URI
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout

/** An unsolicited, duplicate or stale deep link does nothing. The verifier never goes through an Intent. */
internal object CloudRedirects {
    private class Pending(val request: CloudSignIn, val result: CompletableDeferred<URI>)
    private val pending = AtomicReference<Pending?>()
    suspend fun await(flow: CloudSignIn, launch: () -> Unit): URI {
        val session = Pending(flow,CompletableDeferred())
        check(pending.compareAndSet(null,session))
        try { launch(); return withTimeout(5 * 60_000L) { session.result.await() } }
        finally { pending.compareAndSet(session,null) }
    }
    fun accept(uri: URI): Boolean {
        val session = pending.get() ?: return false
        if (session.request.callback(uri) == null) return false
        return session.result.complete(uri)
    }
}

class CloudReturnActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent.takeIf { it.action == Intent.ACTION_VIEW }?.dataString
            ?.takeIf { it.length <= 8300 }?.let { runCatching { URI(it) }.getOrNull() }
        if (uri != null && CloudRedirects.accept(uri)) {
            startActivity(Intent(this,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        finish()
    }
}
