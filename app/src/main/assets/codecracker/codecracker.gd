extends "res://global/duel.gd"

const MODES := ["Classic","Hard","Auto 4","Auto 5"]
const COLORS := [Color("ff6675"),Color("ffad47"),Color("ffe36a"),Color("43d6ad"),Color("64baff"),Color("bc99ff")]
const MINT := Color("54e4c1")
const ROWS := 4
const HOLD := 5.0
var length := 4
var secrets := ["",""]
var guesses := ["",""]
var choosing := true
var entry := ""
var page := 0
var result := 0
var pop := 1.0
var bounce: Tween
## 0 shows your board, with their guesses at your code. 1 shows theirs, where you guess.
var view := 0.0
## The board holding the newest guess, how many of its dots are down, and how far its clue has popped in.
var turn_side := 1
var placed := 0.0
var mark := 1.0
var holding := false
var revealed := false
var stage := Control.new()
var boards := [Node2D.new(),Node2D.new()]

func _on_game_ready() -> void:
	stage.clip_contents = true
	stage.mouse_filter = Control.MOUSE_FILTER_IGNORE
	add_child(stage)
	move_child(stage,0)
	for side in 2:
		stage.add_child(boards[side])
		boards[side].draw.connect(_draw_board.bind(side))
	super()

func _layout() -> void:
	super()
	stage.position = Vector2(0,arena.position.y-6)
	stage.size = Vector2(arena.get_center().x*2 if wide else size.x,arena.size.y+12)
	for board in boards:
		board.scale = arena.size/560.0
	_set_view(view)
	# Below the board, so it doesn't cover the clue you just got.
	var sent := Vector2(panel_center.x,button_home.y-46)-size/2
	$SentLabel.offset_left = sent.x-30.5
	$SentLabel.offset_right = sent.x+30.5
	$SentLabel.offset_top = sent.y-17.5
	$SentLabel.offset_bottom = sent.y+17.5

func _set_view(value: float) -> void:
	view = value
	for side in 2:
		boards[side].position = Vector2(arena.position.x+(side-view)*stage.size.x,6)

func _get_music_stream() -> AudioStream: return _audio("codecracker.wav")

func _modes() -> Array: return MODES
func _get_rules_title() -> String: return "Code Cracker"
func _get_rules_text() -> String:
	return "Classic uses four dots and Hard uses five. Pick a secret from six colors, or tap Shuffle. Repeats are allowed. Auto modes pick both codes for you.\n\nGuess your opponent's code. The green ✓ counts colors in the right spot. The yellow – counts correct colors in the wrong spot. Each dot counts once. Tap a filled slot to remove it.\n\nEach turn starts on your board, where you watch their guess. Then their board slides in for your turn.\n\nThe fewest guesses wins. Both players get the same number of tries. Solve on the same turn number to draw."

static func _clue(code: String, guess: String) -> Vector2i:
	var exact := 0
	var total := 0
	for i in code.length():
		exact += int(code[i] == guess[i])
	for color in "123456":
		total += mini(code.count(color),guess.count(color))
	return Vector2i(exact,total-exact)

static func _valid(value: String) -> bool:
	for c in value:
		if c not in "123456":
			return false
	return true

func _random_code() -> String:
	var code := ""
	for i in length:
		code += str(randi_range(1,6))
	return code

func _winner(first: String, second: String) -> int:
	if first.is_empty() or first.length() != second.length():
		return 0
	var a: bool = first.right(length) == secrets[1]
	var b: bool = second.right(length) == secrets[0]
	return (3 if b else 1) if a else (2 if b else 0)

func _load_turn() -> bool:
	if data.get("mode") not in ["0","1","2","3"]:
		return false
	var mode := int(data.mode)
	var num := int(data.num)
	var auto := mode >= 2
	length = 4 + mode%2
	if num < 1 or int(data.player) != 1 + num%2:
		return false
	var turns := maxi(0,num - (1 if auto else 3))
	for i in 2:
		var code := str(data.get("code%d" % (i+1),""))
		var history := str(data.get("guesses%d" % (i+1),""))
		var need_code := num > (1 if auto else i+1)
		if code.length() != (length if need_code else 0) or not _valid(code):
			return false
		if history.length() != floori((turns+1-i)/2.0)*length or not _valid(history):
			return false
		secrets[i] = code
		guesses[i] = history
	choosing = not auto and num <= 2
	page = 0
	entry = str(saved.get("entry",""))
	if not _valid(entry) or entry.length() > length:
		entry = ""
	if auto and num == 1 and active:
		for i in 2:
			var key := "auto%d" % i
			var code := str(saved.get(key,""))
			secrets[i] = code if code.length() == length and _valid(code) else _random_code()
			saved[key] = secrets[i]
		save_turn_progress(saved)
	result = _winner(guesses[0],guesses[1])
	if data.has("winner") != (result != 0):
		return false
	if result:
		active = false
	_play(turns > 0)
	_refresh()
	return true

## Shows the newest guess on the board it was made on, then moves to the board for whoever is next.
func _play(guessed: bool) -> void:
	var mine: bool = data.sender == my_uuid
	var just_sent := mine and not pending.is_empty()
	turn_side = int(int(data.player) == seat)
	placed = length
	mark = 1
	holding = false
	revealed = false
	if choosing or not (active or result or spectator_mode or just_sent):
		_set_view(0)
		return
	if active and not entry.is_empty():
		_set_view(1)
		return
	motion = create_tween()
	if active:
		progress = 0
	var replay := guessed and (spectator_mode or not mine)
	if replay or just_sent:
		if not is_equal_approx(view,turn_side):
			_slide(turn_side)
		mark = 0
		if replay:
			placed = 0
			motion.tween_interval(0.4)
			for i in length:
				motion.tween_callback(_sfx.bind("code_place.wav"))
				motion.tween_method(_set_placed,float(i),i+1.0,0.3)
				motion.tween_interval(0.12)
		motion.tween_interval(0.25)
		motion.tween_callback(_sfx.bind("code_clue.wav"))
		motion.tween_method(_set_mark,0.0,1.0,0.35)
	elif active:
		_set_view(0)
	else:
		_set_view(1)
	if result:
		motion.tween_interval(1.0)
		if replay and turn_side == 0 and not spectator_mode:
			_slide(1)
		motion.tween_callback(func(): revealed = true)
		motion.tween_callback(_result.bind(result))
	elif active:
		motion.tween_interval(1.4 if guessed else 0.5)
		_slide(1)
		motion.tween_callback(func():
			progress = 1
			_refresh())
	elif just_sent:
		holding = true
		motion.tween_interval(HOLD)
		_slide(0)
		motion.tween_callback(func():
			holding = false
			_wait())

func _slide(to: int) -> void:
	motion.tween_callback(_sfx.bind("code_slide.wav"))
	motion.tween_method(_set_view,1.0-to,float(to),0.55).set_trans(Tween.TRANS_CUBIC).set_ease(Tween.EASE_IN_OUT)

func _set_placed(value: float) -> void:
	placed = value
	boards[turn_side].queue_redraw()

func _set_mark(value: float) -> void:
	mark = value
	boards[turn_side].queue_redraw()

# Keeps "Waiting for opponent" off the board while you read your clue.
func _wait() -> void:
	if not holding:
		super()

func _updates() -> Dictionary:
	if entry.length() != length or not _valid(entry) or result:
		return {}
	if choosing:
		return {"code%d" % seat:entry}
	var history: String = guesses[seat-1] + entry
	var out := {"guesses%d" % seat:history,"move":entry}
	if int(data.num) == 1:
		out.code1 = secrets[0]
		out.code2 = secrets[1]
	if seat == 2:
		var won := _winner(guesses[0],history)
		if won:
			out.winner = my_uuid + ("|0" if won == 3 else ("|1" if won == seat else "|-1"))
	return out

func _refresh() -> void:
	status = ""
	detail = ""
	if active and progress < 1:
		pass
	elif active:
		status = "Choose your secret" if choosing else "Crack their code"
		detail = "Repeats allowed   ·   Tap a dot to undo"
		if not choosing and seat == 2 and guesses[0].ends_with(secrets[1]):
			status = "Solve now to tie!"
		elif entry.length() == length:
			detail = "Send to lock in your code" if choosing else "Send to check your guess"
	elif not result:
		_wait()
	_action("Send",progress >= 1 and entry.length() == length)

func _tap(at: Vector2) -> void:
	var p := (at-arena.position)*560.0/arena.size.x
	var before := entry
	if p.y >= 466 and p.y <= 560 and p.x >= 4 and p.x < 556 and entry.length() < length:
		entry += str(1+floori((p.x-4)/92.0))
		_sfx("code_place.wav")
	elif p.y >= 340 and p.y < 450:
		for i in entry.length():
			if absf(p.x-_slot_x(i)) < 40:
				entry = entry.erase(i,1)
				break
	elif choosing and Rect2(150,236,260,76).has_point(p):
		entry = _random_code()
	elif not choosing and p.y >= 0 and p.y < 70:
		var pages := ceili(guesses[seat-1].length()/float(length*ROWS))
		if p.x < 90 and page+1 < pages:
			page += 1
		elif p.x > 285 and p.x < 365 and page > 0:
			page -= 1
		queue_redraw()
	if entry == before:
		return
	saved.entry = entry
	save_turn_progress(saved)
	if bounce:
		bounce.kill()
	pop = 0
	bounce = create_tween()
	bounce.tween_method(func(t: float):
		pop = t
		queue_redraw(),0.0,1.0,0.22).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
	_refresh()

func _slot_x(i: int) -> float:
	return 280 + (i-(length-1)*0.5)*84

func _dot(c: CanvasItem, pos: Vector2, radius: float, value: int) -> void:
	if radius < 1:
		return
	c.draw_circle(pos+Vector2(0,radius*0.1),radius,NAVY,true,-1,true)
	c.draw_circle(pos,radius,COLORS[value-1],true,-1,true)
	c.draw_circle(pos-Vector2(0.40,0.49)*radius,0.15*radius,Color(1,1,1,0.65),true,-1,true)
	_label(pos,str(value),int(radius*0.96),NAVY,radius*1.7,true,c)

func _history(c: CanvasItem, side: int, ink: Color) -> void:
	var who := seat if side else 3-seat
	var history: String = guesses[who-1]
	var count := floori(history.length()/float(length))
	var from := page if side else 0
	var start := maxi(0,count-(from+1)*ROWS)
	for i in range(start,count-from*ROWS):
		var guess := history.substr(i*length,length)
		var clue := _clue(secrets[2-who],guess)
		var newest := i == count-1 and side == turn_side
		var down := placed if newest else float(length)
		var shown := mark if newest else 1.0
		var y := 110.0+(i-start)*58
		_card(Rect2(16,y-26,528,52),Color(ink,0.17 if newest and mark < 1 else 0.07),14,Color.TRANSPARENT,0,c)
		_label(Vector2(49,y),str(i+1),20,ink,50,false,c)
		for j in length:
			var t := clampf(down-j,0,1)
			_dot(c,Vector2(108+j*52,y-1-(1-t)*24),21*(t+0.3*sin(PI*t)),int(guess[j]))
		if shown > 0:
			var height := int(25+10*sin(PI*shown))
			_label(Vector2(410,y),str(clue.x),height,Color(MINT,shown),56,true,c)
			_label(Vector2(497,y),str(clue.y),height,Color(GOLD,shown),56,true,c)
	if not count:
		_label(Vector2(280,190),"No guesses yet",29,ink,470,true,c)
	_label(Vector2(196,43),"P%d GUESSES" % who if spectator_mode else ("YOUR GUESSES" if side else "THEIR GUESSES"),22,ink,217,true,c)
	c.draw_polyline(PackedVector2Array([Vector2(398,43),Vector2(407,52),Vector2(423,33)]),MINT,6,true)
	c.draw_line(Vector2(485,43),Vector2(509,43),GOLD,6,true)
	if start > 0 and side:
		_label(Vector2(46,43),"‹",40,ink,60,true,c)
	if from > 0:
		_label(Vector2(323,43),"›",40,ink,60,true,c)

func _draw_board(side: int) -> void:
	var c: Node2D = boards[side]
	var ink := Color("f0fffc") if dark else NAVY
	_card(Rect2(0,0,560,326),Color("182d4a") if dark else Color("203a59"),32,Color("315579"),3,c)
	var picking := choosing and side == 0
	if picking:
		c.draw_arc(Vector2(280,110),57,PI,TAU,64,Color("bad6eb"),22,true)
		_card(Rect2(194,102,172,104),MINT,23,Color.TRANSPARENT,0,c)
		c.draw_circle(Vector2(280,144),18,NAVY,true,-1,true)
		c.draw_line(Vector2(280,144),Vector2(280,177),NAVY,15,true)
		for x in [62,118,442,498]:
			c.draw_circle(Vector2(x,156),9,Color("6289a5"),true,-1,true)
		if active:
			_card(Rect2(172,244,216,56),Color("365572"),22,Color("6996ad"),2,c)
			_label(Vector2(280,272),"Shuffle",26,Color.WHITE,180,true,c)
		else:
			_label(Vector2(280,270),"Secret code",24,Color.WHITE,500,false,c)
	else:
		_history(c,side,Color("edfaff"))
	_card(Rect2(0,345,560,101),Color("223754") if dark else Color.WHITE,27,Color.TRANSPARENT,0,c)
	var typing := (active or sending) and (picking or side == 1)
	var owner_seat := 3-seat if side else seat
	var row := ""
	if typing:
		row = entry
	elif revealed or (side == 0 and not spectator_mode):
		row = secrets[owner_seat-1]
	for i in length:
		var pos := Vector2(_slot_x(i),394)
		c.draw_circle(pos,34,Color(ink,0.12),true,-1,true)
		if i < row.length():
			_dot(c,pos,33*(pop if typing and i == row.length()-1 else 1.0),int(row[i]))
		elif i == row.length() and typing and active and progress >= 1:
			c.draw_arc(pos,34,0,TAU,56,BLUE,4,true)
	if typing or (side == 1 and not revealed):
		for i in 6:
			_dot(c,Vector2(50+92*i,511),38,i+1)
	elif not row.is_empty():
		_label(Vector2(280,489),"Player %d’s code" % owner_seat if spectator_mode else ("Their code" if side else "Your code"),26,ink,460,true,c)

func _draw() -> void:
	if not is_node_ready():
		return
	var ink := Color("f0fffc") if dark else NAVY
	draw_rect(Rect2(Vector2.ZERO,size),Color("0e1d32") if dark else Color("d9f4ed"))
	var badges := []
	for h in guesses:
		var count := floori(h.length()/float(length))
		badges.append(str(count)+(" try" if count == 1 else " tries"))
	_header("CODE CRACKER",badges,ink)
	for board in boards:
		board.queue_redraw()
