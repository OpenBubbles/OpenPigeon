extends "res://global/duel.gd"

const MODES := ["Best of 3", "Best of 5"]
const ITEMS := ["Rock", "Paper", "Scissors"]
const COLORS := [Color("b59aff"), Color("49dbbc"), Color("ff8069")]
const BEATS := ["Rock crushes scissors", "Paper covers rock", "Scissors cut paper"]
const FILES := ["rock","paper","scissors"]
const SPIN := 1.65
const REVEAL := 0.85
const FADE := 0.28
const FIGHT := 1.55
const PAUSE := 1.65
var phase := "lead"
var goal := 2
var round_no := 1
var scores := [0,0]
var pair := []
var deciding := 0
var match_winner := 0
var local_fight := false
var vs_alpha := 1.0
var point_time := 0.0
var spin := 1.0
@onready var reel_mask := Node2D.new()
@onready var reel := Node2D.new()

func _on_game_ready() -> void:
	super()
	reel_mask.clip_children = CanvasItem.CLIP_CHILDREN_ONLY
	reel_mask.hide()
	add_child(reel_mask)
	move_child(reel_mask, 0)
	reel_mask.add_child(reel)
	reel_mask.draw.connect(func(): reel_mask.draw_circle(Vector2.ZERO, arena.size.x*0.17-3, Color.WHITE, true, -1, true))
	reel.draw.connect(_draw_reel)

func _draw_reel() -> void:
	if phase != "reveal" or spin >= 1 or pair.is_empty():
		return
	var distance := (7 + int(pair[2-seat])) * spin
	var first := floori(distance)
	var w := arena.size.x
	for i in [first,first+1]:
		var offset := Vector2(0,(distance-i)*w*0.31)
		if i > 0:
			_piece((i-1)%3,offset,w*0.124,0,1,0,0,reel)
		else:
			_label(offset,"?",74,Color("849bc4"),120,true,reel)

func _shown_pick() -> int:
	if spectator_mode:
		return -1
	if active or sending:
		return selected
	if data.get("sender") == my_uuid and data.get("move") in ["0","1","2"]:
		return int(data.move)
	return -1

func _modes() -> Array: return MODES
func _get_rules_title() -> String: return "Rock Paper Scissors"
func _get_music_stream() -> AudioStream: return _audio("rps.ogg")

func _get_rules_text() -> String:
	return "Rock crushes scissors. Paper covers rock. Scissors cut paper. Ties score nothing.\n\nChoose your first throw and tap Send. If your opponent has already picked, choose your response and tap Play. Once the fight ends, pick the next throw and send it with the replay.\n\nThe first player to two or three points wins. The final result is sent automatically."

static func _beats(a: int, b: int) -> int:
	return 0 if a == b else (1 if (a - b + 3) % 3 == 1 else 2)

func _load_turn() -> bool:
	if data.get("mode") not in ["0","1"]:
		return false
	for field in ["round","score1","score2"]:
		if data.has(field) and not str(data[field]).is_valid_int():
			return false
	goal = 2 + int(data.mode)
	round_no = int(data.get("round",1))
	scores = [int(data.get("score1",0)),int(data.get("score2",0))]
	var num := int(data.num)
	var final := data.has("winner")
	var move := str(data.get("move",""))
	var replay := str(data.get("replay",""))
	if num < 1 or round_no != maxi(1,num-1-int(final)) or mini(scores[0],scores[1]) < 0 or scores[0]+scores[1] > maxi(0,num-2):
		return false
	if (num == 1 or final) and not move.is_empty() or (num > 1 and not final and move not in ["0","1","2"]):
		return false
	if int(data.player) != 1 + num % 2 or (num >= 3) != (not replay.is_empty()):
		return false
	pair = []
	local_fight = false
	deciding = 0
	point_time = 0
	match_winner = 0
	vs_alpha = 1
	spin = 1
	phase = "lead" if num == 1 else "answer"
	if selected not in [0,1,2]:
		selected = -1
	if not replay.is_empty():
		var parts := replay.split(",")
		if parts.size() != 2 or parts[0] not in ["0","1","2"] or parts[1] not in ["0","1","2"]:
			return false
		pair = [int(parts[0]),int(parts[1])]
		deciding = _beats(pair[0],pair[1])
		if (deciding and scores[deciding-1] < 1) or (not deciding and scores[0]+scores[1] > num-3):
			return false
	if final:
		if not deciding or scores[deciding-1] != goal or scores[2-deciding] >= goal:
			return false
		if data.winner != data.sender + ("|1" if deciding == int(data.player) else "|-1"):
			return false
		match_winner = deciding
	elif maxi(scores[0],scores[1]) >= goal:
		return false
	var locked := int(saved.get("locked",-1))
	if active and locked in [0,1,2] and phase == "answer":
		_resolve(locked,true)
	elif not pair.is_empty() and (final or data.sender != my_uuid) and selected < 0:
		if deciding:
			scores[deciding-1] -= 1
		_battle(false)
	else:
		pair.clear()
		_refresh()
	return true

func _resolve(pick: int, restored := false) -> void:
	pair = [pick,int(data.move)] if seat == 1 else [int(data.move),pick]
	deciding = _beats(pair[0],pair[1])
	if not restored:
		selected = -1
		saved = {"locked":str(pick),"pick":"-1"}
		save_turn_progress(saved)
	if restored and saved.get("played") == "1" and (not deciding or scores[deciding-1]+1 < goal):
		if deciding:
			scores[deciding-1] += 1
		phase = "follow"
		round_no += 1
		_refresh()
	else:
		_battle(true)

func _battle(local: bool) -> void:
	local_fight = local
	phase = "reveal"
	selected = -1
	progress = 0
	point_time = 0
	vs_alpha = 1
	_refresh()
	spin = 0
	motion = create_tween()
	motion.tween_method(func(t: float):
		spin = t
		queue_redraw(),0.0,1.0,SPIN).set_trans(Tween.TRANS_QUAD).set_ease(Tween.EASE_OUT)
	motion.tween_interval(REVEAL)
	motion.tween_method(func(a: float):
		vs_alpha = a
		queue_redraw(),1.0,0.0,FADE)
	motion.tween_callback(func(): phase = "fight")
	motion.tween_method(func(t: float):
		progress = t
		queue_redraw(),0.0,1.0,FIGHT)
	motion.parallel().tween_callback(_impact).set_delay(FIGHT*0.44)
	motion.tween_callback(_award)
	motion.tween_method(func(t: float):
		point_time = t
		queue_redraw(),0.0,1.0,1.05)
	motion.tween_interval(PAUSE-1.05)
	motion.tween_callback(_advance)

func _impact() -> void:
	var a := mini(pair[0],pair[1])
	var b := maxi(pair[0],pair[1])
	_sfx("rps_%s_%s.wav" % [FILES[a],FILES[b]])

func _award() -> void:
	phase = "award"
	if deciding:
		scores[deciding-1] += 1
		if scores[deciding-1] == goal:
			match_winner = deciding
	_refresh()

func _advance() -> void:
	if match_winner:
		phase = "over"
		_result(match_winner)
		if local_fight and active:
			var turn := data.num as String
			await get_tree().create_timer(0.65).timeout
			if data.num == turn and phase == "over" and active and not sending:
				_submit()
		return
	if local_fight:
		saved.played = "1"
		save_turn_progress(saved)
		phase = "follow"
		round_no += 1
	else:
		phase = "answer"
		pair = []
	_refresh()

func _refresh() -> void:
	status = ""
	detail = ""
	if phase == "award":
		status = BEATS[pair[deciding-1]] if deciding else "Tie!"
	elif phase in ["reveal","fight"]:
		_action("Play",false)
		return
	elif active:
		status = "Choose your throw" if selected < 0 else ITEMS[selected] + " selected"
		if phase == "answer":
			detail = "Play against their hidden throw"
	elif not ended:
		_wait()
	_action("Play" if phase == "answer" else "Send",active and selected >= 0 and phase in ["lead","answer","follow"])

func _submit() -> void:
	if not active or sending or (not ended and (_settings_open or _rules_open)):
		return
	if phase == "answer" and selected in [0,1,2]:
		_resolve(selected)
	elif phase in ["lead","follow","over"]:
		super()

func _updates() -> Dictionary:
	if not match_winner and selected not in [0,1,2]:
		return {}
	var out := {"round":str(round_no),"score1":str(scores[0]),"score2":str(scores[1]),"move":"" if match_winner else str(selected),"replay":"" if pair.is_empty() else "%d,%d" % pair}
	if match_winner:
		out.winner = my_uuid + ("|1" if match_winner == seat else "|-1")
	return out

func _choice(i: int) -> Rect2:
	var w := arena.size.x / 3
	return Rect2(arena.position + Vector2(i*w, w*2.04) + Vector2(5,0), Vector2(w-10, w*0.96))

func _tap(at: Vector2) -> void:
	if phase not in ["lead","answer","follow"]:
		return
	for i in 3:
		if _choice(i).has_point(at):
			_choose(i)

func _poly(coords: Array, fill: Color, edge := 0.0, canvas: CanvasItem = self) -> void:
	var points := PackedVector2Array()
	for i in range(0,coords.size(),2):
		points.push_back(Vector2(coords[i],coords[i+1]))
	canvas.draw_colored_polygon(points, fill)
	if edge > 0:
		points.push_back(points[0])
		canvas.draw_polyline(points, NAVY, edge, true)

func _piece(kind: int, at: Vector2, radius: float, angle := 0.0, squash := 1.0, cut := 0.0, fold := 0.0, canvas: CanvasItem = self) -> void:
	canvas.draw_set_transform(at, angle, Vector2(1,squash)*radius/64.0)
	match kind:
		0:
			_poly([-60,15,-43,-28,-13,-50,32,-42,56,-13,60,26,28,49,-28,46], Color("7561b4"), 7,canvas)
			_poly([-57,14,-40,-27,-16,-46,-24,1], Color("cbbfff"),0,canvas)
			_poly([-16,-46,30,-39,52,-13,6,-10,-24,1], Color("a690f0"),0,canvas)
			_poly([-24,1,6,-10,26,20,-28,42], Color("907ae0"),0,canvas)
			_poly([-57,14,-24,1,-28,42],Color("a994f4"),0,canvas)
			_poly([26,20,57,24,28,46,-28,42], Color("544894"),0,canvas)
			canvas.draw_line(Vector2(-33,-23),Vector2(-17,-34),PAPER,5,true)
		1:
			var split := cut*30
			for side in [-1,1]:
				canvas.draw_set_transform(at + Vector2(side*split,side*split*0.4)*radius/64,angle+side*cut*0.45,Vector2(1,squash)*radius/64)
				if side == -1:
					_poly([-43,-55,0,-55,0,56,-43,56],Color("fffbed"),0,canvas)
					canvas.draw_polyline(PackedVector2Array([Vector2(0,-55),Vector2(-43,-55),Vector2(-43,56),Vector2(0,56)]),NAVY,6,true)
				else:
					_poly([0,-55,15,-55,43,-27,43,56,0,56],Color("fffbed"),0,canvas)
					_poly([15,-55,43,-27,15,-27], COLORS[1],0,canvas)
					canvas.draw_polyline(PackedVector2Array([Vector2(15,-55),Vector2(15,-27),Vector2(43,-27)]),NAVY,4,true)
					canvas.draw_polyline(PackedVector2Array([Vector2(0,-55),Vector2(15,-55),Vector2(43,-27),Vector2(43,56),Vector2(0,56)]),NAVY,6,true)
				for y in [-10,7,24]:
					canvas.draw_line(Vector2(0,y),Vector2(side*29,y),Color("23ad9e"),4,true)
				if fold > 0:
					var x: float = side*43
					_poly([x,-51 if side < 0 else -27,x,53,x*(1-fold),31,x*(1-fold),-25],COLORS[1],3,canvas)
		2:
			for side in [-1,1]:
				var axis: float = angle + side*(0.42-0.36*cut)
				var basis := Vector2(side,squash)*radius/64
				canvas.draw_set_transform(at,axis,basis)
				_poly([-7,6,-7,-26,-5,-47,-1,-61,3,-69,6,-67,8,-55,9,-12,9,8,4,18,-3,27,-9,31,-16,25,-7,15],Color("b9cfe7"),4,canvas)
				_poly([1,0,2,-39,4,-61,6,-54,7,-10,6,0],Color("f8fcff"),0,canvas)
				canvas.draw_line(Vector2(-4,-6),Vector2(-2,-40),Color("7795b7"),2,true)
				var grip := Vector2(-19,41)
				var arc := PackedVector2Array()
				for j in 41:
					var phi := j*TAU/40
					arc.append(grip + Vector2(cos(phi)*14,sin(phi)*18).rotated(0.28))
				canvas.draw_polyline(arc,NAVY,14,true)
				canvas.draw_polyline(arc,COLORS[2],6.5,true)
				canvas.draw_polyline(arc.slice(21,30),Color("ffb690"),2,true)
			canvas.draw_set_transform(at,angle,Vector2(1,squash)*radius/64)
			canvas.draw_circle(Vector2.ZERO,10,NAVY,true,-1,true)
			canvas.draw_circle(Vector2.ZERO,5,GOLD,true,-1,true)
			canvas.draw_line(Vector2(-2,2),Vector2(2,-2),NAVY,1.7,true)
	canvas.draw_set_transform(Vector2.ZERO)

func _fight(center: Vector2, width: float) -> void:
	var a: int = pair[seat-1]
	var b: int = pair[2-seat]
	var hit := smoothstep(0.24,0.5,progress)
	var recoil := smoothstep(0.55,0.91,progress)
	var impact := sin(PI * clampf((progress-0.45)/0.42,0,1))
	var r := width*0.168
	var offset := width*(0.259 - 0.149*hit + 0.121*recoil)
	var winner := -1 if a == b else (a if deciding == seat else b)
	for front in [false,true]:
		for i in 2:
			var k: int = [a,b][i]
			if (k == winner) != front:
				continue
			var dir := float(i*2-1)
			var pos := center + Vector2(dir*offset, -r*0.18*sin(progress*TAU*2))
			var angle := dir*0.18*hit
			var squash := 1.0
			var cut := 0.0
			var fold := 0.0
			if winner == -1:
				pos.x += dir*r*0.3*impact
				angle += dir*impact*0.64
				if k == 2:
					cut = impact
				if k == 1:
					pos.y += dir*r*0.35*impact
			elif winner == 0:
				if k == 0:
					pos.y -= r*0.82*sin(PI*minf(progress*2,1))
					pos.y += r*0.4*impact
				else:
					angle += 1.38*hit
					pos.y += r*0.59*hit
					squash -= 0.66*hit
			elif winner == 1:
				pos.x -= dir*offset*impact
				if k == 1:
					fold = impact
					pos.y -= r*0.56*sin(PI*hit)
				else:
					squash -= 0.46*hit
			else:
				if k == 2:
					angle -= dir*PI/2*hit
					cut = hit - recoil*0.7
				else:
					cut = smoothstep(0.48,0.91,progress)
			_piece(k, pos, r*(1+0.18*impact if front else 1-0.34*recoil if winner >= 0 else 1), angle, squash, cut, fold)
	for i in 14:
		var v := Vector2.RIGHT.rotated(i*TAU/14.0+0.12)
		var p := center + v*r*(1.1+recoil*0.64)
		if impact > 0.01:
			draw_line(p,p+v*r*0.3*impact, GOLD if i%2 else PAPER, 7*impact, true)

	if progress < 0.25:
		var enter := smoothstep(0,0.08,progress)
		var leave := smoothstep(0.17,0.25,progress)
		var zoom := width/560.0 * (0.48 + enter*0.58 - 0.06*smoothstep(0.08,0.14,progress))
		draw_set_transform(center+Vector2(width*(enter+leave-1)*0.7,0),-0.12,Vector2.ONE*zoom)
		var alpha := enter*(1-leave)
		_poly([-144,-32,157,-41,115,-15,138,27,-155,41,-106,13],Color(NAVY,alpha))
		_label(Vector2(2,4),"FIGHT!",56,Color(RED,alpha),260,true)
		_label(Vector2.ZERO,"FIGHT!",56,Color(GOLD,alpha),260,true)
		draw_set_transform(Vector2.ZERO)

func _draw() -> void:
	if not is_node_ready():
		return
	var ink := PAPER if dark else NAVY
	var border := Color("41587c") if dark else Color("b4c9e7")
	var stage := Color("203759") if dark else Color("fcfdff")
	draw_rect(Rect2(Vector2.ZERO,size),Color("0e1b32") if dark else Color("dce9f7"))
	var center := arena.get_center() - Vector2(0,arena.size.y*0.18)
	var w := arena.size.x
	_card(Rect2(arena.position,Vector2(w,w*0.64)), stage,32,border,3)
	for i in 22:
		var v := Vector2.RIGHT.rotated(i*TAU/22.0)
		draw_line(center + v*w*0.14,center + v*w*0.30,Color(ink,0.045),13,true)
	var battle := phase in ["reveal","fight","award","over"]
	_header("",scores,ink)
	reel_mask.visible = phase == "reveal" and spin < 1
	var pick := _shown_pick()
	if not battle or phase == "reveal":
		for i in 2:
			var pos := center + Vector2((i*2-1)*w*0.259,0)
			var who := seat if i==0 else 3-seat
			var alpha := vs_alpha if battle else 1.0
			draw_circle(pos,w*0.17,Color(Color("132747") if dark else Color("eaf2fe"),alpha),true,-1,true)
			draw_arc(pos,w*0.17,0,TAU,80,Color(SIDE[who],alpha),6,true)
			if i == 1 and reel_mask.visible:
				reel_mask.position = pos
				reel_mask.queue_redraw()
				reel.queue_redraw()
			elif battle:
				_piece(pair[who-1],pos,w*lerpf(0.168,0.124,alpha))
			elif i == 0 and pick >= 0:
				_piece(pick,pos,w*0.124)
			else:
				_label(pos,"?",74,Color("849bc4"),120,true)
		_label(center,"VS",35,Color(GOLD if dark else NAVY,vs_alpha if battle else 1.0),80,true)
	else:
		_fight(center,w)
		if phase == "award" and deciding:
			var side := -1 if deciding == seat else 1
			var pos := center + Vector2(side*w*0.23,-w*(0.13+0.18*point_time))
			var alpha := smoothstep(0.0,0.12,point_time)*(1-smoothstep(0.42,1,point_time))
			var size_px := int(32+24*smoothstep(0.0,0.17,point_time))
			_label(pos+Vector2(2,3),"+1",size_px,Color(NAVY,alpha),128,true)
			_label(pos,"+1",size_px,Color(GOLD,alpha),128,true)
	for i in 3:
		var box := _choice(i)
		var chosen := pick == i and not battle
		_card(box,COLORS[i] if chosen else stage,23,NAVY if chosen and not dark else (GOLD if chosen else border),5 if chosen else 2)
		_piece(i,box.get_center()-Vector2(0,box.size.y*0.08),box.size.x*0.31,0.12 if i==1 else -0.15)
		_label(box.get_center()+Vector2(0,box.size.y*0.34), ITEMS[i],25,NAVY if chosen else ink,box.size.x-12,true)
