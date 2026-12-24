extends "res://global/duel.gd"

const MODES := ["4 × 3","4 × 4","6 × 4"]
const SIZES := [Vector2i(4,3),Vector2i(4,4),Vector2i(6,4)]
const IDS := "ABCDEFGHIJKLMNOPQRSTUVWX"
const COLORS := [Color("ffb321"),Color("ff617f"),Color("5d92fa"),Color("a76cee"),Color("ff874d"),Color("26bf97"),Color("ec637f"),Color("6b79d9"),Color("e69227"),Color("43b8d5"),Color("ed6656"),Color("35b192")]
var grid := Vector2i(4,3)
var deck := ""
var owners := ""
var base := ""
var trail := ""
var passed := false
var faces := {}
var flight := 0.0
var point := 0.0
var actor := 1
var result := 0

func _modes() -> Array: return MODES
func _get_music_stream() -> AudioStream: return _audio("memorymatch.wav")
func _get_rules_title() -> String: return "Memory Match"
func _get_rules_text() -> String:
	return "Turn over two cards. Find a pair to collect a point and keep playing. If they differ, the cards flip back and your turn is sent for you.\n\nThe last pair ends the game and sends the result. Most pairs wins."

func _new_deck(n: int) -> String:
	var cards := (IDS.left(n)+IDS.left(n)).split("")
	var shuffled := Array(cards)
	shuffled.shuffle()
	return "".join(shuffled)

func _owner_index(i: int) -> int:
	return IDS.find(deck[i])

func _apply(start: String, moves: String, who: int) -> String:
	if moves.length()%2 or moves.length() > deck.length():
		return ""
	var after := start
	for j in range(0,moves.length(),2):
		var a := IDS.find(moves[j])
		var b := IDS.find(moves[j+1])
		if a == b or mini(a,b) < 0 or maxi(a,b) >= deck.length():
			return ""
		var left := _owner_index(a)
		var right := _owner_index(b)
		if after[left] != "0" or after[right] != "0":
			return ""
		if left != right:
			return after if j == moves.length()-2 else ""
		after[left] = str(who)
	return after

func _miss(moves: String) -> bool:
	return not moves.is_empty() and deck[IDS.find(moves[-1])] != deck[IDS.find(moves[-2])]

func _winner() -> int:
	var a := owners.count("1")
	var b := owners.count("2")
	return 3 if a == b else (1 if a > b else 2)

func _load_turn() -> bool:
	if data.get("mode") not in ["0","1","2"]:
		return false
	grid = SIZES[int(data.mode)]
	var count := grid.x*grid.y
	var n := floori(count/2.0)
	var num := int(data.num)
	if num < 1 or int(data.player) != 1+num%2:
		return false
	var moves := str(data.get("move",""))
	deck = str(data.get("deck",""))
	owners = str(data.get("owners",""))
	result = 0
	selected = -1
	passed = false
	trail = ""
	faces.clear()
	flight = 0
	point = 0
	if num == 1:
		if not moves.is_empty() or not deck.is_empty() or not owners.is_empty():
			return false
		deck = str(saved.get("deck",""))
		if deck.is_empty():
			deck = _new_deck(n)
		owners = "0".repeat(n)
	elif moves.is_empty():
		return false
	if deck.length() != count or owners.length() != n:
		return false
	for i in n:
		if deck.count(IDS[i]) != 2 or owners[i] not in "012":
			return false
	var after := _apply(owners,moves,int(data.player))
	if after.is_empty() or data.has("winner") != ("0" not in after):
		return false
	if num > 1 and "0" in after and not _miss(moves):
		return false
	base = after
	if not moves.is_empty() and (data.sender != my_uuid or data.has("winner")) and saved.is_empty():
		_animate(moves,int(data.player),false)
		return true
	owners = after
	if active:
		trail = str(saved.get("trail",""))
		owners = _apply(base,trail,seat)
		if owners.is_empty():
			return false
		passed = _miss(trail)
		selected = int(saved.get("pick",-1))
		if selected >= 0 and (selected >= count or owners[_owner_index(selected)] != "0" or passed):
			return false
		if selected >= 0:
			faces[selected] = 1.0
		if "0" not in owners:
			_finish(true)
			return true
		_save()
	_refresh()
	if active and passed:
		_send_soon()
	return true

func _save() -> void:
	save_turn_progress({"deck":deck,"pick":str(selected),"trail":trail})

func _refresh() -> void:
	status = ""
	detail = ""
	if progress >= 1 and not result:
		if active:
			status = "No match" if passed else ("Find its match" if selected >= 0 else ("Pick a card" if trail.is_empty() else "A match! Pick again"))
			detail = "" if passed else "Collect a pair to go again"
		else:
			_wait()

func _updates() -> Dictionary:
	if result == 0 and not passed or trail.is_empty():
		return {}
	var out := {"deck":deck,"owners":base,"move":trail}
	if result:
		out.winner = my_uuid + ("|0" if result == 3 else ("|1" if result == seat else "|-1"))
	return out

func _card_rect(i: int) -> Rect2:
	var step := arena.size / Vector2(grid)
	var cell := Vector2(i%grid.x,floori(i/float(grid.x)))
	return Rect2(arena.position+step*cell,step).grow(-step.x*0.045)

func _tap(at: Vector2) -> void:
	if passed or result:
		return
	for i in deck.length():
		if i == selected or owners[_owner_index(i)] != "0" or not _card_rect(i).has_point(at):
			continue
		if selected < 0:
			actor = seat
			selected = i
			_save()
			progress = 0
			motion = create_tween()
			_flip(i,true)
			motion.tween_callback(_finish.bind(true))
		else:
			var pair := IDS[selected]+IDS[i]
			trail += pair
			selected = -1
			_save()
			_animate(pair,seat,true)
		return

func _flip(i: int, up: bool, parallel := false) -> void:
	if not parallel:
		motion.tween_callback(_sfx.bind("memory_flip.wav"))
	else:
		motion.parallel()
	motion.tween_method(func(t: float):
		faces[i] = t
		queue_redraw(),0.0 if up else 1.0,1.0 if up else 0.0,0.27)

func _animate(moves: String, who: int, local: bool) -> void:
	progress = 0
	actor = who
	_refresh()
	motion = create_tween()
	for j in range(0,moves.length(),2):
		var a := IDS.find(moves[j])
		var b := IDS.find(moves[j+1])
		if not local:
			motion.tween_interval(0.2)
			_flip(a,true)
			motion.tween_interval(0.18)
		_flip(b,true)
		motion.tween_interval(0.48)
		if deck[a] == deck[b]:
			motion.tween_callback(_sfx.bind("memory_match.wav"))
			motion.tween_method(func(t: float):
				flight = t
				queue_redraw(),0.0,1.0,0.58).set_trans(Tween.TRANS_QUAD).set_ease(Tween.EASE_IN_OUT)
			motion.tween_callback(_collect.bind(a))
			motion.tween_method(func(t: float):
				point = t
				queue_redraw(),0.0,1.0,0.54)
		else:
			motion.tween_callback(_sfx.bind("memory_miss.wav"))
			_flip(a,false)
			_flip(b,false,true)
			motion.tween_callback(func(): faces.clear())
	motion.tween_callback(_finish.bind(local))

func _collect(i: int) -> void:
	owners[_owner_index(i)] = str(actor)
	flight = 0
	point = 0
	faces.clear()
	queue_redraw()

func _finish(local: bool) -> void:
	progress = 1
	if "0" not in owners:
		result = _winner()
		_result(result)
		if local and active:
			_send_soon()
		return
	if local:
		passed = _miss(trail)
		if passed:
			_send_soon()
	elif active:
		_save()
	_refresh()

## Sends a finished turn. Waits for an open menu to close, since a turn can't be sent behind it.
func _send_soon() -> void:
	var turn := data
	await get_tree().create_timer(0.68).timeout
	while is_inside_tree() and is_same(data,turn) and not ended and (_settings_open or _rules_open):
		await get_tree().process_frame
	if is_inside_tree() and is_same(data,turn) and active and (passed or ended):
		_submit()

func _star(pos: Vector2, r: float, n: int, color: Color) -> void:
	var points := PackedVector2Array()
	for i in n*2:
		points.append(pos+Vector2.UP.rotated(i*PI/n)*r*(0.49 if i%2 else 1.0))
	draw_colored_polygon(points,color)

func _icon(k: int) -> void:
	var c: Color = COLORS[k]
	var o := Vector2.ZERO
	match k:
		0: _star(o,39,5,c)
		1:
			for x in [-14,14]:
				draw_circle(Vector2(x,-10),19,c,true,-1,true)
			draw_colored_polygon(PackedVector2Array([Vector2(-31,-1),Vector2(31,-1),Vector2(0,34)]),c)
		2:
			draw_colored_polygon(PackedVector2Array([Vector2(-36,-10),Vector2(-20,-27),Vector2(20,-27),Vector2(36,-10),Vector2(0,34)]),c)
			draw_line(Vector2(-31,-9),Vector2(31,-9),Color.WHITE,3,true)
			draw_line(Vector2(-12,-8),Vector2(0,29),Color.WHITE,3,true)
		3:
			draw_circle(o,33,c,true,-1,true)
			draw_circle(Vector2(15,-12),28,PAPER,true,-1,true)
			_star(Vector2(16,-10),14,4,GOLD)
		4:
			_star(o,40,10,c)
			draw_circle(o,23,GOLD,true,-1,true)
		5:
			draw_circle(o,31,c,true,-1,true)
			draw_arc(o,16,0,TAU,40,PAPER,8,true)
		6:
			for i in 6:
				draw_circle(Vector2.UP.rotated(i*TAU/6)*21,14,c,true,-1,true)
			draw_circle(o,13,GOLD,true,-1,true)
		7:
			draw_circle(o,26,c,true,-1,true)
			draw_line(Vector2(-36,15),Vector2(36,-15),Color("ef9d47"),9,true)
		8:
			draw_colored_polygon(PackedVector2Array([Vector2(4,-38),Vector2(-29,5),Vector2(-5,5),Vector2(-11,38),Vector2(30,-8),Vector2(6,-8),Vector2(15,-38)]),c)
		9:
			for x in [-19,19]:
				for y in [-12,12]:
					draw_circle(Vector2(x,y),17,c,true,-1,true)
			draw_line(Vector2(0,-23),Vector2(0,23),NAVY,9,true)
		10:
			for x in [-17,17]:
				draw_line(Vector2(x,11),Vector2(5,-28),Color("259973"),6,true)
				draw_circle(Vector2(x,12),16,c,true,-1,true)
		11:
			_star(o,38,4,c)
			draw_circle(o,9,PAPER,true,-1,true)

func _tile(i: int, highlight: Color) -> void:
	var rect := _card_rect(i)
	var pos := rect.get_center()
	var flip := float(faces.get(i,0))
	var moving := flight > 0 and faces.has(i)
	var angle := 0.0
	var scale_factor := 1.0
	if moving:
		var target: Vector2 = heads[int(actor != seat)]
		var side := -1 if i == faces.keys()[0] else 1
		pos = pos.lerp(target,flight)+Vector2(side*49,-64)*sin(PI*flight)
		scale_factor = 1-0.88*flight
		angle = side*flight*0.4
	var size_px := rect.size
	draw_set_transform(pos,angle,Vector2(maxf(0.012,absf(cos(PI*flip))),1)*scale_factor)
	var box := Rect2(-size_px/2,size_px)
	_card(box,Color("172349"),15)
	box.position.y -= 5
	var face := flip >= 0.5
	var r := minf(size_px.x,size_px.y)
	_card(box,PAPER if face else Color("6353cf"),15,highlight if face else Color("9a96ff"),4)
	draw_set_transform(pos-Vector2(0,5),angle,Vector2(maxf(0.012,absf(cos(PI*flip))),1)*scale_factor*r/96)
	if face:
		_icon(_owner_index(i))
	else:
		_star(Vector2.ZERO,31,4,Color("b5caff"))
		_star(Vector2.ZERO,17,4,Color("eef6ff"))
		for v in [-1,1]:
			draw_circle(Vector2(30,30)*v,3,Color("b5caff"),true,-1,true)
	draw_set_transform(Vector2.ZERO)

## The spot a card leaves on the table, marked with the color of whoever won it.
func _slot(i: int, claimed: int) -> void:
	var rect := _card_rect(i)
	_card(rect.grow(-3),Color(0,0,0,0.17),14,Color(0,0,0,0.12),2)
	if claimed:
		var r := minf(rect.size.x,rect.size.y)
		draw_circle(rect.get_center(),r*0.27,Color(SIDE[claimed],0.9),true,-1,true)
		_star(rect.get_center(),r*0.17,5,PAPER)

func _draw() -> void:
	if not is_node_ready():
		return
	var ink := PAPER if dark else NAVY
	draw_rect(Rect2(Vector2.ZERO,size),Color("161939") if dark else Color("fff0df"))
	_header("",[owners.count("1"),owners.count("2")],ink)
	if status == "Invalid turn" or deck.length() != grid.x*grid.y or owners.length()*2 != deck.length():
		return
	_card(Rect2(arena.position+Vector2(0,7),arena.size).grow(20),Color(0,0,0,0.22),34)
	_card(arena.grow(20),Color("1d5b57") if dark else Color("2f9180"),34,Color("8a5a3c") if dark else Color("c98a56"),7)
	_card(arena.grow(8),Color.TRANSPARENT,24,Color(1,1,1,0.16),2)
	for i in deck.length():
		var claimed := int(owners[_owner_index(i)])
		if claimed or faces.has(i):
			_slot(i,claimed)
		if claimed:
			continue
		if flight <= 0 or not faces.has(i):
			_tile(i,SIDE[actor] if progress < 1 else SIDE[seat])
	if flight > 0:
		for i in faces:
			_tile(i,GOLD)
	if point > 0 and point < 1:
		var offset := 1 if actor == seat else -1
		var pos: Vector2 = heads[int(actor != seat)]+Vector2(offset*86,40-62*point)
		_label(pos+Vector2(1,2),"+1",34,Color(NAVY,1-point),80,true)
		_label(pos,"+1",34,Color(GOLD,1-point),80,true)
