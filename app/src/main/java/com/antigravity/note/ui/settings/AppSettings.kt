package com.antigravity.note.ui.settings

import android.content.Context
import android.content.SharedPreferences
import com.antigravity.note.inkengine.canvas.BarrelButtonAction
import com.antigravity.note.inkengine.canvas.CanvasTool
import com.antigravity.note.inkengine.canvas.StationaryLongPressAction
import com.antigravity.note.inkengine.eraser.EraserMode
import com.antigravity.note.inkengine.palm.InputMode

class AppSettings(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("inkflow_app_settings", Context.MODE_PRIVATE)

    var inputMode: InputMode
        get() {
            val name = prefs.getString("input_mode", InputMode.PEN_DRAWS_FINGERS_PAN_ZOOM.name)
            return try {
                InputMode.valueOf(name ?: InputMode.PEN_DRAWS_FINGERS_PAN_ZOOM.name)
            } catch (e: Exception) {
                InputMode.PEN_DRAWS_FINGERS_PAN_ZOOM
            }
        }
        set(value) = prefs.edit().putString("input_mode", value.name).apply()

    var isFingerEraserEnabled: Boolean
        get() = prefs.getBoolean("finger_eraser_enabled", false)
        set(value) = prefs.edit().putBoolean("finger_eraser_enabled", value).apply()

    var isHoldToEraseEnabled: Boolean
        get() = prefs.getBoolean("hold_to_erase_enabled", true)
        set(value) = prefs.edit().putBoolean("hold_to_erase_enabled", value).apply()

    var eraserMode: EraserMode
        get() {
            val name = prefs.getString("eraser_mode", EraserMode.PRECISION.name)
            return try {
                EraserMode.valueOf(name ?: EraserMode.PRECISION.name)
            } catch (e: Exception) {
                EraserMode.PRECISION
            }
        }
        set(value) = prefs.edit().putString("eraser_mode", value.name).apply()

    var holdToEraseDelayMs: Long
        get() = prefs.getLong("hold_to_erase_delay_ms", 800L)
        set(value) = prefs.edit().putLong("hold_to_erase_delay_ms", value).apply()

    var isDebugOverlayEnabled: Boolean
        get() = prefs.getBoolean("debug_overlay_enabled", false)
        set(value) = prefs.edit().putBoolean("debug_overlay_enabled", value).apply()

    var selectedTool: CanvasTool
        get() {
            val name = prefs.getString("selected_tool", CanvasTool.PRESSURE_PEN.name)
            return try {
                CanvasTool.valueOf(name ?: CanvasTool.PRESSURE_PEN.name)
            } catch (e: Exception) {
                CanvasTool.PRESSURE_PEN
            }
        }
        set(value) = prefs.edit().putString("selected_tool", value.name).apply()

    var penColorArgb: Int
        get() = prefs.getInt("pen_color_argb", 0xFF111318.toInt())
        set(value) = prefs.edit().putInt("pen_color_argb", value).apply()

    var penWidth: Float
        get() = prefs.getFloat("pen_width", 4f)
        set(value) = prefs.edit().putFloat("pen_width", value).apply()

    var pencilColorArgb: Int
        get() = prefs.getInt("pencil_color_argb", 0xFF2B303A.toInt())
        set(value) = prefs.edit().putInt("pencil_color_argb", value).apply()

    var pencilWidth: Float
        get() = prefs.getFloat("pencil_width", 3.2f)
        set(value) = prefs.edit().putFloat("pencil_width", value).apply()

    var markerColorArgb: Int
        get() = prefs.getInt("marker_color_argb", 0xFFF59E0B.toInt())
        set(value) = prefs.edit().putInt("marker_color_argb", value).apply()

    var markerWidth: Float
        get() = prefs.getFloat("marker_width", 14f)
        set(value) = prefs.edit().putFloat("marker_width", value).apply()

    var highlighterColorArgb: Int
        get() = prefs.getInt("highlighter_color_argb", 0xFFFFD600.toInt())
        set(value) = prefs.edit().putInt("highlighter_color_argb", value).apply()

    var highlighterWidth: Float
        get() = prefs.getFloat("highlighter_width", 34f)
        set(value) = prefs.edit().putFloat("highlighter_width", value).apply()

    var isInfiniteCanvas: Boolean
        get() {
            val mode = pageStyleMode
            return mode == "BOOK_INFINITE" || mode == "INFINITE"
        }
        set(value) {
            val nextMode = if (value) {
                if (pageStyleMode == "INFINITE") "INFINITE" else "BOOK_INFINITE"
            } else {
                if (pageStyleMode == "FIXED_A4") "FIXED_A4" else "NOTEBOOK_A4"
            }
            pageStyleMode = nextMode
        }

    // Book layout mode:
    // - "NOTEBOOK_A4": Real-World Book (Fixed A4 sheets + Index + Page Curl)
    // - "BOOK_INFINITE": Hybrid Book (Infinite pages + Index + Chapters)
    // - "FIXED_A4": Plain A4 sheet (No corner curl)
    // - "INFINITE": Open Freeform Infinite canvas
    var pageStyleMode: String
        get() {
            val saved = prefs.getString("page_style_mode", null)
            return when (saved) {
                "FIXED_A4", "BOOK_INFINITE", "INFINITE", "NOTEBOOK_A4" -> saved
                else -> "NOTEBOOK_A4"
            }
        }
        set(value) {
            val normalized = when (value) {
                "FIXED_A4", "BOOK_INFINITE", "INFINITE", "NOTEBOOK_A4" -> value
                else -> "NOTEBOOK_A4"
            }
            val inf = (normalized == "BOOK_INFINITE" || normalized == "INFINITE")
            prefs.edit()
                .putString("page_style_mode", normalized)
                .putBoolean("is_infinite_canvas", inf)
                .apply()
        }

    // Locks viewport pan & zoom while taking handwritten notes
    var isViewportLocked: Boolean
        get() = prefs.getBoolean("is_viewport_locked", false)
        set(value) = prefs.edit().putBoolean("is_viewport_locked", value).apply()

    var isHoldToShapeEnabled: Boolean
        get() = prefs.getBoolean("is_hold_to_shape_enabled", true)
        set(value) = prefs.edit().putBoolean("is_hold_to_shape_enabled", value).apply()

    var isShapeDragToStretchEnabled: Boolean
        get() = prefs.getBoolean("is_shape_drag_to_stretch_enabled", true)
        set(value) = prefs.edit().putBoolean("is_shape_drag_to_stretch_enabled", value).apply()

    var isDarkMode: Boolean
        get() = prefs.getBoolean("is_dark_mode", false)
        set(value) = prefs.edit().putBoolean("is_dark_mode", value).apply()

    var isFloatingWindowDarkMode: Boolean?
        get() {
            return if (prefs.contains("is_floating_window_dark_mode")) {
                prefs.getBoolean("is_floating_window_dark_mode", false)
            } else null
        }
        set(value) {
            if (value == null) {
                prefs.edit().remove("is_floating_window_dark_mode").apply()
            } else {
                prefs.edit().putBoolean("is_floating_window_dark_mode", value).apply()
            }
        }

    var lastActiveNotebookId: String?
        get() = prefs.getString("last_active_notebook_id", null)
        set(value) = prefs.edit().putString("last_active_notebook_id", value).apply()

    var lastActivePageId: String?
        get() = prefs.getString("last_active_page_id", null)
        set(value) = prefs.edit().putString("last_active_page_id", value).apply()

    var isBottomBarLocked: Boolean
        get() = prefs.getBoolean("is_bottom_bar_locked", false)
        set(value) = prefs.edit().putBoolean("is_bottom_bar_locked", value).apply()

    var isBottomBarMinimized: Boolean
        get() = prefs.getBoolean("is_bottom_bar_minimized", false)
        set(value) = prefs.edit().putBoolean("is_bottom_bar_minimized", value).apply()

    var isAccidentalTouchProtectionEnabled: Boolean
        get() = prefs.getBoolean("is_accidental_touch_protection", true)
        set(value) = prefs.edit().putBoolean("is_accidental_touch_protection", value).apply()

    var isTwoFingerUndoEnabled: Boolean
        get() = prefs.getBoolean("is_two_finger_undo_enabled", true)
        set(value) = prefs.edit().putBoolean("is_two_finger_undo_enabled", value).apply()

    var lastViewportOffsetX: Float
        get() = prefs.getFloat("last_viewport_offset_x", 0f)
        set(value) = prefs.edit().putFloat("last_viewport_offset_x", value).apply()

    var lastViewportOffsetY: Float
        get() = prefs.getFloat("last_viewport_offset_y", 0f)
        set(value) = prefs.edit().putFloat("last_viewport_offset_y", value).apply()

    var lastViewportZoomScale: Float
        get() = prefs.getFloat("last_viewport_zoom_scale", 1.0f)
        set(value) = prefs.edit().putFloat("last_viewport_zoom_scale", value).apply()

    // --- Stylus & Hardware Settings ---
    var stationaryLongPressAction: StationaryLongPressAction
        get() {
            val name = prefs.getString("stationary_long_press_action", StationaryLongPressAction.ERASER.name)
            return try {
                StationaryLongPressAction.valueOf(name ?: StationaryLongPressAction.ERASER.name)
            } catch (e: Exception) {
                StationaryLongPressAction.ERASER
            }
        }
        set(value) = prefs.edit().putString("stationary_long_press_action", value.name).apply()

    var barrelButtonAction: BarrelButtonAction
        get() {
            val name = prefs.getString("barrel_button_action", BarrelButtonAction.ERASER.name)
            return try {
                BarrelButtonAction.valueOf(name ?: BarrelButtonAction.ERASER.name)
            } catch (e: Exception) {
                BarrelButtonAction.ERASER
            }
        }
        set(value) = prefs.edit().putString("barrel_button_action", value.name).apply()

    var holdToSnapDelayMs: Long
        get() = prefs.getLong("hold_to_snap_delay_ms", 400L)
        set(value) = prefs.edit().putLong("hold_to_snap_delay_ms", value.coerceIn(250L, 700L)).apply()

    var isHoldToSnapEnabled: Boolean
        get() = prefs.getBoolean("is_hold_to_snap_enabled", true)
        set(value) = prefs.edit().putBoolean("is_hold_to_snap_enabled", value).apply()

    // --- User Profile & Study Goals ---
    var userName: String
        get() = prefs.getString("user_name", "Aashish K. Ray") ?: "Aashish K. Ray"
        set(value) = prefs.edit().putString("user_name", value).apply()

    var userBio: String
        get() = prefs.getString("user_bio", "DSA & System Design Prep") ?: "DSA & System Design Prep"
        set(value) = prefs.edit().putString("user_bio", value).apply()

    var userGoal: String
        get() = prefs.getString("user_goal", "3 LeetCode Problems / Day") ?: "3 LeetCode Problems / Day"
        set(value) = prefs.edit().putString("user_goal", value).apply()

    var userAvatarInitials: String
        get() = prefs.getString("user_avatar_initials", "AR") ?: "AR"
        set(value) = prefs.edit().putString("user_avatar_initials", value).apply()

    var defaultPaperTemplate: String
        get() = prefs.getString("default_paper_template", "GRID") ?: "GRID"
        set(value) = prefs.edit().putString("default_paper_template", value).apply()

    var defaultStrokeWidth: Float
        get() = prefs.getFloat("default_stroke_width", 4f)
        set(value) = prefs.edit().putFloat("default_stroke_width", value).apply()

    // --- Persistent Sidebar Collapse/Expand State ---
    var collapsedFolderIds: Set<String>
        get() = prefs.getStringSet("collapsed_folder_ids", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("collapsed_folder_ids", value).apply()

    var collapsedNotebookIds: Set<String>
        get() = prefs.getStringSet("collapsed_notebook_ids", emptySet()) ?: emptySet()
        set(value) = prefs.edit().putStringSet("collapsed_notebook_ids", value).apply()

    // Sidebar view mode: "BROWSE", "RECENT", "STARRED", or "TREE"
    var sidebarViewMode: String
        get() = prefs.getString("sidebar_view_mode", "BROWSE") ?: "BROWSE"
        set(value) = prefs.edit().putString("sidebar_view_mode", value).apply()

    // --- Full Session Stage & Neon/Laser Tool State Persistence ---
    var isLibraryHubOpen: Boolean
        get() = prefs.getBoolean("is_library_hub_open", false)
        set(value) = prefs.edit().putBoolean("is_library_hub_open", value).apply()

    var libraryFolderStack: List<String>
        get() {
            val raw = prefs.getString("library_folder_stack", "") ?: ""
            return if (raw.isBlank()) emptyList() else raw.split(",").filter { it.isNotBlank() }
        }
        set(value) = prefs.edit().putString("library_folder_stack", value.joinToString(",")).apply()

    var isViewingIndexPage: Boolean
        get() = prefs.getBoolean("is_viewing_index_page", false)
        set(value) = prefs.edit().putBoolean("is_viewing_index_page", value).apply()

    var isTopToolbarMinimized: Boolean
        get() = prefs.getBoolean("is_top_toolbar_minimized", false)
        set(value) = prefs.edit().putBoolean("is_top_toolbar_minimized", value).apply()

    var isResumeLastPageEnabled: Boolean
        get() = prefs.getBoolean("is_resume_last_page_enabled", true)
        set(value) = prefs.edit().putBoolean("is_resume_last_page_enabled", value).apply()

    var neonColorArgb: Int
        get() = prefs.getInt("neon_color_argb", 0xFFFF2A55.toInt())
        set(value) = prefs.edit().putInt("neon_color_argb", value).apply()

    var neonWidth: Float
        get() = prefs.getFloat("neon_width", 6.0f).coerceIn(1.5f, 32.0f)
        set(value) = prefs.edit().putFloat("neon_width", value.coerceIn(1.5f, 32.0f)).apply()

    var glowPenModeName: String
        get() = prefs.getString("glow_pen_mode", "TEMPORARY") ?: "TEMPORARY"
        set(value) = prefs.edit().putString("glow_pen_mode", value).apply()

    var laserModeName: String
        get() = prefs.getString("laser_mode", "TRAIL") ?: "TRAIL"
        set(value) = prefs.edit().putString("laser_mode", value).apply()

    var laserDecayTypeName: String
        get() = prefs.getString("laser_decay_type", "FADE_ON_LIFT") ?: "FADE_ON_LIFT"
        set(value) = prefs.edit().putString("laser_decay_type", value).apply()

    var laserFadeDurationMs: Long
        get() = prefs.getLong("laser_fade_duration_ms", 1200L).coerceIn(600L, 600_000L)
        set(value) = prefs.edit().putLong("laser_fade_duration_ms", value.coerceIn(600L, 600_000L)).apply()

    var is1to1AspectLocked: Boolean
        get() = prefs.getBoolean("is_1to1_aspect_locked", false)
        set(value) = prefs.edit().putBoolean("is_1to1_aspect_locked", value).apply()

    // Number of notebooks displayed in Study Hub "Recent" section (1..20, default 1)
    var recentNotebooksLimit: Int
        get() = prefs.getInt("recent_notebooks_limit", 1).coerceIn(1, 20)
        set(value) = prefs.edit().putInt("recent_notebooks_limit", value.coerceIn(1, 20)).apply()
}
