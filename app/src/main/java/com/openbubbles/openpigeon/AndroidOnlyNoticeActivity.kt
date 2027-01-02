package com.openbubbles.openpigeon

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.openbubbles.openpigeon.util.OpenPigeonLog

/** Tells the user that the [AndroidOnlyGame] they just picked won't work for people on iOS. */
class AndroidOnlyNoticeActivity : Activity() {
    private lateinit var dialog: AlertDialog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val name = intent.getStringExtra(EXTRA_GAME_NAME) ?: "This game"

        dialog = MaterialAlertDialogBuilder(this, com.google.android.material.R.style.ThemeOverlay_Material3_MaterialAlertDialog)
            .setTitle("Android only")
            .setMessage("$name is only available on Android and will not work on iOS. Everyone playing needs OpenPigeon.")
            .setPositiveButton("Close") { _, _ -> finishAndRemoveTask() }
            .setNegativeButton("Don't remind me") { _, _ ->
                prefs(this).edit { putBoolean(PREF_HIDDEN, true) }
                finishAndRemoveTask()
            }
            .setOnCancelListener { finishAndRemoveTask() }
            .show()
    }

    override fun onDestroy() {
        dialog.dismiss()
        super.onDestroy()
    }

    companion object {
        private const val EXTRA_GAME_NAME = "game_name"

        // One setting for every Android-only game.
        private const val PREF_HIDDEN = "android_only_notice_hidden"

        private fun prefs(context: Context) = context.getSharedPreferences("openpigeon", Context.MODE_PRIVATE)

        fun showIfNeeded(context: Context, game: Game) {
            if (game !is AndroidOnlyGame || prefs(context).getBoolean(PREF_HIDDEN, false)) return

            val intent = Intent(context, AndroidOnlyNoticeActivity::class.java)
                .putExtra(EXTRA_GAME_NAME, game.displayName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
                .onFailure { OpenPigeonLog.w("AndroidOnlyNotice", "Unable to show the Android-only notice: $it") }
        }
    }
}
