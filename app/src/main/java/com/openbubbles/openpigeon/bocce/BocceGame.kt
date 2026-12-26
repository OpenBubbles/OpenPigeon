package com.openbubbles.openpigeon.bocce

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.core.graphics.drawable.toBitmap
import com.openbubbles.openpigeon.AndroidOnlyGame
import com.openbubbles.openpigeon.DynamicPreviewGame
import com.openbubbles.openpigeon.Game
import com.openbubbles.openpigeon.R
import com.openbubbles.openpigeon.RenderConfigOption

class BocceGame : Game, DynamicPreviewGame, AndroidOnlyGame {
    private var mode = MODES.first()

    override fun getName(): String {
        return "bocce"
    }

    override fun displayName(): String {
        return "Bocce"
    }

    override fun getVersion(): String {
        return "2"
    }

    override fun isSupported(message: Map<String, String>): Boolean {
        val modeIndex = MODES.indices.find { it.toString() == message["mode"] }
        return message["version"] == getVersion() && modeIndex != null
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
        return BocceActivity::class.java
    }

    override fun gamePoster(config: Map<String, String>?): Int {
        return R.drawable.bocce
    }

    override fun gamePreviewBitmap(
        context: Context,
        message: Map<String, String>,
    ): Bitmap? {
        return context.getDrawable(R.drawable.bocce)?.toBitmap(400, 400)
    }

    override fun getNewGameData(context: Context): MutableMap<String, String>? {
        return super.getNewGameData(context)?.apply {
            put("mode", MODES.indexOf(mode).toString())
            put("subcaption", "$mode • Android only")
            putAll(Bocce.FRESH.fields())
            put("replay", "")
            put("move", "")
        }
    }

    override fun getDefaultReplay(): String {
        return ""
    }

    companion object {
        private val MODES = listOf(
            "First to 7",
        )
    }
}
