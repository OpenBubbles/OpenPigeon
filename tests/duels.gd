extends SceneTree

var checks := 0
var failures := 0

func _initialize() -> void:
	run.call_deferred()

func check(value: bool, label: String) -> void:
	checks += 1
	if not value:
		failures += 1
		push_error(label)

func finish(g) -> void:
	if g.motion:
		g.motion.kill()
	g.progress = 1
	g._refresh()

func play(g, square: int) -> void:
	check(g.active, "inactive: %s, %s" % [g.status, g.detail])
	g._choose(square)
	if g.active and g.result:
		check(g.get_node("Send").disabled and not g.ended, "automatic winning move")
		g.motion.custom_step(3.0)
	else:
		g._submit()
	finish(g)

func run() -> void:
	var t = load("res://tictactoe/tictactoe.tscn").instantiate()
	root.add_child(t)
	await process_frame
	Engine.time_scale = 8
	check(t.rules_button.position.x < t.settings_button.position.x and t.heads[0].y < 150,"top avatars and flipped buttons")
	var touch := InputEventScreenTouch.new()
	touch.position = t.arena.get_center()
	touch.pressed = true
	t._gui_input(touch)
	var mouse := InputEventMouseButton.new()
	mouse.button_index = MOUSE_BUTTON_LEFT
	mouse.device = InputEvent.DEVICE_ID_EMULATION
	mouse.position = touch.position
	mouse.pressed = true
	t._gui_input(mouse)
	check(t.preview_progress == 0, "selected X starts blank")
	await t.preview_motion.finished
	check(t.preview_progress == 1, "selected X drawn")
	check(t.selected == 4 and t.get_node("Send").visible and not t.get_node("Send").disabled,"touch followed by synthetic click")
	t._gui_input(touch)
	check(t.selected == -1 and t.get_node("Send").disabled,"second touch cancels")
	for move in [0,3,1,4,2]:
		play(t,move)
	check(t.result == 1 and t.data.get("winner") == t.DEV_UUID+"|1" and not t.active,"X wins")
	var completed = JSON.stringify(t.data)
	for viewer in [t.DEV_UUID,"guest","spectator"]:
		t.data = {}
		t.my_uuid = viewer
		t._receive_game_data(completed)
		check(t.progress == 0 and not t.ended and not t.active,"replay before result")
		t.motion.custom_step(1.44)
		check(t.progress == 1 and t.line_progress > 0 and t.line_progress < 1 and not t.ended,"winning stroke after last move")
		await t.motion.finished
		check(t.ended and t.line_progress == 1 and t.get_node("WinLossLabel").visible,"completed replay result")
	t._restart(0)
	for move in [0,1,2,4,3,7]:
		play(t,move)
	check(t.result == 2 and t.data.get("winner") == "guest|1","O wins")
	t._restart(0)
	for move in [0,1,2,4,3,5,7,6,8]:
		play(t,move)
	check(t.result == 3 and t.data.get("winner").ends_with("|0"),"draw")
	t._restart(2)
	for move in [0,1,3,4,8,6,2]:
		play(t,move)
	check(t.cells == "021120201" and t.order == "134862","oldest removed")
	t._restart(1)
	for i in 81:
		check(t._index(t._sector(i), t._small(i)) == i,"grid mapping")
	play(t,40)
	check(t.target == 4 and not t._legal(40) and not t._legal(0) and t._legal(30), "forced board")
	play(t,30)
	check(t.target == 0,"top left")
	var base = t.data.duplicate()
	t.my_uuid = "observer"
	base.num = "4"
	t._receive_game_data(JSON.stringify(base))
	check(t.spectator_mode and not t.active,"spectator")
	t._restart(1)
	var d = t.data.duplicate()
	d.merge({"map":"111111110"+"0".repeat(72),"move":"0,8,1","player":"1","player1":t.DEV_UUID,"sender":t.DEV_UUID,"num":"20","winner":t.DEV_UUID+"|1"},true)
	t._receive_game_data(JSON.stringify(d))
	check(t.result == 1 and not t.active,"ultimate win")
	t._restart(1)
	d = t.data.duplicate()
	d.merge({"map":"111"+"0".repeat(78),"move":"3,3,2","num":"3"},true)
	t._receive_game_data(JSON.stringify(d))
	check(t.target == -1 and t._legal(80) and not t._legal(9),"closed destination")
	d.num = "2"
	t._receive_game_data(JSON.stringify(d))
	check(t.data.num == "3","stale turn rejected")
	d.num = "4"
	d.move = "9,9,1"
	t._receive_game_data(JSON.stringify(d))
	check(not t.active and t.status == "Invalid turn","invalid move")
	t.queue_free()
	var g = load("res://rps/rps.tscn").instantiate()
	root.add_child(g)
	await process_frame
	Engine.time_scale = 12
	var bad = g.data.duplicate()
	bad.merge({"num":"3","move":"1","round":"2","score1":"1","score2":"0","replay":"0,0"},true)
	g._receive_game_data(JSON.stringify(bad))
	check(not g.active and g.status == "Invalid turn","scored tie rejected")
	var outcomes := [[0,2,1],[1,0,2],[2,1,0]]
	for a in 3:
		for b in 3:
			g._restart(0)
			g._choose(a)
			g._submit()
			check(g.phase == "answer" and g.data.move == str(a) and g.pair.is_empty(),"hidden lead")
			g._choose(b)
			g._submit()
			check(g.phase == "reveal" and g.pair == [a,b] and g.deciding == outcomes[a][b] and g.scores == [0,0], "reveal %d vs %d" % [a,b])
			g.motion.custom_step(0.85)
			check(g.phase == "reveal" and g.spin > 0.5 and g.spin < 1 and g.scores == [0,0], "slowing reel")
			g.motion.custom_step(g.SPIN)
			check(g.spin == 1 and g.phase == "reveal", "reel settled before fight")
			g.motion.custom_step(0.85)
			check(g.phase == "fight" and g.scores == [0,0], "fight before point")
			g.motion.custom_step(1.5)
			check(g.phase == "award" and g.scores == [int(g.deciding==1),int(g.deciding==2)],"award")
			await g.motion.finished
			check(g.phase == "follow" and g.active and g.seat == 2 and g.round_no == 2,"choose next lead")
	for mode in 2:
		for win in [1,2]:
			g._restart(mode)
			g._choose(0 if g.seat == win else 2)
			g._submit()
			for n in range(mode+2):
				g._choose(0 if g.seat == win else 2)
				g._submit()
				await g.motion.finished
				if n < mode+1:
					g._choose(0 if g.seat == win else 2)
					g._submit()
					check(g.phase == "reveal" and g.scores[win-1] == n,"incoming replay")
					await g.motion.finished
					check(g.phase == "answer" and g.scores[win-1] == n+1,"replay awarded once")
			await create_timer(1.0).timeout
			check(g.match_winner == win and not g.active and g.data.has("winner") and g.ended, "match end %d %d" % [mode,win])
	g.queue_free()
	await process_frame
	await simulate("tictactoe", [0,4,1,5,2])
	await simulate("rps", [0,2,2,0])
	await simulate("rps", [2,0,0,2])
	await code_checks()
	await memory_checks()
	await exchange("codecracker")
	await exchange("memorymatch")
	Engine.time_scale = 1
	await process_frame
	await create_timer(0.75).timeout
	print("Duel checks: %d, failed: %d" % [checks,failures])
	quit(1 if failures else 0)

class TestBridge:
	var sent := {}
	var saved := "{}"
	var count := 0
	func hasPendingSend(): return false
	func saveTurnProgress(raw): saved = raw
	func getTurnProgress(): return saved
	func updateGameData(raw):
		sent = JSON.parse_string(raw)
		count += 1
		return true

func simulate(id: String, picks: Array) -> void:
	var scene = load("res://"+id+"/"+id+".tscn")
	var players := [scene.instantiate(),scene.instantiate()]
	var msg := {"num":"1","player":"2","sender":"two","player2":"two","version":"2" if id=="rps" else "1","id":"local-check","mode":"0","game":id}
	for i in 2:
		var g = players[i]
		root.add_child(g)
		g.appPlugin = TestBridge.new()
		g.my_uuid = ["one","two"][i]
		g.data = {}
		g._receive_game_data(JSON.stringify(msg))
	check(players[1].waiting_label.visible and not players[0].waiting_label.visible,"waiting on first move")
	var turn := 0
	for pick in picks:
		var actor = players[turn%2]
		var receiver = players[1-turn%2]
		check(actor.active and not receiver.active, id+" active role")
		actor._choose(pick)
		check(JSON.parse_string(actor.appPlugin.saved).pick == str(pick),"saved turn")
		var before = actor.appPlugin.count
		if id == "tictactoe" and actor.result:
			check(actor.get_node("Send").disabled and actor.appPlugin.count == before,"no manual send on win")
			await actor.motion.finished
		else:
			actor._submit()
		if id == "rps" and actor.phase == "reveal":
			check(actor.appPlugin.count == before and actor.active, "no early send")
			if turn == 1:
				actor.data = {}
				actor._receive_game_data(JSON.stringify(msg))
				check(actor.phase == "reveal" and actor.pair.size() == 2, "interrupted battle restored")
			await actor.motion.finished
			if not actor.ended:
				check(actor.phase == "follow" and actor.active and actor.appPlugin.count == before, "same player follows")
				actor.data = {}
				actor._receive_game_data(JSON.stringify(msg))
				check(actor.phase == "follow" and actor.scores == [int(picks[0]==0),int(picks[0]==2)], "locked reply restored")
				continue
			check(actor.get_node("WinLossLabel").visible and actor.appPlugin.count == before, "result before auto-send")
			await create_timer(1.2).timeout
		if id == "rps" and not actor.ended:
			check(actor._shown_pick() == pick,"visible while sending")
		var sent = actor.appPlugin.sent
		check(not sent.is_empty() and not actor.active and actor.appPlugin.count == before+1,"single pending send")
		for k in sent:
			check(sent[k] is String, "string data "+k)
		msg.merge(sent,true)
		msg.num = str(turn+2)
		msg.player = str(turn%2+1)
		msg.player1 = "one"
		msg.sender = actor.my_uuid
		actor.appPlugin.saved = "{}"
		actor._on_send_game_complete()
		check(not actor.sending and not actor.active and actor.data.num == msg.num, "ack")
		if id == "rps" and not actor.ended:
			check(actor._shown_pick() == pick,"visible after send")
		var received_before = receiver.appPlugin.count
		receiver._receive_game_data(JSON.stringify(msg))
		if id == "rps":
			if turn == 0:
				check(receiver._shown_pick() == -1, "opponent lead stays hidden")
			else:
				check(receiver.pair[receiver.seat-1] == int(receiver.appPlugin.sent.move) and receiver.spin == 0,"replaying own throw")
		if receiver.progress < 1:
			await receiver.motion.finished
		check(receiver.status != "Invalid turn", "remote replay")
		if id == "tictactoe":
			check(actor.cells == receiver.cells, "synced boards")
		else:
			check(actor.scores == receiver.scores and str(actor.scores[0]) == msg.score1 and str(actor.scores[1]) == msg.score2, "synced scores")
		if turn == 0:
			await create_timer(3.9).timeout
			check(actor.waiting_label.visible and not receiver.waiting_label.visible, "sent to waiting")
		check(receiver.appPlugin.count == received_before,"no echo")
		turn += 1
	check(msg.has("winner") and not players[0].active and not players[1].active and players[0].ended and players[1].ended, "both finished")
	for g in players:
		g.queue_free()

func settle(g) -> void:
	if g.motion and g.motion.is_valid():
		g.motion.custom_step(30.0)

func code_checks() -> void:
	var c = load("res://codecracker/codecracker.tscn").instantiate()
	root.add_child(c)
	await process_frame
	check(c._clue("1122","2111") == Vector2i(1,2),"duplicate dots count once")
	check(c._clue("12345","54321") == Vector2i(1,4),"five dots")
	for mode in 4:
		for won in [1,2,3]:
			c._restart(mode)
			settle(c)
			var n = 4+mode%2
			check(c.active and c.length == n and c.choosing == (mode < 2),"code mode")
			if mode < 2:
				for who in [1,2]:
					check(c.seat == who and c.entry.is_empty(),"private setup")
					c._tap(c.arena.position + c.arena.size*Vector2(0.5,0.49))
					check(c.entry.length() == n,"shuffle")
					c.entry = str(who).repeat(n)
					c._submit()
					settle(c)
			var codes = c.secrets.duplicate()
			check(c.active and not c.choosing and c.seat == 1,"first guess")
			for who in [1,2]:
				var target: String = codes[2-who]
				check(target.length() == n and c.secrets == codes,"shared code state")
				var miss = ("2" if target[0]=="1" else "1")+target.substr(1)
				c.entry = target if who == won or won == 3 else miss
				c._submit()
				check(c.progress == 0 or c.result,"guess is replayed first")
				check(not c.revealed,"code hidden during the replay")
				settle(c)
				if who == 1:
					check(c.seat == 2 and c.active and c.progress == 1 and not c.data.has("winner"),"equal attempts")
			check(c.result == won and not c.active and c.data.has("winner"),"code winner")
			check(c.ended and c.revealed and c.view == 1,"code outcome")
	c._restart(0)
	c.appPlugin = TestBridge.new()
	c._tap(c.arena.position+c.arena.size*Vector2(0.09,0.91))
	var initial = JSON.stringify(c.data)
	c.data = {}
	c._receive_game_data(initial)
	check(c.entry == "1" and c._updates().is_empty(),"partial secret restored")
	c.queue_free()

func memory_pick(m, i: int) -> void:
	m._tap(m._card_rect(i).get_center())
	m.motion.custom_step(3.0)

func memory_checks() -> void:
	var m = load("res://memorymatch/memorymatch.tscn").instantiate()
	root.add_child(m)
	await process_frame
	for mode in 3:
		m._restart(mode)
		var n = [6,8,12][mode]
		check(m.deck.length()==n*2 and m.owners == "0".repeat(n),"pair count")
		for i in n:
			check(m.deck.count(m.IDS[i]) == 2,"pair generated")
		m.deck = m.IDS.left(n).repeat(2)
		memory_pick(m,0)
		m._tap(m._card_rect(0).get_center())
		check(m.selected == 0 and not m.passed,"no double pick")
		memory_pick(m,n)
		check(m.owners[0] == "1" and m.active and not m.passed and m._updates().is_empty(),"point and another try")
		memory_pick(m,1)
		memory_pick(m,2)
		check(m.passed and m.faces.is_empty() and m.trail.length()==4,"miss flips back")
		m._tap(m._card_rect(3).get_center())
		check(m.selected == -1,"miss locks cards")
		m._submit()
		check(m.progress == 0 and m.seat == 2 and m.owners[0] == "0","replay starts before score")
		m.motion.custom_step(6.0)
		check(m.owners[0] == "1" and m.progress == 1 and m.active,"replay scores once")
		for i in range(1,n):
			memory_pick(m,i)
			memory_pick(m,i+n)
		check(m.result == 2 and m.ended,"last pair ends match")
		await create_timer(1.1).timeout
		check(m.data.get("winner") == "guest|1" and not m.active,"memory auto send")
		var completed = JSON.stringify(m.data)
		m.my_uuid = "observer"
		m.data = {}
		m._receive_game_data(completed)
		m.motion.custom_step(40.0)
		check(m.ended and m.spectator_mode and m.owners.count("2") == n-1,"final replay")
	m._restart(0)
	m.appPlugin = TestBridge.new()
	m.deck = "ABCDEFABCDEF"
	var initial = JSON.stringify(m.data)
	memory_pick(m,2)
	m.data = {}
	m._receive_game_data(initial)
	check(m.deck == "ABCDEFABCDEF" and m.selected == 2 and m.faces.has(2),"restored first card")
	memory_pick(m,8)
	memory_pick(m,0)
	memory_pick(m,5)
	m.data = {}
	m._receive_game_data(initial)
	check(m.owners == "001000" and m.passed and m.trail == "CIAF","restored match and pass")
	check(m._apply("000000","AA",1).is_empty() and m._apply("000000","AGAG",1).is_empty(),"invalid pairs")
	m.owners = "111222"
	check(m._winner() == 3,"memory tie")
	m.queue_free()

func exchange(id: String) -> void:
	var scene = load("res://"+id+"/"+id+".tscn")
	var players := [scene.instantiate(),scene.instantiate()]
	var msg := {"num":"1","player":"2","sender":"two","player2":"two","version":"1","id":"exchange","mode":"0","game":id,"move":""}
	for i in 2:
		var g = players[i]
		root.add_child(g)
		g.appPlugin = TestBridge.new()
		g.my_uuid = ["one","two"][i]
		g.data = {}
		g._receive_game_data(JSON.stringify(msg))
	for turn in (4 if id == "codecracker" else 2):
		var a = players[turn%2]
		var b = players[1-turn%2]
		check(a.active and not b.active and a.progress == 1,id+" turn")
		if id == "codecracker":
			for digit in ["1123","4456","4456","1111"][turn]:
				a._tap(a.arena.position+a.arena.size*Vector2(50+(int(digit)-1)*92,511)/560)
			check(not a.get_node("Send").disabled,"ready to send")
			check(a.view == int(turn > 1),"typing on the right board")
			a._submit()
		elif turn == 0:
			a.deck = "ABCDEFABCDEF"
			for i in [0,6,1]:
				memory_pick(a,i)
			a._rules_open = true
			memory_pick(a,2)
			await create_timer(1.2).timeout
			check(not a.sending and a.active and a.get_node("Send").disabled,"miss waits for an open menu")
			a._rules_open = false
			await create_timer(1.0).timeout
		else:
			for i in range(1,6):
				memory_pick(a,i)
				memory_pick(a,i+6)
			await create_timer(1.0).timeout
		var count = b.appPlugin.count
		check(a.sending and a.appPlugin.sent.has("avatar%d" % a.seat),id+" dispatched")
		msg.merge(a.appPlugin.sent,true)
		msg.num = str(turn+2)
		msg.player1 = "one"
		msg.sender = a.my_uuid
		msg.player = str(a.seat)
		a.appPlugin.saved = "{}"
		a._on_send_game_complete()
		b._receive_game_data(JSON.stringify(msg))
		if id == "codecracker" and turn == 2:
			check(a.view == 1 and a.holding and b.view == 0 and b.placed == 0,"both start where the guess was made")
			a.motion.custom_step(1.0)
			a._wait()
			check(a.mark == 1 and a.view == 1 and not a.waiting_label.visible,"clue stays up")
			b.motion.custom_step(1.2)
			check(b.placed > 0 and b.placed < 4 and b.mark == 0 and b.view == 0,"dots placed in order")
			a.motion.custom_step(3.5)
			check(a.view == 1,"holds for five seconds")
			settle(a)
			check(a.view == 0 and not a.holding and b.view == 0,"back to own board")
		settle(b)
		if msg.has("winner") and id == "codecracker":
			settle(a)
		check(b.status != "Invalid turn" and count == b.appPlugin.count,id+" no echo")
		if id == "memorymatch":
			check(a.owners == b.owners and a.deck == b.deck,"same deck and claims")
		else:
			check(a.secrets == b.secrets and a.guesses == b.guesses,"same codes and guesses")
	check(players[0].ended and players[1].ended and players[0].result == players[1].result,id+" both finished")
	check(msg.get("winner") == ("two|-1" if id == "codecracker" else "two|1"),id+" winner payload")
	for g in players:
		g.queue_free()
