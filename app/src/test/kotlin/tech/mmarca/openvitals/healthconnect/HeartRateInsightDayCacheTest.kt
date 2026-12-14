package tech.mmarca.openvitals.healthconnect

import com.google.common.truth.Truth.assertThat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Test
import tech.mmarca.openvitals.domain.model.HeartRateSample

class HeartRateInsightDayCacheTest {
    private val zone = ZoneId.of("Europe/Rome")
    private val bucket = Duration.ofMinutes(5)
    private val now = LocalDate.of(2026, 12, 14).atTime(10, 0).atZone(zone).toInstant()
    private fun day(d: LocalDate): Instant = d.atStartOfDay(zone).toInstant()

    @Test fun `only whole days that ended two days ago are settled`() {
        val spans = settledWholeDays(day(LocalDate.of(2026, 12, 8)), day(LocalDate.of(2026, 12, 15)), bucket, zone, now)
        // The 12th ended on the 13th at midnight, less than two days ago: it and later days are read every time.
        assertThat(spans.map { it.day }).containsExactly(
            LocalDate.of(2026, 12, 8), LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 11),
        ).inOrder()
    }

    @Test fun `a range that starts inside a day leaves that day out`() {
        val start = day(LocalDate.of(2026, 12, 1)).plus(Duration.ofHours(6))
        val spans = settledWholeDays(start, day(LocalDate.of(2026, 12, 4)), bucket, zone, now)
        assertThat(spans.map { it.day }).containsExactly(LocalDate.of(2026, 12, 2), LocalDate.of(2026, 12, 3)).inOrder()
    }

    @Test fun `the gaps between cached days are read as merged ranges`() {
        val start = day(LocalDate.of(2026, 12, 1))
        val end = day(LocalDate.of(2026, 12, 6))
        val cached = listOf(2, 3).map { d ->
            val date = LocalDate.of(2026, 12, d)
            InsightDaySpan(date, day(date), day(date.plusDays(1)))
        }
        assertThat(uncoveredRanges(start, end, cached)).containsExactly(
            start to day(LocalDate.of(2026, 12, 2)),
            day(LocalDate.of(2026, 12, 4)) to end,
        ).inOrder()
        assertThat(uncoveredRanges(start, end, emptyList())).containsExactly(start to end)
    }

    @Test fun `a range reaching into the future stops at the next bucket edge`() {
        val start = day(LocalDate.of(2026, 1, 1))
        val end = day(LocalDate.of(2027, 1, 1))
        val readEnd = insightReadEnd(start, end, bucket, now.plusSeconds(61))
        assertThat(readEnd).isEqualTo(now.plus(bucket))
        assertThat(insightReadEnd(start, day(LocalDate.of(2026, 12, 1)), bucket, now)).isEqualTo(day(LocalDate.of(2026, 12, 1)))
    }

    @Test fun `entries expire and the oldest day goes first`() {
        val cache = HeartRateInsightDayCache(maxDays = 2, maxAgeMillis = 1_000L)
        val sample = listOf(HeartRateSample(now, 60L, ""))
        cache.put(LocalDate.of(2026, 12, 1), sample, 0L)
        cache.put(LocalDate.of(2026, 12, 3), sample, 0L)
        cache.put(LocalDate.of(2026, 12, 2), emptyList(), 0L)
        assertThat(cache.get(LocalDate.of(2026, 12, 1), 10L)).isNull()
        assertThat(cache.get(LocalDate.of(2026, 12, 3), 10L)).isEqualTo(sample)
        assertThat(cache.get(LocalDate.of(2026, 12, 2), 10L)).isEmpty()
        assertThat(cache.get(LocalDate.of(2026, 12, 3), 2_000L)).isNull()
    }
}
