package tech.mmarca.openvitals.data.repository

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import org.json.JSONArray
import org.json.JSONObject
import tech.mmarca.openvitals.data.local.OpenVitalsDatabase

/**
 * The app's own lists that the backup carries with the settings: drinks, foods and their
 * nutrients, the cycle journal and its exclusions, pill intakes, and imported medical documents
 * with their files. Each table is copied whole, column by column, so a column added later
 * travels without a change here. Caches rebuilt from Health Connect are left out.
 */
@Singleton
internal class SettingsBackupDatabase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: OpenVitalsDatabase,
) {
    /** The tables in the backup and, under "files", the medical documents' files. */
    fun export(): JSONObject {
        val sql = database.openHelper.readableDatabase
        val tables = JSONObject()
        BackupTables.forEach { table ->
            val rows = JSONArray()
            sql.query("SELECT * FROM `$table`").use { cursor ->
                while (cursor.moveToNext()) rows.put(cursor.rowAsJson())
            }
            tables.put(table, rows)
        }
        val files = JSONObject()
        medicalDirectory().listFiles()?.filter { it.isFile }?.sortedBy { it.name }?.forEach { file ->
            files.put(file.name, Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
        }
        return JSONObject()
            .put("schemaVersion", OpenVitalsDatabase.VERSION)
            .put("tables", tables)
            .put("medicalDocumentFiles", files)
    }

    /** Rows in the section, to show in the preview. */
    fun rowCount(section: JSONObject): Int {
        val tables = section.getJSONObject("tables")
        return BackupTables.sumOf { tables.optJSONArray(it)?.length() ?: 0 }
    }

    /** Checks the section before anything is written: known tables, plain values, safe file names. */
    fun validate(section: JSONObject) {
        require(section.getInt("schemaVersion") in 1..OpenVitalsDatabase.VERSION)
        val tables = section.getJSONObject("tables")
        tables.keys().forEach { require(it in BackupTables) }
        BackupTables.forEach { table ->
            val rows = tables.optJSONArray(table) ?: return@forEach
            require(rows.length() <= MaxRowsPerTable)
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                row.keys().forEach { column ->
                    require(ColumnName.matches(column))
                    val value = row.get(column)
                    require(value == JSONObject.NULL || value is Number || value is String || value is Boolean || value is JSONObject)
                }
            }
        }
        val files = section.optJSONObject("medicalDocumentFiles") ?: return
        files.keys().forEach { require(SafeFileName.matches(it)) }
    }

    /**
     * Replaces every table in the section with the backup's rows in one transaction, then the
     * medical documents' files. A failure leaves the tables as they were.
     */
    fun restore(section: JSONObject) {
        validate(section)
        val tables = section.getJSONObject("tables")
        database.runInTransaction {
            val sql = database.openHelper.writableDatabase
            BackupTables.reversed().filter { tables.has(it) }.forEach { sql.execSQL("DELETE FROM `$it`") }
            BackupTables.filter { tables.has(it) }.forEach { table ->
                val known = sql.query("PRAGMA table_info(`$table`)").use { cursor ->
                    buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
                }
                val rows = tables.getJSONArray(table)
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val values = ContentValues()
                    row.keys().forEach { column -> if (column in known) values.putJson(column, row.get(column)) }
                    sql.insert(table, SQLiteDatabase.CONFLICT_REPLACE, values)
                }
            }
        }
        val files = section.optJSONObject("medicalDocumentFiles") ?: return
        val directory = medicalDirectory().apply { mkdirs() }
        val kept = files.keys().asSequence().toSet()
        directory.listFiles()?.filter { it.isFile && it.name !in kept }?.forEach { it.delete() }
        kept.forEach { name -> File(directory, name).writeBytes(Base64.decode(files.getString(name), Base64.DEFAULT)) }
    }

    private fun medicalDirectory() = File(context.filesDir, MedicalDocumentsDirectory)

    private fun Cursor.rowAsJson(): JSONObject {
        val row = JSONObject()
        for (index in 0 until columnCount) {
            val name = getColumnName(index)
            when (getType(index)) {
                Cursor.FIELD_TYPE_NULL -> row.put(name, JSONObject.NULL)
                Cursor.FIELD_TYPE_INTEGER -> row.put(name, getLong(index))
                Cursor.FIELD_TYPE_FLOAT -> row.put(name, getDouble(index))
                Cursor.FIELD_TYPE_BLOB -> row.put(name, JSONObject().put("blob", Base64.encodeToString(getBlob(index), Base64.NO_WRAP)))
                else -> row.put(name, getString(index))
            }
        }
        return row
    }

    private fun ContentValues.putJson(column: String, value: Any) {
        when (value) {
            JSONObject.NULL -> putNull(column)
            is Boolean -> put(column, if (value) 1L else 0L)
            is Int -> put(column, value.toLong())
            is Long -> put(column, value)
            is Number -> put(column, value.toDouble())
            is String -> put(column, value)
            is JSONObject -> put(column, Base64.decode(value.getString("blob"), Base64.DEFAULT))
            else -> error("Unsupported value")
        }
    }

    internal companion object {
        /** Parents before children: rows are written in this order and removed in the reverse. */
        val BackupTables = listOf(
            "beverages",
            "foods",
            "food_nutrients",
            "cycle_journal_entries",
            "cycle_exclusions",
            "pill_intakes",
            "medical_documents",
            "medical_document_records",
        )
        private const val MaxRowsPerTable = 200_000
        private val ColumnName = Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")
        private val SafeFileName = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
    }
}
