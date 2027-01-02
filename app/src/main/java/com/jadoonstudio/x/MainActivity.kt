package com.jadoonstudio.x

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.jadoonstudio.x.core.CommandParser
import com.jadoonstudio.x.core.CommandRegistry
import com.jadoonstudio.x.ui.AppRoot
import com.jadoonstudio.x.ui.JadoonXTheme

/**
 * Zero-login entry: opens straight into the hub. Also handles the external
 * control surface — jadoonx://run?cmd=… deep links and SEND-text intents
 * (routed to the Scriptwriter agent as an approvable plan).
 */
class MainActivity : ComponentActivity() {

    private val vm: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            JadoonXTheme {
                AppRoot(vm)
            }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStop() {
        vm.flushAutosave()
        super.onStop()
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_VIEW -> {
                val data = intent.data ?: return
                if (data.scheme != "jadoonx") return
                if (!vm.settings.externalControlEnabled) {
                    vm.notify("External control disabled — enable it in Settings to allow jadoonx://run links")
                    return
                }
                val cmd = data.getQueryParameter("cmd") ?: return
                val parsed = CommandParser.parse(cmd)
                if (parsed != null && CommandRegistry.isValid(parsed.verb)) {
                    XApp.dispatchExternal(cmd)
                } else {
                    vm.notify("Deep link rejected: unknown command")
                }
            }
                        Intent.ACTION_SEND -> {
                if (intent.type != "text/plain") return
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.take(4000) ?: return
                vm.setChatDraft(text)
                vm.notify("Shared text loaded into Chat — tap ✦ AI to send")
            }
        }
    }
}
