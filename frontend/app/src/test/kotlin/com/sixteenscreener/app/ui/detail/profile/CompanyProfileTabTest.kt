package com.sixteenscreener.app.ui.detail.profile

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.sixteenscreener.app.domain.model.ProfileField
import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.domain.model.SourceOption
import com.sixteenscreener.app.testing.CompanyData
import com.sixteenscreener.app.ui.detail.SecondarySourceTags
import com.sixteenscreener.app.ui.theme.LightColorScheme
import com.sixteenscreener.app.ui.theme.SixteenTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompanyProfileTabTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var secondaryColor = Color.Unspecified

    private val yahooId = SourceId("yahoo")
    private val options = listOf(
        SourceOption(SourceId.AGGREGATED, "Aggregated", isDefault = false, automaticRequests = true),
        SourceOption(SourceId.FINNHUB, "Finnhub", isDefault = true, automaticRequests = true),
        SourceOption(yahooId, "Yahoo Finance", isDefault = false, automaticRequests = false),
    )

    private fun setContent(fieldSources: Map<ProfileField, SourceId>) = composeRule.setContent {
        SixteenTheme(dynamicColor = false) {
            secondaryColor = SixteenTheme.sourceDataColors.secondarySource
            CompanyProfileTab(
                CompanyData.companyProfile(),
                modifier = Modifier.verticalScroll(rememberScrollState()),
                fieldSources = fieldSources,
                options = options,
            )
        }
    }

    private fun nodes(tag: String) = composeRule.onAllNodesWithTag(tag, useUnmergedTree = true)

    private fun SemanticsNodeInteraction.textColor(): Color {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style.color
    }

    @Test
    fun `fields of the default source keep the label and value colors and have no click action`() {
        setContent(emptyMap())

        (0 until 8).forEach { index ->
            assertEquals(LightColorScheme.onSurfaceVariant, nodes(CompanyProfileTags.FIELD_NAME)[index].textColor())
            assertEquals(Color.Black, nodes(CompanyProfileTags.FIELD_VALUE)[index].textColor())
            composeRule.onAllNodesWithTag(CompanyProfileTags.FIELD)[index].assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        }
        assertEquals(LightColorScheme.primary, nodes(CompanyProfileTags.DESCRIPTION_TITLE)[0].textColor())
    }

    @Test
    fun `fields of a secondary source have a pale name and value`() {
        setContent(mapOf(ProfileField.SECTOR to yahooId, ProfileField.EMPLOYEES to SourceId.FINNHUB))

        listOf(2, 7).forEach { index ->
            assertEquals(secondaryColor, nodes(CompanyProfileTags.FIELD_NAME)[index].textColor())
            assertEquals(secondaryColor, nodes(CompanyProfileTags.FIELD_VALUE)[index].textColor())
        }
        assertEquals(LightColorScheme.onSurfaceVariant, nodes(CompanyProfileTags.FIELD_NAME)[0].textColor())
        assertEquals(Color.Black, nodes(CompanyProfileTags.FIELD_VALUE)[3].textColor())
    }

    @Test
    fun `description of a secondary source has a pale title and text`() {
        setContent(mapOf(ProfileField.DESCRIPTION to yahooId))

        assertEquals(secondaryColor, nodes(CompanyProfileTags.DESCRIPTION_TITLE)[0].textColor())
        assertEquals(secondaryColor, nodes(CompanyProfileTags.DESCRIPTION)[0].textColor())
    }

    @Test
    fun `tapping a field of a secondary source shows the name of its source`() {
        setContent(mapOf(ProfileField.SECTOR to yahooId))

        composeRule.onAllNodesWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertCountEquals(0)
        composeRule.onAllNodesWithTag(CompanyProfileTags.FIELD)[2].performClick()

        composeRule.onNodeWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertTextEquals("Taken from Yahoo Finance")
    }

    @Test
    fun `tapping a field of a source missing from the options shows the source id`() {
        setContent(mapOf(ProfileField.COUNTRY to SourceId("tiingo")))

        composeRule.onAllNodesWithTag(CompanyProfileTags.FIELD)[0].performClick()

        composeRule.onNodeWithTag(SecondarySourceTags.TOOLTIP, useUnmergedTree = true).assertTextEquals("Taken from tiingo")
    }

    @Test
    fun `field of a secondary source announces its source`() {
        setContent(mapOf(ProfileField.INDUSTRY to yahooId))

        composeRule.onAllNodesWithTag(CompanyProfileTags.FIELD)[3]
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "from Yahoo Finance"))
        composeRule.onAllNodesWithTag(CompanyProfileTags.FIELD)[2]
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun `field sources of fields the tab does not show change nothing`() {
        setContent(mapOf(ProfileField.SECTOR_GROUP to yahooId))

        (0 until 8).forEach { index -> assertEquals(Color.Black, nodes(CompanyProfileTags.FIELD_VALUE)[index].textColor()) }
    }
}
