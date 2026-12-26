package com.openbubbles.openpigeon.rps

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

class RpsGame : Game, DynamicPreviewGame, AndroidOnlyGame {
    private var mode = MODES.first()

    override fun getName(): String {
        return "rps"
    }

    override fun displayName(): String {
        return "Rock Paper Scissors"
    }

    override fun getVersion(): String {
        return "2"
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
        return R.drawable.rps
    }

    override fun gamePreviewBitmap(
        context: Context,
        message: Map<String, String>,
    ): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inScaled = false
        }
        return BitmapFactory.decodeResource(context.resources, R.drawable.rps, options)
    }

    override fun getNewGameData(context: Context): MutableMap<String, String>? {
        return super.getNewGameData(context)?.apply {
            put("mode", MODES.indexOf(mode).toString())
            put("subcaption", "$mode • Android only")
            put("round", "1")
            put("score1", "0")
            put("score2", "0")
            put("move", "")
        }
    }

    override fun getDefaultReplay(): String {
        return ""
    }

    companion object {
        private val MODES = listOf(
            "Best of 3",
            "Best of 5",
        )
    }
}
