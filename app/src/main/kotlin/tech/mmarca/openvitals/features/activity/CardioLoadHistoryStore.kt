package tech.mmarca.openvitals.features.activity

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withContext
import tech.mmarca.openvitals.core.performance.DispatcherProvider
import tech.mmarca.openvitals.domain.insights.CardioLoadHistoryCodec
import tech.mmarca.openvitals.domain.insights.DisciplineLoadDay

/**
 * The daily cardio load by discipline of the days older than the thirty the cardio load page
 * reads, one text file in `noBackupFilesDir` (never backed up, never leaves the phone). It holds
 * numbers per day only, no heart rate and no workout. A file that is missing, unreadable, from
 * another format version or for another fingerprint reads as null.
 */
@Singleton
class CardioLoadHistoryStore internal constructor(
    private val file: File,
    private val dispatchers: DispatcherProvider,
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        dispatchers: DispatcherProvider,
    ) : this(File(context.noBackupFilesDir, "cardio_load_history/daily.txt"), dispatchers)

    suspend fun read(fingerprint: String): List<DisciplineLoadDay>? = withContext(dispatchers.io) {
        runCatching { readBlocking(fingerprint) }.getOrNull()
    }

    /** Failures are ignored: the cache is only a shortcut, the days can be read again. */
    suspend fun write(fingerprint: String, days: List<DisciplineLoadDay>) {
        withContext(dispatchers.io) {
            runCatching { writeBlocking(CardioLoadHistoryCodec.encode(fingerprint, days)) }
        }
    }

    @Synchronized
    private fun readBlocking(fingerprint: String): List<DisciplineLoadDay>? {
        if (!file.isFile) return null
        return CardioLoadHistoryCodec.decode(file.readText(Charsets.UTF_8), fingerprint)
    }

    @Synchronized
    private fun writeBlocking(text: String) {
        val directory = file.parentFile ?: return
        directory.mkdirs()
        val temporary = File(directory, file.name + ".tmp")
        temporary.writeText(text, Charsets.UTF_8)
        if (!temporary.renameTo(file)) {
            file.delete()
            temporary.renameTo(file)
        }
    }
}
