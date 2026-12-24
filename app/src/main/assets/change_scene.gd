extends Node

var games = {
	"tictactoe": "res://tictactoe/tictactoe.tscn",
	"codecracker": "res://codecracker/codecracker.tscn",
	"memorymatch": "res://memorymatch/memorymatch.tscn",
	"rps": "res://rps/rps.tscn",
	"checkers": "res://checkers/checkers.tscn",
	"chess": "res://chess/chess.tscn",
	"connect": "res://connect/connect.tscn",
	"basketball": "res://basketball/basketball.tscn",
	"sea": "res://battleship/battleship.tscn",
	"darts": "res://darts/DartsScene.tscn",
	"beer": "res://pong/cuppong.tscn",
	"archery": "res://archery/archery.tscn",
}

func _ready() -> void:
	var appPlugin := Engine.get_singleton("AppPlugin") if Engine.has_singleton("AppPlugin") else null
	if appPlugin:
		appPlugin.connect("switch_game", func(game: String):
			get_tree().call_deferred("change_scene_to_file", games[game])
		)
