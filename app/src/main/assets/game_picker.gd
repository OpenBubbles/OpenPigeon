extends Control

var games: Dictionary = {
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
	"beer": "res://pong/cuppong.scn",
	"archery": "res://archery/archery.scn",
	"reversi": "res://reversi/reversi.tscn",
	"fill": "res://fill/fill.tscn",
	"mancala": "res://mancala/mancala.tscn",
	"dots": "res://dots/dots.tscn",
	"knock": "res://knockout/knockout.tscn",
	"questions": "res://questions/questions.tscn",
	"renju": "res://gomoku/gomoku.tscn",
	"anagrams": "res://anagrams/anagrams.tscn",
	"wordbites": "res://bites/wordbites.tscn",
	"paint": "res://paintball/paintball.tscn",
	"tanks": "res://tanks/tanks_game.tscn"
}

# Called when the node enters the scene tree for the first time.
func _ready() -> void:
	if name == "GamePicker":
		var appPlugin := Engine.get_singleton("AppPlugin") if Engine.has_singleton("AppPlugin") else null
		if appPlugin:
			print("Game picker loaded..")
			get_tree().call_deferred("change_scene_to_file", games[appPlugin.getGameName()])

func _pressed() -> void:
	if name == "CheckersButton":
		get_tree().call_deferred("change_scene_to_file", games["checkers"])
	elif name == "ChessButton":
		get_tree().call_deferred("change_scene_to_file", games["chess"])
	elif name == "ConnectFourButton":
		get_tree().call_deferred("change_scene_to_file", games["connect"])
	elif name == "BasketballButton":
		get_tree().call_deferred("change_scene_to_file", games["basketball"])
	elif name == "DartsButton":
		get_tree().call_deferred("change_scene_to_file", games["darts"])
	elif name == "BeerButton":
		get_tree().call_deferred("change_scene_to_file", games["beer"])
	elif name == "ArcheryButton":
		get_tree().call_deferred("change_scene_to_file", games["archery"])
	elif name == "ReversiButton":
		get_tree().call_deferred("change_scene_to_file", games["reversi"])
	elif name == "FillerButton":
		get_tree().call_deferred("change_scene_to_file", games["fill"])
	elif name == "MancalaButton":
		get_tree().call_deferred("change_scene_to_file", games["mancala"])
	elif name == "QuestionsButton":
		get_tree().call_deferred("change_scene_to_file", games["questions"])
	elif name == "TicTacToeButton":
		get_tree().call_deferred("change_scene_to_file", games["tictactoe"])
	elif name == "RpsButton":
		get_tree().call_deferred("change_scene_to_file", games["rps"])
	elif name == "CodeCrackerButton":
		get_tree().call_deferred("change_scene_to_file", games["codecracker"])
	elif name == "MemoryMatchButton":
		get_tree().call_deferred("change_scene_to_file", games["memorymatch"])
