extends BaseGame

@onready var player_avatar: Control = $Player
@onready var opp_avatar: Control = $Opp
@onready var player_avatar_display = %PlayerAvatarDisplay
@onready var opp_avatar_display = %OppAvatarDisplay
@onready var send_button: Button = $Send
@onready var sent_label: Label = $SentLabel
@onready var win_loss_label: Label = $WinLossLabel
@onready var mode_button: Button = $Mode
@onready var reset_button: Button = $Reset

const BLUE := Color("338cce")
const RED := Color("eb216e")
const GOLD := Color("ffcc49")
const NAVY := Color("132747")
const PAPER := Color("fffaf0")
const PLAYER_COLORS := [Color.TRANSPARENT, BLUE, RED]

var game_data: Dictionary = {}
var player: int = 1
var is_my_turn: bool = false
var is_sending: bool = false
var dark_mode: bool = false
var is_landscape: bool = false
var board_rect := Rect2()
var board_center := Vector2.ZERO
var avatar_centers: Array = [Vector2.ZERO, Vector2.ZERO]
var status_text: String = ""
var detail_text: String = ""
var selected: int = -1
var turn_tween: Tween
var animation_progress: float = 1.0
var local_mode: int = 0
var pending_data: Dictionary = {}
var send_button_tween: Tween
var sent_tween: Tween
var send_button_home := Vector2.ZERO
var saved_progress: Dictionary = {}
var game_ended: bool = false
var original_canvas_size := Vector2i.ZERO

func _load_audio(file: String) -> AudioStream:
	var path := "res://global/audio/" + file
	return load(path) as AudioStream if ResourceLoader.exists(path) else null

func _play_sound(file: String) -> void:
	var clip := _load_audio(file)
	if clip:
		play_sfx(clip)

func _on_game_ready() -> void:
	dark_mode = SettingsManager.get_setting("global", "dark_mode", false)
	send_button.disabled = true
	send_button.pressed.connect(_on_send_pressed)
	mode_button.visible = not appPlugin
	mode_button.pressed.connect(func(): _restart_local_game((local_mode + 1) % _get_modes().size()))
	reset_button.visible = not appPlugin
	reset_button.pressed.connect(func(): _restart_local_game(local_mode))
	var window := get_window()
	original_canvas_size = window.content_scale_size
	window.size_changed.connect(_fit_window, CONNECT_DEFERRED)
	resized.connect(_update_layout)
	_fit_window()

func _fit_window() -> void:
	if not is_inside_tree():
		return
	var window := get_window()
	var target := Vector2i(1050, 648) if window.size.x > window.size.y else Vector2i(648, 1050)
	if window.content_scale_size != target:
		window.content_scale_size = target
	_update_layout()

func _exit_tree() -> void:
	var window := get_window()
	if window and window.size_changed.is_connected(_fit_window):
		window.size_changed.disconnect(_fit_window)
		window.content_scale_size = original_canvas_size
	super()

func _update_layout() -> void:
	is_landscape = size.x > size.y
	var width := minf(size.y - 94, size.x * 0.56) if is_landscape else minf(size.x - 88, size.y - 506)
	width = clampf(width, 240, 760)
	board_center = size / 2 + Vector2(0, 0 if is_landscape else 9)
	board_rect = Rect2(board_center - Vector2.ONE * width / 2, Vector2.ONE * width)
	var avatar_scale := clampf(width / 500.0, 0.95, 1.25)
	if not is_landscape:
		avatar_scale = minf(avatar_scale, (board_rect.position.y - 68) / 166)
	var top := 27 + 96 * avatar_scale
	var gap := (size.x + width + 28) / 4 if is_landscape else minf(310, size.x * 0.35)
	for i in 2:
		var node: Control = [player_avatar, opp_avatar][i]
		avatar_centers[i] = Vector2(board_center.x + (i * 2 - 1) * gap, top)
		node.scale = Vector2.ONE * avatar_scale
		node.position = avatar_centers[i] - node.size * node.scale / 2
	var edge := clampf(size.y * 0.1, 86, 106) if is_landscape else 78.0
	var bottom := size.y - edge / 2 - (36 if appPlugin else 76) if is_landscape else minf(size.y - 100, (board_rect.end.y + size.y) * 0.5 + 30)
	var span := gap if is_landscape else minf(270, size.x * 0.37)
	for node in [rules_button, settings_button]:
		node.size = Vector2.ONE * edge
		node.position = Vector2(board_center.x + span * (-1 if node == rules_button else 1), bottom) - node.size / 2
	send_button.size = Vector2(134, 78) if is_landscape else Vector2(116, 64)
	send_button_home = (Vector2(avatar_centers[1].x, size.y * 0.55) if is_landscape else Vector2(board_center.x, bottom)) - send_button.size / 2
	sent_label.position = send_button_home + (send_button.size - sent_label.size) / 2 if is_landscape else size / 2 - sent_label.size / 2
	if send_button_tween:
		send_button_tween.kill()
	send_button.position = send_button_home
	send_button.visible = not send_button.disabled
	reset_button.size = Vector2(122, 42)
	reset_button.position = Vector2(avatar_centers[0].x - 61 if is_landscape else board_center.x - 128, bottom + edge / 2 + 9)
	mode_button.size = reset_button.size
	mode_button.position = Vector2(avatar_centers[1].x - 61 if is_landscape else board_center.x + 6, bottom + edge / 2 + 9)
	queue_redraw()

func _apply_bg_for_dark(value: bool) -> void:
	dark_mode = value
	queue_redraw()

func _draw_card(rect: Rect2, color: Color, radius := 16, border := Color.TRANSPARENT, line := 0, canvas: CanvasItem = self) -> void:
	var style := StyleBoxFlat.new()
	style.bg_color = color
	style.set_corner_radius_all(radius)
	style.border_color = border
	style.set_border_width_all(line)
	canvas.draw_style_box(style, rect)

func _draw_label(at: Vector2, text: String, height: int, color: Color, limit := 500.0, bold := false, canvas: CanvasItem = self) -> void:
	var font := ThemeDB.fallback_font
	while height > 12 and font.get_string_size(text, HORIZONTAL_ALIGNMENT_LEFT, -1, height).x > limit:
		height -= 1
	var start := at + Vector2(-limit * 0.5, (font.get_ascent(height) - font.get_descent(height)) * 0.5)
	if bold:
		canvas.draw_string_outline(font, start, text, HORIZONTAL_ALIGNMENT_CENTER, limit, height, 2, color)
	canvas.draw_string(font, start, text, HORIZONTAL_ALIGNMENT_CENTER, limit, height, color)

func _draw_header(subtitle: String, badges: Array, ink: Color) -> void:
	var mid := Vector2(avatar_centers[1].x, size.y * 0.40) if is_landscape else Vector2(board_center.x, avatar_centers[0].y)
	if not subtitle.is_empty():
		_draw_label(mid, subtitle, 23, ink, board_rect.position.x - 54 if is_landscape else maxf(64, avatar_centers[1].x - avatar_centers[0].x - 216), true)
	for i in 2:
		var who := player if i == 0 else 3 - player
		var scale_y: float = player_avatar.scale.y
		if not appPlugin or (i == 0 and not spectator_mode):
			var at: Vector2 = avatar_centers[i] - Vector2(0, 96 * scale_y)
			var tag := "P%d" % who if not appPlugin else "You"
			_draw_label(at + Vector2(1, 2), tag, 20, Color(0, 0, 0, 0.55), 100, true)
			_draw_label(at, tag, 20, ink, 100, true)
		var point: Vector2 = avatar_centers[i] + Vector2(0, 61 * scale_y)
		_draw_label(point, str(badges[who - 1]), 29, PLAYER_COLORS[who], 100, true)
	if not game_ended and not waiting_label.visible and not sent_label.visible:
		var title := "Spectating..." if spectator_mode else status_text
		if is_landscape:
			var font := ThemeDB.fallback_font
			var span := minf(board_rect.position.x - 56, 364)
			var at := Vector2(avatar_centers[0].x - span / 2, size.y * 0.52)
			draw_multiline_string(font, at, title, HORIZONTAL_ALIGNMENT_CENTER, span, 25, -1, ink)
			at.y += font.get_multiline_string_size(title, HORIZONTAL_ALIGNMENT_CENTER, span, 25).y + 6
			draw_multiline_string(font, at, detail_text, HORIZONTAL_ALIGNMENT_CENTER, span, 21, -1, Color(ink, 0.91))
		else:
			var at := Vector2(board_center.x, send_button_home.y - 68)
			var span := minf(size.x - 52, 620)
			_draw_label(at, title, 27, ink, span, true)
			_draw_label(at + Vector2(0, 35), detail_text, 21, Color(ink, 0.91), span)

func _update_send_button(title: String, enabled: bool) -> void:
	var show_button := enabled and is_my_turn and not is_sending
	send_button.text = title
	queue_redraw()
	if send_button.disabled == (not show_button):
		return
	if send_button_tween:
		send_button_tween.kill()
	send_button.disabled = not show_button
	send_button.mouse_filter = Control.MOUSE_FILTER_STOP if show_button else Control.MOUSE_FILTER_IGNORE
	var off := Vector2(size.x + 90, send_button_home.y) if is_landscape else Vector2(send_button_home.x, size.y + 90)
	send_button_tween = create_tween().set_trans(Tween.TRANS_QUAD)
	if show_button:
		if not send_button.visible:
			send_button.position = off
		send_button.visible = true
		send_button_tween.tween_property(send_button, "position", send_button_home, 0.35).set_ease(Tween.EASE_OUT)
	else:
		send_button_tween.tween_property(send_button, "position", off, 0.25).set_ease(Tween.EASE_IN)
		send_button_tween.tween_callback(send_button.hide)

func _hide_overlays() -> void:
	stop_waiting_animation()
	if sent_tween:
		sent_tween.kill()
	sent_label.hide()
	win_loss_label.hide()
	game_ended = false
	for node in [player_avatar, opp_avatar]:
		var burst: Node = node.get_node_or_null("AvatarWinAnim")
		if burst:
			node.remove_child(burst)
			burst.queue_free()

func _show_waiting() -> void:
	if not appPlugin or is_my_turn or spectator_mode or game_ended:
		return
	if is_sending or has_pending_send() or waiting_label.visible or sent_label.visible:
		return
	start_waiting_animation()
	queue_redraw()

func _show_sent() -> void:
	if game_ended or game_data.has("winner") or is_my_turn or spectator_mode:
		return
	stop_waiting_animation()
	if sent_tween:
		sent_tween.kill()
	sent_label.text = "Sent"
	sent_label.modulate.a = 0
	sent_label.show()
	sent_tween = create_tween()
	sent_tween.tween_property(sent_label, "modulate:a", 1.0, 0.3)
	sent_tween.tween_interval(0.6)
	sent_tween.tween_callback(func(): sent_label.text = "Sent ✔")
	sent_tween.tween_interval(2)
	sent_tween.tween_property(sent_label, "modulate:a", 0.0, 0.5)
	sent_tween.tween_callback(sent_label.hide)
	sent_tween.tween_callback(_show_waiting)
	queue_redraw()

func _show_result(winner: int) -> void:
	if game_ended:
		return
	game_ended = true
	stop_waiting_animation()
	sent_label.hide()
	var watching: bool = spectator_mode or not appPlugin
	var text := "YOU LOSE"
	var color := Color(1, 0.2, 0.2)
	if winner == 3:
		text = "DRAW!"
		color = Color.WHITE
	elif watching:
		text = "Player %d Wins!" % winner
		color = Color.GOLD
	elif winner == player:
		text = "YOU WIN!"
		color = Color.GOLD
	win_loss_label.text = text
	win_loss_label.add_theme_color_override("font_color", color)
	if winner in [1, 2]:
		GameUtils._show_win_burst(player_avatar_display if winner == player else opp_avatar_display)
	win_loss_label.show()
	win_loss_label.reset_size()
	win_loss_label.pivot_offset = win_loss_label.size / 2
	win_loss_label.scale = Vector2.ZERO
	create_tween().tween_property(win_loss_label, "scale", Vector2.ONE, 0.6).set_ease(Tween.EASE_OUT).set_trans(Tween.TRANS_BACK)
	queue_redraw()

func _get_dev_data() -> String:
	return JSON.stringify({
		"id": str(Time.get_ticks_usec()),
		"num": "1",
		"mode": str(local_mode),
		"player": "2",
		"player2": "guest",
		"sender": "guest",
		"version": "1",
	})

func _restart_local_game(mode: int) -> void:
	local_mode = mode
	my_uuid = DEV_UUID
	_last_data_num = -1
	game_data.clear()
	_receive_game_data(_get_dev_data())

func _set_game_data(raw: String) -> void:
	var parsed = JSON.parse_string(raw)
	if not parsed is Dictionary or parsed.is_empty():
		return
	if parsed.get("id") == game_data.get("id") and parsed.get("num") == game_data.get("num"):
		return

	game_data = parsed
	_hide_overlays()
	if turn_tween:
		turn_tween.kill()
	animation_progress = 1
	selected = -1
	is_sending = false
	var p1 := str(game_data.get("player1", ""))
	var p2 := str(game_data.get("player2", ""))
	player = 2 if my_uuid == p2 else 1
	spectator_mode = not p1.is_empty() and my_uuid != p1 and my_uuid != p2
	is_my_turn = (
		not spectator_mode
		and not game_data.has("winner")
		and str(game_data.get("player")) == str(3 - player)
		and game_data.get("sender") != my_uuid
		and not has_pending_send()
	)
	for i in 2:
		var who := player if i == 0 else 3 - player
		var avatar := str(game_data.get("avatar%d" % who, ""))
		var node = [player_avatar_display, opp_avatar_display][i]
		if spectator_mode or i == 1:
			if not avatar.is_empty():
				node.call_deferred("update_avatar_from_data", GameUtils._parse_avatar_string(avatar))
		else:
			node.update_display_from_settings()
			if not SettingsManager.avatar_changed.is_connected(node.update_display_from_settings):
				SettingsManager.avatar_changed.connect(node.update_display_from_settings)
	saved_progress = get_saved_turn_progress() if is_my_turn else {}
	selected = int(saved_progress.get("pick", -1))
	if not _is_valid_message(p1, p2) or not _load_turn():
		is_my_turn = false
		status_text = "Invalid turn"
		detail_text = "Open the latest message."
		_update_send_button("", false)
	pending_data.clear()

func _is_valid_message(p1: String, p2: String) -> bool:
	if p2.is_empty() or p1 == p2 or not str(game_data.get("num", "")).is_valid_int():
		return false
	if game_data.get("player") not in ["1", "2"]:
		return false
	return game_data.get("sender") == game_data.get("player" + str(game_data.get("player")))

func _select(value: int) -> void:
	selected = value
	saved_progress.pick = str(value)
	save_turn_progress(saved_progress)
	_update_status()

func _gui_input(event: InputEvent) -> void:
	if event.device == InputEvent.DEVICE_ID_EMULATION:
		return
	if not ((event is InputEventScreenTouch and event.index == 0) or (event is InputEventMouseButton and event.button_index == MOUSE_BUTTON_LEFT)) or not event.pressed:
		return
	if is_my_turn and not is_sending and not game_ended and animation_progress >= 1 and not _settings_open and not _rules_open:
		_on_board_tapped(event.position)
	accept_event()

func _on_send_pressed() -> void:
	if is_sending or not is_my_turn or animation_progress < 1 or (not game_ended and (_settings_open or _rules_open)):
		return
	var out := _build_updates()
	if out.is_empty():
		return
	out["avatar%d" % player] = player_avatar_display.get_avatar_data_string()
	pending_data = game_data.duplicate()
	pending_data.merge(out, true)
	pending_data["player"] = str(player)
	pending_data["player%d" % player] = my_uuid
	pending_data["sender"] = my_uuid
	pending_data["num"] = str(int(game_data.num) + 1)
	is_sending = true
	is_my_turn = false
	status_text = ""
	detail_text = ""
	_update_send_button("Send", false)
	if appPlugin:
		send_game_data(JSON.stringify(out))
	elif game_ended:
		_on_send_game_complete()
	else:
		my_uuid = DEV_UUID if player == 2 else "guest"
		_receive_game_data(JSON.stringify(pending_data))

func _on_send_game_complete() -> void:
	if has_pending_send():
		return
	super()
	if pending_data.is_empty():
		return
	if game_ended:
		game_data = pending_data.duplicate()
		_last_data_num = int(game_data.num)
		pending_data.clear()
		is_sending = false
	else:
		_receive_game_data(JSON.stringify(pending_data))
		_show_sent()

func _on_retry_send_complete() -> void:
	_sync_sent_turn()

func _sync_sent_turn() -> bool:
	var raw: String = appPlugin.getCurrentGameData()
	var current = JSON.parse_string(raw)
	if not current is Dictionary or current.get("id") != game_data.get("id") or current.get("game") != game_data.get("game"):
		return false
	if int(current.get("num", -1)) <= int(game_data.num):
		return false
	if current.get("num") != pending_data.get("num"):
		_receive_game_data(raw)
		if game_data.get("sender") == my_uuid:
			_show_sent()
	return true

func _load_turn() -> bool:
	return false

func _update_status() -> void:
	pass

func _on_board_tapped(_at: Vector2) -> void:
	pass

func _build_updates() -> Dictionary:
	return {}

func _get_modes() -> Array:
	return []
