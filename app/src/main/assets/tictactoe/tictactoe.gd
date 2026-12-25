extends "res://global/duel.gd"

const SHEET := preload("res://dots/paper_tex.png")
const PENS := [preload("res://dots/blue_marker.png"), preload("res://dots/red_marker.png")]
const MODES := ["Classic", "Ultimate", "Vanishing"]
const ZONES := ["top left", "top center", "top right", "middle left", "center", "middle right", "bottom left", "bottom center", "bottom right"]
const LINES := [[0,1,2],[3,4,5],[6,7,8],[0,3,6],[1,4,7],[2,5,8],[0,4,8],[2,4,6]]
var mode := 0
var cells := "000000000"
var claims := "000000000"
var order := ""
var target := -1
var last := -1
var result := 0
var winning_move := {}
var line_progress := 0.0
var preview_progress := 1.0
var preview_motion: Tween
@onready var preview := CanvasGroup.new()
@onready var faded := CanvasGroup.new()

func _on_game_ready() -> void:
	super()
	for layer in [preview, faded]:
		layer.self_modulate.a = 0.75 if layer == preview else 0.3
		layer.hide()
		add_child(layer)
		move_child(layer, 0)
		var pen := Node2D.new()
		layer.add_child(pen)
		pen.draw.connect(func():
			if not layer.visible:
				return
			var p := seat if layer == preview else int(cells[int(order[0])])
			_mark(pen, Vector2.ZERO, layer.get_meta("radius"), p, preview_progress if layer == preview else 1.0))

func _get_music_stream() -> AudioStream: return _audio("tictactoe.ogg")
func _modes() -> Array: return MODES
func _get_rules_title() -> String: return "Tic-Tac-Toe"

func _get_rules_text() -> String:
	return "Tap an empty square, then send your move. Tap again to cancel. Winning moves send automatically. X goes first.\n\nClassic\nMake three in a row across, down or diagonally.\n\nUltimate\nWin three small boards in a row. The square you choose decides the next board. A closed board gives your opponent free choice. Drawn boards belong to neither player.\n\nVanishing\nYour fourth mark removes your oldest one. Faded marks disappear next. A game with no winner after 60 moves is a draw."

static func _winner(board: String) -> int:
	for line in LINES:
		var c := board[line[0]]
		if c in ["1", "2"] and c == board[line[1]] and c == board[line[2]]:
			return int(c)
	return 0 if "0" in board else 3

static func _sector(i: int) -> int:
	return floori(i / 27.0) * 3 + floori((i % 9) / 3.0)

static func _small(i: int) -> int:
	return floori(i / 9.0) % 3 * 3 + i % 3

static func _index(zone: int, square: int) -> int:
	return floori(zone / 3.0) * 27 + zone % 3 * 3 + floori(square / 3.0) * 9 + square % 3

static func _boards(board: String) -> String:
	var out := ""
	for zone in 9:
		var local := ""
		for square in 9:
			local += board[_index(zone, square)]
		out += str(_winner(local))
	return out

func _legal(i: int) -> bool:
	if i < 0 or i >= cells.length() or cells[i] != "0" or result != 0:
		return false
	return mode != 1 or (claims[_sector(i)] == "0" and (target < 0 or target == _sector(i)))

func _load_turn() -> bool:
	winning_move = {}
	if preview_motion:
		preview_motion.kill()
	preview_progress = 1
	line_progress = 0
	mode = MODES.size() if not str(data.get("mode","")).is_valid_int() else int(data.mode)
	if mode < 0 or mode >= MODES.size():
		mode = 0
		return false
	var n := 9 if mode == 1 else 3
	var board := str(data.get("map", "0".repeat(n * n)))
	if board.length() != n * n or not board.replace("0","").replace("1","").replace("2","").is_empty():
		return false
	var queue := str(data.get("order", ""))
	if mode == 2:
		if queue.length() != n * n - board.count("0") or queue.length() > 6:
			return false
		for digit in queue:
			if digit not in "012345678" or queue.count(digit) != 1 or board[int(digit)] == "0":
				return false
	cells = board
	order = queue
	claims = _boards(cells) if mode == 1 else "000000000"
	last = -1
	target = int(data.get("target", -1))
	if mode == 1 and (target < -1 or target > 8):
		return false
	result = _winner(claims if mode == 1 else cells)
	var move := str(data.get("move", ""))
	if not move.is_empty():
		var parts := move.split(",")
		if parts.size() != 3 or parts[2] != data.get("player") or parts[2] not in ["1", "2"]:
			return false
		for coord in [parts[0], parts[1]]:
			if not coord.is_valid_int() or int(coord) < 0 or int(coord) >= n:
				return false
		var i := int(parts[0]) * n + int(parts[1])
		if not _legal(i):
			return false
		last = i
		cells = _placed(i, int(parts[2]))
		if mode == 2:
			order = (order + str(i)).right(6)
		if mode == 1:
			claims = _boards(cells)
			target = _small(i) if claims[_small(i)] == "0" else -1
		result = _winner(claims if mode == 1 else cells)
		if mode == 2 and not result and int(data.num) >= 61:
			result = 3
	elif int(data.num) != 1:
		return false
	if not _legal(selected):
		selected = -1
	if result:
		active = false
	var replay: bool = last >= 0 and (data.sender != my_uuid or (result != 0 and pending.is_empty()))
	if replay or result:
		_animate(replay)
	_refresh()
	return true

func _animate(replay: bool) -> void:
	motion = create_tween()
	if replay:
		progress = 0
		if result and winning_move.is_empty():
			motion.tween_interval(0.35)
		if winning_move.is_empty():
			motion.tween_callback(_sfx.bind("dots_line.wav"))
		motion.tween_method(func(t: float):
			progress = t
			queue_redraw(), 0.0, 1.0, 0.58 if result else 0.44)
	if result in [1,2]:
		motion.tween_interval(0.24)
		motion.tween_callback(_sfx.bind("dots_line.wav"))
		motion.tween_method(func(t: float):
			line_progress = t
			queue_redraw(), 0.0, 1.0, 0.55)
	if result:
		motion.tween_interval(0.5)
		motion.tween_callback(_result.bind(result))
		if not winning_move.is_empty():
			motion.tween_interval(0.65)
			motion.tween_callback(_submit)
	else:
		motion.tween_callback(_refresh)

func _placed(i: int, who: int) -> String:
	var board := cells
	if mode == 2 and order.length() == 6:
		board[int(order[0])] = "0"
	board[i] = str(who)
	return board

func _updates() -> Dictionary:
	if not winning_move.is_empty():
		return winning_move.duplicate() if ended else {}
	if not _legal(selected):
		return {}
	var n := 9 if mode == 1 else 3
	var out := {"map":cells, "move":"%d,%d,%d" % [floori(selected / float(n)), selected % n, seat]}
	var after := _placed(selected, seat)
	if mode == 1:
		out.target = str(target)
		after = _boards(after)
	if mode == 2:
		out.order = order
	var end := _winner(after)
	if end == 3 or (mode == 2 and not end and int(data.num) >= 60):
		out.winner = my_uuid + "|0"
	elif end == seat:
		out.winner = my_uuid + "|1"
	return out

func _refresh() -> void:
	status = ""
	detail = ""
	if not result and not active and progress == 1:
		_wait()
	if active and selected >= 0 and progress == 1 and _legal(selected):
		var out := _updates()
		if out.get("winner") == my_uuid + "|1":
			winning_move = out
			if preview_motion:
				preview_motion.kill()
			last = selected
			cells = _placed(last, seat)
			if mode == 1:
				claims = _boards(cells)
			selected = -1
			result = seat
			_action("Send", false)
			_animate(true)
			return
	if active and not result:
		status = "Tap a square to play" if selected < 0 else "Tap again to cancel or send your move"
		if mode == 1:
			detail = "Choose any open board" if target < 0 else "Play in the " + ZONES[target] + " board"
			if selected >= 0:
				var next := _small(selected)
				detail = "Next board: " + (ZONES[next] if _boards(_placed(selected, seat))[next] == "0" else "free choice")
		if mode == 2 and order.length() == 6:
			detail = "Your faded mark will disappear"
	_action("Send", active and selected >= 0 and progress >= 1)

func _tap(at: Vector2) -> void:
	if not arena.has_point(at):
		return
	var pos := (at - arena.position) / arena.size
	var n := 9 if mode == 1 else 3
	var i := floori(pos.y * n) * n + floori(pos.x * n)
	if mode == 1:
		var zone := Vector2i(pos * 3)
		var side := arena.size.x / 3
		var within := at - arena.position - Vector2(zone) * side - Vector2.ONE*12
		var cell := Vector2i((within * 3 / (side - 24)).floor().clampf(0,2))
		i = _index(zone.y*3 + zone.x, cell.y*3 + cell.x)
	if _legal(i):
		if preview_motion:
			preview_motion.kill()
		if selected != i:
			_sfx("dots_line.wav")
			preview_progress = 0
			preview_motion = create_tween()
			preview_motion.tween_method(func(t: float):
				preview_progress = t
				preview.get_child(0).queue_redraw(), 0.0, 1.0, 0.4)
		_choose(-1 if selected == i else i)

func _grid(box: Rect2, ink: Color, width: float) -> void:
	for i in [1, 2]:
		var t: float = box.size.x * i / 3.0
		draw_line(box.position + Vector2(t, 0), box.position + Vector2(t, box.size.y), ink, width, true)
		draw_line(box.position + Vector2(0, t), box.position + Vector2(box.size.x, t), ink, width, true)

func _stroke(canvas: CanvasItem, a: Vector2, b: Vector2, ink: Color, width: float) -> void:
	canvas.draw_line(a, b, ink, width, true)
	canvas.draw_circle(a, width / 2, ink, true, -1, true)
	canvas.draw_circle(b, width / 2, ink, true, -1, true)

func _mark(canvas: CanvasItem, center: Vector2, r: float, p: int, t := 1.0) -> void:
	if t <= 0:
		return
	var ink: Color = SIDE[p]
	var width := maxf(3, r * 0.31)
	if p == 2:
		canvas.draw_arc(center, r, -1.4, -1.4 + TAU * t, 64, ink, width, true)
		if t < 1:
			for angle in [-1.4, -1.4 + TAU * t]:
				canvas.draw_circle(center + Vector2.from_angle(angle)*r, width/2, ink, true, -1, true)
	else:
		for i in 2:
			if t*2 <= i:
				break
			var v := Vector2(0.85 if not i else -0.85, 0.88) * r
			_stroke(canvas, center-v, (center-v).lerp(center+v, minf(1,t*2-i)), ink, width)

func _draw() -> void:
	if not is_node_ready():
		return
	var ink := Color("353434")
	draw_rect(Rect2(Vector2.ZERO,size), Color("261a19") if dark else Color("947972"))
	_header(MODES[mode].to_upper(), ["X", "O"], Color.WHITE)
	for i in 2:
		var who := seat if i == 0 else 3 - seat
		var inset: float = minf(90,arena.position.x-heads[0].x-47) if wide else 90.0
		var center: Vector2 = heads[i] + Vector2(inset if i == 0 else -inset,0)
		draw_texture_rect(PENS[who-1],Rect2(center-Vector2(11,63),Vector2(22,126)),false)
	var sheet := arena.grow(27)
	var paper := StyleBoxFlat.new()
	paper.bg_color = Color.WHITE
	paper.set_corner_radius_all(2)
	paper.shadow_color = Color(0,0,0,0.18)
	paper.shadow_size = 16
	draw_style_box(paper,sheet)
	draw_texture_rect(SHEET,sheet,false)
	var w := arena.size.x / 3
	var next := -1
	if mode == 1:
		if selected >= 0 and _boards(_placed(selected, seat))[_small(selected)] == "0":
			next = _small(selected)
		for i in 9:
			var box := Rect2(arena.position + Vector2(i%3, floori(i/3.0))*w, Vector2.ONE*w)
			if claims[i] != "0" and not (progress < 1 and last >= 0 and _sector(last) == i):
				if claims[i] == "3":
					_label(box.get_center(), "DRAW", 22, ink)
				else:
					_card(box.grow(-5), Color(SIDE[int(claims[i])], 0.09), 12)
					_mark(self, box.get_center(), w*0.33, int(claims[i]))
			else:
				if i == target and active:
					_card(box.grow(-5), Color(GOLD, 0.32), 13, GOLD, 5)
				if i == next:
					_card(box.grow(-9), Color(SIDE[3-seat],0.07), 10, SIDE[3-seat], 4)
				_grid(box.grow(-12), Color(ink,0.46), 2.6)
	_grid(arena, Color(ink,0.84), 6)
	preview.hide()
	faded.hide()
	for i in cells.length():
		if mode == 1 and claims[_sector(i)] != "0" and not (progress < 1 and last >= 0 and _sector(i) == _sector(last)):
			continue
		var pos := arena.position + Vector2(i%3, floori(i/3.0))*w + Vector2.ONE*w/2
		var step := w
		if mode == 1:
			step = (w-24)/3
			pos = arena.position + Vector2(_sector(i)%3, floori(_sector(i)/3.0))*w + Vector2.ONE*12 + (Vector2(i%3, floori(i/9.0)%3)+Vector2.ONE*0.5)*step
		var temporary := i == selected and (active or sending)
		var fading := mode == 2 and order.length() == 6 and i == int(order[0]) and not result
		if temporary or fading:
			if temporary:
				_card(Rect2(pos - Vector2.ONE*step*0.45, Vector2.ONE*step*0.9), Color(SIDE[seat],0.15), 9)
			var layer := preview if temporary else faded
			layer.position = pos
			layer.set_meta("radius", step*0.31)
			layer.show()
			layer.get_child(0).queue_redraw()
		elif cells[i] != "0":
			_mark(self, pos, step*0.31, int(cells[i]), progress if last == i else 1.0)
	if result in [1,2] and line_progress > 0:
		var board := claims if mode == 1 else cells
		for line in LINES:
			if board[line[0]] == str(result) and board[line[1]] == str(result) and board[line[2]] == str(result):
				var a := arena.position + (Vector2(line[0]%3, floori(line[0]/3.0))+Vector2.ONE*0.5)*w
				var b := arena.position + (Vector2(line[2]%3, floori(line[2]/3.0))+Vector2.ONE*0.5)*w
				var start := a.lerp(b,-0.16)
				var radius := w * (0.33 if mode == 1 else 0.31)
				_stroke(self, start, start.lerp(a.lerp(b,1.16), line_progress), SIDE[result], maxf(3,radius*0.31))
				break
