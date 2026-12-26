package com.handytools.app

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.handytools.app.data.AppDb
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * 26 Dec owner rule: the app's database keeps every row across an update. Each released schema version is created
 * from its committed schema (android/app/schemas), seeded, then migrated to today's and checked row by row.
 * A new version adds its Migration to AppDb and a line here.
 */
@RunWith(AndroidJUnit4::class)
class RoomUpgradeOnDeviceTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDb::class.java)

    @Test fun version1RowsSurvive() {
        val name = "upgrade-test.db"
        helper.createDatabase(name, 1).use { db ->
            db.execSQL("INSERT INTO notes (id, text, updatedAt) VALUES (1, 'shopping: milk, eggs', 5)")
        }
        helper.runMigrationsAndValidate(name, AppDb.VERSION, true, *AppDb.MIGRATIONS).use { db ->
            db.query("SELECT text FROM notes WHERE id = 1").use { c -> c.moveToFirst(); assertEquals("shopping: milk, eggs", c.getString(0)) }
        }
    }
}
