package com.sixteenscreener.app.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.sixteenscreener.app.R
import kotlinx.coroutines.launch

object SecondarySourceTags {
    const val TOOLTIP = "secondary_source_tooltip"
}

/**
 * Field of company data that may be taken from a secondary source in aggregated data (ADR-091). With a [sourceName], [content]
 * gets a modifier that shows the source name in a tooltip on tap; it applies it to the element holding the field's name and
 * value. Without one, [content] is shown as is.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecondarySourceField(sourceName: String?, content: @Composable (Modifier) -> Unit) {
    if (sourceName == null) {
        content(Modifier)
        return
    }
    val tooltipState = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    val clickLabel = stringResource(R.string.detail_secondary_source_show)
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            PlainTooltip {
                Text(
                    text = stringResource(R.string.detail_secondary_source, sourceName),
                    modifier = Modifier.testTag(SecondarySourceTags.TOOLTIP),
                )
            }
        },
        state = tooltipState,
        enableUserInput = false,
    ) {
        content(Modifier.clickable(onClickLabel = clickLabel) { scope.launch { tooltipState.show() } })
    }
}
