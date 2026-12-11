package com.openbubbles.openpigeon

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.edit
import androidx.core.net.toUri
import com.openbubbles.openpigeon.util.OpenPigeonLog

object BatteryOptimization {
    /** Set while the user is away in Settings, so a reopened keyboard resumes on the battery step. */
    const val PREF_STEP_PENDING = "tutorial_battery_pending"

    fun isDisabled(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true

    fun isStepPending(context: Context): Boolean =
        prefs(context).getBoolean(PREF_STEP_PENDING, false)

    fun setStepPending(context: Context, pending: Boolean) =
        prefs(context).edit { putBoolean(PREF_STEP_PENDING, pending) }

    private fun prefs(context: Context) =
        context.getSharedPreferences("openpigeon", Context.MODE_PRIVATE)
}

/**
 * Invisible activity behind the tutorial's Disable button. The keyboard is drawn inside
 * OpenBubbles and has no lifecycle of its own, so this opens Settings and re-checks on return.
 */
class BatteryOptimizationActivity : Activity() {
    private var leftForSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Recreated (e.g. rotated) while Settings was open: just wait for onResume.
        if (savedInstanceState != null) {
            leftForSettings = savedInstanceState.getBoolean(STATE_LEFT)
            return
        }

        BatteryOptimization.setStepPending(this, true)

        if (BatteryOptimization.isDisabled(this)) {
            returnToTutorial()
        } else if (!openBatterySettings()) {
            Toast.makeText(this, "Couldn't open battery settings on this device.", Toast.LENGTH_LONG).show()
            returnToTutorial()
        }
    }

    override fun onPause() {
        super.onPause()
        leftForSettings = true
    }

    override fun onResume() {
        super.onResume()
        // The first onResume happens before Settings covers us; only act on the way back.
        if (leftForSettings && !isFinishing) returnToTutorial()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_LEFT, leftForSettings)
    }

    private fun returnToTutorial() {
        MadridExtensionService.extension?.checkBatteryStep()
        finishAndRemoveTask()
    }

    private fun openBatterySettings(): Boolean {
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
        val optimizationList = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

        // From Android 12 the per-app "Unrestricted" option lives under App info > Battery.
        val candidates =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(appDetails, optimizationList)
            else listOf(optimizationList, appDetails)

        return candidates.any { intent ->
            runCatching { startActivity(intent) }
                .onFailure { OpenPigeonLog.w("BatteryOptimization", "Unable to open ${intent.action}: $it") }
                .isSuccess
        }
    }

    private companion object {
        const val STATE_LEFT = "left_for_settings"
    }
}
