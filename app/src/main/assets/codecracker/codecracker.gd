extends "res://global/duel.gd"

const MODES := ["Classic", "Hard", "Auto 4", "Auto 5"]
const DOT_COLORS := [Color("ff6675"), Color("ffad47"), Color("ffe36a"), Color("43d6ad"), Color("64baff"), Color("bc99ff")]
const MINT := Color("54e4c1")
const HISTORY_ROWS := 4
const RESULT_HOLD_TIME := 5.0

var code_length: int = 4
var secrets: Array = ["", ""]
var guesses: Array = ["", ""]
var is_choosing_code: bool = true
var entry: String = ""
var history_page: int = 0
var game_result: int = 0
var dot_pop: float = 1.0
var dot_tween: Tween
## 0 shows your board, with their guesses at your code. 1 shows theirs, where you guess.
var board_view: float = 0.0
## The board holding the newest guess, how many of its dots are down, and how far its clue has popped in.
var guess_board: int = 1
var placed_dots: float = 0.0
var clue_progress: float = 1.0
var is_holding_result: bool = false
var codes_revealed: bool = false
var board_clip := Control.new()
var board_nodes: Array = [Node2D.new(), Node2D.new()]

func _on_game_ready() -> void:
	board_clip.clip_contents = true
	board_clip.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(board_clip)
	move_child(board_clip, 0)
	for side in 2:
		board_clip.add_child(board_nodes[side])
		board_nodes[side].draw.connect(_draw_board.bind(side))
	super()

func _update_layout() -> void:
	super()
	board_clip.position = Vector2(board_rect.position.x - 6 if is_landscape else 0, board_rect.position.y - 6)
	board_clip.size = Vector2(board_rect.size.x + 12 if is_landscape else size.x, board_rect.size.y + 12)
	for board in board_nodes:
		board.scale = board_rect.size / 560.0
	_set_board_view(board_view)
	if not is_landscape:
		sent_label.position = Vector2(board_center.x, send_button_home.y - 46) - sent_label.size / 2

func _set_board_view(value: float) -> void:
	board_view = value
	for side in 2:
		board_nodes[side].position = Vector2(board_rect.position.x - board_clip.position.x + (side - board_view) * board_clip.size.x, 6)

func _get_music_stream() -> AudioStream:
	return _load_audio("codecracker.wav")

func _get_modes() -> Array:
	return MODES

func _get_rules_title() -> String:
	return "Code Cracker"

func _get_rules_text() -> String:
	return "Classic uses four dots and Hard uses five. Pick a secret from six colors, or tap Shuffle. Repeats are allowed. Auto modes pick both codes for you.\n\nGuess your opponent's code. The green ✓ counts colors in the right spot. The yellow – counts correct colors in the wrong spot. Each dot counts once. Tap a filled slot to remove it.\n\nEach turn starts on your board, where you watch their guess. Then their board slides in for your turn.\n\nThe fewest guesses wins. Both players get the same number of tries. Solve on the same turn number to draw."

static func _get_clue(code: String, guess: String) -> Vector2i:
	var exact := 0
	var total := 0
	for i in code.length():
		exact += int(code[i] == guess[i])
	for color in "123456":
		total += mini(code.count(color), guess.count(color))
	return Vector2i(exact, total - exact)

static func _is_valid_code(value: String) -> bool:
	for c in value:
		if c not in "123456":
			return false
	return true

func _create_random_code() -> String:
	var code := ""
	for i in code_length:
		code += str(randi_range(1, 6))
	return code

func _get_winner(first: String, second: String) -> int:
	if first.is_empty() or first.length() != second.length():
		return 0
	var a: bool = first.right(code_length) == secrets[1]
	var b: bool = second.right(code_length) == secrets[0]
	return (3 if b else 1) if a else (2 if b else 0)

func _load_turn() -> bool:
	if game_data.get("mode") not in ["0", "1", "2", "3"]:
		return false
	var mode := int(game_data.mode)
	var num := int(game_data.num)
	var auto := mode >= 2
	code_length = 4 + mode % 2
	if num < 1 or int(game_data.player) != 1 + num % 2:
		return false
	var turns := maxi(0, num - (1 if auto else 3))
	for i in 2:
		var code := str(game_data.get("code%d" % (i + 1), ""))
		var history := str(game_data.get("guesses%d" % (i + 1), ""))
		var need_code := num > (1 if auto else i + 1)
		if code.length() != (code_length if need_code else 0) or not _is_valid_code(code):
			return false
		if history.length() != floori((turns + 1 - i) / 2.0) * code_length or not _is_valid_code(history):
			return false
		secrets[i] = code
		guesses[i] = history
	is_choosing_code = not auto and num <= 2
	history_page = 0
	entry = str(saved_progress.get("entry", ""))
	if not _is_valid_code(entry) or entry.length() > code_length:
		entry = ""
	if auto and num == 1 and is_my_turn:
		for i in 2:
			var key := "auto%d" % i
			var code := str(saved_progress.get(key, ""))
			secrets[i] = code if code.length() == code_length and _is_valid_code(code) else _create_random_code()
			saved_progress[key] = secrets[i]
		save_turn_progress(saved_progress)
	game_result = _get_winner(guesses[0], guesses[1])
	if game_data.has("winner") != (game_result != 0):
		return false
	if game_result:
		is_my_turn = false
	_play_turn(turns > 0)
	_update_status()
	return true

## Shows the newest guess on the board it was made on, then moves to the board for whoever is next.
func _play_turn(guessed: bool) -> void:
	var mine: bool = game_data.sender == my_uuid
	var just_sent := mine and not pending_data.is_empty()
	guess_board = int(int(game_data.player) == player)
	placed_dots = code_length
	clue_progress = 1
	is_holding_result = false
	codes_revealed = false
	if is_choosing_code or (not guessed and not is_my_turn):
		_set_board_view(0)
		return
	turn_tween = create_tween()
	animation_progress = 0
	var replay := guessed and not just_sent
	if guessed:
		_set_board_view(guess_board)
		clue_progress = 0
		if replay:
			placed_dots = 0
			turn_tween.tween_interval(0.4)
			for i in code_length:
				turn_tween.tween_callback(_play_sound.bind("code_place.wav"))
				turn_tween.tween_method(_set_placed_dots, float(i), i + 1.0, 0.3)
				turn_tween.tween_interval(0.12)
		turn_tween.tween_interval(0.25)
		turn_tween.tween_callback(_play_sound.bind("code_clue.wav"))
		turn_tween.tween_method(_set_clue_progress, 0.0, 1.0, 0.35)
	else:
		_set_board_view(0)
	if game_result:
		turn_tween.tween_interval(1.0)
		if replay and guess_board == 0 and not spectator_mode:
			_slide_to_board(1)
		turn_tween.tween_callback(func():
			animation_progress = 1
			codes_revealed = true)
		turn_tween.tween_callback(_show_result.bind(game_result))
	elif is_my_turn:
		turn_tween.tween_interval(1.4 if guessed else 0.5)
		_slide_to_board(1)
		turn_tween.tween_callback(func():
			animation_progress = 1
			_update_status())
	elif mine and guessed:
		is_holding_result = true
		turn_tween.tween_interval(RESULT_HOLD_TIME)
		_slide_to_board(0)
		turn_tween.tween_callback(func():
			is_holding_result = false
			animation_progress = 1
			_show_waiting())
	else:
		turn_tween.tween_callback(func(): animation_progress = 1)

func _slide_to_board(to: int) -> void:
	turn_tween.tween_callback(_play_sound.bind("code_slide.wav"))
	turn_tween.tween_method(_set_board_view, 1.0 - to, float(to), 0.55).set_trans(Tween.TRANS_CUBIC).set_ease(Tween.EASE_IN_OUT)

func _set_placed_dots(value: float) -> void:
	placed_dots = value
	board_nodes[guess_board].queue_redraw()

func _set_clue_progress(value: float) -> void:
	clue_progress = value
	board_nodes[guess_board].queue_redraw()

# Keeps "Waiting for opponent" off the board while you read your clue.
func _show_waiting() -> void:
	if not is_holding_result:
		super()

func _build_updates() -> Dictionary:
	if entry.length() != code_length or not _is_valid_code(entry) or game_result:
		return {}
	if is_choosing_code:
		return {"code%d" % player:entry}
	var history: String = guesses[player - 1] + entry
	var out := {"guesses%d" % player:history, "move":entry}
	if int(game_data.num) == 1:
		out.code1 = secrets[0]
		out.code2 = secrets[1]
	if player == 2:
		var won := _get_winner(guesses[0], history)
		if won:
			out.winner = my_uuid + ("|0" if won == 3 else ("|1" if won == player else "|-1"))
	return out

func _update_status() -> void:
	status_text = ""
	detail_text = ""
	if is_my_turn and animation_progress >= 1:
		status_text = "Choose your secret" if is_choosing_code else "Crack their code"
		detail_text = "Repeats allowed   ·   Tap a dot to undo"
		if not is_choosing_code and player == 2 and guesses[0].ends_with(secrets[1]):
			status_text = "Solve now to tie!"
		elif entry.length() == code_length:
			detail_text = "Send to lock in your code" if is_choosing_code else "Send to check your guess"
	elif not is_my_turn and not game_result:
		_show_waiting()
	_update_send_button("Send", animation_progress >= 1 and entry.length() == code_length)

func _on_board_tapped(at: Vector2) -> void:
	if not is_my_turn or animation_progress < 1 or is_sending:
		return
	var p := (at - board_rect.position) * 560.0 / board_rect.size.x
	var before := entry
	if p.y >= 466 and p.y <= 560 and p.x >= 4 and p.x < 556 and entry.length() < code_length:
		entry += str(1 + floori((p.x - 4) / 92.0))
		_play_sound("code_place.wav")
	elif p.y >= 340 and p.y < 450:
		for i in entry.length():
			if absf(p.x - _get_slot_x(i)) < 40:
				entry = entry.erase(i, 1)
				break
	elif is_choosing_code and Rect2(150, 236, 260, 76).has_point(p):
		entry = _create_random_code()
	elif not is_choosing_code and p.y >= 0 and p.y < 70:
		var pages := ceili(guesses[player - 1].length() / float(code_length * HISTORY_ROWS))
		if p.x < 90 and history_page + 1 < pages:
			history_page += 1
		elif p.x > 285 and p.x < 365 and history_page > 0:
			history_page -= 1
		queue_redraw()
	if entry == before:
		return
	saved_progress.entry = entry
	save_turn_progress(saved_progress)
	if dot_tween:
		dot_tween.kill()
	dot_pop = 0
	dot_tween = create_tween()
	dot_tween.tween_method(func(t: float):
		dot_pop = t
		queue_redraw(), 0.0, 1.0, 0.22).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
	_update_status()

func _get_slot_x(i: int) -> float:
	return 280 + (i - (code_length - 1) * 0.5) * 84

func _draw_dot(c: CanvasItem, pos: Vector2, radius: float, value: int) -> void:
	if radius < 1:
		return
	c.draw_circle(pos + Vector2(0, radius * 0.1), radius, NAVY, true, -1, true)
	c.draw_circle(pos, radius, DOT_COLORS[value - 1], true, -1, true)
	c.draw_circle(pos - Vector2(0.40, 0.49) * radius, 0.15 * radius, Color(1, 1, 1, 0.65), true, -1, true)
	_draw_label(pos, str(value), int(radius * 0.96), NAVY, radius * 1.7, true, c)

func _draw_history(c: CanvasItem, side: int, ink: Color) -> void:
	var who := player if side else 3 - player
	var history: String = guesses[who - 1]
	var count := floori(history.length() / float(code_length))
	var from := history_page if side else 0
	var start := maxi(0, count - (from + 1) * HISTORY_ROWS)
	for i in range(start, count - from * HISTORY_ROWS):
		var guess := history.substr(i * code_length, code_length)
		var clue := _get_clue(secrets[2 - who], guess)
		var newest := i == count - 1 and side == guess_board
		var down := placed_dots if newest else float(code_length)
		var shown := clue_progress if newest else 1.0
		var y := 110.0 + (i - start) * 58
		_draw_card(Rect2(16, y - 26, 528, 52), Color(ink, 0.17 if newest and clue_progress < 1 else 0.07), 14, Color.TRANSPARENT, 0, c)
		_draw_label(Vector2(49, y), str(i + 1), 20, ink, 50, false, c)
		for j in code_length:
			var t := clampf(down - j, 0, 1)
			_draw_dot(c, Vector2(108 + j * 52, y - 1 - (1 - t) * 24), 21 * (t + 0.3 * sin(PI * t)), int(guess[j]))
		if shown > 0:
			var height := int(25 + 10 * sin(PI * shown))
			_draw_label(Vector2(410, y), str(clue.x), height, Color(MINT, shown), 56, true, c)
			_draw_label(Vector2(497, y), str(clue.y), height, Color(GOLD, shown), 56, true, c)
	if not count:
		_draw_label(Vector2(280, 190), "No guesses yet", 29, ink, 470, true, c)
	_draw_label(Vector2(196, 43), "P%d GUESSES" % who if spectator_mode else ("YOUR GUESSES" if side else "THEIR GUESSES"), 22, ink, 217, true, c)
	c.draw_polyline(PackedVector2Array([Vector2(398, 43), Vector2(407, 52), Vector2(423, 33)]), MINT, 6, true)
	c.draw_line(Vector2(485, 43), Vector2(509, 43), GOLD, 6, true)
	if start > 0 and side:
		_draw_label(Vector2(46, 43), "‹", 40, ink, 60, true, c)
	if from > 0:
		_draw_label(Vector2(323, 43), "›", 40, ink, 60, true, c)

func _draw_board(side: int) -> void:
	var c: Node2D = board_nodes[side]
	var ink := Color("f0fffc") if dark_mode else NAVY
	_draw_card(Rect2(0, 0, 560, 326), Color("182d4a") if dark_mode else Color("203a59"), 32, Color("315579"), 3, c)
	var picking := is_choosing_code and side == 0
	if picking:
		c.draw_arc(Vector2(280, 110), 57, PI, TAU, 64, Color("bad6eb"), 22, true)
		_draw_card(Rect2(194, 102, 172, 104), MINT, 23, Color.TRANSPARENT, 0, c)
		c.draw_circle(Vector2(280, 144), 18, NAVY, true, -1, true)
		c.draw_line(Vector2(280, 144), Vector2(280, 177), NAVY, 15, true)
		for x in [62, 118, 442, 498]:
			c.draw_circle(Vector2(x, 156), 9, Color("6289a5"), true, -1, true)
		if is_my_turn:
			_draw_card(Rect2(172, 244, 216, 56), Color("365572"), 22, Color("6996ad"), 2, c)
			_draw_label(Vector2(280, 272), "Shuffle", 26, Color.WHITE, 180, true, c)
		else:
			_draw_label(Vector2(280, 270), "Secret code", 24, Color.WHITE, 500, false, c)
	else:
		_draw_history(c, side, Color("edfaff"))
	_draw_card(Rect2(0, 345, 560, 101), Color("223754") if dark_mode else Color.WHITE, 27, Color.TRANSPARENT, 0, c)
	var typing := (is_my_turn or is_sending) and (picking or side == 1)
	var owner_seat := 3 - player if side else player
	var row := ""
	if is_holding_result and side == 1:
		row = guesses[player - 1].right(code_length)
	elif typing:
		row = entry
	elif codes_revealed or (side == 0 and not spectator_mode):
		row = secrets[owner_seat - 1]
	for i in code_length:
		var pos := Vector2(_get_slot_x(i), 394)
		c.draw_circle(pos, 34, Color(ink, 0.12), true, -1, true)
		if i < row.length():
			_draw_dot(c, pos, 33 * (dot_pop if typing and i == row.length() - 1 else 1.0), int(row[i]))
		elif i == row.length() and typing and is_my_turn and animation_progress >= 1:
			c.draw_arc(pos, 34, 0, TAU, 56, BLUE, 4, true)
	if typing or (side == 1 and not codes_revealed):
		for i in 6:
			_draw_dot(c, Vector2(50 + 92 * i, 511), 38, i + 1)
	elif not row.is_empty():
		_draw_label(Vector2(280, 489), "Player %d’s code" % owner_seat if spectator_mode else ("Their code" if side else "Your code"), 26, ink, 460, true, c)

func _draw() -> void:
	if not is_node_ready():
		return
	var ink := Color("f0fffc") if dark_mode else NAVY
	draw_rect(Rect2(Vector2.ZERO, size), Color("0e1d32") if dark_mode else Color("d9f4ed"))
	var badges := []
	for h in guesses:
		var count := floori(h.length() / float(code_length))
		badges.append(str(count) + (" try" if count == 1 else " tries"))
	_draw_header("", badges, ink)
	for board in board_nodes:
		board.queue_redraw()
