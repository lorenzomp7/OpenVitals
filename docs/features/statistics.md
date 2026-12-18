# Statistics

> **Status:** Current implemented shared behavior across metric detail screens.
> **Audience:** Users and contributors.
> **Implementation:** `core/period`, feature ViewModels, feature presentation mappers.
> **Navigation:** metric detail screens opened from dashboard widgets.
> **Related:** [Feature map](feature-map.md), [Health Connect metrics dashboard](health-connect-metrics-dashboard.md), [Metric detail customization](metric-detail-customization.md).

Statistics help turn raw records into context across time.

## Period Ranges

Most metric detail screens support:

- Day.
- Week.
- Month.
- Year.

Users can move between periods, choose a calendar date, and refresh Health Connect data.

## Common Statistics

Depending on the metric, OpenVitals can show:

- Total and daily average.
- Latest, lowest, highest, and best day.
- Active days or logged days.
- Reading counts and sample counts.
- Previous-period comparison.
- Personal baseline: the mean and sample standard deviation of the 30, 60 or 90 days before the period (the period's own first day is left out, so a day never moves its own average). The main window is the shortest one with at least 7 days. From 7 days the tile reads above, usual or below; "unusual" needs 14 days. Under 7 days it reads "Baseline building (n/14)" with no sign or deviation. The usual-range tile says how many days it rests on.
- Goal progress and streaks.

## Charts And Entries

Statistics often sit next to charts and selected-day entry rows. Day and week views may use intraday or daily data, while month and year views use longer-range summaries.

## Confidence

OpenVitals shows confidence and coverage notes where missing permissions, missing source data, sparse samples, or partial records can affect interpretation.
