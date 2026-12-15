package com.cloudimage.feature.browse

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

/**
 * UI-audit R12 (F19): the error-mapping function, defined identically in
 * three files (BrowseScreen, SectionHome, AlbumHome), is now this one
 * copy. A change to a message is made once.
 */
@Composable
internal fun BrowseError.message(): String =
    when (this) {
        BrowseError.HTTP -> stringResource(R.string.browse_error_http)
        BrowseError.TIMEOUT -> stringResource(R.string.browse_error_timeout)
        BrowseError.OFFLINE -> stringResource(R.string.browse_error_offline)
        BrowseError.BAD_DATA -> stringResource(R.string.browse_error_bad_data)
        BrowseError.SOURCE -> stringResource(R.string.browse_error_source)
    }
