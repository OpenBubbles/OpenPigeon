package com.openbubbles.openpigeon

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.net.toUri
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.openbubbles.openpigeon.util.OpenPigeonLog
import com.google.android.material.R as MaterialR

/**
 * The Battery Optimization popup from About > Options. Opens the system battery settings and
 * re-checks on return: once optimization is off, the checkmark fills in and the popup closes.
 */
class BatteryOptimizationActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var dialog: AlertDialog
    private lateinit var check: ImageView
    private var openedSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openedSettings = savedInstanceState?.getBoolean(STATE_OPENED_SETTINGS) ?: false

        dialog = MaterialAlertDialogBuilder(this, MaterialR.style.ThemeOverlay_Material3_MaterialAlertDialog)
            .setCustomTitle(buildTitleView())
            .setMessage(MESSAGE_ON)
            .setPositiveButton("Disable", null)
            .setNegativeButton("Back") { _, _ -> backToOptions() }
            .setOnCancelListener { backToOptions() }
            .show()

        // Set here rather than in the builder so tapping Disable doesn't close the popup.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { openBatterySettings() }
    }

    override fun onResume() {
        super.onResume()
        checkStatus()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacksAndMessages(null)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_OPENED_SETTINGS, openedSettings)
    }

    override fun onDestroy() {
        dialog.dismiss()
        super.onDestroy()
    }

    private fun checkStatus(retriesLeft: Int = 5) {
        val disabled = getSystemService(PowerManager::class.java)
            ?.isIgnoringBatteryOptimizations(packageName) == true
        render(disabled)

        if (!openedSettings) return
        if (disabled) {
            handler.postDelayed({ backToOptions() }, 1000)
        } else if (retriesLeft > 0) {
            // Settings can apply the change slightly after the user leaves the page.
            handler.postDelayed({ checkStatus(retriesLeft - 1) }, 300)
        }
    }

    private fun render(disabled: Boolean) {
        check.setImageResource(if (disabled) R.drawable.battery_check_done else R.drawable.battery_check_empty)
        check.contentDescription = if (disabled) "Battery optimization is off" else "Battery optimization is on"
        dialog.setMessage(if (disabled) MESSAGE_OFF else MESSAGE_ON)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).visibility = if (disabled) View.GONE else View.VISIBLE
    }

    private fun buildTitleView(): View {
        check = ImageView(this)
        val title = TextView(this).apply {
            text = "Keep OpenPigeon running"
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(MaterialColors.getColor(this@BatteryOptimizationActivity, MaterialR.attr.colorOnSurface, 0))
        }

        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(24), dp(22), dp(24), dp(8))
            addView(check, LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(12) })
            addView(title)
        }
    }

    private fun openBatterySettings() {
        val appDetails = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri())
        val optimizationList = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

        // From Android 12 the per-app "Unrestricted" option lives under App info > Battery.
        val candidates =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) listOf(appDetails, optimizationList)
            else listOf(optimizationList, appDetails)

        openedSettings = candidates.any { intent ->
            runCatching { startActivity(intent) }
                .onFailure { OpenPigeonLog.w("BatteryOptimization", "Unable to open ${intent.action}: $it") }
                .isSuccess
        }
        if (!openedSettings) {
            Toast.makeText(this, "Couldn't open battery settings on this device.", Toast.LENGTH_LONG).show()
        }
    }

    private fun backToOptions() {
        if (isFinishing) return
        startActivity(Intent(this, AboutActivity::class.java).putExtra(AboutActivity.EXTRA_SHOW_OPTIONS, true))
        finish()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val STATE_OPENED_SETTINGS = "opened_settings"
        const val MESSAGE_OFF = "Battery optimization is off for OpenPigeon. You're all set."
        val MESSAGE_ON = "Battery optimization can stop OpenPigeon from responding. " +
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "Tap Disable, open Battery, then choose Unrestricted."
            else "Tap Disable, show all apps, then set OpenPigeon to Don't optimize."
    }
}
