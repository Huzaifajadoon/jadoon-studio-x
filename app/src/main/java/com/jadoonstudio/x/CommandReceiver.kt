package com.jadoonstudio.x

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jadoonstudio.x.core.CommandParser
import com.jadoonstudio.x.core.CommandRegistry

/**
 * External agent control surface:
 *   adb shell am broadcast -a com.jadoonstudio.x.RUN \
 *     -n com.jadoonstudio.x/.CommandReceiver --es cmd "clip.split at=2000"
 *
 * Every line is parsed + registry-validated BEFORE reaching the engine.
 * Multi-line payloads run as one batch (one undo step).
 */
class CommandReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val raw = intent.getStringExtra("cmd") ?: return
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val valid = lines.filter { line ->
            val parsed = CommandParser.parse(line)
            parsed != null && CommandRegistry.isValid(parsed.verb)
        }
        if (valid.isEmpty()) return
        XApp.dispatchExternal(valid.joinToString("\n"))
    }

    companion object {
        const val ACTION = "com.jadoonstudio.x.RUN"
    }
}
