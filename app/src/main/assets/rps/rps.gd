extends "res://global/duel.gd"

@onready var reel_mask := Node2D.new()
@onready var reel := Node2D.new()

const MODES := ["Best of 3", "Best of 5"]
const ITEMS := ["Rock", "Paper", "Scissors"]
const ITEM_COLORS := [Color("b59aff"), Color("49dbbc"), Color("ff8069")]
const RESULT_TEXTS := ["Rock crushes scissors", "Paper covers rock", "Scissors cut paper"]
const SOUND_NAMES := ["rock", "paper", "scissors"]
const REEL_TIME := 1.65
const REVEAL_TIME := 0.85
const FADE_TIME := 0.28
const FIGHT_TIME := 1.55
const AWARD_TIME := 1.65

var phase: String = "lead"
var points_to_win: int = 2
var round_number: int = 1
var scores: Array = [0, 0]
var throws: Array = []
var round_winner: int = 0
var match_winner: int = 0
var is_local_round: bool = false
var vs_alpha: float = 1.0
var point_progress: float = 0.0
var reel_progress: float = 1.0

func _on_game_ready() -> void:
	super()
	reel_mask.clip_children = CanvasItem.CLIP_CHILDREN_ONLY
	reel_mask.hide()
	add_child(reel_mask)
	move_child(reel_mask, 0)
	reel_mask.add_child(reel)
	reel_mask.draw.connect(func(): reel_mask.draw_circle(Vector2.ZERO, board_rect.size.x * 0.17 - 3, Color.WHITE, true, -1, true))
	reel.draw.connect(_draw_reel)

func _draw_reel() -> void:
	if phase != "reveal" or reel_progress >= 1 or throws.is_empty():
		return
	var distance := (7 + int(throws[2 - player])) * reel_progress
	var first := floori(distance)
	var w := board_rect.size.x
	for i in [first, first + 1]:
		var offset := Vector2(0, (distance - i) * w * 0.31)
		if i > 0:
			_draw_item((i - 1) % 3, offset, w * 0.124, 0, 1, 0, 0, reel)
		else:
			_draw_label(offset, "?", 74, Color("849bc4"), 120, true, reel)

func _get_shown_pick() -> int:
	if spectator_mode:
		return -1
	if is_my_turn or is_sending:
		return selected
	if game_data.get("sender") == my_uuid and game_data.get("move") in ["0", "1", "2"]:
		return int(game_data.move)
	return -1

func _get_modes() -> Array:
	return MODES

func _get_rules_title() -> String:
	return "Rock Paper Scissors"

func _get_music_stream() -> AudioStream:
	return _load_audio("rps.ogg")

func _get_rules_text() -> String:
	return "Rock crushes scissors. Paper covers rock. Scissors cut paper. Ties score nothing.\n\nChoose your first throw and tap Send. If your opponent has already picked, choose your response and tap Play. Once the fight ends, pick the next throw and send it with the replay.\n\nThe first player to two or three points wins. The final result is sent automatically."

static func _get_round_winner(a: int, b: int) -> int:
	return 0 if a == b else (1 if (a - b + 3) % 3 == 1 else 2)

func _load_turn() -> bool:
	if game_data.get("mode") not in ["0", "1"]:
		return false
	for field in ["round", "score1", "score2"]:
		if game_data.has(field) and not str(game_data[field]).is_valid_int():
			return false
	points_to_win = 2 + int(game_data.mode)
	round_number = int(game_data.get("round", 1))
	scores = [int(game_data.get("score1", 0)), int(game_data.get("score2", 0))]
	var num := int(game_data.num)
	var final := game_data.has("winner")
	var move := str(game_data.get("move", ""))
	var replay := str(game_data.get("replay", ""))
	if num < 1 or round_number != maxi(1, num - 1 - int(final)) or mini(scores[0], scores[1]) < 0 or scores[0] + scores[1] > maxi(0, num - 2):
		return false
	if (num == 1 or final) and not move.is_empty() or (num > 1 and not final and move not in ["0", "1", "2"]):
		return false
	if int(game_data.player) != 1 + num % 2 or (num >= 3) != (not replay.is_empty()):
		return false
	throws = []
	is_local_round = false
	round_winner = 0
	point_progress = 0
	match_winner = 0
	vs_alpha = 1
	reel_progress = 1
	phase = "lead" if num == 1 else "answer"
	if selected not in [0, 1, 2]:
		selected = -1
	if not replay.is_empty():
		var parts := replay.split(",")
		if parts.size() != 2 or parts[0] not in ["0", "1", "2"] or parts[1] not in ["0", "1", "2"]:
			return false
		throws = [int(parts[0]), int(parts[1])]
		round_winner = _get_round_winner(throws[0], throws[1])
		if (round_winner and scores[round_winner - 1] < 1) or (not round_winner and scores[0] + scores[1] > num - 3):
			return false
	if final:
		if not round_winner or scores[round_winner - 1] != points_to_win or scores[2 - round_winner] >= points_to_win:
			return false
		if game_data.winner != game_data.sender + ("|1" if round_winner == int(game_data.player) else "|-1"):
			return false
		match_winner = round_winner
	elif maxi(scores[0], scores[1]) >= points_to_win:
		return false
	var locked := int(saved_progress.get("locked", -1))
	if is_my_turn and locked in [0, 1, 2] and phase == "answer":
		_play_round(locked, true)
	elif not throws.is_empty() and (final or game_data.sender != my_uuid) and selected < 0:
		if round_winner:
			scores[round_winner - 1] -= 1
		_animate_round(false)
	else:
		throws.clear()
		_update_status()
	return true

func _play_round(pick: int, restored := false) -> void:
	throws = [pick, int(game_data.move)] if player == 1 else [int(game_data.move), pick]
	round_winner = _get_round_winner(throws[0], throws[1])
	if not restored:
		selected = -1
		saved_progress = {"locked":str(pick), "pick":"-1"}
		save_turn_progress(saved_progress)
	if restored and saved_progress.get("played") == "1" and (not round_winner or scores[round_winner - 1] + 1 < points_to_win):
		if round_winner:
			scores[round_winner - 1] += 1
		phase = "follow"
		round_number += 1
		_update_status()
	else:
		_animate_round(true)

func _animate_round(local: bool) -> void:
	is_local_round = local
	phase = "reveal"
	selected = -1
	animation_progress = 0
	point_progress = 0
	vs_alpha = 1
	_update_status()
	reel_progress = 0
	turn_tween = create_tween()
	turn_tween.tween_method(func(t: float):
		reel_progress = t
		queue_redraw(), 0.0, 1.0, REEL_TIME).set_trans(Tween.TRANS_QUAD).set_ease(Tween.EASE_OUT)
	turn_tween.tween_interval(REVEAL_TIME)
	turn_tween.tween_method(func(a: float):
		vs_alpha = a
		queue_redraw(), 1.0, 0.0, FADE_TIME)
	turn_tween.tween_callback(func(): phase = "fight")
	turn_tween.tween_method(func(t: float):
		animation_progress = t
		queue_redraw(), 0.0, 1.0, FIGHT_TIME)
	turn_tween.parallel().tween_callback(_play_impact_sound).set_delay(FIGHT_TIME * 0.44)
	turn_tween.tween_callback(_award_point)
	turn_tween.tween_method(func(t: float):
		point_progress = t
		queue_redraw(), 0.0, 1.0, 1.05)
	turn_tween.tween_interval(AWARD_TIME - 1.05)
	turn_tween.tween_callback(_finish_round)

func _play_impact_sound() -> void:
	var a := mini(throws[0], throws[1])
	var b := maxi(throws[0], throws[1])
	_play_sound("rps_%s_%s.wav" % [SOUND_NAMES[a], SOUND_NAMES[b]])

func _award_point() -> void:
	phase = "award"
	if round_winner:
		scores[round_winner - 1] += 1
		if scores[round_winner - 1] == points_to_win:
			match_winner = round_winner
	_update_status()

func _finish_round() -> void:
	if match_winner:
		phase = "over"
		_show_result(match_winner)
		if is_local_round and is_my_turn:
			var turn := game_data.num as String
			await get_tree().create_timer(0.65).timeout
			if game_data.num == turn and phase == "over" and is_my_turn and not is_sending:
				_on_send_pressed()
		return
	if is_local_round:
		saved_progress.played = "1"
		save_turn_progress(saved_progress)
		phase = "follow"
		round_number += 1
	else:
		phase = "answer"
		throws = []
	_update_status()

func _update_status() -> void:
	status_text = ""
	detail_text = ""
	if phase == "award":
		status_text = RESULT_TEXTS[throws[round_winner - 1]] if round_winner else "Tie!"
	elif phase in ["reveal", "fight"]:
		_update_send_button("Play", false)
		return
	elif is_my_turn:
		status_text = "Choose your throw" if selected < 0 else ITEMS[selected] + " selected"
		if phase == "answer":
			detail_text = "Play against their hidden throw"
	elif not game_ended:
		_show_waiting()
	_update_send_button("Play" if phase == "answer" else "Send", is_my_turn and selected >= 0 and phase in ["lead", "answer", "follow"])

func _on_send_pressed() -> void:
	if not is_my_turn or is_sending or (not game_ended and (_settings_open or _rules_open)):
		return
	if phase == "answer" and selected in [0, 1, 2]:
		_play_round(selected)
	elif phase in ["lead", "follow", "over"]:
		super()

func _build_updates() -> Dictionary:
	if not match_winner and selected not in [0, 1, 2]:
		return {}
	var out := {
		"round": str(round_number),
		"score1": str(scores[0]),
		"score2": str(scores[1]),
		"move": "" if match_winner else str(selected),
		"replay": "" if throws.is_empty() else "%d,%d" % throws,
	}
	if match_winner:
		out.winner = my_uuid + ("|1" if match_winner == player else "|-1")
	return out

func _get_choice_rect(i: int) -> Rect2:
	var w := board_rect.size.x / 3
	return Rect2(board_rect.position + Vector2(i * w, w * 2.04) + Vector2(5, 0), Vector2(w - 10, w * 0.96))

func _on_board_tapped(at: Vector2) -> void:
	if phase not in ["lead", "answer", "follow"]:
		return
	for i in 3:
		if _get_choice_rect(i).has_point(at):
			_select(i)

func _draw_polygon(coords: Array, fill: Color, edge := 0.0, canvas: CanvasItem = self) -> void:
	var points := PackedVector2Array()
	for i in range(0, coords.size(), 2):
		points.push_back(Vector2(coords[i], coords[i + 1]))
	canvas.draw_colored_polygon(points, fill)
	if edge > 0:
		points.push_back(points[0])
		canvas.draw_polyline(points, NAVY, edge, true)

func _draw_item(kind: int, at: Vector2, radius: float, angle := 0.0, squash := 1.0, cut := 0.0, fold := 0.0, canvas: CanvasItem = self) -> void:
	canvas.draw_set_transform(at, angle, Vector2(1, squash) * radius / 64.0)
	match kind:
		0:
			_draw_polygon([-60, 15, -43, -28, -13, -50, 32, -42, 56, -13, 60, 26, 28, 49, -28, 46], Color("7561b4"), 7, canvas)
			_draw_polygon([-57, 14, -40, -27, -16, -46, -24, 1], Color("cbbfff"), 0, canvas)
			_draw_polygon([-16, -46, 30, -39, 52, -13, 6, -10, -24, 1], Color("a690f0"), 0, canvas)
			_draw_polygon([-24, 1, 6, -10, 26, 20, -28, 42], Color("907ae0"), 0, canvas)
			_draw_polygon([-57, 14, -24, 1, -28, 42], Color("a994f4"), 0, canvas)
			_draw_polygon([26, 20, 57, 24, 28, 46, -28, 42], Color("544894"), 0, canvas)
			canvas.draw_line(Vector2(-33, -23), Vector2(-17, -34), PAPER, 5, true)
		1:
			var split := cut * 30
			for side in [-1, 1]:
				canvas.draw_set_transform(at + Vector2(side * split, side * split * 0.4) * radius / 64, angle + side * cut * 0.45, Vector2(1, squash) * radius / 64)
				if side == -1:
					_draw_polygon([-43, -55, 0, -55, 0, 56, -43, 56], Color("fffbed"), 0, canvas)
					canvas.draw_polyline(PackedVector2Array([Vector2(0, -55), Vector2(-43, -55), Vector2(-43, 56), Vector2(0, 56)]), NAVY, 6, true)
				else:
					_draw_polygon([0, -55, 15, -55, 43, -27, 43, 56, 0, 56], Color("fffbed"), 0, canvas)
					_draw_polygon([15, -55, 43, -27, 15, -27], ITEM_COLORS[1], 0, canvas)
					canvas.draw_polyline(PackedVector2Array([Vector2(15, -55), Vector2(15, -27), Vector2(43, -27)]), NAVY, 4, true)
					canvas.draw_polyline(PackedVector2Array([Vector2(0, -55), Vector2(15, -55), Vector2(43, -27), Vector2(43, 56), Vector2(0, 56)]), NAVY, 6, true)
				for y in [-10, 7, 24]:
					canvas.draw_line(Vector2(0, y), Vector2(side * 29, y), Color("23ad9e"), 4, true)
				if fold > 0:
					var x: float = side * 43
					_draw_polygon([x, -51 if side < 0 else -27, x, 53, x * (1 - fold), 31, x * (1 - fold), -25], ITEM_COLORS[1], 3, canvas)
		2:
			for side in [-1, 1]:
				var axis: float = angle + side * (0.42 - 0.36 * cut)
				var basis := Vector2(side, squash) * radius / 64
				canvas.draw_set_transform(at, axis, basis)
				_draw_polygon([-7, 6, -7, -26, -5, -47, -1, -61, 3, -69, 6, -67, 8, -55, 9, -12, 9, 8, 4, 18, -3, 27, -9, 31, -16, 25, -7, 15], Color("b9cfe7"), 4, canvas)
				_draw_polygon([1, 0, 2, -39, 4, -61, 6, -54, 7, -10, 6, 0], Color("f8fcff"), 0, canvas)
				canvas.draw_line(Vector2(-4, -6), Vector2(-2, -40), Color("7795b7"), 2, true)
				var grip := Vector2(-19, 41)
				var arc := PackedVector2Array()
				for j in 41:
					var phi := j * TAU / 40
					arc.append(grip + Vector2(cos(phi) * 14, sin(phi) * 18).rotated(0.28))
				canvas.draw_polyline(arc, NAVY, 14, true)
				canvas.draw_polyline(arc, ITEM_COLORS[2], 6.5, true)
				canvas.draw_polyline(arc.slice(21, 30), Color("ffb690"), 2, true)
			canvas.draw_set_transform(at, angle, Vector2(1, squash) * radius / 64)
			canvas.draw_circle(Vector2.ZERO, 10, NAVY, true, -1, true)
			canvas.draw_circle(Vector2.ZERO, 5, GOLD, true, -1, true)
			canvas.draw_line(Vector2(-2, 2), Vector2(2, -2), NAVY, 1.7, true)
	canvas.draw_set_transform(Vector2.ZERO)

func _draw_fight(center: Vector2, width: float) -> void:
	var a: int = throws[player - 1]
	var b: int = throws[2 - player]
	var hit := smoothstep(0.24, 0.5, animation_progress)
	var recoil := smoothstep(0.55, 0.91, animation_progress)
	var impact := sin(PI * clampf((animation_progress - 0.45) / 0.42, 0, 1))
	var r := width * 0.168
	var offset := width * (0.259 - 0.149 * hit + 0.121 * recoil)
	var winner := -1 if a == b else (a if round_winner == player else b)
	for front in [false, true]:
		for i in 2:
			var k: int = [a, b][i]
			if (k == winner) != front:
				continue
			var dir := float(i * 2 - 1)
			var pos := center + Vector2(dir * offset, -r * 0.18 * sin(animation_progress * TAU * 2))
			var angle := dir * 0.18 * hit
			var squash := 1.0
			var cut := 0.0
			var fold := 0.0
			if winner == -1:
				pos.x += dir * r * 0.3 * impact
				angle += dir * impact * 0.64
				if k == 2:
					cut = impact
				if k == 1:
					pos.y += dir * r * 0.35 * impact
			elif winner == 0:
				if k == 0:
					pos.y -= r * 0.82 * sin(PI * minf(animation_progress * 2, 1))
					pos.y += r * 0.4 * impact
				else:
					angle += 1.38 * hit
					pos.y += r * 0.59 * hit
					squash -= 0.66 * hit
			elif winner == 1:
				pos.x -= dir * offset * impact
				if k == 1:
					fold = impact
					pos.y -= r * 0.56 * sin(PI * hit)
				else:
					squash -= 0.46 * hit
			else:
				if k == 2:
					angle -= dir * PI / 2 * hit
					cut = hit - recoil * 0.7
				else:
					cut = smoothstep(0.48, 0.91, animation_progress)
			_draw_item(k, pos, r * (1 + 0.18 * impact if front else 1 - 0.34 * recoil if winner >= 0 else 1), angle, squash, cut, fold)
	for i in 14:
		var v := Vector2.RIGHT.rotated(i * TAU / 14.0 + 0.12)
		var p := center + v * r * (1.1 + recoil * 0.64)
		if impact > 0.01:
			draw_line(p, p + v * r * 0.3 * impact, GOLD if i % 2 else PAPER, 7 * impact, true)

	if animation_progress < 0.25:
		var enter := smoothstep(0, 0.08, animation_progress)
		var leave := smoothstep(0.17, 0.25, animation_progress)
		var zoom := width / 560.0 * (0.48 + enter * 0.58 - 0.06 * smoothstep(0.08, 0.14, animation_progress))
		draw_set_transform(center + Vector2(width * (enter + leave - 1) * 0.7, 0), -0.12, Vector2.ONE * zoom)
		var alpha := enter * (1 - leave)
		_draw_polygon([-144, -32, 157, -41, 115, -15, 138, 27, -155, 41, -106, 13], Color(NAVY, alpha))
		_draw_label(Vector2(2, 4), "FIGHT!", 56, Color(RED, alpha), 260, true)
		_draw_label(Vector2.ZERO, "FIGHT!", 56, Color(GOLD, alpha), 260, true)
		draw_set_transform(Vector2.ZERO)

func _draw() -> void:
	if not is_node_ready():
		return
	var ink := PAPER if dark_mode else NAVY
	var border := Color("41587c") if dark_mode else Color("b4c9e7")
	var stage := Color("203759") if dark_mode else Color("fcfdff")
	draw_rect(Rect2(Vector2.ZERO, size), Color("0e1b32") if dark_mode else Color("dce9f7"))
	var center := board_rect.get_center() - Vector2(0, board_rect.size.y * 0.18)
	var w := board_rect.size.x
	_draw_card(Rect2(board_rect.position, Vector2(w, w * 0.64)), stage, 32, border, 3)
	for i in 22:
		var v := Vector2.RIGHT.rotated(i * TAU / 22.0)
		draw_line(center + v * w * 0.14, center + v * w * 0.30, Color(ink, 0.045), 13, true)
	var battle := phase in ["reveal", "fight", "award", "over"]
	_draw_header("", scores, ink)
	reel_mask.visible = phase == "reveal" and reel_progress < 1
	var pick := _get_shown_pick()
	if not battle or phase == "reveal":
		for i in 2:
			var pos := center + Vector2((i * 2 - 1) * w * 0.259, 0)
			var who := player if i == 0 else 3 - player
			var alpha := vs_alpha if battle else 1.0
			draw_circle(pos, w * 0.17, Color(Color("132747") if dark_mode else Color("eaf2fe"), alpha), true, -1, true)
			draw_arc(pos, w * 0.17, 0, TAU, 80, Color(PLAYER_COLORS[who], alpha), 6, true)
			if i == 1 and reel_mask.visible:
				reel_mask.position = pos
				reel_mask.queue_redraw()
				reel.queue_redraw()
			elif battle:
				_draw_item(throws[who - 1], pos, w * lerpf(0.168, 0.124, alpha))
			elif i == 0 and pick >= 0:
				_draw_item(pick, pos, w * 0.124)
			else:
				_draw_label(pos, "?", 74, Color("849bc4"), 120, true)
		_draw_label(center, "VS", 35, Color(GOLD if dark_mode else NAVY, vs_alpha if battle else 1.0), 80, true)
	else:
		_draw_fight(center, w)
		if phase == "award" and round_winner:
			var side := -1 if round_winner == player else 1
			var pos := center + Vector2(side * w * 0.23, -w * (0.13 + 0.18 * point_progress))
			var alpha := smoothstep(0.0, 0.12, point_progress) * (1 - smoothstep(0.42, 1, point_progress))
			var size_px := int(32 + 24 * smoothstep(0.0, 0.17, point_progress))
			_draw_label(pos + Vector2(2, 3), "+1", size_px, Color(NAVY, alpha), 128, true)
			_draw_label(pos, "+1", size_px, Color(GOLD, alpha), 128, true)
	for i in 3:
		var box := _get_choice_rect(i)
		var chosen := pick == i and not battle
		_draw_card(box, ITEM_COLORS[i] if chosen else stage, 23, NAVY if chosen and not dark_mode else (GOLD if chosen else border), 5 if chosen else 2)
		_draw_item(i, box.get_center() - Vector2(0, box.size.y * 0.08), box.size.x * 0.31, 0.12 if i == 1 else -0.15)
		_draw_label(box.get_center() + Vector2(0, box.size.y * 0.34), ITEMS[i], 25, NAVY if chosen else ink, box.size.x - 12, true)
