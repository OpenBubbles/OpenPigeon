package com.openbubbles.openpigeon.skeeball

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.core.graphics.drawable.toBitmap
import com.openbubbles.openpigeon.AndroidOnlyGame
import com.openbubbles.openpigeon.DynamicPreviewGame
import com.openbubbles.openpigeon.Game
import com.openbubbles.openpigeon.R
import com.openbubbles.openpigeon.RenderConfigOption

class SkeeballGame : Game, DynamicPreviewGame, AndroidOnlyGame {
    private var mode = MODES.first()

    override fun getName(): String {
        return "skeeball"
    }

    override fun displayName(): String {
        return "Skee-Ball"
    }

    override fun getVersion(): String {
        return SkeeballRules.CURRENT_VERSION.toString()
    }

    override fun isSupported(message: Map<String, String>): Boolean {
        val modeIndex = MODES.indices.find { it.toString() == message["mode"] }
        return SkeeballRules.isSupported(message["version"]) && modeIndex != null
    }

    override fun isConfigurable(): Boolean {
        return false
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
        return SkeeballActivity::class.java
    }

    override fun gamePoster(config: Map<String, String>?): Int {
        return R.drawable.skeeball
    }

    override fun gamePreviewBitmap(
        context: Context,
        message: Map<String, String>,
    ): Bitmap? {
        return context.getDrawable(R.drawable.skeeball)?.toBitmap(400, 400)
    }

    override fun getNewGameData(context: Context): MutableMap<String, String>? {
        return super.getNewGameData(context)?.apply {
            put("mode", MODES.indexOf(mode).toString())
            put("subcaption", "$mode • Android only")
            put("map", SkeeballState().encode())
            put("score1", "0")
            put("score2", "0")
            put("replay", "")
            put("move", "")
        }
    }

    override fun getDefaultReplay(): String {
        return ""
    }

    companion object {
        private val MODES = listOf(
            "9 balls each",
        )
    }
}
