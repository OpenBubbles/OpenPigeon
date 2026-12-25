extends SceneTree
var failures := 0
var checks := 0

func _initialize() -> void:
	run.call_deferred()

func check(ok: bool, label: String) -> void:
	checks += 1
	if not ok:
		failures += 1
		push_error(label)

func resize(dim: Vector2i) -> void:
	root.size = dim
	for i in 5:
		await process_frame

func run() -> void:
	var original := root.content_scale_size
	for id in ["codecracker","memorymatch","rps","tictactoe"]:
		var g = load("res://"+id+"/"+id+".tscn").instantiate()
		root.add_child(g)
		await resize(Vector2i(360,800))
		if id == "tictactoe": g._choose(4)
		if id == "rps": g._choose(2)
		if id == "memorymatch": g._tap(g._card_rect(1).get_center())
		if id == "codecracker":
			g._restart(2)
			g.motion.custom_step(2.0)
			g._tap(g.arena.position + g.arena.size*Vector2(0.09,0.91))
		if g.send_motion and g.send_motion.is_running():
			await g.send_motion.finished
		var selected = g.selected
		for dim in [Vector2i(360,800),Vector2i(800,360),Vector2i(640,360),Vector2i(320,568),Vector2i(1024,768),Vector2i(768,1024),Vector2i(900,412),Vector2i(720,690),Vector2i(360,800)]:
			await resize(dim)
			var screen := Rect2(Vector2.ZERO,g.size)
			var factor: float = dim.x/g.size.x
			var tag: String = id+str(dim)
			check(g.wide == (dim.x > dim.y),tag+" orientation")
			check(screen.encloses(g.arena.grow(27)),tag+" board")
			if g.wide:
				check(g.arena.get_center().distance_to(screen.get_center()) < 1,tag+" centered")
				check(g.heads[0].x < g.arena.position.x and g.heads[1].x > g.arena.end.x,tag+" avatars flank board")
				check(g.rules_button.get_rect().end.x < g.arena.position.x and g.settings_button.position.x > g.arena.end.x,tag+" buttons flank board")
				check(g.button_home.x > g.arena.end.x and screen.encloses(g.get_node("Send").get_rect()),tag+" send clear")
			check(g.selected == selected and g.active,tag+" state")
			for n in [g.rules_button,g.settings_button,g.get_node("Player"),g.get_node("Opp")]:
				var box: Rect2 = n.get_global_rect()
				check(screen.encloses(box) and not g.arena.grow(27).intersects(box),tag+n.name)
				check(box.size.x*factor/mini(dim.x,dim.y) > 0.089 and box.size.x*factor/mini(dim.x,dim.y) < 0.22,tag+" scale")
			if id == "codecracker":
				check(g.entry == "1" and g.boards[1].global_position.distance_to(g.arena.position)<1,tag+" board anchor")
			if id in ["tictactoe","rps"]:
				check(g.get_node("Send").visible and g.get_node("Send").position.distance_to(g.button_home)<1,tag+" send")
			if OS.get_environment("OUT") and dim in [Vector2i(800,360),Vector2i(320,568)]:
				await RenderingServer.frame_post_draw
				root.get_texture().get_image().save_png(OS.get_environment("OUT")+"/"+id+str(dim.x)+".png")
		if id == "codecracker":
			g.appPlugin = Bridge.new()
			g.my_uuid = "two"
			g.data = {}
			g._receive_game_data(JSON.stringify({"num":"4","mode":"0","player1":"one","player2":"two","player":"1","sender":"one","code1":"1123","code2":"4456","guesses1":"4422","guesses2":""}))
			g.motion.pause()
			g.motion.custom_step(1.2)
			check(g.placed > 0 and g.placed < 4 and g.progress == 0,"restored guess still replays")
			var dots = g.placed
			await resize(Vector2i(780,360))
			check(g.view == 0 and g.placed == dots and g.boards[0].global_position.distance_to(g.arena.position)<1,"rotate during replay")
			g.motion.custom_step(3.15)
			check(g.view > 0 and g.view < 1,"slide")
			await resize(Vector2i(360,780))
			g.motion.custom_step(1)
			check(g.view == 1 and g.progress == 1 and g.entry == "23","draft after rotation")
		g.queue_free()
		await process_frame
		check(root.content_scale_size == original,id+" restore")
	await create_timer(0.5).timeout
	print("Rotation checks: ",checks," failures: ",failures)
	quit(int(failures>0))

class Bridge:
	func hasPendingSend(): return false
	func getTurnProgress(): return '{"entry":"23"}'
