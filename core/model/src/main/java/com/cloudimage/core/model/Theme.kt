package com.cloudimage.core.model

/**
 * The app's theme mode (UI-audit R11) — the Appearance setting that was
 * missing: follow the system, force light or dark, or the AMOLED black.
 *
 * Lives in the model layer like [RotationTarget] so settings and the app
 * shell can reference it without depending on core:data.
 */
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED,
}
