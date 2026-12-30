package com.jadoonstudio.x

import android.app.Application
import android.os.Handler
import android.os.Looper

/**
 * Application entry. Holds a tiny bridge so external control surfaces
 * (broadcast receiver, deep links, SEND intents) reach the live editor.
 * Commands received while no editor is alive are queued (max 16) and
 * replayed when the studio next opens.
 */
class XApp : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: XApp
            private set

        private val main = Handler(Looper.getMainLooper())
        private var bridge: ((String) -> Unit)? = null
        private val pending = ArrayDeque<String>()

        fun attach(b: (String) -> Unit) {
            bridge = b
            val queued = pending.toList()
            pending.clear()
            queued.forEach { cmd -> main.post { bridge?.invoke(cmd) } }
        }

        fun detach(b: (String) -> Unit) {
            if (bridge === b) bridge = null
        }

        /** External entry point — always hops to the main thread. */
        fun dispatchExternal(cmd: String) {
            val clean = cmd.trim()
            if (clean.isEmpty()) return
            main.post {
                val b = bridge
                if (b != null) b(clean)
                else {
                    if (pending.size >= 16) pending.removeFirst()
                    pending.addLast(clean)
                }
            }
        }
    }
}
