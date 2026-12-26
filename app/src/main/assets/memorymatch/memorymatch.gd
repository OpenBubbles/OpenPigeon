extends "res://global/duel.gd"

const MODES := ["4 × 3", "4 × 4", "6 × 4"]
const GRID_SIZES := [Vector2i(4, 3), Vector2i(4, 4), Vector2i(6, 4)]
const CARD_IDS := "ABCDEFGHIJKLMNOPQRSTUVWX"
const CARD_COLORS := [Color("ffb321"), Color("ff617f"), Color("5d92fa"), Color("a76cee"), Color("ff874d"), Color("26bf97"), Color("ec637f"), Color("6b79d9"), Color("e69227"), Color("43b8d5"), Color("ed6656"), Color("35b192")]

var grid_size := Vector2i(4, 3)
var deck: String = ""
var owners: String = ""
var turn_start_owners: String = ""
var turn_moves: String = ""
var turn_missed: bool = false
var card_flips: Dictionary = {}
var collect_progress: float = 0.0
var point_progress: float = 0.0
var moving_player: int = 1
var game_result: int = 0

func _get_modes() -> Array:
	return MODES

func _get_music_stream() -> AudioStream:
	return _load_audio("memorymatch.wav")

func _get_rules_title() -> String:
	return "Memory Match"

func _get_rules_text() -> String:
	return "Turn over two cards. Find a pair to collect a point and keep playing. If they differ, the cards flip back and your turn is sent for you.\n\nThe last pair ends the game and sends the result. Most pairs wins."

func _create_deck(n: int) -> String:
	var cards := (CARD_IDS.left(n) + CARD_IDS.left(n)).split("")
	var shuffled := Array(cards)
	shuffled.shuffle()
	return "".join(shuffled)

func _get_pair_index(i: int) -> int:
	return CARD_IDS.find(deck[i])

func _apply_moves(start: String, moves: String, who: int) -> String:
	if moves.length() % 2 or moves.length() > deck.length():
		return ""
	var after := start
	for j in range(0, moves.length(), 2):
		var a := CARD_IDS.find(moves[j])
		var b := CARD_IDS.find(moves[j + 1])
		if a == b or mini(a, b) < 0 or maxi(a, b) >= deck.length():
			return ""
		var left := _get_pair_index(a)
		var right := _get_pair_index(b)
		if after[left] != "0" or after[right] != "0":
			return ""
		if left != right:
			return after if j == moves.length() - 2 else ""
		after[left] = str(who)
	return after

func _is_miss(moves: String) -> bool:
	return not moves.is_empty() and deck[CARD_IDS.find(moves[-1])] != deck[CARD_IDS.find(moves[-2])]

func _get_winner() -> int:
	var a := owners.count("1")
	var b := owners.count("2")
	return 3 if a == b else (1 if a > b else 2)

func _load_turn() -> bool:
	if game_data.get("mode") not in ["0", "1", "2"]:
		return false
	grid_size = GRID_SIZES[int(game_data.mode)]
	var count := grid_size.x * grid_size.y
	var n := floori(count / 2.0)
	var num := int(game_data.num)
	if num < 1 or int(game_data.player) != 1 + num % 2:
		return false
	var moves := str(game_data.get("move", ""))
	deck = str(game_data.get("deck", ""))
	owners = str(game_data.get("owners", ""))
	game_result = 0
	selected = -1
	turn_missed = false
	turn_moves = ""
	card_flips.clear()
	collect_progress = 0
	point_progress = 0
	if num == 1:
		if not moves.is_empty() or not deck.is_empty() or not owners.is_empty():
			return false
		deck = str(saved_progress.get("deck", ""))
		if deck.is_empty():
			deck = _create_deck(n)
		owners = "0".repeat(n)
	elif moves.is_empty():
		return false
	if deck.length() != count or owners.length() != n:
		return false
	for i in n:
		if deck.count(CARD_IDS[i]) != 2 or owners[i] not in "012":
			return false
	var after := _apply_moves(owners, moves, int(game_data.player))
	if after.is_empty() or game_data.has("winner") != ("0" not in after):
		return false
	if num > 1 and "0" in after and not _is_miss(moves):
		return false
	turn_start_owners = after
	if not moves.is_empty() and (game_data.sender != my_uuid or game_data.has("winner")) and saved_progress.is_empty():
		_animate_moves(moves, int(game_data.player), false)
		return true
	owners = after
	if is_my_turn:
		turn_moves = str(saved_progress.get("trail", ""))
		owners = _apply_moves(turn_start_owners, turn_moves, player)
		if owners.is_empty():
			return false
		turn_missed = _is_miss(turn_moves)
		selected = int(saved_progress.get("pick", -1))
		if selected >= 0 and (selected >= count or owners[_get_pair_index(selected)] != "0" or turn_missed):
			return false
		if selected >= 0:
			card_flips[selected] = 1.0
		if "0" not in owners:
			_finish_animation(true)
			return true
		_save_progress()
	_update_status()
	if is_my_turn and turn_missed:
		_send_after_delay()
	return true

func _save_progress() -> void:
	save_turn_progress({"deck":deck, "pick":str(selected), "trail":turn_moves})

func _update_status() -> void:
	status_text = ""
	detail_text = ""
	if animation_progress >= 1 and not game_result:
		if is_my_turn:
			detail_text = "" if turn_missed else "Collect a pair to go again"
			if turn_missed:
				status_text = "No match"
			elif selected >= 0:
				status_text = "Find its match"
			elif turn_moves.is_empty():
				status_text = "Pick a card"
			else:
				status_text = "A match! Pick again"
		else:
			_show_waiting()

func _build_updates() -> Dictionary:
	if game_result == 0 and not turn_missed or turn_moves.is_empty():
		return {}
	var out := {"deck":deck, "owners":turn_start_owners, "move":turn_moves}
	if game_result:
		out.winner = my_uuid + ("|0" if game_result == 3 else ("|1" if game_result == player else "|-1"))
	return out

func _get_card_rect(i: int) -> Rect2:
	var step := board_rect.size / Vector2(grid_size)
	var cell := Vector2(i % grid_size.x, floori(i / float(grid_size.x)))
	return Rect2(board_rect.position + step*cell, step).grow(-step.x * 0.045)

func _on_board_tapped(at: Vector2) -> void:
	if turn_missed or game_result:
		return
	for i in deck.length():
		if i == selected or owners[_get_pair_index(i)] != "0" or not _get_card_rect(i).has_point(at):
			continue
		if selected < 0:
			moving_player = player
			selected = i
			_save_progress()
			animation_progress = 0
			turn_tween = create_tween()
			_animate_flip(i, true)
			turn_tween.tween_callback(_finish_animation.bind(true))
		else:
			var pair := CARD_IDS[selected] + CARD_IDS[i]
			turn_moves += pair
			selected = -1
			_save_progress()
			_animate_moves(pair, player, true)
		return

func _animate_flip(i: int, up: bool, parallel := false) -> void:
	if not parallel:
		turn_tween.tween_callback(_play_sound.bind("memory_flip.wav"))
	else:
		turn_tween.parallel()
	turn_tween.tween_method(func(t: float):
		card_flips[i] = t
		queue_redraw(), 0.0 if up else 1.0, 1.0 if up else 0.0, 0.27)

func _animate_moves(moves: String, who: int, local: bool) -> void:
	animation_progress = 0
	moving_player = who
	_update_status()
	turn_tween = create_tween()
	for j in range(0, moves.length(), 2):
		var a := CARD_IDS.find(moves[j])
		var b := CARD_IDS.find(moves[j + 1])
		if not local:
			turn_tween.tween_interval(0.2)
			_animate_flip(a, true)
			turn_tween.tween_interval(0.18)
		_animate_flip(b, true)
		turn_tween.tween_interval(0.48)
		if deck[a] == deck[b]:
			turn_tween.tween_callback(_play_sound.bind("memory_match.wav"))
			turn_tween.tween_method(func(t: float):
				collect_progress = t
				queue_redraw(), 0.0, 1.0, 0.58).set_trans(Tween.TRANS_QUAD).set_ease(Tween.EASE_IN_OUT)
			turn_tween.tween_callback(_collect_pair.bind(a))
			turn_tween.tween_method(func(t: float):
				point_progress = t
				queue_redraw(), 0.0, 1.0, 0.54)
		else:
			turn_tween.tween_callback(_play_sound.bind("memory_miss.wav"))
			_animate_flip(a, false)
			_animate_flip(b, false, true)
			turn_tween.tween_callback(func(): card_flips.clear())
	turn_tween.tween_callback(_finish_animation.bind(local))

func _collect_pair(i: int) -> void:
	owners[_get_pair_index(i)] = str(moving_player)
	collect_progress = 0
	point_progress = 0
	card_flips.clear()
	queue_redraw()

func _finish_animation(local: bool) -> void:
	animation_progress = 1
	if "0" not in owners:
		game_result = _get_winner()
		_show_result(game_result)
		if local and is_my_turn:
			_send_after_delay()
		return
	if local:
		turn_missed = _is_miss(turn_moves)
		if turn_missed:
			_send_after_delay()
	elif is_my_turn:
		_save_progress()
	_update_status()

## Sends a finished turn. Waits for an open menu to close, since a turn can't be sent behind it.
func _send_after_delay() -> void:
	var turn := game_data
	await get_tree().create_timer(0.68).timeout
	while is_inside_tree() and is_same(game_data, turn) and not game_ended and (_settings_open or _rules_open):
		await get_tree().process_frame
	if is_inside_tree() and is_same(game_data, turn) and is_my_turn and (turn_missed or game_ended):
		_on_send_pressed()

func _draw_star(pos: Vector2, r: float, n: int, color: Color) -> void:
	var points := PackedVector2Array()
	for i in n * 2:
		points.append(pos + Vector2.UP.rotated(i * PI / n) * r * (0.49 if i % 2 else 1.0))
	draw_colored_polygon(points, color)

func _draw_icon(k: int) -> void:
	var c: Color = CARD_COLORS[k]
	var o := Vector2.ZERO
	match k:
		0: _draw_star(o, 39, 5, c)
		1:
			for x in [-14, 14]:
				draw_circle(Vector2(x, -10), 19, c, true, -1, true)
			draw_colored_polygon(PackedVector2Array([Vector2(-31, -1), Vector2(31, -1), Vector2(0, 34)]), c)
		2:
			draw_colored_polygon(PackedVector2Array([Vector2(-36, -10), Vector2(-20, -27), Vector2(20, -27), Vector2(36, -10), Vector2(0, 34)]), c)
			draw_line(Vector2(-31, -9), Vector2(31, -9), Color.WHITE, 3, true)
			draw_line(Vector2(-12, -8), Vector2(0, 29), Color.WHITE, 3, true)
		3:
			draw_circle(o, 33, c, true, -1, true)
			draw_circle(Vector2(15, -12), 28, PAPER, true, -1, true)
			_draw_star(Vector2(16, -10), 14, 4, GOLD)
		4:
			_draw_star(o, 40, 10, c)
			draw_circle(o, 23, GOLD, true, -1, true)
		5:
			draw_circle(o, 31, c, true, -1, true)
			draw_arc(o, 16, 0, TAU, 40, PAPER, 8, true)
		6:
			for i in 6:
				draw_circle(Vector2.UP.rotated(i * TAU / 6) * 21, 14, c, true, -1, true)
			draw_circle(o, 13, GOLD, true, -1, true)
		7:
			draw_circle(o, 26, c, true, -1, true)
			draw_line(Vector2(-36, 15), Vector2(36, -15), Color("ef9d47"), 9, true)
		8:
			draw_colored_polygon(PackedVector2Array([Vector2(4, -38), Vector2(-29, 5), Vector2(-5, 5), Vector2(-11, 38), Vector2(30, -8), Vector2(6, -8), Vector2(15, -38)]), c)
		9:
			for x in [-19, 19]:
				for y in [-12, 12]:
					draw_circle(Vector2(x, y), 17, c, true, -1, true)
			draw_line(Vector2(0, -23), Vector2(0, 23), NAVY, 9, true)
		10:
			for x in [-17, 17]:
				draw_line(Vector2(x, 11), Vector2(5, -28), Color("259973"), 6, true)
				draw_circle(Vector2(x, 12), 16, c, true, -1, true)
		11:
			_draw_star(o, 38, 4, c)
			draw_circle(o, 9, PAPER, true, -1, true)

func _draw_tile(i: int, highlight: Color) -> void:
	var rect := _get_card_rect(i)
	var pos := rect.get_center()
	var flip := float(card_flips.get(i, 0))
	var moving := collect_progress > 0 and card_flips.has(i)
	var angle := 0.0
	var scale_factor := 1.0
	if moving:
		var target: Vector2 = avatar_centers[int(moving_player != player)]
		var side := -1 if i == card_flips.keys()[0] else 1
		pos = pos.lerp(target, collect_progress) + Vector2(side * 49, -64) * sin(PI * collect_progress)
		scale_factor = 1 - 0.88 * collect_progress
		angle = side * collect_progress * 0.4
	var size_px := rect.size
	draw_set_transform(pos, angle, Vector2(maxf(0.012, absf(cos(PI * flip))), 1) * scale_factor)
	var box := Rect2(-size_px / 2, size_px)
	_draw_card(box, Color("172349"), 15)
	box.position.y -= 5
	var face := flip >= 0.5
	var r := minf(size_px.x, size_px.y)
	_draw_card(box, PAPER if face else Color("6353cf"), 15, highlight if face else Color("9a96ff"), 4)
	draw_set_transform(pos - Vector2(0, 5), angle, Vector2(maxf(0.012, absf(cos(PI * flip))), 1) * scale_factor * r / 96)
	if face:
		_draw_icon(_get_pair_index(i))
	else:
		_draw_star(Vector2.ZERO, 31, 4, Color("b5caff"))
		_draw_star(Vector2.ZERO, 17, 4, Color("eef6ff"))
		for v in [-1, 1]:
			draw_circle(Vector2(30, 30) * v, 3, Color("b5caff"), true, -1, true)
	draw_set_transform(Vector2.ZERO)

## The spot a card leaves on the table, marked with the color of whoever won it.
func _draw_empty_slot(i: int, claimed: int) -> void:
	var rect := _get_card_rect(i)
	_draw_card(rect.grow(-3), Color(0, 0, 0, 0.17), 14, Color(0, 0, 0, 0.12), 2)
	if claimed:
		var r := minf(rect.size.x, rect.size.y)
		draw_circle(rect.get_center(), r * 0.27, Color(PLAYER_COLORS[claimed], 0.9), true, -1, true)
		_draw_star(rect.get_center(), r * 0.17, 5, PAPER)

func _draw() -> void:
	if not is_node_ready():
		return
	var ink := PAPER if dark_mode else NAVY
	draw_rect(Rect2(Vector2.ZERO, size), Color("161939") if dark_mode else Color("fff0df"))
	_draw_header("", [owners.count("1"), owners.count("2")], ink)
	if status_text == "Invalid turn" or deck.length() != grid_size.x * grid_size.y or owners.length() * 2 != deck.length():
		return
	_draw_card(Rect2(board_rect.position + Vector2(0, 7), board_rect.size).grow(20), Color(0, 0, 0, 0.22), 34)
	_draw_card(board_rect.grow(20), Color("1d5b57") if dark_mode else Color("2f9180"), 34, Color("8a5a3c") if dark_mode else Color("c98a56"), 7)
	_draw_card(board_rect.grow(8), Color.TRANSPARENT, 24, Color(1, 1, 1, 0.16), 2)
	for i in deck.length():
		var claimed := int(owners[_get_pair_index(i)])
		if claimed or card_flips.has(i):
			_draw_empty_slot(i, claimed)
		if claimed:
			continue
		if collect_progress <= 0 or not card_flips.has(i):
			_draw_tile(i, PLAYER_COLORS[moving_player] if animation_progress < 1 else PLAYER_COLORS[player])
	if collect_progress > 0:
		for i in card_flips:
			_draw_tile(i, GOLD)
	if point_progress > 0 and point_progress < 1:
		var offset := 1 if moving_player == player else -1
		var pos: Vector2 = avatar_centers[int(moving_player != player)] + Vector2(offset * 86, 40 - 62 * point_progress)
		_draw_label(pos + Vector2(1, 2), "+1", 34, Color(NAVY, 1 - point_progress), 80, true)
		_draw_label(pos, "+1", 34, Color(GOLD, 1 - point_progress), 80, true)
