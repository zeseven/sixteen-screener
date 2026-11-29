package com.sixteenscreener.app.ui.detail.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.sixteenscreener.app.R
import com.sixteenscreener.app.domain.NumberFormats
import com.sixteenscreener.app.domain.SecondarySources
import com.sixteenscreener.app.domain.model.CompanyProfile
import com.sixteenscreener.app.domain.model.Market
import com.sixteenscreener.app.domain.model.ProfileField
import com.sixteenscreener.app.domain.model.SourceId
import com.sixteenscreener.app.domain.model.SourceOption
import com.sixteenscreener.app.domain.model.Symbol
import com.sixteenscreener.app.ui.detail.SecondarySourceField
import com.sixteenscreener.app.ui.theme.SixteenTheme
import java.time.LocalDate

object CompanyProfileTags {
    const val FIELD = "company_profile_field"
    const val FIELD_NAME = "company_profile_field_name"
    const val FIELD_VALUE = "company_profile_field_value"
    const val WEBSITE = "company_profile_website"
    const val DESCRIPTION = "company_profile_description"
    const val DESCRIPTION_TITLE = "company_profile_description_title"
}

/**
 * Fields of the "Company profile" tab: every field of the profile, `-` for missing values, the website as a link; scrolled by the tab.
 * In aggregated data, the fields taken from a secondary source ([fieldSources]) have their name and value in a pale color and show
 * the source name, looked up in the tab's dropdown [options], on tap (ADR-091).
 */
@Composable
fun CompanyProfileTab(
    profile: CompanyProfile?,
    modifier: Modifier = Modifier,
    fieldSources: Map<ProfileField, SourceId> = emptyMap(),
    options: List<SourceOption> = emptyList(),
) {
    val sourceNameOf = { field: ProfileField -> fieldSources[field]?.let { SecondarySources.nameOf(it, options) } }
    Column(modifier = modifier.fillMaxWidth()) {
        Field(R.string.profile_field_country, profile?.country, sourceNameOf(ProfileField.COUNTRY))
        Field(R.string.profile_field_currency, profile?.currency, sourceNameOf(ProfileField.CURRENCY))
        Field(R.string.profile_field_sector, profile?.sector, sourceNameOf(ProfileField.SECTOR))
        Field(R.string.profile_field_industry, profile?.industry, sourceNameOf(ProfileField.INDUSTRY))
        Field(R.string.profile_field_ipo_date, profile?.ipoDate?.toString(), sourceNameOf(ProfileField.IPO_DATE))
        Field(
            R.string.profile_field_market_capitalization,
            profile?.marketCapitalization?.let(NumberFormats::abbreviated),
            sourceNameOf(ProfileField.MARKET_CAPITALIZATION),
        )
        Field(
            R.string.profile_field_shares_outstanding,
            profile?.sharesOutstanding?.let(NumberFormats::abbreviated),
            sourceNameOf(ProfileField.SHARES_OUTSTANDING),
        )
        Field(R.string.profile_field_employees, profile?.employees?.let(NumberFormats::integer), sourceNameOf(ProfileField.EMPLOYEES))
        FieldRow(R.string.profile_field_website, sourceNameOf(ProfileField.WEBSITE)) { secondaryColor ->
            Text(
                text = profile?.website?.takeIf { it.isNotBlank() }?.let { websiteLink(it, secondaryColor) }
                    ?: AnnotatedString(NumberFormats.MISSING),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.End,
                modifier = Modifier.testTag(CompanyProfileTags.WEBSITE),
            )
        }
        Description(profile?.description, sourceNameOf(ProfileField.DESCRIPTION))
    }
}

@Composable
private fun Description(description: String?, sourceName: String?) {
    val secondaryColor = sourceName?.let { SixteenTheme.sourceDataColors.secondarySource }
    val sourceDescription = sourceName?.let { stringResource(R.string.detail_secondary_source_state, it) }
    SecondarySourceField(sourceName) { sourceModifier ->
        Column(modifier = sourceModifier.fillMaxWidth().sourceState(sourceDescription)) {
            Text(
                text = stringResource(R.string.profile_field_description),
                style = MaterialTheme.typography.titleSmall,
                color = secondaryColor ?: MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp)
                    .semantics { heading() }
                    .testTag(CompanyProfileTags.DESCRIPTION_TITLE),
            )
            Text(
                text = description?.takeIf { it.isNotBlank() } ?: NumberFormats.MISSING,
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryColor ?: Color.Unspecified,
                modifier = Modifier
                    .padding(16.dp)
                    .testTag(CompanyProfileTags.DESCRIPTION),
            )
        }
    }
}

@Composable
private fun websiteLink(website: String, color: Color?): AnnotatedString {
    val url = if ("://" in website) website else "https://$website"
    val linkColor = color ?: MaterialTheme.colorScheme.primary
    val linkStyles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
    return buildAnnotatedString {
        withLink(LinkAnnotation.Url(url, linkStyles)) { append(website) }
    }
}

@Composable
private fun Field(label: Int, value: String?, sourceName: String?) {
    FieldRow(label, sourceName) { secondaryColor ->
        Text(
            text = value?.takeIf { it.isNotBlank() } ?: NumberFormats.MISSING,
            style = MaterialTheme.typography.bodyMedium,
            color = secondaryColor ?: Color.Unspecified,
            textAlign = TextAlign.End,
            modifier = Modifier.testTag(CompanyProfileTags.FIELD_VALUE),
        )
    }
}

/** Row of a field; [value] gets the pale color of a field taken from a secondary source, `null` for a field of the default source. */
@Composable
private fun FieldRow(label: Int, sourceName: String?, value: @Composable (secondaryColor: Color?) -> Unit) {
    val secondaryColor = sourceName?.let { SixteenTheme.sourceDataColors.secondarySource }
    val sourceDescription = sourceName?.let { stringResource(R.string.detail_secondary_source_state, it) }
    SecondarySourceField(sourceName) { sourceModifier ->
        Row(
            modifier = sourceModifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .semantics(mergeDescendants = true) {}
                .sourceState(sourceDescription)
                .testTag(CompanyProfileTags.FIELD),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(label),
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).testTag(CompanyProfileTags.FIELD_NAME),
            )
            value(secondaryColor)
        }
    }
    HorizontalDivider()
}

private fun Modifier.sourceState(description: String?): Modifier =
    description?.let { semantics { stateDescription = it } } ?: this

@Preview(showBackground = true)
@Composable
private fun CompanyProfileTabPreview() {
    SixteenTheme(dynamicColor = false) {
        CompanyProfileTab(
            CompanyProfile(
                symbol = Symbol("AAPL"),
                ticker = "AAPL",
                exchange = "NASDAQ",
                name = "Apple Inc.",
                market = Market.US,
                type = "Common Stock",
                stock = true,
                homeExchange = true,
                country = "US",
                currency = "USD",
                sector = "Technology",
                industry = "Consumer Electronics",
                ipoDate = LocalDate.of(1980, 12, 12),
                marketCapitalization = 3.5e12,
                sharesOutstanding = 1.52e10,
                employees = 164_000,
                website = "https://www.apple.com",
                description = "Designs smartphones.",
            ),
            fieldSources = mapOf(ProfileField.SECTOR to SourceId("yahoo")),
            options = listOf(SourceOption(SourceId("yahoo"), "Yahoo Finance", isDefault = false, automaticRequests = false)),
        )
    }
}
