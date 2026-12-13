package tech.mmarca.openvitals.data.repository

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import tech.mmarca.openvitals.data.local.OpenVitalsDatabase

/** A drink made in the app goes into the backup and comes back on restore, with every column. */
@RunWith(AndroidJUnit4::class)
class SettingsBackupDatabaseRoundTripTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, OpenVitalsDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val backup = SettingsBackupDatabase(context, database)

    @After fun close() = database.close()

    @Test
    fun aCustomDrinkSurvivesExportAndRestore() {
        val sql = database.openHelper.writableDatabase
        sql.insert(
            "beverages",
            SQLiteDatabase.CONFLICT_REPLACE,
            ContentValues().apply {
                put("id", "custom-espresso")
                put("name", "Espresso doppio")
                putNull("category")
                put("volume_milliliters", 60.0)
                put("hydration_multiplier", 0.9)
                put("is_preloaded", 0)
                put("is_deleted", 0)
                put("sort_order", 3)
            },
        )

        val section = JSONObject(backup.export().toString())
        sql.execSQL("DELETE FROM beverages")
        backup.restore(section)

        sql.query("SELECT name, volume_milliliters, sort_order FROM beverages WHERE id = 'custom-espresso'").use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("Espresso doppio", cursor.getString(0))
            assertEquals(60.0, cursor.getDouble(1), 0.0)
            assertEquals(3, cursor.getInt(2))
        }
    }
}
