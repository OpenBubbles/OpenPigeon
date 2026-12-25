extends SceneTree

class Bridge:
	var message := {}
	var saved := "{}"
	var pending := {}
	var sends := 0
	var retries := 0

	func hasPendingSend(): return not pending.is_empty()
	func getTurnProgress(): return saved
	func saveTurnProgress(raw): saved = raw
	func getCurrentGameData(): return JSON.stringify(message)
	func updateGameData(raw):
		sends += 1
		pending = JSON.parse_string(raw)
		return false
	func retryPendingSend():
		retries += 1
		return true
	func confirm():
		message.merge(pending,true)
		message.merge({"player1":"one","player":"1","sender":"one","num":str(int(message.num)+1)},true)
		pending.clear()
		saved = "{}"

var checks := 0
var failures := 0

func _initialize() -> void:
	run.call_deferred()

func check(value: bool, label: String) -> void:
	checks += 1
	if not value:
		failures += 1
		push_error(label)

func reopen(b, old = null):
	if old:
		old.free()
	var id = b.message.game
	var g = load("res://"+id+"/"+id+".tscn").instantiate()
	root.add_child(g)
	g.appPlugin = b
	g.my_uuid = "one"
	g.data = {}
	g._turn_retry_ui = load("res://global/game_utils.gd").create_send_retry_overlay(g,g._retry_saved_send)
	g._receive_game_data(b.getCurrentGameData())
	check(g.status != "Invalid turn",id+" valid reopen")
	return g

func run() -> void:
	Engine.time_scale = 8
	for id in ["tictactoe","rps","codecracker","memorymatch"]:
		var b := Bridge.new()
		b.message = {"id":"session","game":id,"mode":"0","player":"2","player2":"two","sender":"two","num":"1","move":""}
		if id == "tictactoe":
			b.message.merge({"num":"5","player1":"one","map":"110020000","move":"1,0,2"},true)
		if id == "codecracker":
			b.message.mode = "2"
		var g = reopen(b)
		match id:
			"tictactoe":
				g.motion.custom_step(1)
				g._choose(2)
				g = reopen(b,g)
				g.motion.custom_step(1)
				check(g.result == 1 and b.sends == 0,"restored winning stroke")
				g.motion.custom_step(4)
			"rps":
				g._choose(2)
				g = reopen(b,g)
				check(g.selected == 2,"throw restored")
				g._submit()
			"codecracker":
				g.motion.custom_step(3)
				var secrets = g.secrets.duplicate()
				for i in 4:
					g._tap(g.arena.position+g.arena.size*Vector2(50+92*i,511)/560)
					if i == 1:
						g = reopen(b,g)
						g.motion.custom_step(3)
						check(g.entry == "12" and g.secrets == secrets,"auto codes and partial guess restored")
				g._submit()
			"memorymatch":
				g.deck = "ABCDEFABCDEF"
				for i in [0,6,1,2]:
					g._tap(g._card_rect(i).get_center())
					if i != 2:
						g.motion.custom_step(3)
				g = reopen(b,g)
				check(g.owners == "100000" and g.passed,"interrupted miss restored")
				await create_timer(1).timeout
		check(b.sends == 1 and b.hasPendingSend(),id+" failed send saved")
		g = reopen(b,g)
		check(not g.active and g._turn_retry_ui.root.visible,id+" pending locks board")
		g._retry_saved_send()
		b.confirm()
		g._on_send_game_complete()
		check(g.data.num == b.message.num and not g.active and not g._turn_retry_ui.root.visible,id+" confirmed turn loaded")
		match id:
			"tictactoe":
				g.motion.custom_step(4)
				check(g.ended and g.result == 1 and g.cells == "111220000","winning retry")
			"rps": check(g._shown_pick() == 2,"confirmed throw visible")
			"codecracker": check(g.guesses[0] == "1234","confirmed guess visible")
			"memorymatch": check(g.owners == "100000","confirmed pair visible")
		check(b.sends == 1 and b.retries == 1,id+" no extra send")
		g.free()
		await process_frame
	await timing_checks()
	await create_timer(8.5).timeout
	print("Recovery checks: %d, failed: %d" % [checks,failures])
	quit(1 if failures else 0)

func timing_checks() -> void:
	var b := Bridge.new()
	b.message = {"id":"session","game":"tictactoe","mode":"0","player":"2","player2":"two","sender":"two","num":"1","move":""}
	var g = reopen(b)
	g._choose(0)
	g._submit()
	g = reopen(b,g)
	g._retry_saved_send()
	b.confirm()
	await create_timer(8.5).timeout
	check(g.cells == "100000000" and not g._turn_retry_ui.root.visible,"missing callback falls back to host")
	b.message.merge({"num":"3","sender":"two","player":"2","map":g.cells,"move":"1,0,2"},true)
	g._receive_game_data(b.getCurrentGameData())
	g.motion.custom_step(1)
	g._choose(1)
	g._submit()
	g._on_send_game_complete()
	check(g._turn_retry_ui.root.visible and g.data.num == "3","late callback preserves newer pending send")
	g._retry_saved_send()
	b.confirm()
	b.message.merge({"num":"5","sender":"two","player":"2","map":"110200000","move":"1,1,2"},true)
	g._on_send_game_complete()
	check(g.active and g.data.num == "5" and g.cells == "110220000","opponent reply ahead of confirmation")
	g._on_send_game_complete()
	check(g.active and g.data.num == "5","duplicate confirmation keeps new turn active")
	g.free()
