package tech.mmarca.openvitals.features.activity

import javax.inject.Inject
import javax.inject.Singleton

/** In-memory presentation results so returning from the dashboard, or to a period already seen,
 * does not reread it. No Health Connect records are held. The key includes the query, profile,
 * timezone and current grants. After five minutes, a return displays the old result while
 * revalidating. Pull-to-refresh bypasses it; deletion clears it. The last few periods are kept.
 */
@Singleton
class ActivitiesReturnCache @Inject constructor() {
    private class Entry(val result: ActivitiesLoadResult, val storedAt: Long, val revision: Long)

    private val entries = object : LinkedHashMap<String, Entry>(MaxPeriods, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean = size > MaxPeriods
    }
    private var lastKey: String? = null

    internal fun get(fingerprint: String): ActivitiesLoadResult? = synchronized(entries) {
        entries[fingerprint]?.takeIf { it.revision == revision }?.also { lastKey = fingerprint }?.result
    }

    /** Whether the result [get] last returned is under five minutes old. */
    internal fun isFresh(): Boolean = synchronized(entries) {
        val entry = lastKey?.let(entries::get) ?: return false
        System.nanoTime() - entry.storedAt < 300_000_000_000L
    }

    internal fun put(fingerprint: String, value: ActivitiesLoadResult) = synchronized(entries) {
        entries[fingerprint] = Entry(value, System.nanoTime(), revision)
        lastKey = fingerprint
    }

    fun clear() = synchronized(entries) { entries.clear(); lastKey = null }

    companion object {
        private const val MaxPeriods = 8
        private var revision: Long = 0
        fun invalidateAll() { revision++ }

        /** What [ActivityRecordsCache] checks, so an added or deleted activity counts at once. */
        internal fun revisionNow(): Long = revision
    }
}
