extends "res://global/duel.gd"

@onready var preview_mark := CanvasGroup.new()
@onready var fading_mark := CanvasGroup.new()

const PAPER_TEXTURE := preload("res://dots/paper_tex.png")
const MARKER_TEXTURES := [preload("res://dots/blue_marker.png"), preload("res://dots/red_marker.png")]
const MODES := ["Classic", "Ultimate", "Vanishing"]
const BOARD_NAMES := ["top left", "top center", "top right", "middle left", "center", "middle right", "bottom left", "bottom center", "bottom right"]
const LINES := [[0, 1, 2], [3, 4, 5], [6, 7, 8], [0, 3, 6], [1, 4, 7], [2, 5, 8], [0, 4, 8], [2, 4, 6]]

var mode: int = 0
var cells: String = "000000000"
var board_winners: String = "000000000"
var move_order: String = ""
var target_board: int = -1
var last_move: int = -1
var game_result: int = 0
var winning_turn: Dictionary = {}
var win_line_progress: float = 0.0
var preview_progress: float = 1.0
var preview_tween: Tween

func _on_game_ready() -> void:
	super()
	for layer in [preview_mark, fading_mark]:
		layer.self_modulate.a = 0.75 if layer == preview_mark else 0.3
		layer.hide()
		add_child(layer)
		move_child(layer, 0)
		var pen := Node2D.new()
		layer.add_child(pen)
		pen.draw.connect(func():
			if not layer.visible:
				return
			var p := player if layer == preview_mark else int(cells[int(move_order[0])])
			_draw_mark(pen, Vector2.ZERO, layer.get_meta("radius"), p, preview_progress if layer == preview_mark else 1.0))

func _get_music_stream() -> AudioStream:
	return _load_audio("tictactoe.ogg")

func _get_modes() -> Array:
	return MODES

func _get_rules_title() -> String:
	return "Tic-Tac-Toe"

func _get_rules_text() -> String:
	return "Tap an empty square, then send your move. Tap again to cancel. Winning moves send automatically. X goes first.\n\nClassic\nMake three in a row across, down or diagonally.\n\nUltimate\nWin three small boards in a row. The square you choose decides the next board. A closed board gives your opponent free choice. Drawn boards belong to neither player.\n\nVanishing\nYour fourth mark removes your oldest one. Faded marks disappear next. A game with no winner after 60 moves is a draw."

static func _get_winner(board: String) -> int:
	for line in LINES:
		var c := board[line[0]]
		if c in ["1", "2"] and c == board[line[1]] and c == board[line[2]]:
			return int(c)
	return 0 if "0" in board else 3

static func _get_board(i: int) -> int:
	return floori(i / 27.0) * 3 + floori((i % 9) / 3.0)

static func _get_next_board(i: int) -> int:
	return floori(i / 9.0) % 3 * 3 + i % 3

static func _get_cell_index(zone: int, square: int) -> int:
	return floori(zone / 3.0) * 27 + zone % 3 * 3 + floori(square / 3.0) * 9 + square % 3

static func _get_board_winners(board: String) -> String:
	var out := ""
	for zone in 9:
		var local := ""
		for square in 9:
			local += board[_get_cell_index(zone, square)]
		out += str(_get_winner(local))
	return out

func _is_legal(i: int) -> bool:
	if i < 0 or i >= cells.length() or cells[i] != "0" or game_result != 0:
		return false
	return mode != 1 or (board_winners[_get_board(i)] == "0" and (target_board < 0 or target_board == _get_board(i)))

func _load_turn() -> bool:
	winning_turn = {}
	if preview_tween:
		preview_tween.kill()
	preview_progress = 1
	win_line_progress = 0
	mode = MODES.size() if not str(game_data.get("mode", "")).is_valid_int() else int(game_data.mode)
	if mode < 0 or mode >= MODES.size():
		mode = 0
		return false
	var n := 9 if mode == 1 else 3
	var board := str(game_data.get("map", "0".repeat(n * n)))
	if board.length() != n * n or not board.replace("0", "").replace("1", "").replace("2", "").is_empty():
		return false
	var queue := str(game_data.get("order", ""))
	if mode == 2:
		if queue.length() != n * n - board.count("0") or queue.length() > 6:
			return false
		for digit in queue:
			if digit not in "012345678" or queue.count(digit) != 1 or board[int(digit)] == "0":
				return false
	cells = board
	move_order = queue
	board_winners = _get_board_winners(cells) if mode == 1 else "000000000"
	last_move = -1
	target_board = int(game_data.get("target", -1))
	if mode == 1 and (target_board < -1 or target_board > 8):
		return false
	game_result = _get_winner(board_winners if mode == 1 else cells)
	var move := str(game_data.get("move", ""))
	if not move.is_empty():
		var parts := move.split(",")
		if parts.size() != 3 or parts[2] != game_data.get("player") or parts[2] not in ["1", "2"]:
			return false
		for coord in [parts[0], parts[1]]:
			if not coord.is_valid_int() or int(coord) < 0 or int(coord) >= n:
				return false
		var i := int(parts[0]) * n + int(parts[1])
		if not _is_legal(i):
			return false
		last_move = i
		cells = _place_mark(i, int(parts[2]))
		if mode == 2:
			move_order = (move_order + str(i)).right(6)
		if mode == 1:
			board_winners = _get_board_winners(cells)
			target_board = _get_next_board(i) if board_winners[_get_next_board(i)] == "0" else -1
		game_result = _get_winner(board_winners if mode == 1 else cells)
		if mode == 2 and not game_result and int(game_data.num) >= 61:
			game_result = 3
	elif int(game_data.num) != 1:
		return false
	if not _is_legal(selected):
		selected = -1
	if game_result:
		is_my_turn = false
	var replay: bool = last_move >= 0 and (game_data.sender != my_uuid or (game_result != 0 and pending_data.is_empty()))
	if replay or game_result:
		_play_turn(replay)
	_update_status()
	return true

func _play_turn(replay: bool) -> void:
	turn_tween = create_tween()
	if replay:
		animation_progress = 0
		if game_result and winning_turn.is_empty():
			turn_tween.tween_interval(0.35)
		if winning_turn.is_empty():
			turn_tween.tween_callback(_play_sound.bind("dots_line.wav"))
		turn_tween.tween_method(func(t: float):
			animation_progress = t
			queue_redraw(), 0.0, 1.0, 0.58 if game_result else 0.44)
	if game_result in [1, 2]:
		turn_tween.tween_interval(0.24)
		turn_tween.tween_callback(_play_sound.bind("dots_line.wav"))
		turn_tween.tween_method(func(t: float):
			win_line_progress = t
			queue_redraw(), 0.0, 1.0, 0.55)
	if game_result:
		turn_tween.tween_interval(0.5)
		turn_tween.tween_callback(_show_result.bind(game_result))
		if not winning_turn.is_empty():
			turn_tween.tween_interval(0.65)
			turn_tween.tween_callback(_on_send_pressed)
	else:
		turn_tween.tween_callback(_update_status)

func _place_mark(i: int, who: int) -> String:
	var board := cells
	if mode == 2 and move_order.length() == 6:
		board[int(move_order[0])] = "0"
	board[i] = str(who)
	return board

func _build_updates() -> Dictionary:
	if not winning_turn.is_empty():
		return winning_turn.duplicate() if game_ended else {}
	if not _is_legal(selected):
		return {}
	var n := 9 if mode == 1 else 3
	var out := {"map":cells, "move":"%d,%d,%d" % [floori(selected / float(n)), selected % n, player]}
	var after := _place_mark(selected, player)
	if mode == 1:
		out.target = str(target_board)
		after = _get_board_winners(after)
	if mode == 2:
		out.order = move_order
	var end := _get_winner(after)
	if end == 3 or (mode == 2 and not end and int(game_data.num) >= 60):
		out.winner = my_uuid + "|0"
	elif end == player:
		out.winner = my_uuid + "|1"
	return out

func _update_status() -> void:
	status_text = ""
	detail_text = ""
	if not game_result and not is_my_turn and animation_progress == 1:
		_show_waiting()
	if is_my_turn and selected >= 0 and animation_progress == 1 and _is_legal(selected):
		var out := _build_updates()
		if out.get("winner") == my_uuid + "|1":
			winning_turn = out
			if preview_tween:
				preview_tween.kill()
			last_move = selected
			cells = _place_mark(last_move, player)
			if mode == 1:
				board_winners = _get_board_winners(cells)
			selected = -1
			game_result = player
			_update_send_button("Send", false)
			_play_turn(true)
			return
	if is_my_turn and not game_result:
		status_text = "Tap a square to play" if selected < 0 else "Tap again to cancel or send your move"
		if mode == 1:
			detail_text = "Choose any open board" if target_board < 0 else "Play in the " + BOARD_NAMES[target_board] + " board"
			if selected >= 0:
				var next := _get_next_board(selected)
				detail_text = "Next board: " + (BOARD_NAMES[next] if _get_board_winners(_place_mark(selected, player))[next] == "0" else "free choice")
		if mode == 2 and move_order.length() == 6:
			detail_text = "Your faded mark will disappear"
	_update_send_button("Send", is_my_turn and selected >= 0 and animation_progress >= 1)

func _on_board_tapped(at: Vector2) -> void:
	if not board_rect.has_point(at):
		return
	var pos := (at - board_rect.position) / board_rect.size
	var n := 9 if mode == 1 else 3
	var i := floori(pos.y * n) * n + floori(pos.x * n)
	if mode == 1:
		var zone := Vector2i(pos * 3)
		var side := board_rect.size.x / 3
		var within := at - board_rect.position - Vector2(zone) * side - Vector2.ONE * 12
		var cell := Vector2i((within * 3 / (side - 24)).floor().clampf(0, 2))
		i = _get_cell_index(zone.y * 3 + zone.x, cell.y * 3 + cell.x)
	if _is_legal(i):
		if preview_tween:
			preview_tween.kill()
		if selected != i:
			_play_sound("dots_line.wav")
			preview_progress = 0
			preview_tween = create_tween()
			preview_tween.tween_method(func(t: float):
				preview_progress = t
				preview_mark.get_child(0).queue_redraw(), 0.0, 1.0, 0.4)
		_select(-1 if selected == i else i)

func _draw_grid(box: Rect2, ink: Color, width: float) -> void:
	for i in [1, 2]:
		var t: float = box.size.x * i / 3.0
		draw_line(box.position + Vector2(t, 0), box.position + Vector2(t, box.size.y), ink, width, true)
		draw_line(box.position + Vector2(0, t), box.position + Vector2(box.size.x, t), ink, width, true)

func _draw_stroke(canvas: CanvasItem, a: Vector2, b: Vector2, ink: Color, width: float) -> void:
	canvas.draw_line(a, b, ink, width, true)
	canvas.draw_circle(a, width / 2, ink, true, -1, true)
	canvas.draw_circle(b, width / 2, ink, true, -1, true)

func _draw_mark(canvas: CanvasItem, center: Vector2, r: float, p: int, t := 1.0) -> void:
	if t <= 0:
		return
	var ink: Color = PLAYER_COLORS[p]
	var width := maxf(3, r * 0.31)
	if p == 2:
		canvas.draw_arc(center, r, -1.4, -1.4 + TAU * t, 64, ink, width, true)
		if t < 1:
			for angle in [-1.4, -1.4 + TAU * t]:
				canvas.draw_circle(center + Vector2.from_angle(angle) * r, width / 2, ink, true, -1, true)
	else:
		for i in 2:
			if t * 2 <= i:
				break
			var v := Vector2(0.85 if not i else -0.85, 0.88) * r
			_draw_stroke(canvas, center - v, (center - v).lerp(center + v, minf(1, t * 2 - i)), ink, width)

func _draw() -> void:
	if not is_node_ready():
		return
	var ink := Color("353434")
	draw_rect(Rect2(Vector2.ZERO, size), Color("261a19") if dark_mode else Color("947972"))
	_draw_header(MODES[mode].to_upper(), ["X", "O"], Color.WHITE)
	for i in 2:
		var who := player if i == 0 else 3 - player
		var inset: float = minf(90, board_rect.position.x - avatar_centers[0].x - 47) if is_landscape else 90.0
		var center: Vector2 = avatar_centers[i] + Vector2(inset if i == 0 else -inset, 0)
		draw_texture_rect(MARKER_TEXTURES[who - 1], Rect2(center - Vector2(11, 63), Vector2(22, 126)), false)
	var sheet := board_rect.grow(27)
	var paper := StyleBoxFlat.new()
	paper.bg_color = Color.WHITE
	paper.set_corner_radius_all(2)
	paper.shadow_color = Color(0, 0, 0, 0.18)
	paper.shadow_size = 16
	draw_style_box(paper, sheet)
	draw_texture_rect(PAPER_TEXTURE, sheet, false)
	var w := board_rect.size.x / 3
	var next := -1
	if mode == 1:
		if selected >= 0 and _get_board_winners(_place_mark(selected, player))[_get_next_board(selected)] == "0":
			next = _get_next_board(selected)
		for i in 9:
			var box := Rect2(board_rect.position + Vector2(i % 3, floori(i / 3.0)) * w, Vector2.ONE * w)
			if board_winners[i] != "0" and not (animation_progress < 1 and last_move >= 0 and _get_board(last_move) == i):
				if board_winners[i] == "3":
					_draw_label(box.get_center(), "DRAW", 22, ink)
				else:
					_draw_card(box.grow(-5), Color(PLAYER_COLORS[int(board_winners[i])], 0.09), 12)
					_draw_mark(self, box.get_center(), w * 0.33, int(board_winners[i]))
			else:
				if i == target_board and is_my_turn:
					_draw_card(box.grow(-5), Color(GOLD, 0.32), 13, GOLD, 5)
				if i == next:
					_draw_card(box.grow(-9), Color(PLAYER_COLORS[3 - player], 0.07), 10, PLAYER_COLORS[3 - player], 4)
				_draw_grid(box.grow(-12), Color(ink, 0.46), 2.6)
	_draw_grid(board_rect, Color(ink, 0.84), 6)
	preview_mark.hide()
	fading_mark.hide()
	for i in cells.length():
		if mode == 1 and board_winners[_get_board(i)] != "0" and not (animation_progress < 1 and last_move >= 0 and _get_board(i) == _get_board(last_move)):
			continue
		var pos := board_rect.position + Vector2(i % 3, floori(i / 3.0)) * w + Vector2.ONE * w / 2
		var step := w
		if mode == 1:
			step = (w - 24) / 3
			pos = board_rect.position + Vector2(_get_board(i) % 3, floori(_get_board(i) / 3.0)) * w + Vector2.ONE * 12 + (Vector2(i % 3, floori(i / 9.0) % 3) + Vector2.ONE * 0.5) * step
		var temporary := i == selected and (is_my_turn or is_sending)
		var fading := mode == 2 and move_order.length() == 6 and i == int(move_order[0]) and not game_result
		if temporary or fading:
			if temporary:
				_draw_card(Rect2(pos - Vector2.ONE * step*0.45, Vector2.ONE * step*0.9), Color(PLAYER_COLORS[player], 0.15), 9)
			var layer := preview_mark if temporary else fading_mark
			layer.position = pos
			layer.set_meta("radius", step*0.31)
			layer.show()
			layer.get_child(0).queue_redraw()
		elif cells[i] != "0":
			_draw_mark(self, pos, step*0.31, int(cells[i]), animation_progress if last_move == i else 1.0)
	if game_result in [1, 2] and win_line_progress > 0:
		var board := board_winners if mode == 1 else cells
		for line in LINES:
			if board[line[0]] == str(game_result) and board[line[1]] == str(game_result) and board[line[2]] == str(game_result):
				var a := board_rect.position + (Vector2(line[0] % 3, floori(line[0] / 3.0)) + Vector2.ONE * 0.5) * w
				var b := board_rect.position + (Vector2(line[2] % 3, floori(line[2] / 3.0)) + Vector2.ONE * 0.5) * w
				var start := a.lerp(b, -0.16)
				var radius := w * (0.33 if mode == 1 else 0.31)
				_draw_stroke(self, start, start.lerp(a.lerp(b, 1.16), win_line_progress), PLAYER_COLORS[game_result], maxf(3, radius * 0.31))
				break
