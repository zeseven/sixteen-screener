package com.sixteenscreener.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Colors of company data on the detailed screen tabs. They don't follow the dynamic color scheme.
 */
@Immutable
data class SourceDataColors(
    /**
     * Color of the name and value of an aggregated field taken from a secondary source (pale steel blue), distinct from the
     * lavender of non-stock names (ADR-091).
     */
    val secondarySource: Color,
)

internal fun sourceDataColors(darkTheme: Boolean) =
    SourceDataColors(secondarySource = if (darkTheme) SecondarySourceDark else SecondarySourceLight)

internal val LocalSourceDataColors = staticCompositionLocalOf { SourceDataColors(secondarySource = Color.Unspecified) }
