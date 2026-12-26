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
	if g.turn_tween:
		g.turn_tween.kill()
	g.animation_progress = 1
	g._update_status()

func play(g, square: int) -> void:
	check(g.is_my_turn, "inactive: %s, %s" % [g.status_text, g.detail_text])
	g._select(square)
	if g.is_my_turn and g.game_result:
		check(g.get_node("Send").disabled and not g.game_ended, "automatic winning move")
		g.turn_tween.custom_step(3.0)
	else:
		g._on_send_pressed()
	finish(g)

func run() -> void:
	var t = load("res://tictactoe/tictactoe.tscn").instantiate()
	root.add_child(t)
	await process_frame
	Engine.time_scale = 8
	check(t.rules_button.position.x < t.settings_button.position.x and t.avatar_centers[0].y < 150,"top avatars and flipped buttons")
	var touch := InputEventScreenTouch.new()
	touch.position = t.board_rect.get_center()
	touch.pressed = true
	t._gui_input(touch)
	var mouse := InputEventMouseButton.new()
	mouse.button_index = MOUSE_BUTTON_LEFT
	mouse.device = InputEvent.DEVICE_ID_EMULATION
	mouse.position = touch.position
	mouse.pressed = true
	t._gui_input(mouse)
	check(t.preview_progress == 0, "selected X starts blank")
	await t.preview_tween.finished
	check(t.preview_progress == 1, "selected X drawn")
	check(t.selected == 4 and t.get_node("Send").visible and not t.get_node("Send").disabled,"touch followed by synthetic click")
	t._gui_input(touch)
	check(t.selected == -1 and t.get_node("Send").disabled,"second touch cancels")
	for move in [0,3,1,4,2]:
		play(t,move)
	check(t.game_result == 1 and t.game_data.get("winner") == t.DEV_UUID+"|1" and not t.is_my_turn,"X wins")
	var completed = JSON.stringify(t.game_data)
	for viewer in [t.DEV_UUID,"guest","spectator"]:
		t.game_data = {}
		t.my_uuid = viewer
		t._receive_game_data(completed)
		check(t.animation_progress == 0 and not t.game_ended and not t.is_my_turn,"replay before result")
		t.turn_tween.custom_step(1.44)
		check(t.animation_progress == 1 and t.win_line_progress > 0 and t.win_line_progress < 1 and not t.game_ended,"winning stroke after last move")
		await t.turn_tween.finished
		check(t.game_ended and t.win_line_progress == 1 and t.get_node("WinLossLabel").visible,"completed replay result")
	t._restart_local_game(0)
	for move in [0,1,2,4,3,7]:
		play(t,move)
	check(t.game_result == 2 and t.game_data.get("winner") == "guest|1","O wins")
	t._restart_local_game(0)
	for move in [0,1,2,4,3,5,7,6,8]:
		play(t,move)
	check(t.game_result == 3 and t.game_data.get("winner").ends_with("|0"),"draw")
	t._restart_local_game(2)
	for move in [0,1,3,4,8,6,2]:
		play(t,move)
	check(t.cells == "021120201" and t.move_order == "134862","oldest removed")
	t._restart_local_game(1)
	for i in 81:
		check(t._get_cell_index(t._get_board(i), t._get_next_board(i)) == i,"grid mapping")
	play(t,40)
	check(t.target_board == 4 and not t._is_legal(40) and not t._is_legal(0) and t._is_legal(30), "forced board")
	play(t,30)
	check(t.target_board == 0,"top left")
	var base = t.game_data.duplicate()
	t.my_uuid = "observer"
	base.num = "4"
	t._receive_game_data(JSON.stringify(base))
	check(t.spectator_mode and not t.is_my_turn,"spectator")
	t._restart_local_game(1)
	var d = t.game_data.duplicate()
	d.merge({"map":"111111110"+"0".repeat(72),"move":"0,8,1","player":"1","player1":t.DEV_UUID,"sender":t.DEV_UUID,"num":"20","winner":t.DEV_UUID+"|1"},true)
	t._receive_game_data(JSON.stringify(d))
	check(t.game_result == 1 and not t.is_my_turn,"ultimate win")
	t._restart_local_game(1)
	d = t.game_data.duplicate()
	d.merge({"map":"111"+"0".repeat(78),"move":"3,3,2","num":"3"},true)
	t._receive_game_data(JSON.stringify(d))
	check(t.target_board == -1 and t._is_legal(80) and not t._is_legal(9),"closed destination")
	d.num = "2"
	t._receive_game_data(JSON.stringify(d))
	check(t.game_data.num == "3","stale turn rejected")
	d.num = "4"
	d.move = "9,9,1"
	t._receive_game_data(JSON.stringify(d))
	check(not t.is_my_turn and t.status_text == "Invalid turn","invalid move")
	t.queue_free()
	var g = load("res://rps/rps.tscn").instantiate()
	root.add_child(g)
	await process_frame
	Engine.time_scale = 12
	var bad = g.game_data.duplicate()
	bad.merge({"num":"3","move":"1","round":"2","score1":"1","score2":"0","replay":"0,0"},true)
	g._receive_game_data(JSON.stringify(bad))
	check(not g.is_my_turn and g.status_text == "Invalid turn","scored tie rejected")
	var outcomes := [[0,2,1],[1,0,2],[2,1,0]]
	for a in 3:
		for b in 3:
			g._restart_local_game(0)
			g._select(a)
			g._on_send_pressed()
			check(g.phase == "answer" and g.game_data.move == str(a) and g.throws.is_empty(),"hidden lead")
			g._select(b)
			g._on_send_pressed()
			check(g.phase == "reveal" and g.throws == [a,b] and g.round_winner == outcomes[a][b] and g.scores == [0,0], "reveal %d vs %d" % [a,b])
			g.turn_tween.custom_step(0.85)
			check(g.phase == "reveal" and g.reel_progress > 0.5 and g.reel_progress < 1 and g.scores == [0,0], "slowing reel")
			g.turn_tween.custom_step(g.REEL_TIME)
			check(g.reel_progress == 1 and g.phase == "reveal", "reel settled before fight")
			g.turn_tween.custom_step(0.85)
			check(g.phase == "fight" and g.scores == [0,0], "fight before point")
			g.turn_tween.custom_step(1.5)
			check(g.phase == "award" and g.scores == [int(g.round_winner==1),int(g.round_winner==2)],"award")
			await g.turn_tween.finished
			check(g.phase == "follow" and g.is_my_turn and g.player == 2 and g.round_number == 2,"choose next lead")
	for mode in 2:
		for win in [1,2]:
			g._restart_local_game(mode)
			g._select(0 if g.player == win else 2)
			g._on_send_pressed()
			for n in range(mode+2):
				g._select(0 if g.player == win else 2)
				g._on_send_pressed()
				await g.turn_tween.finished
				if n < mode+1:
					g._select(0 if g.player == win else 2)
					g._on_send_pressed()
					check(g.phase == "reveal" and g.scores[win-1] == n,"incoming replay")
					await g.turn_tween.finished
					check(g.phase == "answer" and g.scores[win-1] == n+1,"replay awarded once")
			await create_timer(1.0).timeout
			check(g.match_winner == win and not g.is_my_turn and g.game_data.has("winner") and g.game_ended, "match end %d %d" % [mode,win])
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
		g.game_data = {}
		g._receive_game_data(JSON.stringify(msg))
	check(players[1].waiting_label.visible and not players[0].waiting_label.visible,"waiting on first move")
	var turn := 0
	for pick in picks:
		var actor = players[turn%2]
		var receiver = players[1-turn%2]
		check(actor.is_my_turn and not receiver.is_my_turn, id+" active role")
		actor._select(pick)
		check(JSON.parse_string(actor.appPlugin.saved).pick == str(pick),"saved turn")
		var before = actor.appPlugin.count
		if id == "tictactoe" and actor.game_result:
			check(actor.get_node("Send").disabled and actor.appPlugin.count == before,"no manual send on win")
			await actor.turn_tween.finished
		else:
			actor._on_send_pressed()
		if id == "rps" and actor.phase == "reveal":
			check(actor.appPlugin.count == before and actor.is_my_turn, "no early send")
			if turn == 1:
				actor.game_data = {}
				actor._receive_game_data(JSON.stringify(msg))
				check(actor.phase == "reveal" and actor.throws.size() == 2, "interrupted battle restored")
			await actor.turn_tween.finished
			if not actor.game_ended:
				check(actor.phase == "follow" and actor.is_my_turn and actor.appPlugin.count == before, "same player follows")
				actor.game_data = {}
				actor._receive_game_data(JSON.stringify(msg))
				check(actor.phase == "follow" and actor.scores == [int(picks[0]==0),int(picks[0]==2)], "locked reply restored")
				continue
			check(actor.get_node("WinLossLabel").visible and actor.appPlugin.count == before, "result before auto-send")
			await create_timer(1.2).timeout
		if id == "rps" and not actor.game_ended:
			check(actor._get_shown_pick() == pick,"visible while sending")
		var sent = actor.appPlugin.sent
		check(not sent.is_empty() and not actor.is_my_turn and actor.appPlugin.count == before+1,"single pending send")
		for k in sent:
			check(sent[k] is String, "string data "+k)
		msg.merge(sent,true)
		msg.num = str(turn+2)
		msg.player = str(turn%2+1)
		msg.player1 = "one"
		msg.sender = actor.my_uuid
		actor.appPlugin.saved = "{}"
		actor._on_send_game_complete()
		check(not actor.is_sending and not actor.is_my_turn and actor.game_data.num == msg.num, "ack")
		if id == "rps" and not actor.game_ended:
			check(actor._get_shown_pick() == pick,"visible after send")
		var received_before = receiver.appPlugin.count
		receiver._receive_game_data(JSON.stringify(msg))
		if id == "rps":
			if turn == 0:
				check(receiver._get_shown_pick() == -1, "opponent lead stays hidden")
			else:
				check(receiver.throws[receiver.player-1] == int(receiver.appPlugin.sent.move) and receiver.reel_progress == 0,"replaying own throw")
		if receiver.animation_progress < 1:
			await receiver.turn_tween.finished
		check(receiver.status_text != "Invalid turn", "remote replay")
		if id == "tictactoe":
			check(actor.cells == receiver.cells, "synced boards")
		else:
			check(actor.scores == receiver.scores and str(actor.scores[0]) == msg.score1 and str(actor.scores[1]) == msg.score2, "synced scores")
		if turn == 0:
			await create_timer(3.9).timeout
			check(actor.waiting_label.visible and not receiver.waiting_label.visible, "sent to waiting")
		check(receiver.appPlugin.count == received_before,"no echo")
		turn += 1
	check(msg.has("winner") and not players[0].is_my_turn and not players[1].is_my_turn and players[0].game_ended and players[1].game_ended, "both finished")
	for g in players:
		g.queue_free()

func settle(g) -> void:
	if g.turn_tween and g.turn_tween.is_valid():
		g.turn_tween.custom_step(30.0)

func code_checks() -> void:
	var c = load("res://codecracker/codecracker.tscn").instantiate()
	root.add_child(c)
	await process_frame
	check(c._get_clue("1122","2111") == Vector2i(1,2),"duplicate dots count once")
	check(c._get_clue("12345","54321") == Vector2i(1,4),"five dots")
	for mode in 4:
		for won in [1,2,3]:
			c._restart_local_game(mode)
			settle(c)
			var n = 4+mode%2
			check(c.is_my_turn and c.code_length == n and c.is_choosing_code == (mode < 2),"code mode")
			if mode < 2:
				for who in [1,2]:
					check(c.player == who and c.entry.is_empty(),"private setup")
					c._on_board_tapped(c.board_rect.position + c.board_rect.size*Vector2(0.5,0.49))
					check(c.entry.length() == n,"shuffle")
					c.entry = str(who).repeat(n)
					c._on_send_pressed()
					settle(c)
			var codes = c.secrets.duplicate()
			check(c.is_my_turn and not c.is_choosing_code and c.player == 1,"first guess")
			for who in [1,2]:
				var target: String = codes[2-who]
				check(target.length() == n and c.secrets == codes,"shared code state")
				var miss = ("2" if target[0]=="1" else "1")+target.substr(1)
				c.entry = target if who == won or won == 3 else miss
				c._on_send_pressed()
				check(c.animation_progress == 0 or c.game_result,"guess is replayed first")
				check(not c.codes_revealed,"code hidden during the replay")
				settle(c)
				if who == 1:
					check(c.player == 2 and c.is_my_turn and c.animation_progress == 1 and not c.game_data.has("winner"),"equal attempts")
			check(c.game_result == won and not c.is_my_turn and c.game_data.has("winner"),"code winner")
			check(c.game_ended and c.codes_revealed and c.board_view == 1,"code outcome")
	c._restart_local_game(0)
	c.appPlugin = TestBridge.new()
	c._on_board_tapped(c.board_rect.position+c.board_rect.size*Vector2(0.09,0.91))
	var initial = JSON.stringify(c.game_data)
	c.game_data = {}
	c._receive_game_data(initial)
	check(c.entry == "1" and c._build_updates().is_empty(),"partial secret restored")
	c.queue_free()

func memory_pick(m, i: int) -> void:
	m._on_board_tapped(m._get_card_rect(i).get_center())
	m.turn_tween.custom_step(3.0)

func memory_checks() -> void:
	var m = load("res://memorymatch/memorymatch.tscn").instantiate()
	root.add_child(m)
	await process_frame
	for mode in 3:
		m._restart_local_game(mode)
		var n = [6,8,12][mode]
		check(m.deck.length()==n*2 and m.owners == "0".repeat(n),"pair count")
		for i in n:
			check(m.deck.count(m.CARD_IDS[i]) == 2,"pair generated")
		m.deck = m.CARD_IDS.left(n).repeat(2)
		memory_pick(m,0)
		m._on_board_tapped(m._get_card_rect(0).get_center())
		check(m.selected == 0 and not m.turn_missed,"no double pick")
		memory_pick(m,n)
		check(m.owners[0] == "1" and m.is_my_turn and not m.turn_missed and m._build_updates().is_empty(),"point and another try")
		memory_pick(m,1)
		memory_pick(m,2)
		check(m.turn_missed and m.card_flips.is_empty() and m.turn_moves.length()==4,"miss flips back")
		m._on_board_tapped(m._get_card_rect(3).get_center())
		check(m.selected == -1,"miss locks cards")
		m._on_send_pressed()
		check(m.animation_progress == 0 and m.player == 2 and m.owners[0] == "0","replay starts before score")
		m.turn_tween.custom_step(6.0)
		check(m.owners[0] == "1" and m.animation_progress == 1 and m.is_my_turn,"replay scores once")
		for i in range(1,n):
			memory_pick(m,i)
			memory_pick(m,i+n)
		check(m.game_result == 2 and m.game_ended,"last pair ends match")
		await create_timer(1.1).timeout
		check(m.game_data.get("winner") == "guest|1" and not m.is_my_turn,"memory auto send")
		var completed = JSON.stringify(m.game_data)
		m.my_uuid = "observer"
		m.game_data = {}
		m._receive_game_data(completed)
		m.turn_tween.custom_step(40.0)
		check(m.game_ended and m.spectator_mode and m.owners.count("2") == n-1,"final replay")
	m._restart_local_game(0)
	m.appPlugin = TestBridge.new()
	m.deck = "ABCDEFABCDEF"
	var initial = JSON.stringify(m.game_data)
	memory_pick(m,2)
	m.game_data = {}
	m._receive_game_data(initial)
	check(m.deck == "ABCDEFABCDEF" and m.selected == 2 and m.card_flips.has(2),"restored first card")
	memory_pick(m,8)
	memory_pick(m,0)
	memory_pick(m,5)
	m.game_data = {}
	m._receive_game_data(initial)
	check(m.owners == "001000" and m.turn_missed and m.turn_moves == "CIAF","restored match and pass")
	check(m._apply_moves("000000","AA",1).is_empty() and m._apply_moves("000000","AGAG",1).is_empty(),"invalid pairs")
	m.owners = "111222"
	check(m._get_winner() == 3,"memory tie")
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
		g.game_data = {}
		g._receive_game_data(JSON.stringify(msg))
	for turn in (4 if id == "codecracker" else 2):
		var a = players[turn%2]
		var b = players[1-turn%2]
		check(a.is_my_turn and not b.is_my_turn and a.animation_progress == 1,id+" turn")
		if id == "codecracker":
			for digit in ["1123","4456","4456","1111"][turn]:
				a._on_board_tapped(a.board_rect.position+a.board_rect.size*Vector2(50+(int(digit)-1)*92,511)/560)
			check(not a.get_node("Send").disabled,"ready to send")
			check(a.board_view == int(turn > 1),"typing on the right board")
			a._on_send_pressed()
		elif turn == 0:
			a.deck = "ABCDEFABCDEF"
			for i in [0,6,1]:
				memory_pick(a,i)
			a._rules_open = true
			memory_pick(a,2)
			await create_timer(1.2).timeout
			check(not a.is_sending and a.is_my_turn and a.get_node("Send").disabled,"miss waits for an open menu")
			a._rules_open = false
			await create_timer(1.0).timeout
		else:
			for i in range(1,6):
				memory_pick(a,i)
				memory_pick(a,i+6)
			await create_timer(1.0).timeout
		var count = b.appPlugin.count
		check(a.is_sending and a.appPlugin.sent.has("avatar%d" % a.player),id+" dispatched")
		msg.merge(a.appPlugin.sent,true)
		msg.num = str(turn+2)
		msg.player1 = "one"
		msg.sender = a.my_uuid
		msg.player = str(a.player)
		a.appPlugin.saved = "{}"
		a._on_send_game_complete()
		b._receive_game_data(JSON.stringify(msg))
		if id == "codecracker" and turn == 2:
			check(a.board_view == 1 and a.is_holding_result and b.board_view == 0 and b.placed_dots == 0,"both start where the guess was made")
			a.turn_tween.custom_step(1.0)
			a._show_waiting()
			check(a.clue_progress == 1 and a.board_view == 1 and not a.waiting_label.visible,"clue stays up")
			b.turn_tween.custom_step(1.2)
			check(b.placed_dots > 0 and b.placed_dots < 4 and b.clue_progress == 0 and b.board_view == 0,"dots placed in order")
			a.turn_tween.custom_step(3.5)
			check(a.board_view == 1,"holds for five seconds")
			settle(a)
			check(a.board_view == 0 and not a.is_holding_result and b.board_view == 0,"back to own board")
		settle(b)
		if msg.has("winner") and id == "codecracker":
			settle(a)
		check(b.status_text != "Invalid turn" and count == b.appPlugin.count,id+" no echo")
		if id == "memorymatch":
			check(a.owners == b.owners and a.deck == b.deck,"same deck and claims")
		else:
			check(a.secrets == b.secrets and a.guesses == b.guesses,"same codes and guesses")
	check(players[0].game_ended and players[1].game_ended and players[0].game_result == players[1].game_result,id+" both finished")
	check(msg.get("winner") == ("two|-1" if id == "codecracker" else "two|1"),id+" winner payload")
	for g in players:
		g.queue_free()
