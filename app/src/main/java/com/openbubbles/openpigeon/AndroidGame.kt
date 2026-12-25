package com.openbubbles.openpigeon

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.core.graphics.drawable.toBitmap
import com.openbubbles.openpigeon.bocce.Bocce
import com.openbubbles.openpigeon.bocce.BocceActivity
import com.openbubbles.openpigeon.godot.GodotGameActivity

class AndroidGame(private val id: String, private val title: String, private val poster: Int, private val modes: List<String>, val androidOnly: Boolean = true) : Game, DynamicPreviewGame {
    private var mode = modes.first()
    override fun getName() = id
    override fun displayName() = title
    override fun gameClass() = if (id == "bocce") BocceActivity::class.java else GodotGameActivity::class.java
    override fun gamePoster(config: Map<String, String>?) = poster
    override fun gamePreviewBitmap(context: Context, message: Map<String, String>): Bitmap? =
        if (id == "bocce") context.getDrawable(poster)?.toBitmap(400,400)
        else BitmapFactory.decodeResource(context.resources, poster, BitmapFactory.Options().apply { inScaled = false })
    override fun getVersion() = if (id == "rps") "2" else "1"
    override fun getDefaultReplay() = ""
    override fun isConfigurable() = modes.size > 1
    override fun isSupported(message: Map<String, String>) = message["version"] == getVersion() && message["mode"] in modes.indices.map { it.toString() }

    @Composable
    override fun Configuration(context: Context?) {
        RenderConfigOption(this, if (id == "memorymatch") "Board Size" else "Game Mode", modes, mode)
    }

    override fun setConfigOption(name: String, value: String) {
        if (value in modes) mode = value
    }

    override fun getNewGameData(context: Context) = super.getNewGameData(context)?.apply {
        put("mode", modes.indexOf(mode).toString())
        put("subcaption", if (androidOnly) "$mode • Android only" else mode)
        when (id) {
            "tictactoe" -> put("map", "0".repeat(if (mode == "Ultimate") 81 else 9))
            "rps" -> {
                put("round", "1")
                put("score1", "0")
                put("score2", "0")
            }
            "codecracker" -> {
                put("code1", "")
                put("code2", "")
                put("guesses1", "")
                put("guesses2", "")
            }
            "bocce" -> {
                put("map", Bocce.encode(Bocce.rack(1)))
                put("score1", "0")
                put("score2", "0")
                put("replay", "")
            }
            "memorymatch" -> {
                put("deck", "")
                put("owners", "")
            }
        }
        put("move", "")
    }
}
