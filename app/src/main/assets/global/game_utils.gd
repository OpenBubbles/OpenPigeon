class_name GameUtils
extends RefCounted

const AvatarWinAnimScene: PackedScene = preload("res://global/avatar_textures/avatar_win_anim.tscn")
const RULES_POPUP_SCENE: PackedScene = preload("res://global/RulesPopup.tscn")
const SETTINGS_POPUP_SCENE: PackedScene = preload("res://global/settings_popup.tscn")

const SEND_PULSE_SCALE: float = 1.5
const SEND_PULSE_TIME: float = 1.2

const SFX_POOL_NAME := "SfxPool"
const SFX_POOL_SIZE := 8
const SFX_BUS_NAME := "SFX"
const SFX_NEXT_META := "next_player"

# ---------- Avatars ----------

static func _parse_avatar_string(data_string: String) -> Dictionary:
	var hair_map: Array     = AvatarThumbnail.avatar_hair_regions.keys()
	var body_map: Array     = AvatarThumbnail.avatar_fshape_regions.keys()
	var eyes_map: Array     = AvatarThumbnail.avatar_eyes_regions.keys()
	var mouth_map: Array    = AvatarThumbnail.avatar_mouth_regions.keys()
	var clothing_map: Array = AvatarThumbnail.avatar_clothing_regions.keys()
	var backdrop_map: Array = ["Plain"]
	backdrop_map.append_array(AvatarThumbnail.avatar_background_regions.keys())

	var data: Dictionary = {
		"fshape_style":   body_map[0]     if body_map.size()     > 0 else "Default",
		"hair_style":     hair_map[0]     if hair_map.size()     > 0 else "hair1",
		"eyes_style":     eyes_map[0]     if eyes_map.size()     > 0 else "eyes1",
		"mouth_style":    mouth_map[0]    if mouth_map.size()    > 0 else "mouth1",
		"clothing_style": clothing_map[0] if clothing_map.size() > 0 else "clothing1",
		"bg_style":       "Plain",
		"head_acc_style": "hat_0",
		"face_acc_style": "face_1",
		"fshape_color":   Color(0.88, 0.67, 0.41),
		"hair_color":     Color(0.17, 0.14, 0.17),
		"clothing_color": Color(0.63, 0.24, 0.24),
		"bg_color":       Color(0.31, 0.36, 0.54),
	}

	if data_string.is_empty():
		return data

	var read_color = func(vals: Array) -> Color:
		if vals.size() >= 3:
			return Color(vals[0].to_float(), vals[1].to_float(), vals[2].to_float())
		return Color.WHITE

	for part in data_string.split("|", false):
		var key_value := part.split(",", false)
		if key_value.size() < 2:
			continue
		var key := key_value[0]

		match key:
			"fshape", "body":
				var i := key_value[1].to_int()
				if i >= 0 and i < body_map.size():
					data["fshape_style"] = String(body_map[i])
			"fshape_color", "body_color":
				data["fshape_color"] = read_color.call(key_value.slice(1))
			"hair":
				var i := key_value[1].to_int()
				if i >= 0 and i < hair_map.size():
					data["hair_style"] = String(hair_map[i])
			"hair_color":
				data["hair_color"] = read_color.call(key_value.slice(1))
			"eyes":
				var i := key_value[1].to_int()
				if i >= 0 and i < eyes_map.size():
					data["eyes_style"] = String(eyes_map[i])
			"mouth":
				var i := key_value[1].to_int()
				if i >= 0 and i < mouth_map.size():
					data["mouth_style"] = String(mouth_map[i])
			"clothes":
				var i := key_value[1].to_int()
				if i >= 0 and i < clothing_map.size():
					data["clothing_style"] = String(clothing_map[i])
			"clothes_color":
				data["clothing_color"] = read_color.call(key_value.slice(1))
			"bg_color":
				data["bg_color"] = read_color.call(key_value.slice(1))
			"backdrop":
				var i := key_value[1].to_int()
				if i >= 0 and i < backdrop_map.size():
					data["bg_style"] = String(backdrop_map[i])
			"acc":
				data["head_acc_style"] = "hat_%d" % clampi(key_value[1].to_int(), 0, 12)
			"glasses":
				var face_style := "face_%d" % (key_value[1].to_int() + 1)
				if AvatarThumbnail.avatar_face_accessories_regions.has(face_style):
					data["face_acc_style"] = face_style
			_:
				pass
	return data

static func _ensure_avatar_wrapper(avatar: Control) -> Control:
	var parent: Node = avatar.get_parent()
	if parent == null:
		return null

	if parent is Control and not (parent is Container):
		return parent as Control

	var wrapper: Control = Control.new()
	wrapper.name = "%s_Wrap" % avatar.name
	wrapper.size_flags_horizontal = avatar.size_flags_horizontal
	wrapper.size_flags_vertical = avatar.size_flags_vertical
	wrapper.custom_minimum_size = avatar.get_combined_minimum_size()

	var idx: int = avatar.get_index()
	parent.add_child(wrapper)
	parent.move_child(wrapper, idx)

	avatar.reparent(wrapper)
	avatar.set_anchors_preset(Control.PRESET_FULL_RECT)
	avatar.offset_left = 0.0
	avatar.offset_top = 0.0
	avatar.offset_right = 0.0
	avatar.offset_bottom = 0.0

	avatar.item_rect_changed.connect(func():
		if is_instance_valid(wrapper):
			wrapper.custom_minimum_size = avatar.get_combined_minimum_size()
	)
	return wrapper

static func _show_win_burst(avatar: Control) -> void:
	var wrapper: Control = _ensure_avatar_wrapper(avatar)
	if not is_instance_valid(wrapper):
		return

	var existing: Node = wrapper.get_node_or_null("AvatarWinAnim")
	if existing != null:
		return

	var anim_instance: Control = AvatarWinAnimScene.instantiate() as Control
	anim_instance.name = "AvatarWinAnim"
	wrapper.add_child(anim_instance)
	var avatar_idx: int = avatar.get_index()
	wrapper.move_child(anim_instance, avatar_idx)
	anim_instance.z_as_relative = false
	avatar.z_as_relative = false
	anim_instance.z_index = 0
	avatar.z_index = max(avatar.z_index, 1)
	anim_instance.set_anchors_preset(Control.PRESET_FULL_RECT)
	anim_instance.offset_left = -52.0
	anim_instance.offset_right = 52.0
	anim_instance.offset_top = -43.0
	anim_instance.offset_bottom = 43.0
	(anim_instance as Node).call("set_color", Color(1.0, 0.84, 0.0))
	(anim_instance as Node).call("play", 0.05)

# ---------- Rules popup ----------

static func open_rules_popup(
	game: Node,
	rules_button: Button,
	title: String,
	body: String,
	on_closed: Callable,
) -> void:
	if is_instance_valid(rules_button):
		rules_button.pivot_offset = rules_button.size / 2.0
		var bump := game.create_tween()
		bump.tween_property(rules_button, "scale", Vector2(1.3, 1.3), 0.1).set_trans(Tween.TRANS_SINE).set_ease(Tween.EASE_OUT)
		bump.tween_property(rules_button, "scale", Vector2.ONE, 0.3).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)
		await bump.finished

	var popup := RULES_POPUP_SCENE.instantiate() as RulesPopup
	var dim := ColorRect.new()
	dim.color = Color(0, 0, 0, 0.5)
	dim.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)

	var root := game.get_tree().root
	root.add_child(dim)
	root.add_child(popup)
	popup.z_index = 200
	dim.z_index = 150

	popup.tree_exited.connect(
		func():
			if on_closed.is_valid():
				on_closed.call()

			if is_instance_valid(dim):
				dim.queue_free(),
		CONNECT_ONE_SHOT,
	)

	popup.open(title, body)

# ---------- Settings popup ----------
# add_rows:  Callable(container, popup_script) -> void   (optional; pass invalid Callable to skip)
# on_closed: Callable() -> void                          (base resets its _settings_open guard here)

static func open_settings_popup(game: Node, media_plugin, settings_button: Button,
		avatar_display, music_stream: AudioStream,
		add_rows: Callable, on_closed: Callable) -> void:
	if not is_instance_valid(settings_button):
		return

	settings_button.pivot_offset = settings_button.size / 2.0
	var bump := game.create_tween()
	bump.tween_property(settings_button, "scale", Vector2(1.3, 1.3), 0.1).set_trans(Tween.TRANS_SINE).set_ease(Tween.EASE_OUT)
	bump.tween_property(settings_button, "scale", Vector2.ONE, 0.3).set_trans(Tween.TRANS_BACK).set_ease(Tween.EASE_OUT)

	var dim := ColorRect.new()
	dim.color = Color(0, 0, 0, 0.627)
	dim.set_anchors_and_offsets_preset(Control.PRESET_FULL_RECT)

	var popup_script: SettingsPopup = SETTINGS_POPUP_SCENE.instantiate() as SettingsPopup
	var popup: Control = popup_script
	var root := game.get_tree().root
	root.add_child(dim)
	root.add_child(popup)
	popup.z_index = 200
	dim.z_index = 150
	root.move_child(dim, root.get_child_count() - 2)
	popup_script.setup_popup(dim)

	if media_plugin:
		var music_toggled := func(enabled: bool) -> void:
			media_plugin.setMusicEnabled(enabled)
			if enabled:
				start_music(game, music_stream, media_plugin)
			else:
				stop_music(game)

		var music_row: Control = popup_script.make_game_switch_card(
			"Music",
			"Background music",
			media_plugin.isMusicEnabled(),
			music_toggled
		)
		popup_script.add_global_setting(music_row)
	
	var sounds_toggled := func(enabled: bool) -> void:
		SettingsManager.set_setting("global", "sounds_enabled", enabled)
		if not enabled:
			stop_sfx(game)

	var sounds_row: Control = popup_script.make_game_switch_card(
		"Sounds",
		"Game sound effects",
		bool(SettingsManager.get_setting("global", "sounds_enabled", true)),
		sounds_toggled
	)
	popup_script.add_global_setting(sounds_row)

	if add_rows.is_valid():
		add_rows.call(popup_script.custom_settings_container, popup_script)

	var title := popup.find_child("CustomSettingsTitleLabel", true)
	if title and title is Label:
		(title as Label).visible = popup_script.custom_settings_container.get_child_count() > 0

	popup_script.closed.connect(func():
		if on_closed.is_valid():
			on_closed.call()
		if is_instance_valid(avatar_display):
			avatar_display.update_display_from_settings()
		if is_instance_valid(dim):
			dim.queue_free()
	)

	popup.set_as_top_level(true)
	popup.visible = true
	await game.get_tree().process_frame
	await game.get_tree().process_frame

	var vp := game.get_viewport().get_visible_rect().size
	var popup_size := popup_script.get_responsive_popup_size(vp)
	var target_position := popup_script.get_responsive_target_position(vp, popup_size)
	popup.size = popup_size
	popup.position = Vector2(target_position.x, vp.y + 8.0)

	var slide := game.create_tween()
	slide.tween_property(popup, "position", target_position, 0.32).set_ease(Tween.EASE_OUT).set_trans(Tween.TRANS_QUAD)
	await slide.finished
	if is_instance_valid(popup_script):
		popup_script.set_responsive_layout_active(true)
		if popup.focus_mode != Control.FOCUS_NONE:
			popup.grab_focus()

# ---------- Music ----------

static func start_music(game: Node, stream: AudioStream, media_plugin) -> void:
	if media_plugin and not media_plugin.isMusicEnabled():
		return
	if stream == null:
		return
	var mp := game.get_node_or_null("MusicPlayer") as AudioStreamPlayer
	if mp == null:
		mp = AudioStreamPlayer.new()
		mp.name = "MusicPlayer"
		mp.stream = stream
		mp.volume_db = -4.0
		game.add_child(mp)
	if not mp.playing:
		mp.play()

static func stop_music(game: Node) -> void:
	var mp := game.get_node_or_null("MusicPlayer") as AudioStreamPlayer
	if mp:
		mp.stop()

static func setup_sfx(game: Node) -> void:
	if not is_instance_valid(game):
		return

	_ensure_sfx_bus()

	if game.get_node_or_null(SFX_POOL_NAME) != null:
		return

	var pool := Node.new()
	pool.name = SFX_POOL_NAME
	pool.set_meta(SFX_NEXT_META, 0)
	game.add_child(pool)

	for i in range(SFX_POOL_SIZE):
		var player := AudioStreamPlayer.new()
		player.name = "SfxPlayer%d" % i
		player.bus = SFX_BUS_NAME
		pool.add_child(player)

static func play_sfx(game: Node, stream: AudioStream, volume_db: float = -3.0, pitch_scale: float = 1.0) -> void:
	if not is_instance_valid(game) or stream == null:
		return

	if not bool(SettingsManager.get_setting("global", "sounds_enabled", true)):
		return

	setup_sfx(game)

	var pool := game.get_node_or_null(SFX_POOL_NAME)
	if pool == null:
		return

	var players: Array[AudioStreamPlayer] = []

	for child in pool.get_children():
		if child is AudioStreamPlayer:
			var player := child as AudioStreamPlayer
			players.append(player)

			if not player.playing:
				_play_sfx_player(player, stream, volume_db, pitch_scale)
				return

	if players.is_empty():
		return

	var index := int(pool.get_meta(SFX_NEXT_META, 0)) % players.size()
	pool.set_meta(SFX_NEXT_META, index + 1)
	players[index].stop()
	_play_sfx_player(players[index], stream, volume_db, pitch_scale)

static func stop_sfx(game: Node) -> void:
	if not is_instance_valid(game):
		return

	var pool := game.get_node_or_null(SFX_POOL_NAME)
	if pool == null:
		return

	for child in pool.get_children():
		if child is AudioStreamPlayer:
			(child as AudioStreamPlayer).stop()

static func _play_sfx_player(player: AudioStreamPlayer, stream: AudioStream, volume_db: float, pitch_scale: float) -> void:
	player.stream = stream
	player.volume_db = volume_db
	player.pitch_scale = maxf(pitch_scale, 0.01)
	player.play()

static func _ensure_sfx_bus() -> void:
	if AudioServer.get_bus_index(SFX_BUS_NAME) >= 0:
		return

	AudioServer.add_bus()
	var bus_index := AudioServer.get_bus_count() - 1
	AudioServer.set_bus_name(bus_index, SFX_BUS_NAME)
	AudioServer.set_bus_send(bus_index, "Master")

# ---------- Landscape text size ----------

const STATUS_LABEL_FONT_SIZE := 25.0
const PORTRAIT_CANVAS_WIDTH := 648.0

# The whole canvas shrinks to fit the short side in landscape. This is how much
# bigger something has to be drawn there to look the same size as in portrait.
static func landscape_text_scale(canvas_size: Vector2) -> float:
	if canvas_size.x <= canvas_size.y:
		return 1.0
	return maxf(canvas_size.y / PORTRAIT_CANVAS_WIDTH, 1.0)

# Keeps the "Waiting", "Sent" and win/loss labels readable in landscape.
static func scale_status_labels(game: Control) -> void:
	var font_size := roundi(
		STATUS_LABEL_FONT_SIZE * landscape_text_scale(game.get_viewport_rect().size)
	)
	for label_name in ["%waitingLabel", "%SentLabel", "%WinLossLabel"]:
		var label := game.get_node_or_null(label_name) as Label
		if label != null:
			label.add_theme_font_size_override("font_size", font_size)

# Scales an avatar and the space it takes up in its container.
static func scale_avatar(avatar: Control, factor: float) -> void:
	if not is_instance_valid(avatar):
		return
	if not avatar.has_meta("base_size"):
		avatar.set_meta("base_size", avatar.get_combined_minimum_size())
	var scaled := Vector2(avatar.get_meta("base_size")) * factor
	avatar.custom_minimum_size = scaled
	# The win animation puts the avatar in a wrapper that holds its space instead.
	var parent := avatar.get_parent() as Control
	if parent != null and parent.name.ends_with("_Wrap"):
		parent.custom_minimum_size = scaled
	var preview := avatar.get_node_or_null("SubViewportContainer") as SubViewportContainer
	if preview != null:
		preview.pivot_offset = Vector2(48.0, 140.0) # bottom center
		preview.scale = Vector2.ONE * factor

# Spacing the word games share: intro card, score screen and spectator title.
static func fit_word_game_screens(
	game: Control,
	intro_margin: MarginContainer,
	avatars: Array,
	word_lists: Array,
	landscape: bool
) -> void:
	var canvas := game.get_viewport_rect().size
	var side := roundi(maxf((canvas.x - 528.0) * 0.5, 60.0))
	intro_margin.add_theme_constant_override("margin_left", side)
	intro_margin.add_theme_constant_override("margin_right", side)

	var score_margin := game.get_node("ScoreScreen/MarginContainer") as MarginContainer
	for edge in ["margin_top", "margin_bottom"]:
		score_margin.add_theme_constant_override(edge, 20 if landscape else 100)
	for list: Control in word_lists:
		list.custom_minimum_size.y = 460.0 if landscape else 550.0
	for avatar in avatars:
		scale_avatar(avatar, landscape_text_scale(canvas))

	var spec_label := game.get_node("%SpecLabel") as Label
	spec_label.position.x = (canvas.x - PORTRAIT_CANVAS_WIDTH) * 0.5

# ---------- "Sent" label ----------

# Shows "Sent", ticks it and fades it out, then calls on_finished.
# Returns the running tween, so the game can stop it early.
# fit_label is only for games that re-center the label when its text changes.
static func play_sent_animation(
	game: Node,
	label: Label,
	previous: Tween,
	on_finished: Callable,
	fit_label := Callable()
) -> Tween:
	if previous and previous.is_running():
		previous.kill()

	label.text = "Sent"
	label.visible = true
	label.modulate.a = 0.0
	label.scale = Vector2.ONE
	label.pivot_offset = label.get_size() / 2.0
	if fit_label.is_valid():
		fit_label.call(label)

	var tween := game.create_tween()
	tween.tween_property(label, "modulate:a", 1.0, 0.3)
	tween.tween_interval(0.6)
	tween.tween_callback(func():
		label.text = "Sent ✔"
		if fit_label.is_valid():
			fit_label.call(label)
	)
	_fade_out_sent_label(tween, label, on_finished)
	return tween

# For games that wait for the send to be confirmed: "Sent" stays up until
# confirm_sent_label() or hide_sent_label() is called.
static func show_sent_label(label: Label, previous: Tween) -> void:
	if previous and previous.is_running():
		previous.kill()

	label.text = "Sent"
	label.visible = true
	label.modulate.a = 1.0
	label.scale = Vector2.ONE
	label.pivot_offset = label.get_size() / 2.0

static func confirm_sent_label(
	game: Node,
	label: Label,
	previous: Tween,
	on_finished: Callable
) -> Tween:
	if previous and previous.is_running():
		previous.kill()

	label.text = "Sent ✔"
	label.visible = true
	label.modulate.a = 1.0

	var tween := game.create_tween()
	_fade_out_sent_label(tween, label, on_finished)
	return tween

static func hide_sent_label(label: Label, previous: Tween) -> void:
	if previous and previous.is_running():
		previous.kill()

	if is_instance_valid(label):
		label.visible = false
		label.modulate.a = 1.0

static func _fade_out_sent_label(tween: Tween, label: Label, on_finished: Callable) -> void:
	tween.tween_interval(2.0)
	tween.tween_property(label, "modulate:a", 0.0, 0.5)
	tween.tween_callback(func():
		label.visible = false
		label.modulate.a = 1.0
		on_finished.call()
	)

# ---------- Winner ----------

# Reads a "sender|state" winner payload, where state is the sender's own result:
# "1" won, "-1" lost, "0" draw. Returns {} if the payload is malformed, otherwise:
#   state           the same result as seen by this player (player 1 when spectating)
#   winning_player  1 or 2 when spectating, or 0 if it is a draw, unknown or our own game
static func resolve_winner(
	log_tag: String,
	winner_payload: String,
	my_uuid: String,
	spectating: bool,
	p1_id: String = "",
	p2_id: String = ""
) -> Dictionary:
	OpLog.event(log_tag, [
		"resolve_winner payload=", winner_payload,
		" p1=", p1_id,
		" p2=", p2_id,
		" my_uuid=", my_uuid,
		" spectator=", spectating
	])

	var parts := winner_payload.split("|", false)
	if parts.size() < 2:
		OpLog.w(log_tag, ["bad_winner_payload payload=", winner_payload])
		return {}

	var sender_uuid := String(parts[0])
	var state := String(parts[1])
	var winning_player := 0

	if state != "0":
		if spectating:
			if sender_uuid == p1_id:
				winning_player = 1
			elif sender_uuid == p2_id:
				winning_player = 2
			if state == "-1":
				winning_player = 2 if winning_player == 1 else 1
			state = "1" if winning_player == 1 else "-1"
		elif sender_uuid != my_uuid:
			state = "-1" if state == "1" else "1"

	OpLog.i(log_tag, [
		"winner_resolved sender_uuid=", sender_uuid,
		" sender_state=", parts[1],
		" local_state=", state,
		" winning_player=", winning_player
	])
	return {"state": state, "winning_player": winning_player}

# ---------- Turn recovery ----------

static func create_send_retry_overlay(
	game: Node,
	on_retry: Callable
) -> Dictionary:
	var layer := CanvasLayer.new()
	layer.name = "TurnRecoveryLayer"
	layer.layer = 5000
	game.add_child(layer)

	var root := Control.new()
	root.name = "TurnRecoveryRoot"
	root.set_anchors_and_offsets_preset(
		Control.PRESET_FULL_RECT
	)
	root.mouse_filter = Control.MOUSE_FILTER_STOP
	root.visible = false
	layer.add_child(root)

	var dim := ColorRect.new()
	dim.color = Color(0.0, 0.0, 0.0, 0.35)
	dim.set_anchors_and_offsets_preset(
		Control.PRESET_FULL_RECT
	)
	dim.mouse_filter = Control.MOUSE_FILTER_STOP
	root.add_child(dim)

	var button := Button.new()
	button.name = "SendGameButton"
	button.text = "SEND GAME"
	button.focus_mode = Control.FOCUS_NONE
	button.mouse_default_cursor_shape = Control.CURSOR_POINTING_HAND

	button.set_anchors_preset(
		Control.PRESET_CENTER
	)

	button.offset_left = -90.0
	button.offset_top = -26.0
	button.offset_right = 90.0
	button.offset_bottom = 26.0

	button.add_theme_font_size_override(
		"font_size",
		17
	)

	button.add_theme_color_override(
		"font_color",
		Color.BLACK
	)

	button.add_theme_color_override(
		"font_hover_color",
		Color.BLACK
	)

	button.add_theme_color_override(
		"font_pressed_color",
		Color.BLACK
	)

	button.add_theme_color_override(
		"font_disabled_color",
		Color(0.35, 0.35, 0.35)
	)

	var normal := StyleBoxFlat.new()
	normal.bg_color = Color.WHITE
	normal.corner_radius_top_left = 12
	normal.corner_radius_top_right = 12
	normal.corner_radius_bottom_left = 12
	normal.corner_radius_bottom_right = 12

	var hover := normal.duplicate()
	hover.bg_color = Color(
		0.94,
		0.94,
		0.94
	)

	var pressed := normal.duplicate()
	pressed.bg_color = Color(
		0.86,
		0.86,
		0.86
	)

	var disabled := normal.duplicate()
	disabled.bg_color = Color(
		0.82,
		0.82,
		0.82
	)

	button.add_theme_stylebox_override(
		"normal",
		normal
	)

	button.add_theme_stylebox_override(
		"hover",
		hover
	)

	button.add_theme_stylebox_override(
		"pressed",
		pressed
	)

	button.add_theme_stylebox_override(
		"disabled",
		disabled
	)

	if on_retry.is_valid():
		button.pressed.connect(
			func():
				on_retry.call()
		)

	root.add_child(
		button
	)

	button.pivot_offset = Vector2(
		90.0,
		26.0
	)

	var pulse := game.create_tween()
	pulse.set_loops()

	pulse.tween_property(
		button,
		"scale",
		Vector2.ONE * SEND_PULSE_SCALE,
		SEND_PULSE_TIME
	).set_trans(Tween.TRANS_SINE).set_ease(Tween.EASE_IN_OUT)

	pulse.tween_property(
		button,
		"scale",
		Vector2.ONE,
		SEND_PULSE_TIME
	).set_trans(Tween.TRANS_SINE).set_ease(Tween.EASE_IN_OUT)

	pulse.stop()

	return {
		"layer": layer,
		"root": root,
		"button": button,
		"pulse": pulse,
	}

static func set_send_retry_overlay_state(
	ui: Dictionary,
	visible: bool,
	sending: bool
) -> void:
	var root := ui.get(
		"root"
	) as Control

	var button := ui.get(
		"button"
	) as Button

	if not is_instance_valid(root):
		return

	root.visible = visible

	if not is_instance_valid(button):
		return

	button.disabled = sending
	button.text = (
		"SENDING..."
		if sending
		else
		"SEND GAME"
	)

	var pulse := ui.get(
		"pulse"
	) as Tween

	if not is_instance_valid(pulse):
		return

	if visible and not sending:
		pulse.play()
	else:
		pulse.stop()
		button.scale = Vector2.ONE
