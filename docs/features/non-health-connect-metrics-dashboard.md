# Non Health Connect Metrics Dashboard

> **Status:** Current implemented behavior for local derived views.
> **Audience:** Users and contributors.
> **Implementation:** `features/activity`, `features/readiness`, `features/bodyenergy`, `features/recovery`, `domain/insights`.
> **Navigation:** `Screen.Metric`, `Screen.DailyReadiness`; widgets `CARDIO_LOAD`, `WEEKLY_CARDIO_LOAD`, `BODY_ENERGY`.
> **Related:** [Feature map](feature-map.md), [Daily readiness](daily-readiness.md), [Body Energy](body-energy.md).

Some OpenVitals dashboard values are not raw Health Connect record types. They are local calculations built from Health Connect data and app preferences.

## Cardio Load

Cardio load estimates training strain from available activity and heart-rate signals. When heart-rate coverage is good, OpenVitals uses a TRIMP-style calculation based on heart-rate reserve. When heart-rate data is missing or incomplete, the app can fall back to movement-only context with lower confidence.

The body profile feeds it: a maximum heart rate set there outranks every estimate, the birth year gives the age-predicted maximum, and a profile that records female switches to Gulati's age formula (206 − 0.88 × age instead of Tanaka's 208 − 0.7 × age) and to Banister's weighting for women. The Cardio load info card shows both formulas and links the papers. The dashboard and the Activities screens read the same profile, so they show the same load for the same day.

The detail screen explains:

- Daily and weekly cardio load.
- Calculation method.
- Heart-rate coverage.
- Activity windows and activity minutes.
- Resting and maximum heart-rate context.
- Confidence and method labels.
- Heart points over 7 days (approximate: a curve the app chose from heart rate reserve, inspired by Nes et al. 2017 and not the PAI score; 100 points is the goal).
- Weekly load and training status: the last seven days against the 28-day weekly average, in bands of 0.8 to 1.3 that are the app's choice after Gabbett 2016, not a medical threshold; at least 14 days with data are needed.
- Fitness, fatigue and form: 42- and 7-day averages of the daily load over 90 days, with 13 weekly bars by discipline (running, cycling, walking, strength, other); an approximate description, not a clinical threshold. The 60 days older than the 30 the screen reads are read once and kept in a small file on the phone.

## Other Derived Views

Derived views also include readiness-style summaries, body energy, sleep score, sleep efficiency, total-calorie estimates, and body composition calculations such as BMI and FFMI where the source records are available.

## Safety Boundaries

These values are wellness and information features. They are not medical diagnosis, treatment, or disease-prevention tools. The UI keeps caveats and confidence context near the derived result when the input data is incomplete.
