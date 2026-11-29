## Description
This is a mobile application with a cloud backend. Application is a stock screener, provides info for selected stocks and allows to search stocks by filters.
Backend works as an accumulator of data from different sources and caches collected data.

## Sources
Backend uses several external sources to gather info from.
- Company logo is being downloaded from logo source and cached in a file storage (see ARCHITECTURE.md)
- Company stock price and ratios are downloaded from mentioned sources. Sources differ in request limits and in the data they provide, so each source is configured with the roles it can serve: search, US stocks, international (non-US) stocks.
- Each profile has one default source per role, chosen only among the sources configured for that role (e.g. Finnhub can't be the international source). The user can change these defaults on the sources screen. The app is unaware of the roles: it just asks for the data it needs, and the backend picks the source by role (search) or by the company's market (US or international).
- Some sources have request limits too low for automatic requests. Each source has an 'automatic requests' setting (on/off). A source with automatic requests off is called only when the user refreshes the data manually on the detailed screen.
- In addition to common sources (providing prices + ratios + balance sheet) there is a "source of truth" balance sheet loaded on demand on the comparison screen. Balance sheet displays annual data only (quarterly reports are not requested or displayed).

### USA stocks financial info
US SEC EDGAR (data.sec.gov). Source of truth for american stock's balance sheet and other company data.
Doesn't contain prices and ratio.

### Europe stocks financial info
No source yet. EU plans to create such a source in 2027-2029.
Consider it as a future improvement.

### All stock prices and ratios
Financial Modeling Prep (FMP), ~250 calls/day
Finnhub.io, 60 calls/minute
Tiingo, 50 calls/hour (up to 1,000/day, max 500 unique symbols/mo)
Alpha Vantage, 25 calls/day (5 calls/min)
EODHD, 20 calls/day
Yahoo Finance, no official API and no fixed limits (read through the community library `yfinance`). Used only as the last option for data the other sources don't provide (mainly dividends and company profiles of European companies). It is never a default source and is called only on a manual refresh. It may stop working at any time without notice.

### Company logos
Download company logos in svg format from logoapi.sh
Example:
~~~
https://logoapi.sh/ticker/AAPL.svg
~~~

## Application screens
There are 4 tabs on the main screen of the app:
- Watchlist. Displays selected companies. The user can add a stock and remove any existing one.
Contains filters (drop-down controls): Market (USA/EU/all), sector (finances/technology/etc), user tags (each shown with its icon and text, the text shortened to fit).
The sector of a company is taken from the company profile of the default source. When a company has no sector yet and its profile is refreshed from another source on the detailed screen (e.g. Yahoo Finance, also through the 'aggregated' option), the sector of that source is used until the default source provides one.
- Search. Contains input box for search; searches the profile's default search source by company ticker or first letters from company name.
Search is triggered when the user stops typing for 500 ms, or at once with the keyboard's search action.
Companies found displayed as a list of rows without stock price and indicators (logo, ticker with exchange name, company name, flag); any company can be added to the watchlist. Search makes no source requests other than the search itself.
If the source request limit is reached or the source fails, the search shows no results and the reason under the input box.
- Exchanges. A table of known exchanges, with a text filter above it that matches any field. Each exchange shows its country and whether it is a main venue (an exchange where domestic companies have their primary listing). Each exchange also shows the exchange code used by the international source for its symbols (e.g. XETRA for the `.DE` suffix). It also shows the Yahoo Finance suffix of the exchange (e.g. `.DE`; 'none' for US exchanges, whose Yahoo Finance symbols have no suffix), or nothing when Yahoo Finance is not used for the exchange.
- Sources. Displays all the sources. The default search source is marked 'default'. Each source shows the roles it is the default source for (search, US, international), and is marked 'manual only' when its automatic requests are off. The default source of each role can be changed by the user, limited to the sources configured for that role.
Each source shows its request limits and counter for requests already made per corresponding interval (min, hour, day).
Each source also shows a connection indicator for the last call made to it: nothing if the last call succeeded; the response code (e.g. 400) if the response was outside 2XX; 'T' for a timeout; 'NPE' for an unexpected application error.
On the watchlist and search screens, each company has a button to display full info. That button opens a new 'detailed', or 'comparison' screen.
That screen contains several tabs:
- Price and ratio,
- Dividends,
- Balance sheet (annual data only; a table with one column per year, scrolled horizontally when the years don't fit),
- Company profile.
Each tab displays data from the profile's default source for the company's market (US or international). Each tab contains a dropdown to select another source configured for that market (balance sheet contains additionally government source, the 'source of truth').
The price and ratio tab and the company profile tab have one more option, 'aggregated', first in the dropdown and selected when the screen opens. It shows each field (price, ratio, profile field) from the default source, and when the default source has no value for it, from the cached data of a secondary source (see Aggregated data). Fields of the default source look as on any other tab. Fields taken from a secondary source show both the name and the value in a pale color, except values colored by an indicator, which keep the indicator color. Tapping such a field (name or value) shows the name of its source (e.g. Yahoo Finance). On company profile tab user can append its own tags (for filtering on the Watchlist screen). A tag is an icon chosen from a predefined set and a short text (up to 100 characters); both are required. The tags are the first section of the company profile tab and are available even when the profile data is not. The icons of the company's tags are also shown on the detailed screen header (see below). Company rows on the watchlist show no tags. Tags belong to the watchlist: only companies in the watchlist can have tags (tag editing is disabled for other companies), and removing a company from the watchlist removes its tags.
Right under the company row at the top of the detailed screen, a smaller row shows the security type (for example 'Common Stock' or 'ADR'). A type that is not a stock is highlighted. When the exchange is the company's home exchange (an exchange of the company's own country), a checkmark and 'home exchange' follow the type. Both are approximations to help the user pick the stock among several listings of the same company. The same row shows the icons of the company's user tags (icons only, without texts), aligned to the right.
Tapping the stock price on the detailed screen (in the company row at the top or on the price and ratio tab) opens a 'price history' screen. It shows only cached prices of the default source for the company's market (one price per market day, the latest of that day), whatever source the tab shows, and makes no source requests. The period is the time cached prices are kept (30 days). The screen has two elements:
- a simple line graph over the whole period, with dates on the horizontal axis and prices from 0 to the highest price on the vertical axis;
- a list of the cached prices (date, then price), the latest on top and the oldest at the bottom.
Tapping a point of the graph highlights its row in the list, and tapping a row highlights its point in the graph.
There should be one more 'settings' screen, accessible by 'settings' button, with indicators and other app settings.

## Displaying company info
Each company is displayed as a row with next elements:
Logo image, ticker, Company name, Flag icon (USA/Europe), Stock price, indicators (search results show no stock price and indicators)
Ticker is displayed together with a short Exchange name. Exchange name goes in a much smaller font (and weaker color) under the ticker itself.
Company name takes no more than half of the company card's width. If it's longer, tail letters are dropped and replaced with dots (display only) to get half of the width.
The same company can be listed on several exchanges, and some listings are not stocks but other securities (ADR, preference shares, funds, ...). Nothing is hidden, but the name of a company whose listing is not a stock is displayed in a different pale color.
Flag icon is an Unicode character going right after the company name, displaying the market (USA flag for American markets and EU flag for European markets).
Companies from exchanges outside these markets have no flag and are shown only when the market filter is 'all'.
Stock price is displayed in different colors:
- green, if current price is bigger than previous cached price;
- red, if current price is lower than previous cahced price;
- default text color (white in the dark theme, black in the light theme), if equals or previous data is absent;
- orange, if the last attempt to load it failed (network error, backend error, source error or source limit reached); the last value the app has is still shown, or '-' if there is none.
By 'previous cached price' we consider latest price for yesterday (or days before), excluding today's data.
Under the stock price lays caching indicator - an Unicode character displaying 'clocks' symbol + number of days.
For today's data clock number is 1; for yesterday's data it's 2, and so on. If data is fresh (or cached less than 1 hour ago),
indicator is not displayed.
Cache indicator displayed in smaller font and pale color, same as an exchange name.
On the watchlist screen, stock price and indicators are loaded lazily for the displayed rows (see Data freshness). Until a row's data arrives, the price and indicators show the last values the app has, or '-' in the default text color if it has none. A source that has no price for the company (or doesn't provide prices) shows '-' in the default text color as well. Indicators follow the same rules as the stock price, but are orange only when the load of the ratios they come from failed.

### Indicators
Indicators are special markers showing company's weakest and strongest points. Literally it's ratio names (P/E, ROE etc) displayed in different colors if they sit in a configured intervals:
- bad value: red,
- not-so-good value: yellow,
- average/expected value: don't display indicator,
- better than average: green.
Each ratio can be configured with those 4 intervals (bad, warning, ok, good) and can be switched on and off (as an indicator) on the indicator settings page.
Indicators sit to the right of the stock price, one under another. At most 3 are shown, followed by '...' when there are more.
The 3 shown are one of each color in the order green, yellow, red; the first in settings order is taken within a color. Places of missing colors go to the biggest color group (on a tie, to the group whose next indicator comes first in settings order).
On the detailed screen, ratios that make an indicator are shown in the indicator's color.
Indicators are calculated from aggregated data (see Aggregated data), so a company has no indicator for a ratio only when no source has a cached value of it.

## Aggregated data
Sources differ in the data their plans provide, so the default source often lacks values other sources have already delivered (e.g. ratios of European companies, which only Yahoo Finance provides). Aggregated data combines them field by field:
- the value of the default source is used when it has one;
- otherwise the value from the cached data of the secondary sources, in the fixed order Finnhub, EODHD, FMP, Tiingo, Alpha Vantage, Yahoo Finance; only sources configured for the company's market (US or international) are used;
- secondary sources are never called for aggregated data: only their cached data is read, whatever its age.
Aggregated data is used for the watchlist indicators and for the 'aggregated' option of the price and ratio tab and the company profile tab of the detailed screen. The watchlist price and the company name and security type in the detailed screen header keep coming from the default source only. The home exchange mark uses the company's country from the default source, and when it has none, from the cached data of a secondary source: a country is the same for any source.

## Users and profiles
This app has a limited amount of users (friends and family). It is not designed for commercial use nor for a high load.
Some sources (Yahoo Finance) may be used only for personal, non-commercial purposes; such sources must be removed before the app is made public or commercial.
All company data can be cached and shared between users.
Watchlist and user tags are per-user data and should be stored individually per user (profile).
When mobile app first starts, it asks for a profile name, which is stored and used on next runs (without asking again).
Profile name can be switched in settings at any time (so the user can get access to other user data - no protection or security needed).

## Data freshness
If company's data has been collected less than an hour ago, it's considered fresh data and doesn't require a refresh.
The watchlist itself (companies with their sector and tags) is loaded without any source requests. Stock prices and indicators are loaded separately, only for the displayed companies.
If data collected more than an hour ago, it needs a refresh for a watchlist screen. Only the displayed companies are refreshed, plus 5 more below them as a buffer for scrolling: rows scrolled into view are refreshed as they appear, and a filter change refreshes all displayed rows (plus the buffer). Companies that are not displayed keep the data the app already has. If our source ran out of request limit, we don't refresh data and show latest cached data only. Sources with automatic requests off are never called for the watchlist: their latest cached data is shown, even when it's older than an hour, or '-' in the default text color if nothing is cached.
For the 'detailed' screen we don't make a separate request on the screen opening - just display the existing data. If there is no cached data at all, it is requested from the source automatically, only for sources with automatic requests on. For sources with automatic requests off, the fields are shown as '-' (in the default text color) together with a hint to refresh. A manual refresh calls such a source only when its cached data is older than an hour. At the same time, that screen has a refresh button to be triggered manually at any time user decides to refresh; it refreshes all tabs.
If a source returns an error, times out or its request limit is reached, the latest cached data is shown. If there is no cached data, the data fields are shown as '-'.
