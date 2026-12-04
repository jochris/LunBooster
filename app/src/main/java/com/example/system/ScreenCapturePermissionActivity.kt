package com.example.system

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class ScreenCapturePermissionActivity : ComponentActivity() {

    companion object {
        const val EXTRA_CAPTURE_MODE = "extra_capture_mode"
        const val MODE_SCREENSHOT = "SCREENSHOT"
        const val MODE_RECORD = "RECORD"

        fun launch(context: Context, mode: String) {
            val intent = Intent(context, ScreenCapturePermissionActivity::class.java).apply {
                putExtra(EXTRA_CAPTURE_MODE, mode)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
            }
            context.startActivity(intent)
        }
    }

    private var requestedMode: String = MODE_SCREENSHOT

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val serviceIntent = Intent(this, FloatingBoosterService::class.java).apply {
                action = FloatingBoosterService.ACTION_MEDIA_PROJECTION_RESULT
                putExtra(EXTRA_CAPTURE_MODE, requestedMode)
                putExtra(FloatingBoosterService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(FloatingBoosterService.EXTRA_RESULT_DATA, data)
            }
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            val cancelIntent = Intent(this, FloatingBoosterService::class.java).apply {
                action = FloatingBoosterService.ACTION_MEDIA_PROJECTION_CANCELLED
            }
            runCatching { startService(cancelIntent) }
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedMode = intent?.getStringExtra(EXTRA_CAPTURE_MODE) ?: MODE_SCREENSHOT
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        if (manager == null) {
            finish()
            return
        }
        runCatching {
            projectionLauncher.launch(manager.createScreenCaptureIntent())
        }.onFailure {
            finish()
        }
    }
}
