extends BaseGame

const BLUE := Color("338cce")
const RED := Color("eb216e")
const GOLD := Color("ffcc49")
const NAVY := Color("132747")
const PAPER := Color("fffaf0")
const SIDE := [Color.TRANSPARENT, BLUE, RED]

var data := {}
var seat := 1
var active := false
var sending := false
var dark := false
var wide := false
var arena := Rect2()
var panel_center := Vector2.ZERO
var heads := [Vector2.ZERO, Vector2.ZERO]
var status := ""
var detail := ""
var selected := -1
var motion: Tween
var progress := 1.0
var local_mode := 0
var pending := {}
var send_motion: Tween
var sent_motion: Tween
var button_home := Vector2.ZERO
var saved := {}
var ended := false
var original_canvas := Vector2i.ZERO

func _audio(file: String) -> AudioStream:
	var path := "res://global/audio/" + file
	return load(path) as AudioStream if ResourceLoader.exists(path) else null

func _sfx(file: String) -> void:
	var clip := _audio(file)
	if clip:
		play_sfx(clip)

func _on_game_ready() -> void:
	dark = SettingsManager.get_setting("global", "dark_mode", false)
	$Send.disabled = true
	$Send.pressed.connect(_submit)
	$Mode.visible = not appPlugin
	$Mode.pressed.connect(func(): _restart((local_mode + 1) % _modes().size()))
	$Reset.visible = not appPlugin
	$Reset.pressed.connect(func(): _restart(local_mode))
	var window := get_window()
	original_canvas = window.content_scale_size
	window.size_changed.connect(_fit_window,CONNECT_DEFERRED)
	resized.connect(_layout)
	_fit_window()

func _fit_window() -> void:
	if not is_inside_tree():
		return
	var window := get_window()
	var target := Vector2i(1050,648) if window.size.x > window.size.y else Vector2i(648,1050)
	if window.content_scale_size != target:
		window.content_scale_size = target
	_layout()

func _exit_tree() -> void:
	var window := get_window()
	if window and window.size_changed.is_connected(_fit_window):
		window.size_changed.disconnect(_fit_window)
		window.content_scale_size = original_canvas
	super()

func _layout() -> void:
	wide = size.x > size.y
	var width := minf(size.y-94,size.x*0.56) if wide else minf(size.x-88,size.y-506)
	width = clampf(width,240,760)
	panel_center = size/2 + Vector2(0,0 if wide else 9)
	arena = Rect2(panel_center-Vector2.ONE*width/2,Vector2.ONE*width)
	var avatar_scale := clampf(width/500.0,0.95,1.25)
	if not wide:
		avatar_scale = minf(avatar_scale,(arena.position.y-68)/166)
	var top := 27 + 96*avatar_scale
	var gap := (size.x+width+28)/4 if wide else minf(310,size.x*0.35)
	for i in 2:
		var node: Control = [$Player,$Opp][i]
		heads[i] = Vector2(panel_center.x+(i*2-1)*gap,top)
		node.scale = Vector2.ONE*avatar_scale
		node.position = heads[i]-node.size*node.scale/2
	var edge := clampf(size.y*0.1,86,106) if wide else 78.0
	var bottom := size.y-edge/2-(36 if appPlugin else 76) if wide else minf(size.y-100,(arena.end.y+size.y)*0.5+30)
	var span := gap if wide else minf(270,size.x*0.37)
	for node in [rules_button,settings_button]:
		node.size = Vector2.ONE*edge
		node.position = Vector2(panel_center.x+span*(-1 if node == rules_button else 1),bottom)-node.size/2
	$Send.size = Vector2(134,78) if wide else Vector2(116,64)
	button_home = (Vector2(heads[1].x,size.y*0.55) if wide else Vector2(panel_center.x,bottom))-$Send.size/2
	$SentLabel.position = button_home+($Send.size-$SentLabel.size)/2 if wide else size/2-$SentLabel.size/2
	if send_motion:
		send_motion.kill()
	$Send.position = button_home
	$Send.visible = not $Send.disabled
	$Reset.size = Vector2(122, 42)
	$Reset.position = Vector2(heads[0].x-61 if wide else panel_center.x-128,bottom+edge/2+9)
	$Mode.size = $Reset.size
	$Mode.position = Vector2(heads[1].x-61 if wide else panel_center.x+6,bottom+edge/2+9)
	queue_redraw()

func _apply_bg_for_dark(value: bool) -> void:
	dark = value
	queue_redraw()

func _card(rect: Rect2, color: Color, radius := 16, border := Color.TRANSPARENT, line := 0, canvas: CanvasItem = self) -> void:
	var style := StyleBoxFlat.new()
	style.bg_color = color
	style.set_corner_radius_all(radius)
	style.border_color = border
	style.set_border_width_all(line)
	canvas.draw_style_box(style, rect)

func _label(at: Vector2, text: String, height: int, color: Color, limit := 500.0, bold := false, canvas: CanvasItem = self) -> void:
	var font := ThemeDB.fallback_font
	while height > 12 and font.get_string_size(text, HORIZONTAL_ALIGNMENT_LEFT, -1, height).x > limit:
		height -= 1
	var start := at + Vector2(-limit * 0.5, (font.get_ascent(height) - font.get_descent(height)) * 0.5)
	if bold:
		canvas.draw_string_outline(font, start, text, HORIZONTAL_ALIGNMENT_CENTER, limit, height, 2, color)
	canvas.draw_string(font, start, text, HORIZONTAL_ALIGNMENT_CENTER, limit, height, color)

func _header(subtitle: String, badges: Array, ink: Color) -> void:
	var mid := Vector2(heads[1].x,size.y*0.40) if wide else Vector2(panel_center.x,heads[0].y)
	if not subtitle.is_empty():
		_label(mid,subtitle,23,ink,arena.position.x-54 if wide else maxf(64,heads[1].x-heads[0].x-216),true)
	for i in 2:
		var who := seat if i == 0 else 3 - seat
		var scale_y: float = $Player.scale.y
		if not appPlugin or (i == 0 and not spectator_mode):
			var at: Vector2 = heads[i] - Vector2(0,96*scale_y)
			var tag := "P%d" % who if not appPlugin else "You"
			_label(at+Vector2(1,2), tag, 20, Color(0,0,0,0.55), 100, true)
			_label(at, tag, 20, ink, 100, true)
		var point: Vector2 = heads[i] + Vector2(0,61*scale_y)
		_label(point, str(badges[who-1]), 29, SIDE[who], 100, true)
	if not ended and not waiting_label.visible and not $SentLabel.visible:
		var title := "Spectating..." if spectator_mode else status
		if wide:
			var font := ThemeDB.fallback_font
			var span := minf(arena.position.x-56,364)
			var at := Vector2(heads[0].x-span/2,size.y*0.52)
			draw_multiline_string(font,at,title,HORIZONTAL_ALIGNMENT_CENTER,span,25,-1,ink)
			at.y += font.get_multiline_string_size(title,HORIZONTAL_ALIGNMENT_CENTER,span,25).y + 6
			draw_multiline_string(font,at,detail,HORIZONTAL_ALIGNMENT_CENTER,span,21,-1,Color(ink,0.91))
		else:
			var at := Vector2(panel_center.x,button_home.y-68)
			var span := minf(size.x-52,620)
			_label(at,title,27,ink,span,true)
			_label(at+Vector2(0,35),detail,21,Color(ink,0.91),span)

func _action(title: String, enabled: bool) -> void:
	var show_button := enabled and active and not sending
	$Send.text = title
	queue_redraw()
	if $Send.disabled == (not show_button):
		return
	if send_motion:
		send_motion.kill()
	$Send.disabled = not show_button
	$Send.mouse_filter = Control.MOUSE_FILTER_STOP if show_button else Control.MOUSE_FILTER_IGNORE
	var off := Vector2(size.x+90,button_home.y) if wide else Vector2(button_home.x,size.y+90)
	send_motion = create_tween().set_trans(Tween.TRANS_QUAD)
	if show_button:
		if not $Send.visible:
			$Send.position = off
		$Send.visible = true
		send_motion.tween_property($Send, "position", button_home, 0.35).set_ease(Tween.EASE_OUT)
	else:
		send_motion.tween_property($Send, "position", off, 0.25).set_ease(Tween.EASE_IN)
		send_motion.tween_callback($Send.hide)

func _clear_overlays() -> void:
	stop_waiting_animation()
	if sent_motion:
		sent_motion.kill()
	$SentLabel.hide()
	$WinLossLabel.hide()
	ended = false
	for node in [$Player, $Opp]:
		var burst: Node = node.get_node_or_null("AvatarWinAnim")
		if burst:
			node.remove_child(burst)
			burst.queue_free()

func _wait() -> void:
	if appPlugin and not active and not spectator_mode and not ended and not sending and not has_pending_send() and not waiting_label.visible and not $SentLabel.visible:
		start_waiting_animation()
		queue_redraw()

func _sent() -> void:
	if ended or data.has("winner") or active or spectator_mode:
		return
	stop_waiting_animation()
	if sent_motion:
		sent_motion.kill()
	$SentLabel.text = "Sent"
	$SentLabel.modulate.a = 0
	$SentLabel.show()
	sent_motion = create_tween()
	sent_motion.tween_property($SentLabel,"modulate:a",1.0,0.3)
	sent_motion.tween_interval(0.6)
	sent_motion.tween_callback(func(): $SentLabel.text = "Sent ✔")
	sent_motion.tween_interval(2)
	sent_motion.tween_property($SentLabel,"modulate:a",0.0,0.5)
	sent_motion.tween_callback($SentLabel.hide)
	sent_motion.tween_callback(_wait)
	queue_redraw()

func _result(winner: int) -> void:
	if ended:
		return
	ended = true
	stop_waiting_animation()
	$SentLabel.hide()
	var label := $WinLossLabel
	var watching: bool = spectator_mode or not appPlugin
	label.text = "DRAW!" if winner == 3 else ("Player %d Wins!" % winner if watching else ("YOU WIN!" if winner == seat else "YOU LOSE"))
	label.add_theme_color_override("font_color", Color.WHITE if winner == 3 else (Color.GOLD if watching or winner == seat else Color(1,0.2,0.2)))
	if winner in [1,2]:
		GameUtils._show_win_burst(%PlayerAvatarDisplay if winner == seat else %OppAvatarDisplay)
	label.show()
	label.reset_size()
	label.pivot_offset = label.size / 2
	label.scale = Vector2.ZERO
	create_tween().tween_property(label,"scale",Vector2.ONE,0.6).set_ease(Tween.EASE_OUT).set_trans(Tween.TRANS_BACK)
	queue_redraw()

func _get_dev_data() -> String:
	return JSON.stringify({"id": str(Time.get_ticks_usec()), "num":"1", "mode":str(local_mode), "player":"2", "player2":"guest", "sender":"guest", "version":"1"})

func _restart(mode: int) -> void:
	local_mode = mode
	my_uuid = DEV_UUID
	_last_data_num = -1
	data.clear()
	_receive_game_data(_get_dev_data())

func _set_game_data(raw: String) -> void:
	var d = JSON.parse_string(raw)
	if not d is Dictionary or d.is_empty() or (d.get("id") == data.get("id") and d.get("num") == data.get("num")):
		return
	data = d
	_clear_overlays()
	if motion:
		motion.kill()
	progress = 1
	selected = -1
	sending = false
	var p1 := str(data.get("player1", ""))
	var p2 := str(data.get("player2", ""))
	seat = 2 if my_uuid == p2 else 1
	spectator_mode = not p1.is_empty() and my_uuid != p1 and my_uuid != p2
	active = not spectator_mode and not data.has("winner") and str(data.get("player")) == str(3 - seat) and data.get("sender") != my_uuid and not has_pending_send()
	for i in 2:
		var who := seat if i == 0 else 3 - seat
		var avatar := str(data.get("avatar%d" % who, ""))
		var node = [%PlayerAvatarDisplay, %OppAvatarDisplay][i]
		if spectator_mode or i == 1:
			if not avatar.is_empty():
				node.call_deferred("update_avatar_from_data", GameUtils._parse_avatar_string(avatar))
		else:
			node.update_display_from_settings()
			if not SettingsManager.avatar_changed.is_connected(node.update_display_from_settings):
				SettingsManager.avatar_changed.connect(node.update_display_from_settings)
	saved = get_saved_turn_progress() if active else {}
	selected = int(saved.get("pick", -1))
	if p2.is_empty() or p1 == p2 or not str(data.get("num","")).is_valid_int() or data.get("player") not in ["1","2"] or data.get("sender") != data.get("player" + str(data.get("player"))) or not _load_turn():
		active = false
		status = "Invalid turn"
		detail = "Open the latest message."
		_action("", false)
	pending.clear()

func _choose(value: int) -> void:
	selected = value
	saved.pick = str(value)
	save_turn_progress(saved)
	_refresh()

func _gui_input(event: InputEvent) -> void:
	if event.device == InputEvent.DEVICE_ID_EMULATION:
		return
	if not ((event is InputEventScreenTouch and event.index == 0) or (event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT)) or not event.pressed:
		return
	if active and not sending and not ended and progress >= 1 and not _settings_open and not _rules_open:
		_tap(event.position)
	accept_event()

func _submit() -> void:
	if sending or not active or progress < 1 or (not ended and (_settings_open or _rules_open)):
		return
	var out := _updates()
	if out.is_empty():
		return
	out["avatar%d" % seat] = %PlayerAvatarDisplay.get_avatar_data_string()
	pending = data.duplicate()
	pending.merge(out, true)
	pending["player"] = str(seat)
	pending["player%d" % seat] = my_uuid
	pending["sender"] = my_uuid
	pending["num"] = str(int(data.num) + 1)
	sending = true
	active = false
	status = ""
	detail = ""
	_action("Send", false)
	if appPlugin:
		send_game_data(JSON.stringify(out))
	elif ended:
		_on_send_game_complete()
	else:
		my_uuid = DEV_UUID if seat == 2 else "guest"
		_receive_game_data(JSON.stringify(pending))

func _on_send_game_complete() -> void:
	if has_pending_send():
		return
	super()
	if pending.is_empty():
		return
	if ended:
		data = pending.duplicate()
		_last_data_num = int(data.num)
		pending.clear()
		sending = false
	else:
		_receive_game_data(JSON.stringify(pending))
		_sent()

func _on_retry_send_complete() -> void:
	_sync_sent_turn()

func _sync_sent_turn() -> bool:
	var raw: String = appPlugin.getCurrentGameData()
	var current = JSON.parse_string(raw)
	if not current is Dictionary or current.get("id") != data.get("id") or current.get("game") != data.get("game"):
		return false
	if int(current.get("num",-1)) <= int(data.num):
		return false
	if current.get("num") != pending.get("num"):
		_receive_game_data(raw)
		if data.get("sender") == my_uuid:
			_sent()
	return true

func _load_turn() -> bool: return false
func _refresh() -> void: pass
func _tap(_at: Vector2) -> void: pass
func _updates() -> Dictionary: return {}
func _modes() -> Array: return []
