# Daily Readiness

> **Status:** Current implemented behavior.
> **Audience:** Users and contributors.
> **Implementation:** `features/readiness`, `features/bodyenergy`, `domain/insights`.
> **Navigation:** `Screen.DailyReadiness`, `Screen.BodyEnergyDetails`, `Screen.TrainingReadinessDetails`, `Screen.StressDetails`.
> **Related:** [Feature map](feature-map.md), [Body Energy](body-energy.md), [Sleep score and recovery](sleep-score-and-recovery.md).

Daily Readiness is a local wellness view that summarizes how ready the user may be for the day based on available Health Connect signals.

## What It Includes

- Daily Readiness score.
- Body Energy.
- Training Readiness.
- HRV status: the last 7 nights against the person's own normal range, below, within, above, or still collecting (see "HRV status").
- Intensity minutes.
- Physiological stress.
- Recommended activity, activity to avoid, alternatives, and adaptive goal context.

## How It Works

OpenVitals combines available sleep, heart, activity, HRV, and stress-related signals using local rules. The screen explains which signals were available and how missing data affected confidence.

## HRV status

HRV is read from the night, not from the whole day. The night that ends on a day is the readings inside the main sleep session that ends on it, so the evening before belongs to the day the night ends on. A reading taken in the afternoon never enters it. When no reading sits inside a night, the first reading from 00:00 to 12:00 stands in for the day and is marked daytime; with none of those the day has no value. The night's value is the mean of the readings in ln, converted back to ms (the geometric mean).

The status compares the mean of the last 7 nights with the person's normal range: the nights from 66 to 7 days before, in ln, mean plus or minus one sample standard deviation. Below the range is "below normal", above it "above normal", inside it "within normal". The normal range leaves the last 7 days out, so a fall in progress does not lower the line it is measured by, and a daytime stand-in never counts towards the mean or the range. Under 14 nights of history, or with no night in the last 7 days, the status is "collecting". There is no "unusually low" or "unusually high", and the readiness score carries no extra body-signal penalty for HRV: below normal takes 8 points, within normal adds 5, above normal adds 3.

The HRV status row and the intensity minutes row of the panel are translated: the domain insights (`HrvStatusInsight`, `IntensityMinutesReadinessInsight`) carry the status and the numbers only, and `features/readiness/ReadinessL10n.kt` picks the string resource. The rest of the panel is still English text built in `domain/insights`; the readiness factor lines keep their English text from `ReadinessEnglish.kt`.

Stress and Body Energy still compare the night with the median of the 28 nights before the day.

## Navigation

Daily Readiness is day-based. Users can move between days, open the calendar, and refresh data from Health Connect.

## Caveat

Daily Readiness is not medical advice. It is a local, rule-based estimate intended for general wellness context.
