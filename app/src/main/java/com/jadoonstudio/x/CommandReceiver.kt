package com.jadoonstudio.x

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jadoonstudio.x.core.CommandParser
import com.jadoonstudio.x.core.CommandRegistry
import org.json.JSONArray
import org.json.JSONObject

class CommandReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val raw = intent.getStringExtra("cmd") ?: run {
            if (isOrderedBroadcast) {
                resultData = JSONObject().put("ok", false).put("error", "missing cmd extra").toString()
            }
            return
        }
        val lines = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val valid = mutableListOf<String>()
        val rejected = JSONArray()
        for (line in lines) {
            val parsed = CommandParser.parse(line)
            if (parsed != null && CommandRegistry.isValid(parsed.verb)) {
                valid.add(line)
            } else {
                val reason = if (parsed == null) "parse_error" else "unknown_command:" + parsed.verb
                rejected.put(JSONObject().put("line", line).put("reason", reason))
            }
        }
        if (valid.isNotEmpty()) {
            XApp.dispatchExternal(valid.joinToString("\n"))
        }
        if (isOrderedBroadcast) {
            val report = JSONObject()
                .put("ok", rejected.length() == 0 && valid.isNotEmpty())
                .put("accepted", valid.size)
                .put("rejected", rejected)
            resultData = report.toString()
        }
    }

    companion object {
        const val ACTION = "com.jadoonstudio.x.RUN"
    }
}
