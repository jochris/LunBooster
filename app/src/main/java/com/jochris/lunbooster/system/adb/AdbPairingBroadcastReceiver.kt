package com.jochris.lunbooster.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput

class AdbPairingBroadcastReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_SUBMIT_PAIRING = "com.jochris.lunbooster.system.ACTION_SUBMIT_ADB_PAIRING"
        const val ACTION_CANCEL_PAIRING = "com.jochris.lunbooster.system.ACTION_CANCEL_ADB_PAIRING"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        when (action) {
            ACTION_SUBMIT_PAIRING -> {
                val results = RemoteInput.getResultsFromIntent(intent)
                val rawInput = results
                    ?.getCharSequence(InternalAdbEngine.KEY_REMOTE_INPUT_PAIRING)
                    ?.toString()
                    ?.trim()
                    .orEmpty()
                val pendingResult = goAsync()
                InternalAdbEngine.processPairingInputAsync(
                    context = context.applicationContext,
                    rawInput = rawInput,
                    onComplete = { _, _ ->
                        runCatching { pendingResult.finish() }
                    }
                )
            }
            ACTION_CANCEL_PAIRING -> {
                InternalAdbEngine.cancelPairingFlow(context.applicationContext)
            }
        }
    }
}
