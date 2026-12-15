package com.cloudimage.core.model

import kotlinx.serialization.Serializable

/**
 * App-internal content classification, mirrored from the provider contract
 * (:provider:api) so the core layers never depend on plugin classes.
 */
enum class ContentRating {
    SFW,
    SKETCHY,
    NSFW,
}

/**
 * A wallpaper as the app stores and renders it.
 *
 * The same wallpaper can come from different providers, so identity is the
 * pair ([providerId], [id]) — never [id] alone.
 */
@Serializable
data class Wallpaper(
    val id: String,
    val providerId: String,
    val thumbUrl: String,
    val fullUrl: String,
    val title: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val sourceUrl: String? = null,
    /**
     * Tags the source attached to this item (v1.0.9) — the seed for the
     * detail screen's "More like this" row. Defaults to empty: sources
     * that do not tag their results simply offer no recommendations.
     */
    val tags: List<String> = emptyList(),
    val contentRating: ContentRating = ContentRating.SFW,
) {
    /** width / height, or null when dimensions are unknown. */
    val aspectRatio: Float?
        get() = if (width != null && height != null && height != 0) width.toFloat() / height else null
}

/** Full detail payload shown on the preview screen. */
data class WallpaperDetails(
    val wallpaper: Wallpaper,
    val author: String? = null,
    val resolution: String? = null,
    val fileSizeBytes: Long? = null,
    val tags: List<String> = emptyList(),
    val description: String? = null,
)

/** One page of results. [nextPage] is a cursor; null means nothing more to load. */
data class Page(
    val wallpapers: List<Wallpaper>,
    val nextPage: Int? = null,
) {
    val hasNext: Boolean get() = nextPage != null

    companion object {
        val EMPTY = Page(wallpapers = emptyList(), nextPage = null)
    }
}

/** A wallpaper saved by the user. */
data class Favorite(
    val wallpaper: Wallpaper,
    val addedAtMillis: Long,
)

/** A wallpaper the user downloaded from the app, tracked independently of favorites. */
data class Downloaded(
    val wallpaper: Wallpaper,
    val downloadedAtMillis: Long,
)

/** What the user did with a wallpaper — drives the history feed. */
enum class HistoryAction {
    VIEWED,
    APPLIED,
    DOWNLOADED,
}

/** A history record: the action plus a snapshot of the wallpaper at that time. */
data class HistoryEntry(
    val wallpaper: Wallpaper,
    val action: HistoryAction,
    val atMillis: Long,
)

/** User settings surfaced in Part 7 and beyond; persisted via Preferences DataStore. */
data class UserPreferences(
    val sfwOnly: Boolean = true,
    val dynamicColorsEnabled: Boolean = true,
    val gridColumns: Int = 2,
    /** False until the user finishes the first-run welcome flow. */
    val onboardingCompleted: Boolean = false,
    /** Wallpaper auto-rotation (v1.0.3). */
    val rotation: RotationSettings = RotationSettings(),
    /**
     * The browse feed's pinned source id (v1.0.6); empty means the merged
     * feed over every usable source. Cleared automatically when the pinned
     * source is no longer installed.
     */
    val browseSourceId: String = "",
    /** UI-audit R11: System, Light, Dark or AMOLED. */
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
)
