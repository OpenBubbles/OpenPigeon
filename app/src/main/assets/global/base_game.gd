class_name BaseGame
extends Control

const DEV_UUID := "0a602920-2033-469d-aab8-5e832c5d4f6a"
const BASE_WAIT_TEXT: String = "WAITING FOR OPPONENT"

# Optional buttons - guarded, since not every game has both.
@onready var settings_button: Button = get_node_or_null("%SettingsButton")
@onready var rules_button: Button = get_node_or_null("%RulesButton")

# Waiting-animation nodes are REQUIRED and uniform across all games.
# Strict % lookup: a game missing/renaming any of these fails loud at load.
@onready var waiting_label: Label = get_node_or_null("%waitingLabel")
@onready var waiting_blur: ColorRect = get_node_or_null("%WaitBlur")
@onready var dot_timer: Timer = get_node_or_null("%DotTimer")

const GAME_SENT_SFX := preload("res://global/audio/game_sent.wav")
const GAME_SENT_1_SFX := preload("res://global/audio/game_sent_1.wav")
const GAME_SENT_2_SFX := preload("res://global/audio/game_sent_2.wav")

var appPlugin = null
var mediaPlugin = null
var my_uuid: String = ""
var _settings_open := false
var _rules_open := false

# Shared state every game uses (declaring these locally in a subclass is now a parse error).
var spectator_mode: bool = false
var dot_count: int = 0
var game_settings_category: String = ""
var _startup_cover: CanvasLayer
var _startup_reveal_queued: bool = false
var _startup_revealed: bool = false
var _turn_retry_ui: Dictionary = {}
var _send_check_serial: int = 0
var _send_sfx_pending: bool = false
var _retry_send_active: bool = false

func _create_startup_cover() -> void:
	_startup_cover = CanvasLayer.new()
	_startup_cover.name = "StartupCover"
	_startup_cover.layer = 1000
	add_child(_startup_cover)

	var cover := ColorRect.new()
	cover.name = "Cover"
	cover.color = Color.BLACK
	cover.mouse_filter = Control.MOUSE_FILTER_STOP
	_startup_cover.add_child(cover)
	cover.set_anchors_and_offsets_preset(
		Control.PRESET_FULL_RECT,
	)


var _last_data_num: int = -1

var local_turn_active := false
var deferred_game_data := ""
var _crossed_result_sent := false

func _send_crossed_result(d: Dictionary, n: int, state: String) -> void:
	if _crossed_result_sent or state == "":
		return
	_crossed_result_sent = true
	var payload := {"winner": my_uuid + "|" + state}
	for k in ["lang", "score%d" % n, "words%d" % n, "words_list%d" % n, "avatar%d" % n]:
		if d.has(k):
			payload[k] = str(d[k])
	OpLog.event("CrossedResult", ["resend raw=", JSON.stringify(payload)])
	send_game_data(JSON.stringify(payload))

func _receive_game_data(json: String) -> void:
	var parsed: Variant = null if json.is_empty() else JSON.parse_string(json)
	var data_num: int = int(parsed.get("num", -1)) if typeof(parsed) == TYPE_DICTIONARY else -1
	if data_num >= 0 and data_num < _last_data_num:
		return # older message than one already applied (would flip turn mid-replay)
	if local_turn_active and _last_data_num >= 0:
		deferred_game_data = json # opponent finished mid-turn; our send gets merged onto it natively
		return
	_last_data_num = maxi(_last_data_num, data_num)
	_set_game_data(json)
	if appPlugin:
		_send_check_serial += 1 # cancel any in-flight 8s pending check
		_refresh_turn_recovery_state()
	_queue_startup_reveal()

func _queue_startup_reveal() -> void:
	if _startup_revealed or _startup_reveal_queued:
		return

	_startup_reveal_queued = true
	call_deferred("_reveal_startup_after_layout")


func _reveal_startup_after_layout() -> void:
	await get_tree().process_frame
	await get_tree().process_frame
	await get_tree().process_frame

	if not is_inside_tree():
		return

	_startup_revealed = true

	if is_instance_valid(_startup_cover):
		_startup_cover.visible = false
		_startup_cover.queue_free()
		_startup_cover = null

func _scale_status_labels() -> void:
	GameUtils.scale_status_labels(self)

func _ready() -> void:
	_create_startup_cover()
	_scale_status_labels()
	get_viewport().size_changed.connect(_scale_status_labels)

	if Engine.has_singleton("OpenPigeonMedia"):
		mediaPlugin = Engine.get_singleton("OpenPigeonMedia")

	GameUtils.start_music(
		self,
		_get_music_stream(),
		mediaPlugin,
	)
	
	GameUtils.setup_sfx(self)

	if (
		is_instance_valid(settings_button) and
		not settings_button.pressed.is_connected(
			_on_settings_button_pressed,
		)
	):
		settings_button.pressed.connect(
			_on_settings_button_pressed,
		)

	if (
		is_instance_valid(rules_button) and
		not rules_button.pressed.is_connected(
			_on_rules_button_pressed,
		)
	):
		rules_button.pressed.connect(
			_on_rules_button_pressed,
		)

	if (
		is_instance_valid(dot_timer) and
		not dot_timer.timeout.is_connected(
			_on_dot_timer_timeout,
		)
	):
		dot_timer.timeout.connect(
			_on_dot_timer_timeout,
		)

	if Engine.has_singleton("AppPlugin"):
		appPlugin = Engine.get_singleton("AppPlugin")
	else:
		appPlugin = null
	
	if appPlugin:
		_turn_retry_ui = GameUtils.create_send_retry_overlay(
			self,
			Callable(
				self,
				"_retry_saved_send"
			)
		)

		if appPlugin.has_signal(
			"send_game_complete"
		):
			appPlugin.connect(
				"send_game_complete",
				Callable(
					self,
					"_on_send_game_complete"
				)
			)

		if appPlugin.has_signal(
			"send_game_failed"
		):
			appPlugin.connect(
				"send_game_failed",
				Callable(
					self,
					"_on_send_game_failed"
				)
			)

	if appPlugin:
		var receive_callable := Callable(
			self,
			"_receive_game_data",
		)

		if not appPlugin.is_connected(
			"set_game_data",
			receive_callable,
		):
			appPlugin.connect(
				"set_game_data",
				receive_callable,
			)

		my_uuid = appPlugin.getSenderUUID()
	else:
		my_uuid = DEV_UUID

	_on_game_ready()

	if appPlugin:
		appPlugin.onReady()
		call_deferred(
			"_refresh_turn_recovery_state"
		)
	else:
		var dev := _get_dev_data()

		if dev != "":
			_receive_game_data(dev)
		else:
			_queue_startup_reveal()

# For games without their own landscape layout: a shorter canvas makes everything
# on it bigger. The game puts its landscape spacing in _on_landscape_canvas_changed.
var _landscape_canvas_height := 0
var _original_canvas_size := Vector2i.ZERO

func use_landscape_canvas(height: int) -> void:
	_landscape_canvas_height = height
	_original_canvas_size = get_window().content_scale_size
	get_window().size_changed.connect(_fit_landscape_canvas, CONNECT_DEFERRED)
	_fit_landscape_canvas()

func _fit_landscape_canvas() -> void:
	if not is_inside_tree():
		return
	var window := get_window()
	# Only screens wide enough to fit the 648 wide content plus something beside it.
	var use_it := window.size.x > window.size.y * 1.6
	var target := Vector2i(_original_canvas_size.x, _landscape_canvas_height) if use_it else _original_canvas_size
	if window.content_scale_size != target:
		window.content_scale_size = target
	_on_landscape_canvas_changed(use_it)

func _on_landscape_canvas_changed(_active: bool) -> void:
	pass

func _exit_tree() -> void:
	if _landscape_canvas_height > 0:
		get_window().content_scale_size = _original_canvas_size
	SettingsManager.suppress_avatar_changed = false
	GameUtils.stop_sfx(self)
	GameUtils.stop_music(self)

# ---------- Settings / rules ----------

func _on_settings_button_pressed() -> void:
	if _settings_open:
		return

	_settings_open = true
	SettingsManager.suppress_avatar_changed = spectator_mode

	GameUtils.open_settings_popup(
		self,
		mediaPlugin,
		settings_button,
		null if spectator_mode else _get_settings_avatar_display(),
		_get_music_stream(),
		Callable(self, "_settings_rows_hook"),
		func():
			SettingsManager.suppress_avatar_changed = false
			_settings_open = false
			_on_settings_dark_mode_changed(bool(SettingsManager.get_setting("global", "dark_mode", false)))
	)

func _settings_rows_hook(container, popup_script) -> void:
	_connect_settings_dark_mode(popup_script)
	_add_settings_rows(container, popup_script)

func _connect_settings_dark_mode(popup) -> void:
	if not is_instance_valid(popup) or not popup.has_signal("dark_mode_changed"):
		push_warning("BaseGame: settings popup missing dark_mode_changed")
		return

	var handler := Callable(self, "_on_settings_dark_mode_changed")

	if not popup.is_connected("dark_mode_changed", handler):
		popup.connect("dark_mode_changed", handler)

func _on_settings_dark_mode_changed(is_dark: bool) -> void:
	if has_method("_apply_bg_for_dark"):
		call("_apply_bg_for_dark", is_dark)

func _on_rules_button_pressed() -> void:
	if _rules_open:
		return

	_rules_open = true

	GameUtils.open_rules_popup(
		self,
		rules_button,
		_get_rules_title(),
		_get_rules_text(),
		func():
			_rules_open = false
	)

# ---------- Waiting animation (uniform across all games) ----------

func start_waiting_animation() -> void:
	if spectator_mode:
		return
	if not is_instance_valid(waiting_label) or not is_instance_valid(waiting_blur) or not is_instance_valid(dot_timer):
		return

	dot_count = 0
	waiting_label.text = BASE_WAIT_TEXT + "."
	waiting_label.visible = true
	waiting_label.modulate.a = 0.0
	waiting_blur.visible = true
	waiting_blur.modulate.a = 0.0

	var tw := create_tween().set_parallel(true)
	tw.tween_property(waiting_label, "modulate:a", 1.0, 0.3)
	tw.tween_property(waiting_blur, "modulate:a", 1.0, 0.3)
	tw.tween_callback(func(): dot_timer.start())

func stop_waiting_animation() -> void:
	if is_instance_valid(dot_timer):
		dot_timer.stop()
	if is_instance_valid(waiting_label):
		waiting_label.visible = false
		waiting_label.modulate.a = 1.0
	if is_instance_valid(waiting_blur):
		waiting_blur.visible = false
		waiting_blur.modulate.a = 1.0

func _on_dot_timer_timeout() -> void:
	if not is_instance_valid(waiting_label):
		return

	dot_count = (dot_count % 3) + 1
	waiting_label.text = BASE_WAIT_TEXT + ".".repeat(dot_count)

# ---------- Networking helper ----------

func send_game_data(json: String) -> void:
	local_turn_active = false
	deferred_game_data = ""
	if not appPlugin:
		print(
			"No app plugin (local test): ",
			json
		)
		return

	var dispatched: bool = bool(
		appPlugin.updateGameData(
			json
		)
	)

	if not dispatched:
		_show_send_retry(
			false
		)
		return
		
	_begin_send_sfx()

	_send_check_serial += 1

	_check_pending_send_after_delay(
		_send_check_serial
	)

func save_turn_progress(
	data: Dictionary
) -> void:
	if not appPlugin:
		return

	appPlugin.saveTurnProgress(
		JSON.stringify(
			data
		)
	)


func get_saved_turn_progress() -> Dictionary:
	if not appPlugin:
		return {}

	var raw: String = String(
		appPlugin.getTurnProgress()
	)

	if raw.is_empty():
		return {}

	var parsed: Variant = JSON.parse_string(
		raw
	)

	if typeof(parsed) == TYPE_DICTIONARY:
		return parsed

	return {}


func has_pending_send() -> bool:
	return (
		appPlugin != null and
		bool(
			appPlugin.hasPendingSend()
		)
	)


func _refresh_turn_recovery_state() -> void:
	if has_pending_send():
		_show_send_retry(
			false
		)
	else:
		_hide_send_retry()


func _retry_saved_send() -> void:
	if not appPlugin:
		return
	
	_retry_send_active = true
	
	_show_send_retry(
		true
	)

	var dispatched: bool = bool(
		appPlugin.retryPendingSend()
	)

	if not dispatched:
		_show_send_retry(
			false
		)
		return

	_begin_send_sfx()

	_send_check_serial += 1

	_check_pending_send_after_delay(
		_send_check_serial
	)


func _on_send_game_complete() -> void:
	_send_check_serial += 1
	_hide_send_retry()
	_finish_send_sfx()
	if _retry_send_active:
		_retry_send_active = false
		_on_retry_send_complete()


func _on_send_game_failed() -> void:
	_send_check_serial += 1
	_send_sfx_pending = false
	_show_send_retry(false)

func _begin_send_sfx() -> void:
	_send_sfx_pending = true
	play_sfx(GAME_SENT_1_SFX if _uses_confirmed_send_sfx() else GAME_SENT_SFX)


func _finish_send_sfx() -> void:
	if _send_sfx_pending and _uses_confirmed_send_sfx():
		play_sfx(GAME_SENT_2_SFX)

	_send_sfx_pending = false


func _uses_confirmed_send_sfx() -> bool:
	return false

func _show_send_retry(
	sending: bool
) -> void:
	_set_board_input(false)
	GameUtils.set_send_retry_overlay_state(
		_turn_retry_ui,
		true,
		sending
	)


func _hide_send_retry() -> void:
	_set_board_input(true)
	GameUtils.set_send_retry_overlay_state(
		_turn_retry_ui,
		false,
		false
	)

func _set_board_input(enabled: bool) -> void:
	set_process_input(enabled)
	set_process_unhandled_input(enabled)

func _check_pending_send_after_delay(
	serial: int
) -> void:
	await get_tree().create_timer(
		8.0
	).timeout

	if serial != _send_check_serial:
		return

	if has_pending_send():
		_show_send_retry(
			false
		)
	elif _sync_sent_turn():
		_on_send_game_complete()

func _sync_sent_turn() -> bool:
	return false

# ---------- Game-specific settings load (uniform) ----------

func _load_game_specific_settings() -> void:
	var saved_volume: float = float(SettingsManager.get_setting(game_settings_category, "master_volume", 0.75))
	AudioServer.set_bus_volume_db(AudioServer.get_bus_index("Master"), linear_to_db(saved_volume))
	var show_debug_info: bool = bool(SettingsManager.get_setting(game_settings_category, "show_debug_info", false))
	print("Loaded game-specific settings for ", game_settings_category, ": volume=", saved_volume, " debug=", show_debug_info)

# ---------- Virtuals subclasses override ----------

func play_sfx(stream: AudioStream, volume_db: float = -3.0, pitch_scale: float = 1.0) -> void:
	GameUtils.play_sfx(self, stream, volume_db, pitch_scale)

func _get_music_stream() -> AudioStream: return null
func _get_dev_data() -> String: return ""
func _on_game_ready() -> void: pass
func _set_game_data(_json: String) -> void: pass
func _add_settings_rows(_container, _popup_script) -> void: pass
func _get_settings_avatar_display(): return get_node_or_null("%PlayerAvatarDisplay")
func _get_rules_title() -> String: return ""
func _get_rules_text() -> String: return ""
func _on_retry_send_complete() -> void:
	if get("game_over") != true:
		start_waiting_animation()

@warning_ignore("unused_parameter")
func _on_theme_changed(new_theme_name: String) -> void: pass
