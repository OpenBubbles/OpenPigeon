package com.openbubbles.openpigeon.codecracker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import com.openbubbles.openpigeon.AndroidOnlyGame
import com.openbubbles.openpigeon.DynamicPreviewGame
import com.openbubbles.openpigeon.Game
import com.openbubbles.openpigeon.R
import com.openbubbles.openpigeon.RenderConfigOption
import com.openbubbles.openpigeon.godot.GodotGameActivity

class CodeCrackerGame : Game, DynamicPreviewGame, AndroidOnlyGame {
    private var mode = MODES.first()

    override fun getName(): String {
        return "codecracker"
    }

    override fun displayName(): String {
        return "Code Cracker"
    }

    override fun getVersion(): String {
        return "1"
    }

    override fun isSupported(message: Map<String, String>): Boolean {
        val modeIndex = MODES.indices.find { it.toString() == message["mode"] }
        return message["version"] == getVersion() && modeIndex != null
    }

    override fun isConfigurable(): Boolean {
        return true
    }

    @Composable
    override fun Configuration(context: Context?) {
        RenderConfigOption(this, "Game Mode", MODES, mode)
    }

    override fun setConfigOption(name: String, value: String) {
        if (value in MODES) {
            mode = value
        }
    }

    override fun gameClass(): Class<*> {
        return GodotGameActivity::class.java
    }

    override fun gamePoster(config: Map<String, String>?): Int {
        return R.drawable.codecracker
    }

    override fun gamePreviewBitmap(
        context: Context,
        message: Map<String, String>,
    ): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inScaled = false
        }
        return BitmapFactory.decodeResource(context.resources, R.drawable.codecracker, options)
    }

    override fun getNewGameData(context: Context): MutableMap<String, String>? {
        return super.getNewGameData(context)?.apply {
            put("mode", MODES.indexOf(mode).toString())
            put("subcaption", "$mode • Android only")
            put("code1", "")
            put("code2", "")
            put("guesses1", "")
            put("guesses2", "")
            put("move", "")
        }
    }

    override fun getDefaultReplay(): String {
        return ""
    }

    companion object {
        private val MODES = listOf(
            "Classic",
            "Hard",
            "Auto 4",
            "Auto 5",
        )
    }
}
