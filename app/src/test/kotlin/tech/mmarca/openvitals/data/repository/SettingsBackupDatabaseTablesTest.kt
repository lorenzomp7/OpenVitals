package tech.mmarca.openvitals.data.repository

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.mmarca.openvitals.data.local.OpenVitalsDatabase

/** The backup names its tables by hand: each must be a table of the current Room schema. */
class SettingsBackupDatabaseTablesTest {
    @Test
    fun `every table the backup carries is in the current schema`() {
        val schema = File("schemas/${OpenVitalsDatabase::class.java.name}/${OpenVitalsDatabase.VERSION}.json")
        val tables = Json.parseToJsonElement(schema.readText()).jsonObject
            .getValue("database").jsonObject
            .getValue("entities").jsonArray
            .map { it.jsonObject.getValue("tableName").jsonPrimitive.content }
            .toSet()

        SettingsBackupDatabase.BackupTables.forEach { table ->
            assertTrue("$table is not a table of version ${OpenVitalsDatabase.VERSION}", table in tables)
        }
    }

    @Test
    fun `the drinks, foods, cycle journal, pills and medical documents are all carried`() {
        val carried = SettingsBackupDatabase.BackupTables.toSet()
        listOf(
            "beverages", "foods", "food_nutrients", "cycle_journal_entries",
            "cycle_exclusions", "pill_intakes", "medical_documents", "medical_document_records",
        ).forEach { assertTrue("$it is missing from the backup", it in carried) }
    }
}
